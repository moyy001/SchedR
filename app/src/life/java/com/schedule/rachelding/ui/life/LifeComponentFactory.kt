package com.schedule.rachelding.ui.life

import android.app.AppComponentFactory
import android.app.Application
import android.app.Activity
import android.content.Intent
import androidx.annotation.Keep
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * A single application ID. Start the module's own Application only in the private
 * :life process. The main process keeps TimetableApp, WorkManager and the parcel
 * engine. Both processes have the same Android UID; this is not a security sandbox.
 */
@Keep
@RequiresApi(Build.VERSION_CODES.P)
class LifeComponentFactory : AppComponentFactory() {
    companion object {
        // Private :life process only. Read by the linked tab bar on first composition.
        // Set on every entry, so a visit to 我的 never changes the normal 生活 target.
        @JvmField @Volatile var initialPage: Int = 0
    }

    private var lifeApp: Application? = null

    override fun instantiateActivity(cl: ClassLoader, className: String, intent: Intent?): Activity {
        if (className == LifeEntry.ACTIVITY) {
            initialPage = LifeEntry.firstPage(intent?.action)
            // The private Activity reads these values on construction. Only this
            // process writes its mirror; the host settings remain authoritative.
            val mode = intent?.getStringExtra(LifeEntry.THEME)
            if (mode in setOf("light", "dark", "system") && intent?.hasExtra(LifeEntry.GLASS) == true) {
                lifeApp?.getSharedPreferences("ui_settings", android.content.Context.MODE_PRIVATE)
                    ?.edit()?.putString("theme_mode", mode)
                    ?.putBoolean("glass_enabled", intent.getBooleanExtra(LifeEntry.GLASS, true))
                    ?.apply()
            }
        }
        return super.instantiateActivity(cl, className, intent)
    }

    override fun instantiateApplication(cl: ClassLoader, className: String): Application {
        val entry = if (Application.getProcessName().endsWith(":life")) {
            "com.qiekj.lite.QiekjLiteApplication"
        } else className
        return super.instantiateApplication(cl, entry).also {
            if (entry != className) {
                lifeApp = it
                it.registerActivityLifecycleCallbacks(LifeFirstLayout)
            }
        }
    }
}

/**
 * On first launch the linked Compose window receives its status-bar inset after
 * the first measurement. Don't present that zero-inset layout to WindowManager.
 * Request insets through the existing listener; never consume/override them or
 * substitute a hard-coded status bar height. Keep the wait bounded, including
 * multi-window, landscape, cutouts and devices reporting no inset.
 */
private object LifeFirstLayout : Application.ActivityLifecycleCallbacks {
    override fun onActivityStarted(activity: Activity) {
        if (activity.javaClass.name != LifeEntry.ACTIVITY) return
        val decor = activity.window.decorView
        if (decor.isLaidOut) return
        decor.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            private var attempts = 0
            override fun onPreDraw(): Boolean {
                if (attempts++ == 0) decor.requestApplyInsets()
                if (attempts <= 2) {
                    decor.postInvalidateOnAnimation()
                    return false
                }
                decor.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }

    override fun onActivityCreated(activity: Activity, state: android.os.Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: android.os.Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
