package io.github.ggang910.ytcutter.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.ggang910.ytcutter.CutSource
import io.github.ggang910.ytcutter.Media
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private fun clamp(v: Long, lo: Long, hi: Long): Long = if (lo > hi) hi else v.coerceIn(lo, hi)

/** 1초 단위로 맞춤 (끝 0.5초 안쪽이면 영상 끝으로) — PC 버전과 같음 */
internal fun snapMs(t: Long, dur: Long): Long = if (t >= dur - 500) dur else ((t + 500) / 1000) * 1000

/** 구간 고르기 바: 양 끝 손잡이로 구간, 나머지를 누르거나 끌면 그 위치로 이동 */
@Composable
fun Timeline(
    src: CutSource?,
    durationMs: Long,
    startMs: Long,
    endMs: Long,
    posMs: () -> Long,
    onStart: (Long, Boolean) -> Unit,
    onEnd: (Long, Boolean) -> Unit,
    onSeek: (Long, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Yt.c
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val handleW = with(density) { 14.dp.toPx() }
    val trackH = with(density) { 38.dp.toPx() }
    val grab = with(density) { 26.dp.toPx() }

    var widthPx by remember { mutableIntStateOf(0) }
    var frames by remember(src) { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    LaunchedEffect(src, widthPx) {
        if (src == null || widthPx <= 0 || !src.hasVideo) return@LaunchedEffect
        val trackW = widthPx - 2 * handleW
        val count = ceil(trackW / (trackH * 1.3f)).toInt().coerceIn(4, 16)
        frames = withContext(Dispatchers.IO) {
            Media.frames(src, count, trackH.roundToInt()).map { it.asImageBitmap() }
        }
    }

    val cur by rememberUpdatedState(Triple(durationMs, startMs, endMs))
    val startCb by rememberUpdatedState(onStart)
    val endCb by rememberUpdatedState(onEnd)
    val seekCb by rememberUpdatedState(onSeek)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .testTag("timeline")
            .onSizeChanged { widthPx = it.width }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val (dur0, s0, e0) = cur
                    if (dur0 <= 0) return@awaitEachGesture
                    val left = handleW
                    val w = size.width - 2 * handleW
                    fun xOf(t: Long) = left + w * (t.toFloat() / dur0)
                    fun tOf(x: Float) = (((x - left) / w).coerceIn(0f, 1f) * dur0).toLong()

                    val x1 = xOf(s0)
                    val x2 = xOf(e0)
                    val px = down.position.x
                    val dStart = abs(px - (x1 - handleW / 2))
                    val dEnd = abs(px - (x2 + handleW / 2))
                    // 1 시작 손잡이, 2 끝 손잡이, 0 위치 이동
                    val mode = when {
                        dStart <= grab && dStart <= dEnd -> 1
                        dEnd <= grab -> 2
                        else -> 0
                    }
                    // 손잡이를 잡은 지점이 손가락 아래에서 튀지 않도록
                    val grabOffset = when (mode) {
                        1 -> px - x1
                        2 -> px - x2
                        else -> 0f
                    }
                    if (mode != 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    down.consume()

                    fun update(x: Float, final: Boolean) {
                        val (dur, s, e) = cur
                        val gap = min(1000L, dur / 2)
                        when (mode) {
                            1 -> startCb(clamp(snapMs(tOf(x - grabOffset), dur), 0L, max(0L, e - gap)), final)
                            2 -> endCb(clamp(snapMs(tOf(x - grabOffset), dur), s + gap, dur), final)
                            else -> seekCb(tOf(x), final)
                        }
                    }

                    update(px, false)
                    var lastX = px
                    drag(down.id) { change ->
                        lastX = change.position.x
                        update(lastX, false)
                        change.consume()
                    }
                    update(lastX, true)
                }
            }
    ) {
        val dur = durationMs
        val left = handleW
        val w = size.width - 2 * handleW
        val top = (size.height - trackH) / 2
        val r = 8.dp.toPx()
        val track = Path().apply { addRoundRect(RoundRect(left, top, left + w, top + trackH, CornerRadius(r))) }

        clipPath(track) {
            drawRect(c.surface2, Offset(left, top), Size(w, trackH))
            if (frames.isNotEmpty()) {
                val cellW = w / frames.size
                frames.forEachIndexed { i, img ->
                    // 칸에 꽉 차게 가운데를 잘라서 그림
                    val scale = max(cellW / img.width, trackH / img.height)
                    val sw = (cellW / scale).toInt().coerceIn(1, img.width)
                    val sh = (trackH / scale).toInt().coerceIn(1, img.height)
                    drawImage(
                        img,
                        srcOffset = IntOffset((img.width - sw) / 2, (img.height - sh) / 2),
                        srcSize = IntSize(sw, sh),
                        dstOffset = IntOffset((left + i * cellW).roundToInt(), top.roundToInt()),
                        dstSize = IntSize(ceil(cellW).toInt() + 1, trackH.roundToInt()),
                    )
                }
            }
            if (dur > 0) {
                val x1 = left + w * (startMs.toFloat() / dur)
                val x2 = left + w * (endMs.toFloat() / dur)
                if (frames.isNotEmpty()) {
                    val dim = Color.Black.copy(alpha = 0.55f)
                    drawRect(dim, Offset(left, top), Size(max(0f, x1 - left), trackH))
                    drawRect(dim, Offset(x2, top), Size(max(0f, left + w - x2), trackH))
                } else {
                    drawRect(c.accentSoft, Offset(x1, top), Size(max(0f, x2 - x1), trackH))
                }
            }
        }

        if (dur > 0) {
            val x1 = left + w * (startMs.toFloat() / dur)
            val x2 = left + w * (endMs.toFloat() / dur)
            val bw = 3.dp.toPx()
            // 구간 위아래 테두리
            drawRect(c.accent, Offset(x1, top), Size(max(0f, x2 - x1), bw))
            drawRect(c.accent, Offset(x1, top + trackH - bw), Size(max(0f, x2 - x1), bw))
            // 손잡이
            val startHandle = Path().apply {
                addRoundRect(
                    RoundRect(
                        x1 - handleW, top, x1, top + trackH,
                        topLeftCornerRadius = CornerRadius(r), bottomLeftCornerRadius = CornerRadius(r),
                    )
                )
            }
            val endHandle = Path().apply {
                addRoundRect(
                    RoundRect(
                        x2, top, x2 + handleW, top + trackH,
                        topRightCornerRadius = CornerRadius(r), bottomRightCornerRadius = CornerRadius(r),
                    )
                )
            }
            drawPath(startHandle, c.accent)
            drawPath(endHandle, c.accent)
            val gripW = 2.dp.toPx()
            val gripH = 14.dp.toPx()
            val grip = Color(0x80FFFFFF)
            drawRoundRect(grip, Offset(x1 - handleW / 2 - gripW / 2, top + (trackH - gripH) / 2), Size(gripW, gripH), CornerRadius(gripW / 2))
            drawRoundRect(grip, Offset(x2 + handleW / 2 - gripW / 2, top + (trackH - gripH) / 2), Size(gripW, gripH), CornerRadius(gripW / 2))

            // 재생 위치
            val p = posMs().coerceIn(0L, dur)
            val px = left + w * (p.toFloat() / dur)
            val lineW = 3.dp.toPx()
            val dot = 6.dp.toPx()
            drawRoundRect(
                c.playhead, Offset(px - lineW / 2, dot), Size(lineW, size.height - dot - 2.dp.toPx()),
                CornerRadius(lineW / 2),
            )
            drawCircle(c.playhead, dot, Offset(px, dot))
        }
    }
}
