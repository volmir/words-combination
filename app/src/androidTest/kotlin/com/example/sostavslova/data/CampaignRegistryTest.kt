package com.example.sostavslova.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap

@RunWith(AndroidJUnit4::class)
class CampaignRegistryTest {
    @Test
    fun contextsCacheTheirOwnAssetsAndShareDictionaryAndMetadata() = runTest {
        val fixtures = Fixtures()
        val registry = fixtures.registry()
        val catalog = registry.catalog()
        assertEquals(listOf("short10", "normal15", "long20", "themes10", "trials9"), catalog.descriptors.map { it.key })
        assertEquals("short10", catalog.defaultKey)
        assertSame(catalog, registry.catalog())

        val (short, long, shortAgain, normal) = listOf("short10", "long20", "short10", "normal15")
            .map { key -> async { registry.context(key) } }
            .awaitAll()
        assertSame(short, shortAgain)
        assertSame(short, registry.defaultContext())
        for ((context, levels) in listOf(short to 10, normal to 15, long to 20,
            registry.context("themes10") to 10, registry.context("trials9") to 9)) {
            val descriptor = context.descriptor
            assertEquals(levels, context.campaign.levels.size)
            assertEquals(descriptor.campaign.sha256, context.campaign.contentSha256)
            assertEquals("Загадка ${descriptor.key}", context.riddlesRepository.textFor("КОТ"))
            assertEquals(1, fixtures.reads[descriptor.campaign.path])
            assertEquals(1, fixtures.reads[descriptor.riddles.path])
            assertSame(fixtures.words, context.wordRepository)
            assertSame(short.wordRepository.requireIndex(), context.wordRepository.requireIndex())
            assertEquals(false, context.wordRepository.hintWordData(listOf("кот")).getValue("кот").familiar)
        }
        failsWith<IllegalArgumentException>("Missing approved riddle") { short.riddlesRepository.textFor("бак") }
        failsWith<IllegalArgumentException>("Missing approved riddle") { long.riddlesRepository.textFor("бар") }
        assertEquals(1, fixtures.reads[CampaignCatalog.ASSET_PATH])
        assertEquals(1, fixtures.reads["words.txt"])
        assertEquals(1, fixtures.reads["word_familiarity.txt"])
    }

    @Test
    fun catalogRejectsIntegrityAndContractErrors() = runTest {
        val fixtures = Fixtures()
        failsWith<IllegalArgumentException>("Campaign catalog SHA mismatch") {
            fixtures.registry(expectedSha = "0".repeat(64)).catalog()
        }
        failsWith<FileNotFoundException>(CampaignCatalog.ASSET_PATH) {
            fixtures.registry().also { fixtures.assets.remove(CampaignCatalog.ASSET_PATH) }.catalog()
        }
        val catalog = fixtures.catalogJson()
        failsWith<IllegalArgumentException>("Noncanonical campaign catalog JSON") {
            fixtures.registry(" $catalog").catalog()
        }
        failsWith<IllegalArgumentException>("Invalid campaign catalog default") {
            fixtures.registry(catalog.replace("\"defaultKey\":\"short10\"", "\"defaultKey\":\"normal15\"")).catalog()
        }
        val historical = fixtures.catalogJson(listOf("normal15"))
        assertEquals("normal15", fixtures.registry(historical).catalog().defaultKey)
        failsWith<IllegalArgumentException>("Invalid campaign catalog default") {
            fixtures.registry(historical.replace("\"defaultKey\":\"normal15\"", "\"defaultKey\":\"short10\"")).catalog()
        }
        val duplicate = fixtures.catalogJson(listOf("short10", "normal15", "short10"))
        failsWith<IllegalArgumentException>("Duplicate campaign key") { fixtures.registry(duplicate).catalog() }
        failsWith<IllegalArgumentException>("Unsupported installed campaign keys") {
            fixtures.registry(fixtures.catalogJson(listOf("short10", "long20"))).catalog()
        }
        failsWith<IllegalArgumentException>("Unsupported installed campaign keys") {
            fixtures.registry(catalog.replace("\"id\":\"long20\"", "\"id\":\"other\"")).catalog()
        }
        failsWith<IllegalArgumentException>("Invalid profile for short10") {
            fixtures.registry(catalog.replace("short10-all-stars-v1", "normal15-all-stars-v1")).catalog()
        }
        failsWith<IllegalArgumentException>("Invalid asset paths for short10") {
            fixtures.registry(catalog.replace("campaign_short10.json", "../campaign.json")).catalog()
        }
        failsWith<IllegalArgumentException>("Invalid title key for short10") {
            fixtures.registry(catalog.replace("campaign_short10\"", "campaign_normal15\"")).catalog()
        }
    }

