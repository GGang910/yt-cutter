package io.github.ggang910.ytcutter.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ggang910.ytcutter.R
import io.github.ggang910.ytcutter.Saved
import io.github.ggang910.ytcutter.Storage

// ───────────────────────── 글자 ─────────────────────────

@Composable
fun H1(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Yt.c.text, fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun Sub(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text, modifier.padding(top = 4.dp), color = Yt.c.muted, fontSize = 13.5.sp, lineHeight = 19.sp,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(bottom = 10.dp), color = Yt.c.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun CardTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Yt.c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))

@Composable
fun HSpace(w: Dp) = Spacer(Modifier.width(w))

@Composable
fun Line(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Yt.c.line))
}

// ───────────────────────── 카드·칩·버튼 ─────────────────────────

@Composable
fun YtCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(18.dp),
    border: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Yt.c
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, border ?: c.line, shape)
            .padding(padding),
        content = content,
    )
}

@Composable
fun Chip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val c = Yt.c
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier
            .clip(shape)
            .background(if (selected) c.accentSoft else c.surface2)
            .border(1.dp, if (selected) c.accent else c.line, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(16.dp), tint = c.text)
            HSpace(8.dp)
        }
        Text(
            text, color = c.text, fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
        )
    }
}

/** 칩 여러 개를 줄바꿈하며 나열 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val c = Yt.c
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(c.accent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp), tint = Color.White)
            HSpace(8.dp)
        }
        Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val c = Yt.c
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(c.surface2)
            .border(1.dp, c.line, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(17.dp), tint = c.text)
            HSpace(7.dp)
        }
        Text(text, color = c.text, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
fun TextBtn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Yt.c.muted) {
    Text(
        text,
        modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        color = color, fontSize = 13.5.sp, maxLines = 1,
    )
}

@Composable
fun IconBtn(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Box(
        modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .padding(6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, Modifier.size(size), tint = Yt.c.muted)
    }
}

/** 토글 스위치 (PC 버전과 같은 모양) */
@Composable
fun Toggle(checked: Boolean, onChange: (Boolean) -> Unit, text: String, modifier: Modifier = Modifier) {
    val c = Yt.c
    val knobX by animateDpAsState(if (checked) 21.dp else 3.dp, label = "knob")
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp, 22.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(if (checked) c.accent else c.hover),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .offset(x = knobX)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(if (checked) Color.White else c.knob)
            )
        }
        HSpace(12.dp)
        Text(text, color = c.text, fontSize = 14.sp)
    }
}

// ───────────────────────── 입력칸 ─────────────────────────

@Composable
fun Field(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    leading: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    textAlign: TextAlign = TextAlign.Start,
    fontSize: TextUnit = 15.sp,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    onFocus: ((Boolean) -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
) {
    val c = Yt.c
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.onFocusChanged {
            if (it.isFocused != focused) {
                focused = it.isFocused
                onFocus?.invoke(it.isFocused)
            }
        },
        singleLine = true,
        textStyle = TextStyle(color = c.text, fontSize = fontSize, textAlign = textAlign),
        cursorBrush = SolidColor(c.text),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        decorationBox = { inner ->
            Row(
                Modifier
                    .clip(shape)
                    .background(c.surface2)
                    .border(1.dp, if (focused) c.accent else c.line, shape)
                    .padding(contentPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leading != null) {
                    Icon(leading, null, Modifier.size(18.dp), tint = c.muted)
                    HSpace(10.dp)
                }
                Box(
                    Modifier.weight(1f),
                    contentAlignment = if (textAlign == TextAlign.Center) Alignment.Center else Alignment.CenterStart,
                ) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(placeholder, color = c.placeholder, fontSize = fontSize, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    inner()
                }
                trailing?.invoke()
            }
        },
    )
}

/**
 * 시간 입력칸. 고치는 동안에는 입력한 글자 그대로 두고, 칸에서 나가거나 완료를 누르면 onCommit
 * (213 → 2:13 처럼 정리하는 건 onCommit 쪽에서)
 */
