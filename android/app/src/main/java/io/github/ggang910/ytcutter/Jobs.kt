package io.github.ggang910.ytcutter

import android.util.Log
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** 다운로드·자르기 진행 상태 */
data class JobState(
    val running: Boolean = false,
    /** 0~1, 음수면 진행률을 모름 (움직이는 막대) */
    val progress: Float = 0f,
    val status: String = "",
    val error: Boolean = false,
    val result: Saved? = null,
)

class JobError(message: String) : Exception(message)

/** 다운로드·자르기 작업. 화면을 벗어나도 계속 돌아가도록 앱 전체에서 하나만 둠 */
object Jobs {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val download = MutableStateFlow(JobState())
    val cut = MutableStateFlow(JobState())
    val log = MutableStateFlow<List<String>>(emptyList())

    /** 방금 받은 파일 (자르기에서 다시 복사하지 않도록 임시 폴더에 남겨 둠) */
    @Volatile
    var lastDownload: Saved? = null
        private set

    @Volatile private var dlId: String? = null
    @Volatile private var dlDir: File? = null
    @Volatile private var dlCanceled = false
    @Volatile private var cutProc: Process? = null
    @Volatile private var cutCanceled = false

    private val ansi = Regex("\u001B\\[[0-9;]*[A-Za-z]")
    private val ffTime = Regex("""time=(\d+):(\d+):(\d+(?:\.\d+)?)""")
    private val progressKey = Regex("^[a-z0-9_]+=.*")

    fun addLog(line: String) = log.update { (it + line).takeLast(400) }

    // ───────────────────────── 다운로드 ─────────────────────────

    private fun formatArgs(format: Int): List<String> = when (format) {
        1 -> listOf("-f", "bv*+ba/b", "-S", "res:1080,vcodec:h264,acodec:m4a", "--merge-output-format", "mp4")
        2 -> listOf("-f", "bv*+ba/b", "-S", "res:720,vcodec:h264,acodec:m4a", "--merge-output-format", "mp4")
        3 -> listOf("-f", "ba/b", "-x", "--audio-format", "mp3", "--audio-quality", "0")
        4 -> listOf("-f", "ba[ext=m4a]/ba/b", "-x", "--audio-format", "m4a")
        else -> listOf("-f", "bv*+ba/b", "-S", "res,vcodec:h264,acodec:m4a", "--merge-output-format", "mp4")
    }

    private fun setDl(status: String, progress: Float? = null) =
        download.update { it.copy(status = status, progress = progress ?: it.progress) }

