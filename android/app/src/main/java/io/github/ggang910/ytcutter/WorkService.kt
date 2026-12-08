package io.github.ggang910.ytcutter

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** 다운로드·자르기 중에 다른 앱으로 가도 끊기지 않게 알림과 함께 앱을 살려 둠 */
class WorkService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(
                this, Notifier.ID_WORK, Notifier.work(this, "YT Cutter", "준비 중…", -1f),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        } catch (e: Exception) {
            Log.w(Engine.TAG, "startForeground failed", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!watching) {
            watching = true
            scope.launch {
                var lastPost = 0L
                var lastText = ""
                combine(Jobs.download, Jobs.cut) { d, c -> d to c }.collect { (d, c) ->
                    if (!d.running && !c.running) {
                        ServiceCompat.stopForeground(this@WorkService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@collect
                    }
                    val s = if (d.running) d else c
                    val title = if (d.running) "다운로드 중" else "자르는 중"
                    val now = SystemClock.uptimeMillis()
                    if ((s.status != lastText && now - lastPost > 400) || now - lastPost > 1500) {
                        lastPost = now
                        lastText = s.status
                        Notifier.post(this@WorkService, Notifier.ID_WORK, Notifier.work(this@WorkService, title, s.status, s.progress))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    // 안드로이드 15: dataSync 작업은 하루 6시간 제한
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun start() {
            val ctx = App.ctx
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, WorkService::class.java))
            } catch (e: Exception) {
                Log.w(Engine.TAG, "service start failed", e)
            }
        }
    }
}

object Notifier {
    private const val CH_WORK = "work"
    private const val CH_DONE = "done"
    const val ID_WORK = 1
    private var doneId = 100

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel(CH_WORK, "진행 중인 작업", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(CH_DONE, "완료 알림", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun work(ctx: Context, title: String, text: String, progress: Float): Notification =
        NotificationCompat.Builder(ctx, CH_WORK)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, (progress.coerceIn(0f, 1f) * 100).toInt(), progress < 0)
            .setContentIntent(openApp(ctx))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

    fun post(ctx: Context, id: Int, n: Notification) {
        if (!canPost(ctx)) return
        try {
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (e: SecurityException) {
        }
    }

    /** 앱을 보고 있지 않을 때만 완료 알림 */
    fun done(title: String, text: String) {
        val ctx = App.ctx
        if (App.inForeground) return
        val n = NotificationCompat.Builder(ctx, CH_DONE)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx))
            .build()
        post(ctx, doneId++, n)
    }

    private fun canPost(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}
