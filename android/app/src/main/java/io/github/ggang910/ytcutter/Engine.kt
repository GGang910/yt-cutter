package io.github.ggang910.ytcutter

import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** 다운로드 엔진(yt-dlp + 파이썬)과 ffmpeg 준비, yt-dlp 업데이트, ffmpeg 실행 */
object Engine {
    const val TAG = "YTC"
    private const val DAY = 24 * 60 * 60 * 1000L

    sealed interface State {
        data class Working(val message: String) : State
        data object Ready : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Working("준비 중…"))
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val updateLock = Mutex()
    private var initJob: Deferred<Boolean>? = null

    @Volatile
    var updating = false
        private set

    /** 준비를 시작 (이미 시작했으면 그대로). 실패했던 경우엔 다시 시도 */
    @Synchronized
    fun start(): Deferred<Boolean> {
        val job = initJob
        if (job != null && (!job.isCompleted || _state.value !is State.Failed)) return job
        return scope.async { initialize() }.also { initJob = it }
    }

    suspend fun ensureReady(): Boolean = start().await()

    private suspend fun initialize(): Boolean {
        val first = !Prefs.setupDone
        _state.value = State.Working(if (first) "다운로드 엔진 압축 푸는 중… (처음 한 번만)" else "준비 중…")
        try {
            YoutubeDL.init(App.ctx)
            FFmpeg.init(App.ctx)
        } catch (e: Throwable) {
            Log.e(TAG, "engine init failed", e)
            _state.value = State.Failed("엔진을 준비하지 못했어요: ${e.message ?: e}")
            return false
        }
        // yt-dlp는 하루 한 번 최신으로 (유튜브가 자주 바뀌어서). 처음 실행 때는 꼭 받음
        if (System.currentTimeMillis() - Prefs.lastYtDlpUpdate > DAY) {
            _state.value = State.Working("yt-dlp 최신 버전 받는 중…")
            try {
                updateYtDlp()
            } catch (e: Throwable) {
                Log.w(TAG, "yt-dlp update failed", e)
            }
        }
        Prefs.setupDone = true
        _state.value = State.Ready
        Log.i(TAG, "engine ready, yt-dlp ${ytdlpVersion() ?: "bundled"}")
        return true
    }

    /** yt-dlp 업데이트. 결과 문구를 돌려줌 (실패하면 예외) */
    suspend fun updateYtDlp(): String = updateLock.withLock {
        updating = true
        try {
            withContext(Dispatchers.IO) {
                val status = YoutubeDL.updateYoutubeDL(App.ctx, YoutubeDL.UpdateChannel.STABLE)
                Prefs.lastYtDlpUpdate = System.currentTimeMillis()
                if (status == YoutubeDL.UpdateStatus.DONE) "최신 버전으로 업데이트했어요." else "이미 최신 버전이에요."
            }
        } finally {
            updating = false
        }
    }

    /** 업데이트 중이면 끝날 때까지 기다림 (업데이트 중에 yt-dlp를 실행하면 안 됨) */
    suspend fun awaitNoUpdate() {
        updateLock.withLock { }
    }

    /** 업데이트한 적 있으면 그 버전, 아니면 내장 버전(확인한 적 있을 때) */
    fun ytdlpVersion(): String? =
        (try { YoutubeDL.version(App.ctx) } catch (e: Throwable) { null }) ?: Prefs.bundledYtDlpVersion

    /** 내장 yt-dlp 버전을 직접 실행해서 알아냄 */
    suspend fun probeVersion(): String? {
        ytdlpVersion()?.let { return it }
        if (!ensureReady()) return null
        awaitNoUpdate()
        return withContext(Dispatchers.IO) {
            try {
                val req = YoutubeDLRequest(emptyList<String>()).addOption("--version")
                val v = YoutubeDL.execute(req, null, null).out.trim().lines().lastOrNull()?.trim()
                if (!v.isNullOrEmpty()) Prefs.bundledYtDlpVersion = v
                ytdlpVersion()
            } catch (e: Throwable) {
                null
            }
        }
    }

    /** yt-dlp로 영상 길이(초)를 물어봄. 모르면 0 */
    suspend fun probeDuration(url: String): Double {
        if (!ensureReady()) return 0.0
        awaitNoUpdate()
        return withContext(Dispatchers.IO) {
            try {
                val req = YoutubeDLRequest(url)
                req.addOption("--cache-dir", cacheDir())
                req.addCommands(listOf("--skip-download", "--no-playlist", "--no-warnings", "--print", "%(duration)s"))
                YoutubeDL.execute(req, null, null).out.trim().lines().lastOrNull()?.trim()?.toDoubleOrNull() ?: 0.0
            } catch (e: Throwable) {
                0.0
            }
        }
    }

    /** yt-dlp 캐시 (유튜브 플레이어 해석 결과를 저장해서 다음부터 빨라짐) */
    fun cacheDir(): String = File(App.ctx.filesDir, "ytdlp-cache").apply { mkdirs() }.absolutePath

    /** 라이브러리에 들어 있는 ffmpeg를 직접 실행 (표준 출력에 표준 에러를 합침) */
    fun ffmpeg(args: List<String>): Process {
        val ctx = App.ctx
        val bin = File(ctx.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        val packages = File(ctx.noBackupFilesDir, "youtubedl-android/packages")
        val pb = ProcessBuilder(listOf(bin.absolutePath) + args).redirectErrorStream(true)
        val env = pb.environment()
        env["LD_LIBRARY_PATH"] = listOf("python", "ffmpeg", "aria2c")
            .joinToString(":") { File(packages, "$it/usr/lib").absolutePath }
        env["TMPDIR"] = ctx.cacheDir.absolutePath
        env["HOME"] = ctx.filesDir.absolutePath
        return pb.start()
    }
}
