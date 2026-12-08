package io.github.ggang910.ytcutter.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ggang910.ytcutter.Engine
import io.github.ggang910.ytcutter.Jobs
import io.github.ggang910.ytcutter.Prefs
import io.github.ggang910.ytcutter.Ui
import io.github.ggang910.ytcutter.Updater
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
fun AppRoot() {
    val dark = Prefs.dark
    val activity = LocalActivity.current as? ComponentActivity
    LaunchedEffect(dark) { activity?.applySystemBars(dark) }

    YtTheme(dark) {
        val c = Yt.c
        val engine by Engine.state.collectAsState()
        // 처음 실행할 때(엔진 압축 풀기)와 엔진 준비에 실패했을 때만 가림막을 띄움
        var setupOverlay by remember { mutableStateOf(!Prefs.setupDone) }
        LaunchedEffect(engine) {
            when (engine) {
                is Engine.State.Failed -> setupOverlay = true
                Engine.State.Ready -> setupOverlay = false
                else -> {}
            }
        }
        LaunchedEffect(Unit) { Updater.checkOnStart() }
        BackHandler(enabled = Ui.tab != 0) { Ui.tab = 0 }

        Box(
            Modifier
                .fillMaxSize()
                .background(c.bg)
                .semantics { testTagsAsResourceId = true }
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .imePadding()
            ) {
                TopBar()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (Ui.tab) {
                        0 -> DownloadScreen()
                        1 -> CutScreen()
                        else -> SettingsScreen()
                    }
                    UpdateBanner(Modifier.align(Alignment.BottomCenter))
                }
                // 키보드가 올라와 있을 땐 아래 메뉴를 숨김
                if (!WindowInsets.isImeVisible) BottomNav()
            }
            if (setupOverlay) SetupOverlay(engine)
        }
    }
}

@Composable
private fun TopBar() {
    val c = Yt.c
    Column(Modifier.fillMaxWidth().background(c.bar)) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Logo(28.dp)
            HSpace(10.dp)
            Text("YT Cutter", color = c.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            HSpace(12.dp)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(
                    "깡통 사이트 배포전용", color = c.accent, fontSize = 11.sp, lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End,
                )
                Text(
                    "깡통 사이트에서만 사용해 주세요", color = c.faint, fontSize = 11.sp, lineHeight = 14.sp,
                    textAlign = TextAlign.End,
                )
            }
        }
        Line()
    }
}

@Composable
private fun BottomNav() {
    val c = Yt.c
    val dl by Jobs.download.collectAsState()
    val cut by Jobs.cut.collectAsState()
    Column(Modifier.fillMaxWidth().background(c.bar)) {
        Line()
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            NavItem(Ic.Download, "다운로드", 0, "tab_download", busy = dl.running)
            NavItem(Ic.Cut, "자르기", 1, "tab_cut", busy = cut.running)
            NavItem(Ic.Settings, "설정", 2, "tab_settings", busy = false)
        }
    }
}

@Composable
private fun RowScope.NavItem(icon: ImageVector, label: String, index: Int, tag: String, busy: Boolean) {
    val c = Yt.c
    val selected = Ui.tab == index
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Tab) { Ui.tab = index }
            .padding(vertical = 4.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Box(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (selected) c.surface2 else Color.Transparent)
                    .padding(horizontal = 20.dp, vertical = 4.dp)
            ) {
                Icon(icon, null, Modifier.size(22.dp), tint = if (selected) c.text else c.muted)
            }
            // 작업 중이면 빨간 점
            if (busy) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 12.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(c.accent)
                )
            }
        }
        VSpace(3.dp)
        Text(
            label, color = if (selected) c.text else c.muted, fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

/** 새 버전 알림 (PC 버전의 오른쪽 아래 알림과 같은 내용) */
@Composable
private fun UpdateBanner(modifier: Modifier) {
    val rel = Updater.available ?: return
    if (Updater.dismissed) return
    val c = Yt.c
    val ctx = LocalContext.current
    YtCard(
        modifier.padding(12.dp).widthIn(max = 520.dp),
        padding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        border = c.accent,
    ) {
        Text("새 버전이 나왔어요 (v${rel.version})", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Sub("‘지금 업데이트’를 누르면 받은 뒤 설치 화면이 열려요.")
        Updater.message?.let { StatusText(it, error = true, modifier = Modifier.padding(top = 8.dp)) }
        if (Updater.busy) ProgressLine(Updater.progress, Modifier.padding(top = 12.dp))
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton(
                if (Updater.busy) "받는 중…" else "지금 업데이트",
                { Ui.scope.launch { Updater.downloadAndInstall(ctx) } },
                enabled = !Updater.busy,
                modifier = Modifier.testTag("update_now"),
            )
            HSpace(8.dp)
            SecondaryButton("나중에", { Updater.dismissed = true })
        }
    }
}

/** 처음 실행 준비 (PC 버전과 같은 문구) */
@Composable
private fun SetupOverlay(state: Engine.State) {
    val c = Yt.c
    Box(
        Modifier
            .fillMaxSize()
            .background(c.overlay)
            .blockTouches(),
        contentAlignment = Alignment.Center,
    ) {
        YtCard(
            Modifier.padding(24.dp).widthIn(max = 460.dp),
            padding = PaddingValues(24.dp),
        ) {
            Text("처음 실행 준비 중…", color = c.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Sub("다운로드·자르기에 필요한 도구(yt-dlp, ffmpeg)를 준비하고 있어요. 처음 한 번만 하면 돼요.")
            when (state) {
                is Engine.State.Working -> {
                    ProgressLine(-1f, Modifier.padding(top = 20.dp))
                    StatusText(state.message, error = false, modifier = Modifier.padding(top = 10.dp).testTag("setup_status"))
                }
                is Engine.State.Failed -> {
                    StatusText(state.message, error = true, modifier = Modifier.padding(top = 16.dp).testTag("setup_status"))
                    SecondaryButton("다시 시도", { Engine.start() }, Modifier.padding(top = 14.dp))
                }
                Engine.State.Ready -> {}
            }
        }
    }
}
