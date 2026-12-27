package com.supernova.launcher.ui

import com.supernova.launcher.ui.WidgetStackRows.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Edit stack's "Needs at least 3 × 2 cells".
class WidgetStackRowsTest {

    private val cell = Size(100, 120)

    @Test
    fun aWidgetThatFitsNeedsNothing() {
        assertNull(WidgetStackRows.cellsNeeded(Size(180, 200), Size(200, 240), cell))
    }

    @Test
    fun aPixelOrTwoShortIsARounding() {
        assertNull(WidgetStackRows.cellsNeeded(Size(202, 240), Size(200, 240), cell))
    }

    @Test
    fun aWidgetTooWideNeedsMoreCellsAcrossAndKeepsTheStacksHeight() {
        assertEquals(Size(3, 2), WidgetStackRows.cellsNeeded(Size(250, 100), Size(200, 240), cell))
    }

    @Test
    fun aWidgetTooTallNeedsMoreCellsDown() {
        assertEquals(Size(2, 3), WidgetStackRows.cellsNeeded(Size(150, 300), Size(200, 240), cell))
    }

    @Test
    fun noSizeYetSaysNothing() {
        assertNull(WidgetStackRows.cellsNeeded(Size(500, 500), Size(0, 0), cell))
        assertNull(WidgetStackRows.cellsNeeded(Size(500, 500), Size(200, 240), Size(0, 0)))
    }
}
