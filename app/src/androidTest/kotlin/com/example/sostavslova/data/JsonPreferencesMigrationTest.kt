package com.example.sostavslova.data

import com.example.sostavslova.data.jsonstore.LegacyPreferencesMigration
import com.example.sostavslova.data.jsonstore.PreferenceDataStoreFactory
import com.example.sostavslova.data.jsonstore.PreferencesSerializer
import com.example.sostavslova.data.jsonstore.longPreferencesKey
import com.example.sostavslova.data.jsonstore.stringPreferencesKey
import com.example.sostavslova.core.CampaignProgress
import com.example.sostavslova.core.TaskType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File

/** Binary fixtures follow AndroidX PreferenceMap's published schema, not a generated protobuf class. */
class JsonPreferencesMigrationTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun oldCampaignAndUnrelatedKeysSurviveOneTimeMigrationWithoutRewritingSource() = runBlocking {
        val directory = temporaryFolder.newFolder()
        val legacy = File(directory, "progress.preferences_pb")
        val output = File(directory, "progress.json")
        val progress = """{"version":2,"paidUnits":4,"levels":{"картотека":{"found":["карта"]}}}"""
        val bytes = message(
            entry("campaignProgressV2", wireString(progress)),
            entry("welcomeStateV1", wireString("DONE")),
            entry("synthetic_legacy_value", wireLong(1234L)),
        )
        legacy.writeBytes(bytes)
        val firstScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val migration = LegacyPreferencesMigration(legacy, true)
            val store = PreferenceDataStoreFactory.create(firstScope, listOf(migration)) { output }
            val repository = ProgressRepository(store, legacyPreferences = migration)
            assertEquals("normal15", repository.observeActiveCampaignKey("short10").first())
            assertNull(store.data.first()[stringPreferencesKey("campaignProgressV2")])
            repository.markCampaignExplanationSeen(TaskType.T1, CampaignProgressSlot.SHORT)
            assertNull(store.data.first()[stringPreferencesKey("campaignProgressV2")])
            assertArrayEquals(bytes, legacy.readBytes())
        } finally {
            firstScope.coroutineContext.job.cancelAndJoin()
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val migration = LegacyPreferencesMigration(legacy, false)
            val store = PreferenceDataStoreFactory.create(scope, listOf(migration)) { output }
            val repository = ProgressRepository(store, legacyPreferences = migration)
            val restored = repository.observeCampaignProgress(CampaignProgressSlot.NORMAL).first()
            assertEquals("normal15", repository.observeActiveCampaignKey("short10").first())
            assertEquals(listOf("карта"), restored.levels.getValue("картотека").found)
            val snapshot = store.data.first()
            assertEquals(progress, snapshot[stringPreferencesKey("campaignProgressV2")])
            assertEquals("DONE", snapshot[stringPreferencesKey("welcomeStateV1")])
            assertEquals(1234L, snapshot[longPreferencesKey("synthetic_legacy_value")])
            assertArrayEquals(bytes, legacy.readBytes())
            assertTrue(output.exists())
            assertEquals(snapshot, output.inputStream().use { PreferencesSerializer.readFrom(it) })
            assertEquals(setOf(TaskType.T1),
                repository.observeCampaignProgress(CampaignProgressSlot.SHORT).first().seenExplanations)
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }

        val restartedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val restarted = PreferenceDataStoreFactory.create(restartedScope) { output }
            assertEquals(progress, restarted.data.first()[stringPreferencesKey("campaignProgressV2")])
            assertArrayEquals(bytes, legacy.readBytes())
        } finally {
            restartedScope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test fun unavailableLegacyFileNeverSilentlyCreatesEmptyNormalProgress() = runBlocking {
        val directory = temporaryFolder.newFolder()
        val legacy = File(directory, "progress.preferences_pb").apply { writeBytes(byteArrayOf(10, 4, 1)) }
        val output = File(directory, "progress.json")
        val before = legacy.readBytes()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val migration = LegacyPreferencesMigration(legacy, true)
            val store = PreferenceDataStoreFactory.create(scope, listOf(migration)) { output }
            val repository = ProgressRepository(store, legacyPreferences = migration)
            assertEquals(CampaignProgress(), repository.observeCampaignProgress(CampaignProgressSlot.LONG).first())
            val pending = output.readBytes()
            assertTrue(legacy.delete())
            assertTrue(runCatching { repository.observeCampaignProgress(CampaignProgressSlot.NORMAL).first() }.isFailure)
            assertArrayEquals(pending, output.readBytes())
            legacy.writeBytes(before)
            assertTrue(runCatching { repository.observeCampaignProgress(CampaignProgressSlot.NORMAL).first() }.isFailure)
            assertArrayEquals(before, legacy.readBytes())
            assertArrayEquals(pending, output.readBytes())
            assertNull(store.data.first()[stringPreferencesKey("campaignProgressV2")])
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    private fun wireString(value: String): ByteArray = message(field(5, value.toByteArray(Charsets.UTF_8)))
    private fun wireLong(value: Long): ByteArray = message(varintField(4, value))

    private fun entry(name: String, value: ByteArray): ByteArray =
        field(1, message(field(1, name.toByteArray(Charsets.UTF_8)), field(2, value)))

    private fun field(number: Int, payload: ByteArray): ByteArray =
        message(varint((number shl 3 or 2).toLong()), varint(payload.size.toLong()), payload)

    private fun varintField(number: Int, value: Long): ByteArray =
        message(varint((number shl 3).toLong()), varint(value))

    private fun varint(number: Long): ByteArray {
        val out = ByteArrayOutputStream()
        var value = number
        while (value and -128L != 0L) {
            out.write(((value and 127L) or 128L).toInt())
            value = value ushr 7
        }
        out.write(value.toInt())
        return out.toByteArray()
    }

    private fun message(vararg parts: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        parts.forEach { write(it) }
    }.toByteArray()
}
