package io.github.ggang910.ytcutter.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.view.LayoutInflater
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import io.github.ggang910.ytcutter.CutSource
import io.github.ggang910.ytcutter.JobState
import io.github.ggang910.ytcutter.Jobs
import io.github.ggang910.ytcutter.Prefs
import io.github.ggang910.ytcutter.R
import io.github.ggang910.ytcutter.Storage
import io.github.ggang910.ytcutter.TimeUtil
import io.github.ggang910.ytcutter.Ui
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

private val CUT_MODES = listOf("빠르게 · 화질 그대로", "정확하게 · 재인코딩", "MP3 · 소리만")
private val CUT_HINTS = listOf(
    "몇 초 만에 끝나요. 시작점이 1~2초 어긋날 수 있어요.",
    "원하는 지점에서 정확히 잘라요. 시간이 좀 걸려요.",
    "소리만 MP3로 저장해요.",
)

@Composable
fun CutScreen() {
    val c = Yt.c
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val st by Jobs.cut.collectAsState()
    val src = Ui.cutSource

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) Ui.openUri(uri)
    }
    val openPicker: () -> Unit = {
        try {
            picker.launch(arrayOf("video/*", "audio/*"))
        } catch (e: ActivityNotFoundException) {
            Storage.toast(ctx, "파일을 고를 수 있는 앱이 없어요.")
        }
    }

    // 플레이어 (파일이 바뀌면 새로 만듦, 화면을 떠나면 정리)
    val player = remember(src) {
        src?.let { s ->
            // 재생 위치가 바뀔 때마다 이 화면 전체를 다시 그리지 않도록 읽기만 함
            val pos = Snapshot.withoutReadObservation { Ui.cutPosMs }
            buildPlayer(ctx, s, pos.takeIf { it in 1 until s.durationMs } ?: 0L)
        }
    }
    var playing by remember { mutableStateOf(false) }
    var aspect by remember(src) { mutableFloatStateOf(16f / 9f) }
    var stopAt by remember { mutableStateOf<Long?>(null) }
    var scrubbing by remember { mutableStateOf(false) }
    var lastSeek by remember { mutableLongStateOf(0L) }

    DisposableEffect(player) {
        val p = player
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    aspect = (videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height).coerceIn(1f, 2.4f)
                }
            }
        }
        p?.addListener(listener)
        onDispose {
            p?.removeListener(listener)
            p?.release()
            playing = false
        }
    }
    // 재생 위치를 화면에 반영하고, 구간 재생이면 끝에서 멈춤
    LaunchedEffect(player) {
        val p = player ?: return@LaunchedEffect
        while (true) {
            val pos = p.currentPosition
            if (!scrubbing && Ui.cutSource === src) Ui.cutPosMs = pos
            val stop = stopAt
            if (stop != null && pos >= stop) {
                p.pause()
                stopAt = null
            }
            delay(if (p.isPlaying) 33L else 150L)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player?.pause() }

    fun seek(ms: Long, final: Boolean) {
        val p = player ?: return
        val now = SystemClock.uptimeMillis()
        if (final || now - lastSeek > 60) {
            lastSeek = now
            p.seekTo(ms.coerceIn(0L, max(0L, Ui.cutDurationMs)))
        }
    }

    fun jump(ms: Long) {
        stopAt = null
        val t = ms.coerceIn(0L, max(0L, Ui.cutDurationMs))
        Ui.cutPosMs = t
        seek(t, true)
    }

    fun togglePlay() {
        val p = player ?: return
        stopAt = null
        if (p.isPlaying) {
            p.pause()
        } else {
            if (p.playbackState == Player.STATE_ENDED || p.currentPosition >= Ui.cutDurationMs - 50) p.seekTo(0)
            p.play()
        }
    }

    fun previewRange() {
        val p = player ?: return
        p.seekTo(Ui.cutStartMs)
        Ui.cutPosMs = Ui.cutStartMs
        stopAt = Ui.cutEndMs
        p.play()
    }

    fun cut() {
        focus.clearFocus()
        val s = Ui.cutSource
        if (s == null) {
            Jobs.cut.value = JobState(status = "먼저 영상을 열어 주세요.", error = true)
            return
        }
        player?.pause()
        Jobs.startCut(s, Ui.cutStartMs / 1000.0, Ui.cutEndMs / 1000.0, Prefs.cutMode)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                H1("자르기")
                Sub(src?.name ?: "영상을 열고 아래 바의 양 끝 손잡이를 끌어서 구간을 정하세요.", maxLines = 2)
            }
            HSpace(10.dp)
            SecondaryButton("파일 열기", openPicker, Modifier.testTag("open_file"), icon = Ic.FolderOpen)
        }
        Ui.cutMessage?.let { StatusText(it, error = true, modifier = Modifier.padding(top = 8.dp)) }
        VSpace(16.dp)

        VideoBox(src, player, playing, aspect, ::togglePlay, openPicker)

        if (src != null) {
            Timeline(
                src = src,
                durationMs = Ui.cutDurationMs,
                startMs = Ui.cutStartMs,
                endMs = Ui.cutEndMs,
                posMs = { Ui.cutPosMs },
                onStart = { ms, final ->
                    stopAt = null
                    scrubbing = !final
                    Ui.cutStartMs = ms
                    Ui.cutPosMs = ms
                    seek(ms, final)
                },
                onEnd = { ms, final ->
                    stopAt = null
                    scrubbing = !final
                    Ui.cutEndMs = ms
                    Ui.cutPosMs = ms
                    seek(ms, final)
                },
                onSeek = { ms, final ->
                    stopAt = null
                    scrubbing = !final
                    Ui.cutPosMs = ms
                    seek(ms, final)
                },
                modifier = Modifier.padding(top = 12.dp),
            )

            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TimeLabel(Modifier.weight(1f))
                RoundTextBtn("-5", "5초 뒤로") { jump(Ui.cutPosMs - 5000) }
                HSpace(8.dp)
                PlayButton(playing, ::togglePlay)
                HSpace(8.dp)
                RoundTextBtn("+5", "5초 앞으로") { jump(Ui.cutPosMs + 5000) }
            }

            YtCard(Modifier.padding(top = 14.dp)) {
                RangeRow("시작", Ui.cutStartMs, "cut_start", onCommit = { commitStart(it)?.let { ms -> jump(ms) } }) {
                    setStartNow()
                }
                VSpace(8.dp)
                RangeRow("끝", Ui.cutEndMs, "cut_end", onCommit = { commitEnd(it)?.let { ms -> jump(ms) } }) {
                    setEndNow()
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Badge("길이 " + TimeUtil.fmtMs(Ui.cutEndMs - Ui.cutStartMs))
                    Spacer(Modifier.weight(1f))
                    SecondaryButton("구간 재생", ::previewRange, Modifier.testTag("preview_range"), icon = Ic.Play)
                }

                Line(Modifier.padding(vertical = 16.dp))

                ChipRow {
                    CUT_MODES.forEachIndexed { i, name ->
                        Chip(name, Prefs.cutMode == i, { Prefs.cutMode = i }, Modifier.testTag("cut_mode_$i"))
                    }
                }
                Text(
                    CUT_HINTS[Prefs.cutMode.coerceIn(0, CUT_HINTS.lastIndex)],
                    Modifier.padding(top = 8.dp), color = c.faint, fontSize = 12.5.sp, lineHeight = 17.sp,
                )

                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (st.running) {
                        SecondaryButton("취소", { Jobs.cancelCut() }, Modifier.height(48.dp).testTag("cut_cancel"))
                        HSpace(8.dp)
                    }
                    PrimaryButton(
                        if (st.running) "자르는 중…" else "잘라서 저장",
                        ::cut,
                        Modifier.weight(1f).testTag("cut_save"),
                        icon = Ic.Cut,
                        enabled = !st.running,
                    )
                }
                FolderRow(Modifier.padding(top = 8.dp))
                CutStatus(st)
            }
        } else if (st.running || st.status.isNotEmpty()) {
            YtCard(Modifier.padding(top = 14.dp)) { CutStatus(st) }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun CutStatus(st: JobState) {
    val ctx = LocalContext.current
    // 자르기를 시작하거나 끝나면 화면 밖이어도 보이게 스크롤
    val reveal = rememberReveal(st.running, st.result, if (st.running) null else st.status)
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(reveal)) {
        if (st.running || st.status.isNotEmpty()) {
            ProgressLine(
                when {
                    st.running -> st.progress
                    st.result != null -> 1f
                    else -> 0f
                },
                Modifier.padding(top = 12.dp),
            )
            StatusText(st.status, st.error, Modifier.padding(top = 8.dp).testTag("cut_status"))
        }
        val saved = st.result
        if (saved != null && !st.running) {
            ResultActions(saved, Modifier.padding(top = 10.dp)) {
                SecondaryButton("폴더", { Storage.openFolder(ctx) }, icon = Ic.Folder)
            }
        }
    }
}

