package io.github.ggang910.ytcutter

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit

/** 설정 (바꾸면 바로 저장됨). 화면에 쓰이는 값은 Compose 상태라 바뀌면 화면도 바로 바뀜 */
object Prefs {
    private lateinit var sp: SharedPreferences

    private val darkState = mutableStateOf(false)
    private val formatState = mutableIntStateOf(0)
    private val cutModeState = mutableIntStateOf(0)
    private val openAfterState = mutableStateOf(true)
    private val saveTreeState = mutableStateOf<String?>(null)

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        darkState.value = sp.getBoolean("dark", false)
        formatState.intValue = sp.getInt("format", 0)
        cutModeState.intValue = sp.getInt("cutMode", 0)
        openAfterState.value = sp.getBoolean("openAfter", true)
        saveTreeState.value = sp.getString("saveTree", null)
    }

    var dark: Boolean
        get() = darkState.value
        set(v) {
            darkState.value = v
            sp.edit { putBoolean("dark", v) }
        }

    /** 0 최고화질, 1 1080p, 2 720p, 3 MP3, 4 M4A */
    var format: Int
        get() = formatState.intValue
        set(v) {
            formatState.intValue = v
            sp.edit { putInt("format", v) }
        }

    /** 0 빠르게, 1 정확하게, 2 MP3 */
    var cutMode: Int
        get() = cutModeState.intValue
        set(v) {
            cutModeState.intValue = v
            sp.edit { putInt("cutMode", v) }
        }

    var openAfterDownload: Boolean
        get() = openAfterState.value
        set(v) {
            openAfterState.value = v
            sp.edit { putBoolean("openAfter", v) }
        }

    /** 직접 고른 저장 폴더 (SAF 트리 URI). null이면 기본 폴더 "다운로드/YT Cutter" */
    var saveTree: String?
        get() = saveTreeState.value
        set(v) {
            saveTreeState.value = v
            sp.edit { if (v == null) remove("saveTree") else putString("saveTree", v) }
        }

    var lastYtDlpUpdate: Long
        get() = sp.getLong("lastYtDlpUpdate", 0L)
        set(v) = sp.edit { putLong("lastYtDlpUpdate", v) }

    var setupDone: Boolean
        get() = sp.getBoolean("setupDone", false)
        set(v) = sp.edit { putBoolean("setupDone", v) }

    var askedNotification: Boolean
        get() = sp.getBoolean("askedNotification", false)
        set(v) = sp.edit { putBoolean("askedNotification", v) }

    /** 내장 yt-dlp 버전 (`--version` 결과를 저장해 둠) */
    var bundledYtDlpVersion: String?
        get() = sp.getString("bundledYtDlpVersion", null)
        set(v) = sp.edit { putString("bundledYtDlpVersion", v) }
}
