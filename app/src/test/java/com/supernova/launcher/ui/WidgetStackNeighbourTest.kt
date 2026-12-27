package com.supernova.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetStackNeighbourTest {

    @Test
    fun withoutLoopTheEndsStop() {
        assertEquals(1, stackNeighbour(shown = 0, count = 3, loop = false, direction = 1))
        assertEquals(-1, stackNeighbour(shown = 0, count = 3, loop = false, direction = -1))
        assertEquals(-1, stackNeighbour(shown = 2, count = 3, loop = false, direction = 1))
        assertEquals(1, stackNeighbour(shown = 2, count = 3, loop = false, direction = -1))
    }

    @Test
    fun withLoopTheEndsGoRound() {
        assertEquals(2, stackNeighbour(shown = 0, count = 3, loop = true, direction = -1))
        assertEquals(0, stackNeighbour(shown = 2, count = 3, loop = true, direction = 1))
        assertEquals(1, stackNeighbour(shown = 0, count = 2, loop = true, direction = -1))
        assertEquals(1, stackNeighbour(shown = 0, count = 3, loop = true, direction = 1))
    }

    @Test
    fun aSingleWidgetHasNoNeighbour() {
        assertEquals(-1, stackNeighbour(shown = 0, count = 1, loop = true, direction = 1))
        assertEquals(-1, stackNeighbour(shown = 0, count = 1, loop = false, direction = 1))
    }
}
