package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Installs the launcher didn't hear of, told from everything else that makes
// an app turn up in the list.
class NewInstallsTest {

    private fun app(pkg: String, time: Long, serial: Long = 0L, cls: String = "Main") =
        LaunchableApp(packageName = pkg, className = cls, label = pkg, userSerial = serial, installTime = time)

    private val old = listOf(app("a", 100), app("b", 200))

    private fun missed(
        now: List<LaunchableApp>,
        before: List<LaunchableApp> = old,
        uninstalled: Set<String> = emptySet(),
        seen: Long? = 200L
    ) = NewInstalls.missed(before, now, uninstalled, 0L, seen).map { it.packageName }

    @Test
    fun appsInstalledSinceTheLastListingAreMissed() {
        assertEquals(listOf("c", "d"), missed(old + app("c", 300) + app("d", 301)))
    }

    @Test
    fun theFirstListingFindsNone() {
        assertEquals(emptyList<String>(), missed(old + app("c", 300), before = emptyList()))
        assertEquals("nor with no time kept yet", emptyList<String>(), missed(old + app("c", 300), seen = null))
    }

    @Test
    fun anUpdateOrAnAppEnabledAgainIsNone() {
        assertEquals(emptyList<String>(), missed(listOf(app("a", 100).copy(updateTime = 300), app("b", 200))))
        assertEquals(emptyList<String>(), missed(old, before = listOf(app("a", 100))))
    }

    @Test
    fun anUnarchivedAppIsNoneEvenWithANewInstallTime() {
        assertEquals(emptyList<String>(), missed(listOf(app("a", 300), app("b", 200))))
    }

    @Test
    fun anAppUninstalledAndInstalledAgainIsNew() {
        assertEquals(listOf("a"), missed(listOf(app("a", 300), app("b", 200)), uninstalled = setOf("a")))
        assertTrue(NewInstalls.isKnown(old, emptySet(), app("a", 300)))
        assertFalse(NewInstalls.isKnown(old, setOf("a"), app("a", 300)))
    }

    @Test
    fun onlyTheOwnProfileCounts() {
        assertEquals(emptyList<String>(), missed(old + app("c", 300, serial = 10L)))
        val workCopy = listOf(app("c", 1, serial = 10L))
        assertFalse(NewInstalls.isKnown(workCopy, emptySet(), app("c", 300)))
    }

    @Test
    fun anAppWithTwoIconsComesOnce() {
        assertEquals(listOf("c"), missed(old + app("c", 300) + app("c", 300, cls = "Other")))
    }

    // The newest app out of the list for a moment (mid-update, disabled) and
    // back must not look new.
    @Test
    fun theTimeKeptNeverGoesBack() {
        val kept = NewInstalls.newest(old.take(1), 0L, 200L, clock = 1000L)
        assertEquals(200L, kept)
        assertEquals(emptyList<String>(), missed(old, before = old.take(1), seen = kept))
    }

    @Test
    fun aTimeStillToComeIsNotKept() {
        assertEquals(200L, NewInstalls.newest(old + app("c", 9000), 0L, null, clock = 1000L))
        assertEquals(200L, NewInstalls.newest(old, 0L, 9000L, clock = 1000L))
    }

    @Test
    fun otherProfilesDoNotMoveTheTimeKept() {
        assertEquals(200L, NewInstalls.newest(old + app("c", 300, serial = 10L), 0L, null, clock = 1000L))
        assertEquals(0L, NewInstalls.newest(emptyList(), 0L, null, clock = 1000L))
    }
}
