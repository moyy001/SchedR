package com.schedule.rachelding

import android.app.Application
import android.content.Context
import com.schedule.rachelding.data.local.*
import kotlinx.coroutines.*

class AppContainer(context: Context) {
    private val app = context.applicationContext
    val settings = SettingsStore(app)
    val bottomBar = BottomBarStore(app)
    val adjustments = CourseAdjustmentStore(app)
    val notes = CourseNoteStore(app)
}

class TimetableApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        com.aggapp.app.MsqBootstrap.install(this)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { com.schedule.rachelding.ui.agenda.StudyAgendaStore.restore(this@TimetableApp) }
        }
        CoroutineScope(Dispatchers.IO).launch {
            // Do not clear the shared WebView, course notes, or tenants of other services.
            val migrations = getSharedPreferences("campus_upgrades", MODE_PRIVATE)
            if (!migrations.getBoolean("retire_legacy_poll", false)) runCatching {
                androidx.work.WorkManager.getInstance(this@TimetableApp)
                    .cancelUniqueWork("xuexitong_notice_poll").result.get()
                androidx.work.WorkManager.getInstance(this@TimetableApp)
                    .cancelUniqueWork("express-pickup-code-check").result.get()
                getSystemService(android.app.NotificationManager::class.java)?.let { manager ->
                    manager.cancel(7101)
                    if (android.os.Build.VERSION.SDK_INT >= 26) manager.deleteNotificationChannel("xuexitong_notices")
                }
                migrations.edit().putBoolean("retire_legacy_poll", true).apply()
            }
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        com.schedule.rachelding.widget.WidgetUpdater.requestUpdateAll(this)
    }
}
