package com.supernova.launcher.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UsageStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + Job())

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `an unreadable usage file starts over empty and takes new counts`() = runBlocking {
        val file = folder.root.resolve("usage.preferences_pb")
        file.writeBytes(ByteArray(64) { 0xFF.toByte() })
        val usage = PreferenceDataStoreFactory.create(
            corruptionHandler = usageCorruptionHandler, scope = scope, produceFile = { file }
        )

        assertTrue(usage.data.first().asMap().isEmpty())
        val counts = setOf("0/com.a/com.a.Main=1")
        usage.edit { it[UsageKeys.launchCounts] = counts }
        assertEquals(counts, usage.data.first()[UsageKeys.launchCounts])
    }
}
