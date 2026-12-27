package com.schedule.rachelding.ui.life

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent

private const val PG_APP = "com.qiekj.user"

/**
 * The device's own HTTPS page remains the authority. Prefer a matching intent in the
 * official client, not a guessed activity/scheme. Otherwise use the browser's managed
 * tab, with the origin visible; never a WebView bridge or a privately signed request.
 */
internal fun openDevice(context: Context, target: DeviceResult.Link): Boolean {
    val checked = DeviceCodes.identify(target.https) as? DeviceResult.Link ?: return false
    val address = Uri.parse(checked.https)
    val direct = Intent(Intent.ACTION_VIEW, address)
        .setPackage(PG_APP).addCategory(Intent.CATEGORY_BROWSABLE)
    if (runCatching {
            if (direct.resolveActivity(context.packageManager) == null) return@runCatching false
            context.startActivity(direct)
            true
        }.getOrDefault(false)) return true
    return runCatching {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, address)
        true
    }.getOrDefault(false)
}

/** Only for an incomplete code, never pass an untrusted string to the launcher. */
internal fun openOfficialScannerFallback(context: Context): Boolean = runCatching {
    val launch = context.packageManager.getLaunchIntentForPackage(PG_APP) ?: return@runCatching false
    context.startActivity(launch)
    true
}.getOrDefault(false)
