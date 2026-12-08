package io.github.ggang910.ytcutter.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ggang910.ytcutter.JobState
import io.github.ggang910.ytcutter.Jobs
import io.github.ggang910.ytcutter.Prefs
import io.github.ggang910.ytcutter.Preview
import io.github.ggang910.ytcutter.Storage
import io.github.ggang910.ytcutter.TimeUtil
import io.github.ggang910.ytcutter.Ui
import io.github.ggang910.ytcutter.YouTube
import kotlinx.coroutines.delay
import kotlin.math.min

private val FORMATS = listOf("최고화질", "1080p", "720p", "MP3 · 소리만", "M4A · 소리만")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadScreen() {
    val c = Yt.c
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val st by Jobs.download.collectAsState()
    val log by Jobs.log.collectAsState()

    // 링크를 고치고 잠깐 멈추면 미리보기를 불러옴
    LaunchedEffect(Ui.url) {
        delay(350)
        Ui.loadPreview(Ui.url)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding)
    ) {
        H1("다운로드")
        Sub("유튜브 링크를 붙여넣으면 바로 미리보기가 나와요.")
        VSpace(20.dp)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(
                value = Ui.url,
                onValueChange = { Ui.url = it },
                modifier = Modifier.weight(1f).height(48.dp).testTag("url"),
                placeholder = "https://youtu.be/…",
                leading = Ic.Link,
                trailing = {
                    if (Ui.url.isNotEmpty()) IconBtn(Ic.Close, "지우기", { Ui.url = "" }, size = 18.dp)
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { start(focus) }),
                contentPadding = PaddingValues(start = 12.dp, end = 4.dp),
            )
            HSpace(8.dp)
            SecondaryButton(
                "붙여넣기", { paste(ctx) },
                Modifier.height(48.dp).testTag("paste"),
                icon = Ic.Paste,
            )
        }

        Ui.preview?.let { PreviewCard(it, Modifier.padding(top = 14.dp)) }

        // 옵션
        YtCard(Modifier.padding(top = 14.dp)) {
            Label("형식")
            ChipRow {
                FORMATS.forEachIndexed { i, name ->
                    Chip(name, Prefs.format == i, { Prefs.format = i }, Modifier.testTag("fmt_$i"))
                }
            }
            Line(Modifier.padding(top = 16.dp, bottom = 10.dp))
            Toggle(Ui.section, { Ui.section = it }, "원하는 구간만 받기", Modifier.testTag("section"))
            if (Ui.section) {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TimeInput(
                        Ui.secStart,
                        onCommit = { Ui.secStart = normalize(it) },
                        onEdit = { Ui.secStart = it },
                        modifier = Modifier.testTag("sec_start"),
                    )
                    Text("~", Modifier.padding(horizontal = 10.dp), color = c.muted)
                    TimeInput(
                        Ui.secEnd,
                        onCommit = { Ui.secEnd = normalize(it) },
                        onEdit = { Ui.secEnd = it },
                        modifier = Modifier.testTag("sec_end"),
                    )
                }
                Text(
                    "2 → 2:00   ·   213 → 2:13   ·   2 13 → 2:13",
                    Modifier.padding(top = 8.dp), color = c.faint, fontSize = 12.sp,
                )
            }
        }

        // 실행
        Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton(
                if (st.running) "받는 중…" else "다운로드",
                { start(focus) },
                Modifier.weight(1f).testTag("download"),
                icon = Ic.Download,
                enabled = !st.running,
            )
            if (st.running) {
                HSpace(8.dp)
                SecondaryButton("취소", { Jobs.cancelDownload() }, Modifier.height(48.dp).testTag("download_cancel"))
            }
        }
        FolderRow(Modifier.padding(top = 8.dp))

        // 진행 상황·결과 (시작하거나 끝나면 화면 밖이어도 보이게 스크롤)
        val reveal = rememberReveal(st.running, st.result, if (st.running) null else st.status)
        Column(Modifier.fillMaxWidth().bringIntoViewRequester(reveal)) {
            if (st.running || st.status.isNotEmpty()) {
                ProgressLine(
                    when {
                        st.running -> st.progress
                        st.result != null -> 1f
                        else -> 0f
                    },
                    Modifier.padding(top = 14.dp),
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusText(st.status, st.error, Modifier.weight(1f).testTag("dl_status"))
                if (log.isNotEmpty() || Ui.showLog) {
                    TextBtn(if (Ui.showLog) "로그 숨기기" else "로그 보기", { Ui.showLog = !Ui.showLog })
                }
            }
            if (Ui.showLog) {
                LogBox(log, Modifier.padding(top = 6.dp))
                TextBtn("로그 복사", { copy(ctx, log.joinToString("\n")) }, Modifier.align(Alignment.End))
            }

            val saved = st.result
            if (saved != null && !st.running) {
                ResultActions(saved, Modifier.padding(top = 12.dp)) {
                    SecondaryButton("자르기", { Ui.openInCut(saved) }, icon = Ic.Cut, modifier = Modifier.testTag("dl_to_cut"))
                }
            }
        }
    }
}

