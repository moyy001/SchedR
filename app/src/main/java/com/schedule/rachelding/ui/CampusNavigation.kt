package com.schedule.rachelding.ui

import com.schedule.rachelding.data.local.TabId

/** Immutable navigation state, separate from academic data. 2 is an overlay shortcut. */
data class CampusNavigation(val selectedTab: Int = 1, val expressTab: Int? = null) {
    fun select(id: Int): CampusNavigation = when (id) {
        2 -> openExpress()
        0, 1, 3 -> copy(selectedTab = id, expressTab = null)
        else -> this
    }

    fun openExpress(page: Int = 1) = copy(expressTab = page.coerceIn(0, 2))

    companion object {
        fun home(visible: List<String>): Int = visible.asSequence()
            .map { TabId.ALL.indexOf(it) }
            .firstOrNull { it >= 0 && it != 2 } ?: 1
    }
}
