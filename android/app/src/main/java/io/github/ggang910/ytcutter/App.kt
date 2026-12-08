package io.github.ggang910.ytcutter

import android.app.Application
import android.content.Context

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        ctx = applicationContext
        Prefs.init(this)
        Notifier.createChannels(this)
        Storage.cleanTemp()
        Engine.start()
    }

    companion object {
        lateinit var ctx: Context
            private set

        /** 화면이 보이는 중인지 (완료 알림을 띄울지 정할 때 씀) */
        @Volatile
        var inForeground = false
    }
}