    @Test
    fun contentErrorsFailExplicitlyAndCanBeRetried() = runTest {
        val fixtures = Fixtures()
        val registry = fixtures.registry()
        val campaignPath = "campaign_short10.json"
        val riddlesPath = "owned_riddles_short10.json"
        val campaign = fixtures.assets.getValue(campaignPath)
        val riddles = fixtures.assets.getValue(riddlesPath)

        fixtures.assets.remove(campaignPath)
        failsWith<FileNotFoundException>(campaignPath) { registry.context("short10") }
        fixtures.assets[campaignPath] = "{}".toByteArray()
        failsWith<IllegalArgumentException>("Campaign asset SHA mismatch") { registry.context("short10") }
        fixtures.assets[campaignPath] = campaign
        fixtures.assets.remove(riddlesPath)
        failsWith<FileNotFoundException>(riddlesPath) { registry.context("short10") }
        fixtures.assets[riddlesPath] = "{}".toByteArray()
        failsWith<IllegalArgumentException>("Riddle asset SHA mismatch") { registry.context("short10") }
        fixtures.assets[riddlesPath] = riddles

        assertEquals("Загадка short10", registry.defaultContext().riddlesRepository.textFor("кот"))
        assertEquals("Загадка normal15", registry.context("normal15").riddlesRepository.textFor("кот"))
    }

    @Test
    fun validHashesDoNotHideWrongRiddleSetProfileOrCounts() = runTest {
        val fixtures = Fixtures()
        val originalRiddles = fixtures.assets.getValue("owned_riddles_short10.json")
        fixtures.assets["owned_riddles_short10.json"] = fixtures.assets.getValue("owned_riddles_long20.json")
        failsWith<IllegalArgumentException>("Riddle targets differ from the campaign") {
            fixtures.registry().context("short10")
        }
        fixtures.assets["owned_riddles_short10.json"] = originalRiddles
        val catalog = fixtures.catalogJson()
        failsWith<IllegalArgumentException>("Riddle count differs from the catalog") {
            fixtures.registry(catalog.replaceFirst("\"count\":2", "\"count\":3")).context("short10")
        }
        failsWith<IllegalArgumentException>("Campaign content counts differ from the catalog") {
            fixtures.registry(catalog.replaceFirst("\"max_stars\":11", "\"max_stars\":12")).context("short10")
        }
        fixtures.assets["campaign_short10.json"] = fixtures.assets.getValue("campaign.json")
        failsWith<IllegalArgumentException>("Expected 10 levels") { fixtures.registry().context("short10") }
    }

    private inline fun <reified T : Throwable> failsWith(message: String, block: () -> Unit) {
        val error = runCatching(block).exceptionOrNull()
        assertTrue("Expected ${T::class.java.simpleName}, got $error", error is T)
        assertTrue("Expected '$message' in $error", error?.message.orEmpty().contains(message))
    }