@Composable
private fun VideoBox(
    src: CutSource?,
    player: ExoPlayer?,
    playing: Boolean,
    aspect: Float,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
) {
    val dim = Color(0xFF9A9AA5)
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(if (src?.hasVideo == true) aspect else 16f / 9f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        when {
            Ui.cutLoading -> Text("불러오는 중…", color = dim, fontSize = 14.sp)
            src == null -> Column(
                Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Ic.Movie, null, Modifier.size(40.dp), tint = Color(0xFF4A4A54))
                VSpace(10.dp)
                Text("영상 파일을 골라 주세요", color = dim, fontSize = 14.sp, textAlign = TextAlign.Center)
                VSpace(12.dp)
                SecondaryButton("파일 열기", onOpen, icon = Ic.FolderOpen)
                Jobs.lastDownload?.let { saved ->
                    TextBtn("방금 받은 영상 열기", { Ui.openInCut(saved) }, color = Color(0xFFBBBBC4))
                }
            }
            else -> {
                if (src.hasVideo && player != null) {
                    AndroidView(
                        factory = { context ->
                            (LayoutInflater.from(context).inflate(R.layout.player_view, null) as PlayerView)
                                .also { it.player = player }
                        },
                        update = { it.player = player },
                        onRelease = { it.player = null },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Ic.Music, null, Modifier.size(44.dp), tint = Color(0xFF6A6A75))
                        VSpace(10.dp)
                        Text(
                            src.name, color = dim, fontSize = 14.sp, textAlign = TextAlign.Center,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // 화면을 누르면 재생/정지, 멈춰 있으면 가운데에 재생 표시
                Box(
                    Modifier
                        .matchParentSize()
                        .clickable(interactionSource = null, indication = null, onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!playing) {
                        Box(
                            Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Ic.Play, "재생", Modifier.size(30.dp), tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeLabel(modifier: Modifier = Modifier) {
    Text(
        "${TimeUtil.fmtMs(Ui.cutPosMs)} / ${TimeUtil.fmtMs(Ui.cutDurationMs)}",
        modifier.testTag("time_label"),
        color = Yt.c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
    )
}

@Composable
private fun PlayButton(playing: Boolean, onClick: () -> Unit) {
    val c = Yt.c
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(c.text)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("play"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (playing) Ic.Pause else Ic.Play, if (playing) "정지" else "재생", Modifier.size(26.dp), tint = c.bg)
    }
}

@Composable
private fun RoundTextBtn(text: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Yt.c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun RangeRow(label: String, ms: Long, tag: String, onCommit: (String) -> Unit, onNow: () -> Unit) {
    val c = Yt.c
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(36.dp), color = c.muted, fontSize = 14.sp)
        TimeInput(TimeUtil.fmtMs(ms), onCommit = onCommit, modifier = Modifier.testTag(tag))
        HSpace(4.dp)
        TextBtn("현재 위치로", onNow, Modifier.testTag(tag + "_now"))
    }
}

private fun buildPlayer(ctx: Context, src: CutSource, startMs: Long): ExoPlayer =
    ExoPlayer.Builder(ctx)
        .setAudioAttributes(AudioAttributes.DEFAULT, true)
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            val uri = src.local?.takeIf { it.isFile }?.let { Uri.fromFile(it) } ?: src.uri
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            if (startMs > 0) seekTo(startMs)
        }

// ── 구간 정하기 (PC 버전과 같은 규칙: 1초 단위, 최소 길이 1초)

private fun gapMs(): Long = min(1000L, Ui.cutDurationMs / 2)

/** 시작 칸에 쓴 시간을 반영. 반영했으면 그 위치를 돌려줌 (잘못 쓰면 원래대로) */
private fun commitStart(text: String): Long? {
    val d = Ui.cutDurationMs
    val t = TimeUtil.parse(text, d / 1000.0) ?: return null
    val ms = (t * 1000).roundToLong().coerceIn(0L, d)
    if (Ui.cutEndMs - ms < gapMs()) return null
    Ui.cutStartMs = ms
    return ms
}

private fun commitEnd(text: String): Long? {
    val d = Ui.cutDurationMs
    val t = TimeUtil.parse(text, d / 1000.0) ?: return null
    val ms = (t * 1000).roundToLong().coerceIn(0L, d)
    if (ms - Ui.cutStartMs < gapMs()) return null
    Ui.cutEndMs = ms
    return ms
}

private fun setStartNow() {
    val d = Ui.cutDurationMs
    if (d <= 0) return
    val gap = gapMs()
    var s = snapMs(Ui.cutPosMs, d).coerceIn(0L, d)
    var e = Ui.cutEndMs
    if (e - s < gap) e = d
    if (e - s < gap) s = max(0L, e - gap)
    Ui.cutStartMs = s
    Ui.cutEndMs = e
}

private fun setEndNow() {
    val d = Ui.cutDurationMs
    if (d <= 0) return
    val gap = gapMs()
    var e = snapMs(Ui.cutPosMs, d).coerceIn(0L, d)
    var s = Ui.cutStartMs
    if (e - s < gap) s = 0L
    if (e - s < gap) e = min(d, s + gap)
    Ui.cutStartMs = s
    Ui.cutEndMs = e
}
