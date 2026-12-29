package com.supernova.launcher.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// A flick down on the drawer's list closes it by its whole path and speed,
// not by its last move alone (#810).
class DrawerFlickCloseTest {

    private fun closes(dx: Float, dy: Float, speed: Float) =
        DrawerFlickClose.isFlickDown(dx, dy, speed, slop = 20f, minSpeed = 1300f)

    @Test
    fun `a quick flick down closes, a little slanted too`() {
        assertTrue(closes(0f, 300f, 4000f))
        assertTrue(closes(-180f, 300f, 4000f))
    }

    @Test
    fun `a flatter one is a tab swipe`() {
        assertFalse(closes(300f, 200f, 2600f))
        assertFalse(closes(-300f, 200f, 2600f))
    }

    @Test
    fun `a slow drag, a flick up and a tap do not`() {
        assertFalse(closes(0f, 300f, 600f))
        assertFalse(closes(0f, -300f, -3000f))
        assertFalse(closes(0f, 12f, 2000f))
    }
}
