package com.example.sostavslova.data

import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.BuildConfig
import com.example.sostavslova.core.CampaignTask
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class JsonRiddlesRepositoryTest {
    private val assets get() = InstrumentationRegistry.getInstrumentation().targetContext.assets
    private fun asset() = assets.open("owned_riddles.json").use { it.readBytes() }
    private fun campaign() = CampaignJson.decode(
        assets.open("campaign.json").bufferedReader().use { it.readText() }, BuildConfig.CAMPAIGN_PROFILE,
    )
    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test fun allCampaignTextsAreReadFromAssetOnceAndNormalizeYo() = runTest {
        val bytes = asset()
        val count = AtomicInteger()
        val campaign = campaign()
        val repository = JsonRiddlesRepository({ count.incrementAndGet(); bytes }, { campaign })
        assertEquals(BuildConfig.RIDDLES_SHA256, sha(bytes))
        val expected = JSONObject(bytes.decodeToString()).getJSONObject("riddles")
        val targets = campaign.levels.flatMap { it.tasks.filterIsInstance<CampaignTask.T4>() }
            .flatMap { it.targets }.toSet()
        assertEquals(targets, expected.keys().asSequence().toSet())
        for (word in expected.keys()) {
            assertEquals(expected.getString(word), repository.textFor(word))
            assertEquals(expected.getString(word), repository.textFor(word.uppercase().replace('Е', 'Ё')))
        }
        assertEquals(1, count.get())
    }

    @Test fun corruptionMissingKeysDuplicateFieldsAndWrongLicenseFailClosedEvenWithMatchingSha() = runTest {
        val raw = asset().decodeToString()
        val campaign = campaign()
        val document = Json.parseToJsonElement(raw).jsonObject
        val texts = document.getValue("riddles").jsonObject
        val word = texts.keys.first()
        val unknown = "ложнаяцель"
        fun withTexts(entries: Map<String, JsonElement>) =
            JsonObject(document.toMutableMap().apply {
                this["riddles"] = JsonObject(entries.toSortedMap())
            }.toSortedMap()).toString() + "\n"

        val missing = withTexts(texts - word)
        val extra = withTexts(texts + (unknown to JsonPrimitive("Чужой текст")))
        val empty = withTexts(texts + (word to JsonPrimitive("")))
        val mutations = listOf("{broken", missing, extra, empty, raw.replace("CC0-1.0", "MIT"),
            raw.replace("\"version\":1", "\"version\":true"),
            raw.replace("\"$word\":", "\"$word\":\"duplicate\",\"$word\":"), raw + "\n")
        for (text in mutations) {
            val bytes = text.encodeToByteArray()
            val repository = JsonRiddlesRepository({ bytes }, { campaign }, sha(bytes))
            try { repository.textFor(word); fail("Accepted malformed content") }
            catch (_: IllegalArgumentException) { }
        }
        val changed = withTexts(texts + (word to JsonPrimitive("Синтетическая формулировка"))).encodeToByteArray()
        try { JsonRiddlesRepository({ changed }, { campaign }).textFor(word); fail("Accepted wrong SHA") }
        catch (_: IllegalArgumentException) { }
    }

    @Test fun unknownTargetFailsWithoutCreatingFallbackOrFiles() = runTest {
        try { JsonRiddlesRepository(::asset, ::campaign).textFor("ложнаяцель"); fail("Accepted unknown target") }
        catch (_: IllegalArgumentException) { }
    }
}
