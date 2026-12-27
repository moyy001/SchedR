package com.schedule.rachelding.ui.theme

/** The app has one shape and spacing system; theme and material are independent. */
object StylePreference {
    val lively: Boolean get() = true
    val minimal: Boolean get() = false
    val texture: Boolean get() = false

    @Suppress("UNUSED_PARAMETER")
    fun <T> pick(classic: T, minimal: T, texture: T, lively: T): T = lively
}
