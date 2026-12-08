package io.github.ggang910.ytcutter

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.IOException

/**
 * GitHub Releases에서 새 안드로이드 버전(android-v1.2.3 태그)을 찾아 설치 화면을 띄움.
 * PC 버전(v1.2.3 태그)과는 따로 관리돼서 서로 업데이트 알림이 섞이지 않음
 */
object Updater {
    private const val REPO = "GGang910/yt-cutter"
    private const val PREFIX = "android-v"
    private const val ASSET = "YTCutter.apk"
    const val PAGE = "https://github.com/$REPO/releases"

    data class Release(val version: String, val url: String, val size: Long)

    // 화면 상태
    var available by mutableStateOf<Release?>(null)
    var dismissed by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var progress by mutableFloatStateOf(-1f)
    var message by mutableStateOf<String?>(null)
    private var checkedOnce = false

    val current: String
        get() = try {
            App.ctx.packageManager.getPackageInfo(App.ctx.packageName, 0).versionName ?: "0.0.0"
        } catch (e: Exception) {
            "0.0.0"
        }

    fun compare(a: String, b: String): Int {
        val x = a.split('.').map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        val y = b.split('.').map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }

    /** 새 버전이 있으면 돌려줌 */
    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        val json = Http.text(
            "https://api.github.com/repos/$REPO/releases?per_page=30",
            ua = "YTCutter-Android", accept = "application/vnd.github+json",
        )
        val arr = JSONArray(json)
        var best: Release? = null
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            if (r.optBoolean("draft")) continue
            val tag = r.optString("tag_name")
            if (!tag.startsWith(PREFIX)) continue
            val ver = tag.removePrefix(PREFIX)
            val assets = r.optJSONArray("assets") ?: continue
            for (j in 0 until assets.length()) {
                val a = assets.getJSONObject(j)
                if (a.optString("name") != ASSET) continue
                if (best == null || compare(ver, best.version) > 0) {
                    best = Release(ver, a.optString("browser_download_url"), a.optLong("size"))
                }
            }
        }
        best?.takeIf { compare(it.version, current) > 0 }
    }

    /** 앱을 켤 때 한 번 확인 */
    suspend fun checkOnStart() {
        if (checkedOnce) return
        checkedOnce = true
        try {
            check()?.let { available = it }
        } catch (e: Exception) {
            Log.i(Engine.TAG, "update check failed: ${e.message}")
        }
    }

    /** 받아서 설치 화면 띄우기 */
    suspend fun downloadAndInstall(ctx: Context) {
        val rel = available ?: return
        if (busy) return
        busy = true
        message = null
        progress = 0f
        try {
            val apk = download(rel)
            if (!sameSigner(apk)) {
                message = "서명이 달라서 바로 업데이트할 수 없어요. 앱을 지운 뒤 다운로드 페이지에서 새로 설치해 주세요."
                return
            }
            if (!install(ctx, apk)) {
                message = "‘이 출처의 앱 허용’을 켠 뒤 다시 눌러 주세요."
            }
        } catch (e: Exception) {
            message = "업데이트를 받지 못했어요. 인터넷 연결을 확인해 주세요."
            Log.w(Engine.TAG, "update download failed", e)
        } finally {
            busy = false
        }
    }

    private suspend fun download(rel: Release): File = withContext(Dispatchers.IO) {
        val dir = File(App.ctx.cacheDir, "update").apply { mkdirs() }
        val apk = File(dir, ASSET)
        val part = File(dir, "$ASSET.part")
        val c = Http.open(rel.url, ua = "YTCutter-Android")
        c.readTimeout = 60_000
        try {
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: rel.size
            c.inputStream.use { inp ->
                part.outputStream().use { out ->
                    val buf = ByteArray(1 shl 16)
                    var done = 0L
                    var shown = -1
                    while (true) {
                        ensureActive()
                        val n = inp.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != shown) {
                                shown = pct
                                withContext(Dispatchers.Main) { progress = pct / 100f }
                            }
                        }
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        apk.delete()
        if (!part.renameTo(apk)) throw IOException("rename failed")
        apk
    }

    @Suppress("DEPRECATION")
    private fun signers(info: android.content.pm.PackageInfo?): Set<Signature>? {
        if (info == null) return null
        val list = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        return list?.toSet()?.takeIf { it.isNotEmpty() }
    }

    /** 받은 APK가 지금 앱과 같은 키로 서명됐는지 (모르면 true로 보고 설치기에 맡김) */
    @Suppress("DEPRECATION")
    private fun sameSigner(apk: File): Boolean = try {
        val pm = App.ctx.packageManager
        val flag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val a = signers(pm.getPackageArchiveInfo(apk.absolutePath, flag))
        val b = signers(pm.getPackageInfo(App.ctx.packageName, flag))
        if (a == null || b == null) true else a == b
    } catch (e: Exception) {
        true
    }

    private fun install(ctx: Context, apk: File): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            try {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
            }
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }
}
