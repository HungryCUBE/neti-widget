package io.github.hungrycube.lessonwidget

import android.app.Application
import io.github.hungrycube.lessonwidget.data.CrashLog
import io.github.hungrycube.lessonwidget.work.RefreshScheduler

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        @Suppress("DEPRECATION")
        val info = packageManager.getPackageInfo(packageName, 0)
        io.github.hungrycube.lessonwidget.data.Settings(this)
            .registerCustomizationIntro(info.lastUpdateTime > info.firstInstallTime)
        RefreshScheduler.ensureDaily(this)
    }
}
