package com.supernova.launcher.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateHoldTest {

    private val applied = mutableListOf<String?>()
    private val hold = UpdateHold<String?>(blank = BLANK) { applied += it }

    private fun offer(update: String?) = hold.offer(update)
    private fun hold(on: Boolean) = hold.hold(on)

    @Test
    fun unheldUpdatesApplyAtOnce() {
        offer("a")
        offer("b")
        assertEquals(listOf("a", "b"), applied)
    }

    @Test
    fun heldUpdatesWaitAndOnlyTheNewestLands() {
        offer("first")
        hold(true)
        offer("b")
        offer("c")
        assertEquals(listOf("first"), applied)
        hold(false)
        assertEquals(listOf("first", "c"), applied)
        // Nothing kept: letting go again applies nothing more.
        hold(true)
        hold(false)
        assertEquals(listOf("first", "c"), applied)
    }

    @Test
    fun aWidgetWithNothingShownTakesItsFirstUpdateEvenHeld() {
        hold(true)
        offer("first")
        offer("second")
        assertEquals(listOf("first"), applied)
        hold(false)
        assertEquals(listOf("first", "second"), applied)
    }

    @Test
    fun aHeldDefaultViewIsKeptToo() {
        offer("first")
        hold(true)
        offer(null)
        hold(false)
        assertEquals(listOf("first", null), applied)
    }

    @Test
    fun aWidgetStartedHeldInflatesNothingUntilLetGo() {
        hold.startHeld()
        offer("first")
        offer("second")
        assertTrue(applied.isEmpty())
        assertFalse(hold.drawn)
        hold(false)
        assertEquals(listOf("second"), applied)
        // From then on it holds as any widget does.
        hold(true)
        offer("third")
        assertEquals(listOf("second"), applied)
    }

    @Test
    fun aReleasedWidgetDropsWhatItDrewAndGetsItBackWhenLetGo() {
        offer("first")
        // Only a held widget is released.
        assertFalse(hold.release())
        hold(true)
        assertTrue(hold.release())
        assertEquals(listOf("first", BLANK), applied)
        assertFalse(hold.drawn)
        // Released, it takes nothing more until let go, and then the last.
        assertFalse(hold.release())
        hold(false)
        assertEquals(listOf("first", BLANK, "first"), applied)
    }

    @Test
    fun aReleasedWidgetThatHadAnUpdateWaitingGetsTheNewest() {
        offer("first")
        hold(true)
        offer("second")
        hold.release()
        offer("third")
        hold(false)
        assertEquals(listOf("first", BLANK, "third"), applied)
    }

    private companion object {
        const val BLANK = "blank"
    }
}
