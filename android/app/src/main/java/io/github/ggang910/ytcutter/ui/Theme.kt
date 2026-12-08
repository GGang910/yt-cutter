package io.github.ggang910.ytcutter.ui

import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

/** PC 버전과 같은 색 (라이트: 유튜브처럼 하양·빨강, 다크: 어두운 회색·빨강) */
@Immutable
data class YtColors(
    val dark: Boolean,
    val bg: Color,
    val bar: Color,
    val surface: Color,
    val surface2: Color,
    val hover: Color,
    val line: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val placeholder: Color,
    val accent: Color,
    val accentSoft: Color,
    val knob: Color,
    val playhead: Color,
    val overlay: Color,
)

val LightColors = YtColors(
    dark = false,
    bg = Color(0xFFF9F9F9),
    bar = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF2F2F2),
    hover = Color(0xFFE5E5E5),
    line = Color(0xFFE5E5E5),
    text = Color(0xFF0F0F0F),
    muted = Color(0xFF606060),
    faint = Color(0xFF909090),
    placeholder = Color(0xFFA0A0A0),
    accent = Color(0xFFFF0000),
    accentSoft = Color(0x14FF0000),
    knob = Color(0xFFFFFFFF),
    playhead = Color(0xFF0F0F0F),
    overlay = Color(0xF0F9F9F9),
)

val DarkColors = YtColors(
    dark = true,
    bg = Color(0xFF0E0E10),
    bar = Color(0xFF141417),
    surface = Color(0xFF1A1A1E),
    surface2 = Color(0xFF24242A),
    hover = Color(0xFF2E2E36),
    line = Color(0xFF2C2C33),
    text = Color(0xFFEDEDF0),
    muted = Color(0xFF9A9AA5),
    faint = Color(0xFF6A6A75),
    placeholder = Color(0xFF5C5C66),
    accent = Color(0xFFFF4D4D),
    accentSoft = Color(0x33FF4D4D),
    knob = Color(0xFFC8C8D0),
    playhead = Color(0xFFFFFFFF),
    overlay = Color(0xF00E0E10),
)

val LocalYt = staticCompositionLocalOf { LightColors }

object Yt {
    val c: YtColors
        @Composable
        @ReadOnlyComposable
        get() = LocalYt.current
}

@Composable
fun YtTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) DarkColors else LightColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = Color.White,
            background = c.bg, onBackground = c.text,
            surface = c.surface, onSurface = c.text,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = Color.White,
            background = c.bg, onBackground = c.text,
            surface = c.surface, onSurface = c.text,
        )
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalYt provides c,
            LocalContentColor provides c.text,
            LocalTextSelectionColors provides TextSelectionColors(
                handleColor = c.accent,
                backgroundColor = c.accent.copy(alpha = 0.3f),
            ),
        ) {
            ProvideTextStyle(TextStyle(color = c.text, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp)) {
                content()
            }
        }
    }
}

/** 상태 표시줄·내비게이션 바를 투명하게 하고 아이콘 색을 테마에 맞춤 */
fun ComponentActivity.applySystemBars(dark: Boolean) {
    val t = android.graphics.Color.TRANSPARENT
    val style = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    window.setBackgroundDrawable(ColorDrawable((if (dark) DarkColors else LightColors).bg.toArgb()))
}
