package com.supernova.launcher.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateHoldTest {

    private val applied = mutableListOf<String?>()
    private val hold = UpdateHold<String?>()

    private fun offer(update: String?) = hold.offer(update) { applied += it }
    private fun hold(on: Boolean) = hold.hold(on) { applied += it }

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
}
