package com.schedule.rachelding.ui.profile

import org.junit.Assert.*
import org.junit.Test

class ProfileNavigationTest {
    @Test fun nestedBackReturnsToActualCaller() {
        val root = listOf(ProfilePage.HOME.name)
        val sync = pushProfilePage(root, ProfilePage.SCHEDULE)
        val settings = pushProfilePage(sync, ProfilePage.TERM)
        assertEquals(sync, popProfilePage(settings))
        val advanced = pushProfilePage(pushProfilePage(root, ProfilePage.APP), ProfilePage.ABOUT)
        assertEquals(advanced, popProfilePage(pushProfilePage(advanced, ProfilePage.LICENSES)))
    }
    @Test fun repeatedTapDoesNotAddDuplicatePage() {
        val stack = listOf(ProfilePage.HOME.name, ProfilePage.ACCOUNT.name)
        assertEquals(stack, pushProfilePage(stack, ProfilePage.ACCOUNT))
    }
    @Test fun backAtRootKeepsRoot() { assertEquals(listOf("HOME"), popProfilePage(listOf("HOME"))) }
    @Test fun savedRouteNamesRestoreAllDestinations() {
        ProfilePage.entries.forEach { page -> assertEquals(page, ProfilePage.valueOf(page.name)) }
    }
    @Test fun retiredAccountRoutesFallBackToProfile() {
        assertEquals(ProfilePage.HOME, restoredPage("XUEXITONG"))
        assertEquals(ProfilePage.HOME, restoredPage("no_such_page"))
        assertEquals(ProfilePage.TERM, restoredPage("TERM"))
    }
}
