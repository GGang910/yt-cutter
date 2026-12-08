package io.github.ggang910.ytcutter.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ggang910.ytcutter.Engine
import io.github.ggang910.ytcutter.Jobs
import io.github.ggang910.ytcutter.Prefs
import io.github.ggang910.ytcutter.Storage
import io.github.ggang910.ytcutter.Ui
import io.github.ggang910.ytcutter.Updater

@Composable
fun SettingsScreen() {
    val c = Yt.c
    val ctx = LocalContext.current
    val dl by Jobs.download.collectAsState()
    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) setSaveTree(ctx, uri)
    }
    LaunchedEffect(Unit) {
        if (Ui.ytdlpVersion == null) Ui.ytdlpVersion = Engine.ytdlpVersion() ?: Engine.probeVersion()
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding)
    ) {
        H1("설정")
        Sub("바꾼 내용은 바로 저장돼요.")

        YtCard(Modifier.padding(top = 20.dp)) {
            CardTitle("테마")
            ChipRow(Modifier.padding(top = 12.dp)) {
                Chip("라이트", !Prefs.dark, { Prefs.dark = false }, Modifier.testTag("theme_light"), icon = Ic.Sun)
                Chip("다크", Prefs.dark, { Prefs.dark = true }, Modifier.testTag("theme_dark"), icon = Ic.Moon)
            }
        }

        YtCard(Modifier.padding(top = 12.dp)) {
            CardTitle("저장 폴더")
            Sub("다운로드한 영상과 잘라낸 영상이 모두 여기에 저장돼요.")
            val shape = RoundedCornerShape(8.dp)
            Text(
                Storage.folderLabel(),
                Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .clip(shape)
                    .background(c.surface2)
                    .border(1.dp, c.line, shape)
                    .padding(horizontal = 12.dp, vertical = 11.dp)
                    .testTag("folder_label"),
                color = c.text, fontSize = 14.sp,
            )
            ChipRow(Modifier.padding(top = 10.dp)) {
                SecondaryButton("변경", { treePicker.launch(null) }, icon = Ic.FolderOpen)
                SecondaryButton("열기", { Storage.openFolder(ctx) })
                if (Prefs.saveTree != null) {
                    SecondaryButton("기본 폴더로", { resetSaveTree(ctx) })
                }
            }
        }

        YtCard(Modifier.padding(top = 12.dp)) {
            Toggle(
                Prefs.openAfterDownload, { Prefs.openAfterDownload = it },
                "다운로드가 끝나면 자르기 화면에서 바로 열기",
                Modifier.testTag("open_after"),
            )
        }

        YtCard(Modifier.padding(top = 12.dp)) {
            CardTitle("yt-dlp (다운로드 엔진)")
            Sub(Ui.ytdlpVersion?.let { "버전 $it" } ?: "버전 확인 중…", Modifier.testTag("ytdlp_version"))
            Sub("다운로드가 갑자기 안 되면 업데이트해 보세요. 유튜브가 바뀐 경우가 대부분이에요.")
            SecondaryButton(
                if (Ui.ytdlpBusy) "업데이트하는 중…" else "업데이트",
                { Ui.updateYtDlp() },
                Modifier.padding(top = 12.dp).testTag("ytdlp_update"),
                icon = Ic.Refresh,
                enabled = !Ui.ytdlpBusy && !dl.running,
            )
            if (dl.running) StatusText("다운로드가 끝난 뒤에 업데이트할 수 있어요.", false, Modifier.padding(top = 8.dp))
            Ui.ytdlpMessage?.let { StatusText(it, false, Modifier.padding(top = 8.dp)) }
        }

        YtCard(Modifier.padding(top = 12.dp)) {
            CardTitle("YT Cutter")
            val v = Updater.current
            Sub(if (v.startsWith("0.")) "버전 $v (베타)" else "버전 $v", Modifier.testTag("app_version"))
            Sub("켤 때마다 새 버전이 있는지 자동으로 확인해요.")
            ChipRow(Modifier.padding(top = 12.dp)) {
                SecondaryButton(
                    "업데이트 확인", { Ui.checkAppUpdate() },
                    Modifier.testTag("app_update"), icon = Ic.Refresh, enabled = !Ui.appChecking,
                )
                SecondaryButton("다운로드 페이지", { openPage(ctx) })
            }
            Ui.appMessage?.let { StatusText(it, false, Modifier.padding(top = 8.dp)) }
        }
    }
}

private const val TREE_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

private fun setSaveTree(ctx: Context, uri: Uri) {
    try {
        ctx.contentResolver.takePersistableUriPermission(uri, TREE_FLAGS)
    } catch (e: SecurityException) {
        Storage.toast(ctx, "이 폴더는 쓸 수 없어요. 다른 폴더를 골라 주세요.")
        return
    }
    val old = Prefs.saveTree
    Prefs.saveTree = uri.toString()
    if (old != null && old != uri.toString()) release(ctx, old)
}

private fun resetSaveTree(ctx: Context) {
    val old = Prefs.saveTree ?: return
    Prefs.saveTree = null
    release(ctx, old)
}

private fun release(ctx: Context, tree: String) {
    try {
        ctx.contentResolver.releasePersistableUriPermission(Uri.parse(tree), TREE_FLAGS)
    } catch (e: Exception) {
    }
}

private fun openPage(ctx: Context) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Updater.PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Storage.toast(ctx, "브라우저를 열 수 없어요.")
    }
}
