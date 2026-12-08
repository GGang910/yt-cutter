package io.github.ggang910.ytcutter

import java.util.Locale
import kotlin.math.floor
import kotlin.math.max

object TimeUtil {
    private val sep = Regex("[\\s.,]")
    private val seps = Regex("[\\s.,]+")

    /**
     * "2" → 2:00, "213" → 2:13, "2 13" / "2.13" / "2:13" → 2:13, "10213" → 1:02:13
     * 영상 길이(duration, 초)를 알면 "45"처럼 분으로 보면 영상보다 긴 값은 초로 해석 (PC 버전과 같은 규칙)
     */
    fun parse(input: String, duration: Double = 0.0): Double? {
        val text = input.trim()
        if (text.isEmpty()) return null

        val parts: List<String> = when {
            text.contains(':') -> text.split(':')
            sep.containsMatchIn(text) -> text.split(seps)
            text.all { it in '0'..'9' } -> {
                if (text.length <= 2) {
                    val n = text.toInt()
                    var seconds = n * 60.0
                    if (duration > 0 && seconds > duration && n <= duration) seconds = n.toDouble()
                    return seconds
                }
                val rest = text.dropLast(2)
                if (rest.length > 2) listOf(rest.dropLast(2), rest.takeLast(2), text.takeLast(2))
                else listOf(rest, text.takeLast(2))
            }
            else -> return null
        }

        if (parts.size > 3 || parts.any { it.isEmpty() }) return null
        var total = 0.0
        for (p in parts) {
            val v = p.toDoubleOrNull() ?: return null
            if (v < 0 || v.isNaN()) return null
            total = total * 60 + v
        }
        return total
    }

    /** 1:23, 1:02:03 (초 단위까지만) */
    fun fmt(seconds: Double): String {
        val s = if (seconds.isNaN() || seconds < 0) 0L else floor(seconds).toLong()
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
        else String.format(Locale.US, "%d:%02d", m, sec)
    }

    fun fmtMs(ms: Long): String = fmt(ms / 1000.0)

    /** 파일 이름용: 1m23s, 1h02m03s */
    fun stamp(seconds: Double): String {
        val s = floor(max(0.0, seconds)).toLong()
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%dh%02dm%02ds", h, m, sec)
        else String.format(Locale.US, "%dm%02ds", m, sec)
    }

    /** ffmpeg·yt-dlp에 넘길 숫자 (소수점은 3자리까지, 항상 점) */
    fun inv(v: Double): String {
        val r = Math.round(v * 1000) / 1000.0
        return if (r == floor(r)) r.toLong().toString()
        else String.format(Locale.US, "%.3f", r).trimEnd('0').trimEnd('.')
    }
}
