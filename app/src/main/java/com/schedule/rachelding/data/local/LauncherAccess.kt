package com.schedule.rachelding.data.local

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.schedule.rachelding.widget.WidgetUpdater

/** Upgrade compatibility only. No desktop preference, style switch or pin request. */
internal object LauncherAccess {
    internal const val PRIMARY = "com.schedule.rachelding.LauncherStar"
    internal const val LEGACY = "com.schedule.rachelding.LauncherDefault"
    private val known = setOf(PRIMARY, LEGACY)

    // 2.1.110–111 used a separate .workspace task. Its stale card must not
    // sit next to the new real MainActivity after an in-place update.
    private const val OLD_HOST = "com.schedule.rachelding.MainActivityHost"

    // API 37 keeps the old *intent* but reports the alias target as both
    // endpoints after replacement. Only this package's two host names match.
    internal fun hostScreen(owner: String, pkg: String, cls: String): Boolean =
        owner == pkg && (cls == OLD_HOST || cls == "com.schedule.rachelding.MainActivity")

    internal fun replacedCard(
        owner: String, pkg: String?, name: String?, task: Int, active: Int,
        activities: Int, hasOtherScreen: Boolean,
    ): Boolean = active >= 0 && task >= 0 && task != active && pkg == owner &&
        name == OLD_HOST && activities in 0..1 && !hasOtherScreen

    @Suppress("DEPRECATION")
    internal fun hideReplacedHost(context: Context, active: Int) {
        val tasks = runCatching { context.getSystemService(ActivityManager::class.java)?.appTasks }
            .getOrNull() ?: return
        if (tasks.size < 2) return
        for (task in tasks) runCatching {
            val info = task.taskInfo ?: return@runCatching
            val intent = info.baseIntent
            val base = intent.component ?: return@runCatching
            if (base.className != OLD_HOST || intent.action != Intent.ACTION_MAIN ||
                intent.flags and Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS != 0
            ) return@runCatching
            val other = listOfNotNull(info.baseActivity, info.topActivity).any {
                !hostScreen(context.packageName, it.packageName, it.className)
            }
            if (replacedCard(context.packageName, base.packageName, base.className,
                    info.persistentId, active, info.numActivities, other)
            ) {
                // A previous task snapshot only. Do not finish any activity,
                // clear its state or toggle a launcher component.
                task.setExcludeFromRecents(true)
            }
        }
    }

    internal fun retiredRoot(
        owner: String, pkg: String?, name: String?, activityCount: Int, hasLiveRoot: Boolean,
    ): Boolean = activityCount == 0 && !hasLiveRoot && owner == pkg && name in known

    // A pre-2.1.110 task can leave an empty historical root in Recents.
    // Never touch a live task or an entry owned by another application.
    internal fun retireEmptyLauncherTasks(context: Context) {
        val tasks = runCatching { context.getSystemService(ActivityManager::class.java)?.appTasks }
            .getOrNull() ?: return
        for (task in tasks) runCatching {
            val info = task.taskInfo ?: return@runCatching
            val live = info.baseActivity != null || info.topActivity != null
            val legacy = listOfNotNull(info.origActivity, info.baseIntent?.component).any { root ->
                retiredRoot(context.packageName, root.packageName, root.className, info.numActivities, live)
            }
            if (legacy) task.finishAndRemoveTask()
        }
    }

    @Suppress("DEPRECATION")
    private fun visible(context: Context): Set<String>? = runCatching {
        val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(context.packageName)
        context.packageManager.queryIntentActivities(launch, 0)
            .map { it.activityInfo }.filter { it.packageName == context.packageName }
            .map { it.name }.toSet().intersect(known)
    }.getOrNull()

    // Clear ONE obsolete override only for an interrupted legacy change.
    // Null (query unavailable) is different from an actual empty result.
    internal fun overrideToReset(entries: Set<String>?): String? = when (entries) {
        emptySet<String>() -> PRIMARY
        known -> LEGACY
        else -> null
    }

    /** This runs only for our own package replacement and never cycles a healthy alias. */
    fun onUpgraded(context: Context) {
        val app = context.applicationContext
        retireEmptyLauncherTasks(app)
        val current = visible(app)
        val reset = overrideToReset(current)
        if (reset != null) runCatching {
            val pm = app.packageManager
            val selected = ComponentName(app, reset)
            if (pm.getComponentEnabledSetting(selected) != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
                pm.setComponentEnabledSetting(selected, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                    PackageManager.DONT_KILL_APP)
                WidgetUpdater.requestUpdateAll(app)
            }
        }
        val enabled = if (reset == null) current else visible(app)
        val alias = enabled?.singleOrNull() ?: return
        DesktopShortcut.refreshExisting(app, ComponentName(app, alias))
    }
}