@Composable
fun TimeInput(
    value: String,
    onCommit: (String) -> Unit,
    modifier: Modifier = Modifier,
    onEdit: ((String) -> Unit)? = null,
) {
    var editing by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    Field(
        value = editing ?: value,
        onValueChange = {
            editing = it
            onEdit?.invoke(it)
        },
        modifier = modifier.width(92.dp),
        textAlign = TextAlign.Center,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        onFocus = { f ->
            if (f) {
                if (editing == null) editing = value
            } else {
                editing?.let(onCommit)
                editing = null
            }
        },
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
    )
}

// ───────────────────────── 진행 막대·로그 ─────────────────────────

/** progress가 0~1이면 채워지는 막대, 음수면 깜빡이는 막대 (진행률을 모를 때) */
@Composable
fun ProgressLine(progress: Float, modifier: Modifier = Modifier) {
    val c = Yt.c
    val shape = RoundedCornerShape(3.dp)
    Box(modifier.fillMaxWidth().height(6.dp).clip(shape).background(c.surface2)) {
        if (progress < 0f) {
            val t = rememberInfiniteTransition(label = "pulse")
            val a by t.animateFloat(
                initialValue = 0.2f, targetValue = 0.9f,
                animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "alpha",
            )
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = a }.background(c.accent))
        } else {
            val p by animateFloatAsState(progress.coerceIn(0f, 1f), label = "progress")
            Box(Modifier.fillMaxHeight().fillMaxWidth(p).clip(shape).background(c.accent))
        }
    }
}

@Composable
fun LogBox(lines: List<String>, modifier: Modifier = Modifier) {
    val c = Yt.c
    val state = rememberLazyListState()
    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) state.scrollToItem(lines.lastIndex)
    }
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(180.dp)
            .clip(shape)
            .background(c.surface2)
            .border(1.dp, c.line, shape)
    ) {
        if (lines.isEmpty()) {
            Text("아직 로그가 없어요.", Modifier.padding(12.dp), color = c.faint, fontSize = 12.sp)
        }
        LazyColumn(state = state, contentPadding = PaddingValues(10.dp)) {
            items(lines) { line ->
                Text(line, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp, color = c.muted)
            }
        }
    }
}

// ───────────────────────── 기타 ─────────────────────────

/** 앱 아이콘과 같은 로고 */
@Composable
fun Logo(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.26f))
            .background(Brush.linearGradient(listOf(Color(0xFFFF5A64), Color(0xFFE5202E)))),
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(size * 1.5f))
    }
}

/** 저장한 파일 열기·공유 버튼 */
@Composable
fun ResultActions(saved: Saved, modifier: Modifier = Modifier, extra: @Composable () -> Unit = {}) {
    val ctx = LocalContext.current
    ChipRow(modifier) {
        SecondaryButton("열기", { Storage.open(ctx, saved) }, icon = Ic.Play)
        SecondaryButton("공유", { Storage.share(ctx, saved) }, icon = Ic.Share)
        extra()
    }
}

/** 작은 회색 뱃지 (길이 0:00 같은 것) */
@Composable
fun Badge(text: String, modifier: Modifier = Modifier) {
    val c = Yt.c
    Text(
        text,
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(c.surface2)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        color = c.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
    )
}

/** 화면 아래쪽 여백 위에 놓는 한 줄 상태 글 */
@Composable
fun StatusText(text: String, error: Boolean, modifier: Modifier = Modifier) {
    val c = Yt.c
    Text(text, modifier, color = if (error) c.accent else c.muted, fontSize = 13.5.sp, lineHeight = 19.sp)
}

/** 클릭 효과 없이 눌림만 받는 영역 (겹친 화면 뒤를 못 누르게 할 때) */
fun Modifier.blockTouches(): Modifier = this.clickable(interactionSource = null, indication = null) { }

/** 여러 화면에서 같이 쓰는 바깥 여백 */
val ScreenPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 28.dp)