    fun startDownload(url: String, format: Int, section: Pair<Double, Double>?) {
        if (download.value.running) return
        log.value = emptyList()
        dlCanceled = false
        download.value = JobState(running = true, progress = -1f, status = "준비 중…")
        WorkService.start()

        scope.launch {
            val id = "dl" + System.currentTimeMillis()
            val dir = File(App.ctx.cacheDir, "dl/$id").apply { mkdirs() }
            dlId = id
            dlDir = dir
            Log.i(Engine.TAG, "download start format=$format section=$section")
            try {
                if (!Engine.ensureReady()) {
                    throw JobError((Engine.state.value as? Engine.State.Failed)?.message ?: "엔진을 준비하지 못했어요.")
                }
                if (Engine.updating) setDl("yt-dlp 업데이트가 끝나길 기다리는 중…")
                Engine.awaitNoUpdate()
                if (dlCanceled) throw CancellationException()

                setDl(if (section != null) "구간 받는 중…" else "영상 정보 가져오는 중…", -1f)
                val args = mutableListOf(
                    "--newline", "--progress", "--no-playlist", "--encoding", "utf-8",
                    "--windows-filenames", "--no-mtime",
                    "-P", dir.absolutePath,
                    "--print", "after_move:[FILE]%(filepath)s",
                    "--progress-template", "download:[P]%(progress._percent)s|%(progress._speed_str)s|%(progress._eta_str)s",
                    "--progress-template", "postprocess:[PP]%(progress.postprocessor)s",
                )
                args += formatArgs(format)
                if (section != null) {
                    val (s, e) = section
                    args += listOf(
                        "--download-sections", "*${TimeUtil.inv(s)}-${TimeUtil.inv(e)}", "--force-keyframes-at-cuts",
                        "-o", "%(title).150B (${TimeUtil.stamp(s)}-${TimeUtil.stamp(e)}).%(ext)s",
                    )
                } else {
                    args += listOf("-o", "%(title).150B.%(ext)s")
                }
                args += "--"

                val req = YoutubeDLRequest(url)
                req.addOption("--cache-dir", Engine.cacheDir())
                req.addCommands(args)
                val sectionLen = section?.let { it.second - it.first } ?: 0.0

                val resp = YoutubeDL.execute(req, id, true) { _, _, line -> onLine(line, sectionLen) }
                if (dlCanceled) throw CancellationException()

                val path = resp.out.lineSequence().map { it.trim() }
                    .lastOrNull { it.startsWith("[FILE]") }?.removePrefix("[FILE]")?.trim()
                val file = path?.let { File(it) }?.takeIf { it.isFile }
                    ?: newestFile(dir)
                    ?: throw JobError("받은 파일을 찾지 못했어요.")

                setDl("저장하는 중…", -1f)
                val saved = Storage.save(file, file.name).copy(local = file)
                lastDownload?.local?.parentFile?.let { if (it != dir) it.deleteRecursively() }
                lastDownload = saved
                download.value = JobState(progress = 1f, status = "완료! ${saved.name}", result = saved)
                addLog("저장 위치: ${Storage.folderLabel()}/${saved.name}")
                Log.i(Engine.TAG, "download done ${saved.name}")
                Notifier.done("다운로드 완료", saved.name)
                if (Prefs.openAfterDownload) withContext(Dispatchers.Main) { Ui.openInCut(saved) }
            } catch (e: Throwable) {
                dir.deleteRecursively()
                val canceled = dlCanceled || e is YoutubeDL.CanceledException || e is CancellationException
                val msg = if (canceled) "취소했어요." else friendlyError(e)
                val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                if (!canceled) addLog("오류: $detail")
                Log.w(Engine.TAG, "download failed: $msg / $detail")
                download.value = JobState(status = msg, error = !canceled)
                if (!canceled) Notifier.done("다운로드 실패", msg)
            } finally {
                dlId = null
                dlDir = null
            }
        }
    }

    private fun onLine(raw: String, sectionLen: Double) {
        val line = raw.replace(ansi, "").trim()
        if (line.isEmpty()) return
        when {
            line.startsWith("[P]") -> {
                val p = line.substring(3).split('|')
                val pct = p.getOrNull(0)?.trim()?.toDoubleOrNull()
                val speed = p.getOrNull(1)?.trim().orEmpty().takeUnless { it == "NA" || it.startsWith("Unknown") }.orEmpty()
                val eta = p.getOrNull(2)?.trim().orEmpty().takeUnless { it == "NA" || it.startsWith("Unknown") }.orEmpty()
                val parts = listOf(
                    "다운로드 중" + (pct?.let { " ${it.toInt()}%" } ?: ""),
                    speed,
                    if (eta.isNotEmpty()) "$eta 남음" else "",
                ).filter { it.isNotBlank() }
                setDl(parts.joinToString("  ·  "), pct?.let { (it / 100).toFloat().coerceIn(0f, 1f) } ?: -1f)
            }
            line.startsWith("[PP]") -> setDl("마무리하는 중…", -1f)
            line.startsWith("[FILE]") -> addLog("받은 파일: " + line.substring(6).trim())
            sectionLen > 0 && line.contains("size=") && ffTime.containsMatchIn(line) -> {
                val m = ffTime.find(line) ?: return
                val t = m.groupValues[1].toDouble() * 3600 + m.groupValues[2].toDouble() * 60 + m.groupValues[3].toDouble()
                val prog = (t / sectionLen).toFloat().coerceIn(0f, 1f)
                setDl("구간 받는 중 ${(prog * 100).toInt()}%", prog)
            }
            else -> {
                addLog(line)
                Log.d("YTC-dl", line)
            }
        }
    }

    private fun newestFile(dir: File): File? = dir.listFiles()
        ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") && !it.name.contains(".temp.") }
        ?.maxByOrNull { it.lastModified() }

