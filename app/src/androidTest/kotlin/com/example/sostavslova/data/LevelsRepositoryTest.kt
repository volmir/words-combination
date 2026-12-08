package com.example.sostavslova.data

import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.core.CampaignValidator
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.ProductionCampaignValidator
import com.example.sostavslova.core.TaskType
import com.example.sostavslova.BuildConfig
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LevelsRepositoryTest {
    private fun sha256(value: ByteArray) = MessageDigest.getInstance("SHA-256").digest(value)
        .joinToString("") { "%02x".format(it) }

    @Test
    fun miniV2IsValidatedAndCachedAcrossConcurrentMainCallers() = runTest {
        val reads = AtomicInteger()
        val repository = LevelsRepository(
            readCampaign = {
                assertNotSame(Looper.getMainLooper().thread, Thread.currentThread())
                reads.incrementAndGet()
                miniCampaignJson
            },
        )
        val batches = withContext(Dispatchers.Main) {
            List(6) { async { repository.getCampaign() } }.awaitAll()
        }
        val campaign = requireNotNull(repository.getCampaign())
        assertEquals(1, reads.get())
        assertTrue(batches.all { it === campaign })
        assertEquals(2, campaign.levels.size)
        assertEquals(4, campaign.countMinLength)
        assertEquals(7, campaign.maxStars)
        assertEquals(sha256(miniCampaignJson.toByteArray()), campaign.contentSha256)
        assertTrue(CampaignValidator.validate(campaign).isEmpty())
        assertEquals(TaskType.entries.take(7).toSet(), campaign.levels.flatMap { it.tasks }.map { it.type }.toSet())
        assertEquals(listOf("рот", "торт"), (campaign.levels.last().tasks.first() as CampaignTask.T6).words)
    }

    @Test
    fun missingV2IsExplicitAndCached() = runTest {
        val reads = AtomicInteger()
        val repository = LevelsRepository(readCampaign = { reads.incrementAndGet(); null })
        repeat(2) { assertNull(repository.getCampaign()) }
        assertEquals(1, reads.get())
    }

    @Test
    fun invalidV2NeverFallsBackAndDoesNotCacheFailure() = runTest {
        val invalid = listOf(
            miniCampaignJson.replace("\"requiredStars\": 2", "\"requiredStars\": 6"),
            miniCampaignJson.replace("\"requiredStars\": 2", "\"requiredStars\": 0"),
            miniCampaignJson.replace("\"T1\"", "\"T99\""),
            miniCampaignJson.dropLast(1),
            miniCampaignJson + " trailing",
            "",
        )
        for (text in invalid) {
            var current = text
            val repository = LevelsRepository(readCampaign = { current })
            try {
                repository.getCampaign()
                fail("Expected invalid v2 to be rejected")
            } catch (_: IllegalArgumentException) {
                // Includes strict JSON decoding and core structural validation failures.
            }
            current = miniCampaignJson
            assertNotNull(repository.getCampaign())
        }
    }

    @Test
    fun unreadableV2PropagatesInsteadOfBecomingAbsent() = runTest {
        val repository = LevelsRepository(readCampaign = { throw IOException("read failure") })
        try {
            repository.getCampaign()
            fail("Expected IO failure")
        } catch (error: IOException) {
            assertEquals("read failure", error.message)
        }
    }

    @Test
    fun expectedCampaignHashRejectsWrongAsset() = runTest {
        val repository = LevelsRepository(
            readCampaign = { miniCampaignJson },
            expectedCampaignSha256 = "0".repeat(64),
        )
        assertTrue(runCatching { repository.getCampaign() }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun loadsInstalledShort15CampaignAndMatchesBuildHash() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }
        fun bytes(name: String) = context.assets.open(name).use { it.readBytes() }
        val repository = LevelsRepository(
            readCampaign = { asset("campaign.json") },
            expectedCampaignSha256 = BuildConfig.CAMPAIGN_SHA256,
            productionProfile = BuildConfig.CAMPAIGN_PROFILE,
        )
        val campaign = requireNotNull(repository.getCampaign())
        assertEquals(15, campaign.levels.size)
        assertEquals(49, campaign.maxStars)
        assertEquals(listOf(3, 2, 3, 2, 3, 2), campaign.stages.map { it.lastLevel - it.firstLevel + 1 })
        assertEquals(TaskType.entries.take(7).toSet(), campaign.levels.flatMap { it.tasks }.map { it.type }.toSet())
        assertEquals(BuildConfig.CAMPAIGN_SHA256, campaign.contentSha256)
        assertEquals(BuildConfig.CAMPAIGN_SHA256, sha256(bytes("campaign.json")))
        assertEquals(BuildConfig.WORDS_SHA256, sha256(bytes("words.txt")))
        assertEquals(BuildConfig.RIDDLES_SHA256, sha256(bytes("owned_riddles.json")))
        val catalogBytes = bytes("campaign_catalog.json")
        assertEquals(BuildConfig.CAMPAIGN_CATALOG_SHA256, sha256(catalogBytes))
        val catalog = JSONObject(catalogBytes.decodeToString())
        val entries = catalog.getJSONArray("campaigns")
        assertEquals(if (entries.length() == 1) "normal15" else "short10", catalog.getString("defaultKey"))
        val normal = (0 until entries.length()).map(entries::getJSONObject).single { it.getString("id") == "normal15" }
        assertEquals(if (entries.length() == 1) "short15-all-stars-v1" else "normal15-all-stars-v1",
            BuildConfig.CAMPAIGN_PROFILE)
        assertEquals(BuildConfig.CAMPAIGN_PROFILE, normal.getString("profile"))
        assertEquals(BuildConfig.CAMPAIGN_SHA256, normal.getJSONObject("campaign").getString("sha256"))
        assertEquals(BuildConfig.RIDDLES_SHA256, normal.getJSONObject("riddles").getString("sha256"))
        assertTrue(campaign.levels.all { it.requiredStars == it.maxStars })
        assertTrue(ProductionCampaignValidator.validate(campaign, BuildConfig.CAMPAIGN_PROFILE).isEmpty())
        val partialCampaign = asset("campaign.json").replaceFirst(
            Regex(""""requiredStars":\s*2"""),
            """"requiredStars":1""",
        )
        assertNotEquals(asset("campaign.json"), partialCampaign)
        val strict = LevelsRepository(
            readCampaign = { partialCampaign },
            productionProfile = BuildConfig.CAMPAIGN_PROFILE,
        )
        assertTrue(runCatching { strict.getCampaign() }.exceptionOrNull() is IllegalArgumentException)
    }
}
