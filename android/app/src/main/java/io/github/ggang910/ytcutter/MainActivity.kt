package io.github.ggang910.ytcutter

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.ggang910.ytcutter.ui.AppRoot
import io.github.ggang910.ytcutter.ui.applySystemBars

class MainActivity : ComponentActivity() {
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySystemBars(Prefs.dark)
        handleIntent(intent)
        askPermissions()
        setContent { AppRoot() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        App.inForeground = true
    }

    override fun onStop() {
        super.onStop()
        App.inForeground = false
    }

    /** "공유 → YT Cutter" 로 받은 링크나 영상 */
    private fun handleIntent(i: Intent?) {
        if (i == null || i.action != Intent.ACTION_SEND) return
        val stream = IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)
        val text = i.getStringExtra(Intent.EXTRA_TEXT)
        when {
            stream != null -> Ui.openUri(stream)
            !text.isNullOrBlank() -> Ui.receiveUrl(text)
        }
        // 화면이 다시 만들어질 때 또 처리하지 않도록
        i.action = Intent.ACTION_MAIN
    }

    private fun askPermissions() {
        if (Build.VERSION.SDK_INT >= 33 && !Prefs.askedNotification &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Prefs.askedNotification = true
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (Build.VERSION.SDK_INT <= 28 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
}
