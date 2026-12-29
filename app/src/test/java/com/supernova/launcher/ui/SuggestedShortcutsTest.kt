package com.supernova.launcher.ui

import com.supernova.launcher.data.LaunchableApp
import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestedShortcutsTest {

    private fun pill(packageName: String, userSerial: Long = 0L) =
        SuggestedShortcuts.Pill("Label", null, packageName, "id", userSerial)

    @Test
    fun `a pill goes with its app, for that profile only`() {
        val kept = pill("com.a")
        val pills = listOf(kept, pill("com.a", userSerial = 10L), pill("com.gone"))
        val apps = listOf(LaunchableApp("com.a", "com.a.Main", "A"), LaunchableApp("com.b", "com.b.Main", "B"))

        assertEquals(listOf(kept), SuggestedShortcuts.stillVisible(pills, apps))
    }
}
