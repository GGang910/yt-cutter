package io.github.ggang910.ytcutter

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 링크 미리보기 */
data class Preview(
    val url: String,
    val id: String,
    val title: String? = null,
    val channel: String? = null,
    val thumb: ImageBitmap? = null,
    val duration: Double = 0.0,
    val loading: Boolean = true,
)

/** 화면 상태 (탭을 옮기거나 화면을 돌려도 유지되도록 앱 전체에서 하나) */
object Ui {
    /** 화면을 벗어나도 끝까지 해야 하는 일(미리보기 불러오기, 업데이트 등)에 씀 */
    val scope = MainScope()

    /** 0 다운로드, 1 자르기, 2 설정 */
    var tab by mutableIntStateOf(0)

    // ── 다운로드 화면
    var url by mutableStateOf("")
    var section by mutableStateOf(false)
    var secStart by mutableStateOf("0:00")
    var secEnd by mutableStateOf("1:00")
    var videoDuration by mutableDoubleStateOf(0.0)
    var preview by mutableStateOf<Preview?>(null)
    var showLog by mutableStateOf(false)
    private var previewJob: Job? = null

    // ── 자르기 화면
    var cutSource by mutableStateOf<CutSource?>(null)
    var cutDurationMs by mutableLongStateOf(0L)
    var cutStartMs by mutableLongStateOf(0L)
    var cutEndMs by mutableLongStateOf(0L)
    var cutPosMs by mutableLongStateOf(0L)
    var cutLoading by mutableStateOf(false)
    var cutMessage by mutableStateOf<String?>(null)

    // ── 설정 화면
    var ytdlpVersion by mutableStateOf<String?>(null)
    var ytdlpBusy by mutableStateOf(false)
    var ytdlpMessage by mutableStateOf<String?>(null)
    var appChecking by mutableStateOf(false)
    var appMessage by mutableStateOf<String?>(null)

    /** 공유로 받은 링크 */
    fun receiveUrl(text: String) {
        url = YouTube.findUrl(text) ?: text.trim()
        tab = 0
    }

    /** 링크가 바뀌면 썸네일·제목·길이를 불러옴 (같은 영상이면 다시 안 불러옴) */
    fun loadPreview(link: String) {
        val u = link.trim()
        val id = YouTube.extractId(u)
        val cur = preview
        if (id != null && cur != null && cur.id == id) return
        previewJob?.cancel()
        videoDuration = 0.0
        if (id == null) {
            preview = null
            return
        }
        preview = Preview(u, id)
        previewJob = scope.launch {
            val thumb = async { YouTube.thumbnail(id)?.asImageBitmap() }
            val info = async { YouTube.info(u) }
            val t = thumb.await()
            preview = preview?.takeIf { it.id == id }?.copy(thumb = t)
            val i = info.await()
            preview = preview?.takeIf { it.id == id }?.copy(
                title = i?.first?.takeIf { it.isNotBlank() } ?: "제목을 불러오지 못했어요 (비공개·연령 제한 영상일 수 있어요)",
                channel = i?.second.orEmpty(),
                loading = false,
            )
            val d = YouTube.duration(u, id)
            if (d > 0 && preview?.id == id) {
                preview = preview?.copy(duration = d)
                videoDuration = d
                secStart = "0:00"
                secEnd = TimeUtil.fmt(d)
            }
        }
    }

    fun openInCut(saved: Saved) = open(saved.uri, saved.name, saved.local)

    fun openUri(uri: Uri) = open(uri, null, null)

    private fun open(uri: Uri, name: String?, local: File?) {
        tab = 1
        cutLoading = true
        cutMessage = null
        scope.launch {
            val src = withContext(Dispatchers.IO) { Media.probe(uri, name, local) }
            cutLoading = false
            if (src == null || src.durationMs <= 0) {
                cutMessage = "이 파일은 열 수 없어요. 영상이나 음악 파일인지 확인해 주세요."
                return@launch
            }
            cutPosMs = 0L
            cutDurationMs = src.durationMs
            cutStartMs = 0L
            cutEndMs = src.durationMs
            cutSource = src
            if (!Jobs.cut.value.running) Jobs.cut.value = JobState()
        }
    }

    fun updateYtDlp() {
        if (ytdlpBusy) return
        ytdlpBusy = true
        ytdlpMessage = null
        scope.launch {
            ytdlpMessage = try {
                if (!Engine.ensureReady()) "엔진이 준비되지 않았어요." else Engine.updateYtDlp()
            } catch (e: Exception) {
                "업데이트하지 못했어요. 인터넷 연결을 확인해 주세요."
            }
            ytdlpVersion = Engine.ytdlpVersion() ?: ytdlpVersion
            ytdlpBusy = false
        }
    }

    fun checkAppUpdate() {
        if (appChecking) return
        appChecking = true
        appMessage = "확인하는 중…"
        scope.launch {
            appMessage = try {
                val r = Updater.check()
                if (r != null) {
                    Updater.available = r
                    Updater.dismissed = false
                    "새 버전(${r.version})이 있어요. 아래 알림에서 업데이트하세요."
                } else {
                    "최신 버전이에요."
                }
            } catch (e: Exception) {
                "확인하지 못했어요. 인터넷 연결을 확인해 주세요."
            }
            appChecking = false
        }
    }
}
