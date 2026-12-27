package com.schedule.rachelding.ui.life

import com.schedule.rachelding.ui.theme.ThemePreference

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import com.schedule.rachelding.BuildConfig

/** A private activity in *this APK*. Never probe, install or open another app. */
internal object LifeEntry {
    const val THEME = "com.schedule.rachelding.life.THEME"
    const val GLASS = "com.schedule.rachelding.life.GLASS"
    const val ACTIVITY = "com.qiekj.lite.MainActivity"
    // Routes only. Never pass a platform account, phone or session between modules.
    const val ACCOUNT_ACTION = "com.schedule.rachelding.life.SHOW_ACCOUNT"

    fun firstPage(action: String?): Int = if (action == ACCOUNT_ACTION) 2 else 0

    fun installedInBuild(): Boolean = available(BuildConfig.LIFE_LINKED, Build.VERSION.SDK_INT)

    fun available(assembled: Boolean, api: Int): Boolean =
        assembled && api >= Build.VERSION_CODES.P

    fun open(context: Context, account: Boolean = false): Boolean {
        if (!installedInBuild()) {
            if (account) return false
            context.startActivity(Intent(context, LifeScanActivity::class.java))
            return true
        }
        return try {
            // Only public UI choices cross the process boundary. No account or URI data.
            val intent = Intent().setClassName(context, ACTIVITY)
                .putExtra(THEME, ThemePreference.mode.stored)
                .putExtra(GLASS, ThemePreference.glassEnabled)
            if (account) intent.action = ACCOUNT_ACTION
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
