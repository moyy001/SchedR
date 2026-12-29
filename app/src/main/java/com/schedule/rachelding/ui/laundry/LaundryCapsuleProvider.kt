package com.schedule.rachelding.ui.laundry

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Looper
import android.os.Process
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** Same-UID, read-only bridge for the isolated UI runtime. No initialization or background job. */
class LaundryCapsuleProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (Binder.getCallingUid() != Process.myUid() || method != "read" ||
            arg != null || extras != null) return null
        val app = context ?: return null
        val fallback = LaundryCapsuleData()
        // Remote calls arrive on a Binder thread. Never wait on a local UI-thread call.
        val pill = if (Looper.myLooper() == Looper.getMainLooper()) fallback else try {
            runBlocking {
                withTimeoutOrNull(8_000L) { laundryCapsuleSnapshot(app) } ?: fallback
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            fallback
        } catch (_: RuntimeException) {
            fallback
        }
        return Bundle().apply {
            putString("text", pill.text)
            putString("typeCode", pill.typeCode.orEmpty())
            putString("building", pill.building.orEmpty())
            putString("tone", pill.tone)
            putString("description", pill.description)
        }
    }

    override fun getType(uri: Uri): String? = null
    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun bulkInsert(uri: Uri, values: Array<out ContentValues>): Int = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?,
    ): Int = 0
}