    private fun friendlyError(e: Throwable): String {
        if (e is JobError) return e.message ?: "실패했어요."
        val errLine = log.value.lastOrNull { it.contains("ERROR") }.orEmpty()
        val text = errLine + " " + (e.message ?: "")
        return when {
            text.contains("confirm your age", true) || text.contains("age-restricted", true) ->
                "연령 제한 영상이라 받을 수 없어요."
            text.contains("not a bot", true) || text.contains("Sign in to confirm", true) ->
                "유튜브가 잠시 막았어요(로봇 확인). 잠시 뒤 다시 시도하거나 와이파이/데이터를 바꿔 보세요."
            text.contains("Private video", true) -> "비공개 영상이라 받을 수 없어요."
            text.contains("members-only", true) || text.contains("Join this channel", true) -> "멤버십 전용 영상이라 받을 수 없어요."
            text.contains("Video unavailable", true) -> "볼 수 없는 영상이에요."
            text.contains("Unsupported URL", true) || text.contains("is not a valid URL", true) -> "지원하지 않는 링크예요."
            text.contains("No space left", true) -> "저장 공간이 부족해요."
            text.contains("Unable to download webpage", true) || text.contains("Failed to resolve", true) ||
                text.contains("timed out", true) || text.contains("Network is unreachable", true) ->
                "인터넷 연결을 확인해 주세요."
            e is IOException && !e.message.isNullOrBlank() && e.message!!.any { it in '가'..'힣' } -> e.message!!
            else -> "다운로드에 실패했어요. [로그 보기]에서 이유를 확인하거나, 설정에서 yt-dlp를 업데이트해 보세요."
        }
    }

    fun cancelDownload() {
        dlCanceled = true
        scope.launch {
            // 프로세스가 막 시작되는 순간일 수도 있어서 몇 번 시도함
            repeat(20) {
                val id = dlId ?: return@launch
                try { YoutubeDL.destroyProcessById(id) } catch (e: Throwable) { }
                dlDir?.let { killByArg(it.absolutePath) }
                delay(500)
            }
        }
    }

    /** 인자에 marker가 들어간 우리 앱의 자식 프로세스(파이썬·ffmpeg)를 모두 끝냄 */
    private fun killByArg(marker: String) {
        val me = android.os.Process.myPid()
        File("/proc").listFiles()?.forEach { f ->
            val pid = f.name.toIntOrNull() ?: return@forEach
            if (pid == me) return@forEach
            val cmd = try { File(f, "cmdline").readText() } catch (e: Exception) { return@forEach }
            if (cmd.contains(marker)) {
                try { android.os.Process.killProcess(pid) } catch (e: Exception) { }
            }
        }
    }

    // ───────────────────────── 자르기 ─────────────────────────

    private fun setCut(status: String, progress: Float? = null) =
        cut.update { it.copy(status = status, progress = progress ?: it.progress) }

    private class Attempt(val ext: String, val args: List<String>)