    internal class Fixtures(historical: Boolean = false) {
        private data class Content(
            val key: String,
            val levelCount: Int,
            val marker: Char,
            val secondTarget: String,
        ) {
            private val suffix = if (key == "normal15") "" else "_$key"
            val campaignPath = "campaign$suffix.json"
            val riddlesPath = "owned_riddles$suffix.json"

            fun campaignJson(historical: Boolean): String {
                val stageRanges = if (historical) {
                    listOf(1..3, 4..5, 6..8, 9..10, 11..13, 14..15)
                } else emptyList()
                val stages = stageRanges.mapIndexed { i, range ->
                    """{"number":${i + 1},"firstLevel":${range.first},"lastLevel":${range.last},"titleKey":"stage_warmup"}"""
                }.joinToString(",")
                val levels = (1..levelCount).joinToString(",") { n ->
                    val tasks = if (n == 2) """,{"id":"r$n","type":"T4","targets":["кот","$secondTarget"]}""" else ""
                    val source = "котбаркас$marker" + "абвгдежзийклмнопрсту"[n - 1]
                    """{"number":$n,"word":"$source","requiredStars":${if (n == 2) 2 else 1},"initialHintBudget":3,"tasks":[{"id":"t$n","type":"T1","n":1}$tasks]}"""
                }
                return """{"version":2,"countMinLength":4,"stages":[$stages],"levels":[$levels]}"""
            }

            fun riddlesJson(): String {
                val entries = sortedMapOf("кот" to "Загадка $key", secondTarget to "Вторая загадка $key")
                    .entries.joinToString(",") { (word, text) -> """"$word":"$text"""" }
                return """{"license":"CC0-1.0","riddles":{$entries},"schema":"owned-riddles","version":1}""" + "\n"
            }
        }

        private val campaignFixtures = listOf(
            Content("short10", 10, 'г', "бар"),
            Content("normal15", 15, 'д', "рак"),
            Content("long20", 20, 'ж', "бак"),
            Content("themes10", 10, 'з', "бар"),
            Content("trials9", 9, 'и', "рак"),
        ).associateBy { it.key }
        val assets = ConcurrentHashMap<String, ByteArray>().apply {
            for (entry in campaignFixtures.values) {
                put(entry.campaignPath, entry.campaignJson(historical && entry.key == "normal15").toByteArray())
                put(entry.riddlesPath, entry.riddlesJson().toByteArray())
            }
            put("words.txt", "бак\nбар\nкот\nрак\n".toByteArray())
            put("word_familiarity.txt", "3\n2\n1\n0\n".toByteArray())
        }
        val reads = ConcurrentHashMap<String, Int>()
        val words = WordRepository(
            readWords = { read("words.txt").decodeToString() },
            readFamiliarity = { read("word_familiarity.txt").decodeToString() },
        )

        private fun read(path: String): ByteArray {
            reads.merge(path, 1, Int::plus)
            return assets[path] ?: throw FileNotFoundException(path)
        }

        fun catalogJson(keys: List<String> = campaignFixtures.keys.toList()): String {
            val single = keys == listOf("normal15")
            val defaultKey = if (single) "normal15" else "short10"
            val rows = keys.joinToString(",") { key ->
                val item = campaignFixtures.getValue(key)
                val campaignSha = sha256(assets.getValue(item.campaignPath))
                val riddleSha = sha256(assets.getValue(item.riddlesPath))
                val profile = if (single) "short15-all-stars-v1" else "$key-all-stars-v1"
                """{"campaign":{"path":"${item.campaignPath}","sha256":"$campaignSha"},"id":"$key","levels":${item.levelCount},"max_stars":${item.levelCount + 1},"profile":"$profile","riddles":{"count":2,"path":"${item.riddlesPath}","sha256":"$riddleSha"},"title_key":"campaign_$key"}"""
            }
            return """{"campaigns":[$rows],"defaultKey":"$defaultKey","version":1}""" + "\n"
        }

        fun registry(json: String = catalogJson(), expectedSha: String = sha256(json.toByteArray())): CampaignRegistry {
            assets[CampaignCatalog.ASSET_PATH] = json.toByteArray()
            return CampaignRegistry(::read, expectedSha, words)
        }
    }
}