@Composable
private fun PreviewCard(p: Preview, modifier: Modifier = Modifier) {
    val c = Yt.c
    YtCard(modifier, padding = PaddingValues(12.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(c.surface2)
        ) {
            p.thumb?.let {
                Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            if (p.duration > 0) {
                Text(
                    TimeUtil.fmt(p.duration),
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Text(
            p.title ?: "불러오는 중…",
            Modifier.padding(top = 12.dp, start = 2.dp, end = 2.dp).testTag("preview_title"),
            color = c.text, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (!p.channel.isNullOrEmpty()) {
            Text(p.channel, Modifier.padding(top = 4.dp, start = 2.dp), color = c.muted, fontSize = 13.sp, maxLines = 1)
        }
    }
}

@Composable
fun FolderRow(modifier: Modifier = Modifier) {
    val c = Yt.c
    val ctx = LocalContext.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ic.Folder, null, Modifier.size(16.dp), tint = c.muted)
        HSpace(6.dp)
        Text(
            Storage.folderLabel(), Modifier.weight(1f, fill = false),
            color = c.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        TextBtn("열기", { Storage.openFolder(ctx) })
    }
}

/** 213 → 2:13 처럼 정리 (영상 길이를 알면 넘지 않게) */
private fun normalize(text: String): String {
    val d = Ui.videoDuration
    val t = TimeUtil.parse(text, d) ?: return text
    return TimeUtil.fmt(if (d > 0) min(t, d) else t)
}

private fun start(focus: FocusManager) {
    // 입력 중이던 시간 칸을 먼저 정리
    focus.clearFocus()
    if (Jobs.download.value.running) return
    val url = Ui.url.trim()
    if (url.isEmpty()) {
        Jobs.download.value = JobState(status = "링크를 먼저 넣어 주세요.", error = true)
        return
    }
    var section: Pair<Double, Double>? = null
    if (Ui.section) {
        val d = Ui.videoDuration
        val s = TimeUtil.parse(Ui.secStart, d)
        var e = TimeUtil.parse(Ui.secEnd, d)
        if (e != null && d > 0) e = min(e, d)
        if (s == null || e == null || e <= s) {
            Jobs.download.value = JobState(status = "구간 시간을 확인해 주세요. (끝이 시작보다 커야 해요)", error = true)
            return
        }
        section = s to e
    }
    Jobs.startDownload(url, Prefs.format, section)
}

private fun paste(ctx: Context) {
    val cm = ctx.getSystemService(ClipboardManager::class.java)
    val clip = cm?.primaryClip
    val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(ctx)?.toString() else null
    if (text.isNullOrBlank()) {
        Storage.toast(ctx, "복사한 링크가 없어요.")
        return
    }
    Ui.url = YouTube.findUrl(text) ?: text.trim()
}

private fun copy(ctx: Context, text: String) {
    val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText("YT Cutter 로그", text))
    Storage.toast(ctx, "로그를 복사했어요.")
}
