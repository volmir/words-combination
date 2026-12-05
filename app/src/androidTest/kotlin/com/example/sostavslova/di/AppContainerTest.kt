package com.example.sostavslova.di

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.WordsApplication
import com.example.sostavslova.BuildConfig
import com.example.sostavslova.data.CampaignProgressSlot
import com.example.sostavslova.data.LoadState
import com.example.sostavslova.data.miniCampaignJson
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppContainerTest {
    @Test
    fun miniCampaignCanBeInjectedThroughContainer() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val container = AppContainer(context, readCampaign = { miniCampaignJson })
        try {
            val campaign = requireNotNull(container.levelsRepository.getCampaign())
            assertEquals(2, campaign.levels.size)
            assertSame(campaign, container.levelsRepository.getCampaign())
        } finally {
            container.applicationScope.cancel()
        }
    }

    @Test
    fun corruptInjectedCampaignIsNotHiddenByLegacyAssets() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (text in listOf("{", miniCampaignJson.replace("\"T1\"", "\"UNKNOWN\""),
            miniCampaignJson.replace("\"requiredStars\": 2", "\"requiredStars\": 6"))) {
            val container = AppContainer(context, readCampaign = { text })
            try {
                try {
                    container.levelsRepository.getCampaign()
                    fail("Expected invalid campaign")
                } catch (_: IllegalArgumentException) {
                    // Presence of valid v1 assets must not hide broken v2.
                }
            } finally {
                container.applicationScope.cancel()
            }
        }
    }

    @Test
    fun applicationOwnsOneContainerAndOneRepositoryOfEachKind() = runTest {
        val application = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as WordsApplication
        assertEquals("io.github.volmir.wordscombination", application.packageName)
        val container = application.container
        assertSame(container, application.container)
        assertSame(container.wordRepository, application.container.wordRepository)
        assertSame(container.levelsRepository, application.container.levelsRepository)
        assertSame(container.riddlesRepository, application.container.riddlesRepository)
        assertSame(container.progressRepository, application.container.progressRepository)
        val campaign = requireNotNull(container.levelsRepository.getCampaign())
        assertEquals(15, campaign.levels.size)
        assertEquals(52, campaign.maxStars)
        assertEquals(BuildConfig.CAMPAIGN_SHA256, campaign.contentSha256)
        val catalog = container.campaignRegistry.catalog()
        val campaignContext = container.campaignRegistry.defaultContext()
        assertEquals("normal15", catalog.defaultKey)
        assertEquals(CampaignProgressSlot.NORMAL, campaignContext.progressSlot)
        assertSame(campaign, campaignContext.campaign)
        assertSame(container.wordRepository, campaignContext.wordRepository)
        assertEquals(
            campaignContext.riddlesRepository.textFor("бумага"),
            container.riddlesRepository.textFor("бумага"),
        )
        if (BuildConfig.CAMPAIGN_PROFILE == "short15-all-stars-v1") {
            assertEquals(listOf("normal15"), catalog.descriptors.map { it.key })
            val error = runCatching { container.campaignRegistry.context("short10") }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException && error.message.orEmpty().contains("not installed"))
        }
        container.wordRepository.ensureLoaded()
        assertTrue((container.wordRepository.state.value as LoadState.Ready).wordCount > 0)
    }
}
