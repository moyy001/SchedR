package com.schedule.rachelding.data.local

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.PersistableBundle
import androidx.core.graphics.drawable.toBitmap
import com.schedule.rachelding.R

/** Upgrade the previous pinned item only. It is never a normal launcher entry. */
internal object DesktopShortcut {
    private const val ID = "schedr.home"
    private const val ART = "schedr.art"
    internal const val REVISION = "schedr.star.original-png.v4"

    internal fun needsUpdate(record: String?, sameEntry: Boolean) =
        !sameEntry || record != REVISION

    internal fun isLegacyPin(id: String, enabled: Boolean) = enabled && id == ID

    fun refreshExisting(app: Context, entry: ComponentName) {
        val service = app.getSystemService(ShortcutManager::class.java) ?: return
        val pin = service.pinnedShortcuts.firstOrNull { isLegacyPin(it.id, it.isEnabled) } ?: return
        if (!needsUpdate(pin.extras?.getString(ART), pin.activity == entry)) return
        val px = minOf(service.iconMaxWidth, service.iconMaxHeight).coerceIn(96, 192)
        val bitmap = app.getDrawable(R.mipmap.ic_launcher_star)?.toBitmap(px, px) ?: return
        val launch = Intent.makeMainActivity(entry)
        val updated = ShortcutInfo.Builder(app, ID)
            .setActivity(entry)
            .setShortLabel(app.getString(R.string.app_name))
            .setIcon(Icon.createWithBitmap(bitmap))
            .setIntent(launch)
            .setExtras(PersistableBundle().apply { putString(ART, REVISION) })
            .build()
        service.updateShortcuts(listOf(updated))
    }
}
