package com.schedule.rachelding.ui

import com.schedule.rachelding.data.local.TabId

/** Immutable navigation state, separate from academic data. Parcel and Life open on top; neither is an initial page. */
data class CampusNavigation(val selectedTab: Int = 1, val expressTab: Int? = null) {
    fun select(id: Int): CampusNavigation = when (id) {
        2 -> openExpress()
        in TabId.ALL.indices -> copy(selectedTab = id, expressTab = null)
        else -> this
    }

    fun openExpress(page: Int = 1) = copy(expressTab = page.coerceIn(0, 2))

    companion object {
        fun home(visible: List<String>): Int = visible.asSequence()
            .map { TabId.ALL.indexOf(it) }
            .firstOrNull { it >= 0 && TabId.ALL[it] !in listOf(TabId.EXPRESS, TabId.LIFE) } ?: 1
    }
}