    fun startCut(src: CutSource, start: Double, end: Double, mode: Int) {
        if (cut.value.running) return
        cutCanceled = false
        cut.value = JobState(running = true, progress = -1f, status = "준비 중…")
        WorkService.start()

        scope.launch {
            val work = File(App.ctx.cacheDir, "cut/" + System.currentTimeMillis()).apply { mkdirs() }
            Log.i(Engine.TAG, "cut start mode=$mode $start-$end ${src.name}")
            try {
                if (!Engine.ensureReady()) throw JobError("엔진을 준비하지 못했어요.")

                val input = src.local?.takeIf { it.isFile } ?: File(work, "input." + extOf(src.name, "mp4")).also { f ->
                    setCut("영상 불러오는 중…", 0f)
                    Storage.copyFromUri(src.uri, f, { cutCanceled }) { p ->
                        setCut("영상 불러오는 중… ${(p * 100).toInt()}%", p)
                    }
                }
                if (cutCanceled) throw CancellationException()

                val inExt = extOf(input.name, "mp4")
                val dur = end - start
                val attempts = ArrayList<Attempt>()
                when {
                    mode == 2 -> {
                        attempts += Attempt("mp3", listOf("-vn", "-c:a", "libmp3lame", "-q:a", "0"))
                        attempts += Attempt("m4a", listOf("-vn", "-c:a", "aac", "-b:a", "192k"))
                    }
                    mode == 1 && !src.hasVideo -> attempts += Attempt(
                        if (inExt == "mp3") "mp3" else "m4a",
                        if (inExt == "mp3") listOf("-vn", "-c:a", "libmp3lame", "-q:a", "0")
                        else listOf("-vn", "-c:a", "aac", "-b:a", "192k"),
                    )
                    mode == 1 -> {
                        val ext = if (inExt in setOf("mp4", "mkv", "mov")) inExt else "mp4"
                        val audio = listOf("-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "192k")
                        attempts += Attempt(ext, listOf("-c:v", "libx264", "-crf", "18", "-preset", "veryfast") + audio)
                        attempts += Attempt(ext, listOf("-c:v", "mpeg4", "-q:v", "2") + audio)
                    }
                    else -> attempts += Attempt(inExt, listOf("-c", "copy", "-avoid_negative_ts", "make_zero"))
                }

                var done: Pair<File, String>? = null
                var lastTail: List<String> = emptyList()
                for (a in attempts) {
                    val out = File(work, "out.${a.ext}")
                    val args = mutableListOf("-hide_banner", "-nostdin", "-y", "-ss", TimeUtil.inv(start), "-i", input.absolutePath, "-t", TimeUtil.inv(dur))
                    args += a.args
                    if (mode != 2 && a.ext in setOf("mp4", "mov", "m4a")) args += listOf("-movflags", "+faststart")
                    args += listOf("-progress", "pipe:1", "-nostats", out.absolutePath)
                    setCut("자르는 중…", 0f)
                    val (code, tail) = runFfmpeg(args, dur)
                    lastTail = tail
                    if (cutCanceled) throw CancellationException()
                    if (code == 0 && out.isFile && out.length() > 0) {
                        done = out to a.ext
                        break
                    }
                    // 인코더가 없을 때만 다음 방법으로
                    if (tail.none { it.contains("encoder", true) }) break
                }
                val (out, ext) = done ?: throw JobError("자르지 못했어요: " + lastTail.takeLast(2).joinToString(" / "))

                setCut("저장하는 중…", -1f)
                val name = "${src.name.substringBeforeLast('.')} (${TimeUtil.stamp(start)}-${TimeUtil.stamp(end)}).$ext"
                val saved = Storage.save(out, name)
                cut.value = JobState(progress = 1f, status = "저장했어요 · ${saved.name}", result = saved)
                Log.i(Engine.TAG, "cut done ${saved.name}")
                Notifier.done("자르기 완료", saved.name)
            } catch (e: Throwable) {
                val canceled = cutCanceled || e is CancellationException
                val msg = when {
                    canceled -> "취소했어요."
                    e is JobError || e is IOException -> e.message ?: "실패했어요."
                    else -> "오류: ${e.message ?: e}"
                }
                Log.w(Engine.TAG, "cut failed: $msg")
                cut.value = JobState(status = msg, error = !canceled)
                if (!canceled) Notifier.done("자르기 실패", msg)
            } finally {
                cutProc = null
                work.deleteRecursively()
            }
        }
    }

    private fun extOf(name: String, fallback: String): String =
        name.substringAfterLast('.', "").lowercase().takeIf { it.isNotEmpty() && it.length <= 5 } ?: fallback

    private fun runFfmpeg(args: List<String>, dur: Double): Pair<Int, List<String>> {
        Log.i(Engine.TAG, "ffmpeg " + args.joinToString(" "))
        val p = Engine.ffmpeg(args)
        cutProc = p
        val tail = ArrayDeque<String>()
        try {
            p.inputStream.bufferedReader().forEachLine { line ->
                when {
                    line.startsWith("out_time_us=") -> line.substringAfter('=').toLongOrNull()?.let { us ->
                        if (dur > 0) {
                            val prog = (us / 1e6 / dur).toFloat().coerceIn(0f, 1f)
                            setCut("자르는 중… ${(prog * 100).toInt()}%", prog)
                        }
                    }
                    progressKey.matches(line) -> {}
                    else -> {
                        tail.addLast(line)
                        if (tail.size > 15) tail.removeFirst()
                    }
                }
            }
        } catch (e: IOException) {
        }
        val code = p.waitFor()
        if (code != 0) Log.w(Engine.TAG, "ffmpeg exit $code: " + tail.joinToString(" | "))
        return code to tail.toList()
    }

    fun cancelCut() {
        cutCanceled = true
        cutProc?.destroy()
    }
}
