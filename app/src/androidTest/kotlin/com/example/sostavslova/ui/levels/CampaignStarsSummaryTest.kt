package com.example.sostavslova.ui.levels

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.R
import com.example.sostavslova.core.CampaignLevelProgress
import com.example.sostavslova.core.CampaignProgress
import com.example.sostavslova.core.CampaignRules
import com.example.sostavslova.core.CampaignHistory
import com.example.sostavslova.core.CampaignSummary
import com.example.sostavslova.core.HistoricalLevelResult
import com.example.sostavslova.data.CampaignJson
import com.example.sostavslova.data.CampaignVictory
import com.example.sostavslova.ui.theme.WordsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Итог кампании показывается из модели, без зашитых в UI значений. */
@RunWith(AndroidJUnit4::class)
class CampaignStarsSummaryTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun revisedMapShowsHistoricalMasterAndOffersPendingFinale() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val level = HistoricalLevelResult(setOf("old"), 1, passed = true)
        val history = CampaignHistory("old", mapOf("картотека" to level), isMaster = true, finaleReached = true)
        val current = CampaignSummary(stars = 0, maxStars = 2, passedLevels = 0, totalLevels = 1, foundWords = 4)
        val oldFinale = CampaignVictory(current.copy(stars = 1, maxStars = 1, passedLevels = 1), 0)
        val state = androidx.compose.runtime.mutableStateOf(LevelsUiState(
            loading = false, summary = current, levels = listOf(LevelUiState(1, "картотека", 0, true, 2,
                history = level)), finaleReached = true, history = history, migrationFinale = oldFinale,
        ))
        compose.setContent { WordsTheme {
            LevelsScreen(state.value, {}, {}, onCloseMigrationFinale = {
                state.value = state.value.copy(migrationFinale = null)
            })
        } }
        compose.onNodeWithTag("levels_migration_finale").assertExists()
        compose.onNodeWithText(context.getString(R.string.game_finale_stars, 1, 1)).assertExists()
        compose.onNodeWithText(context.getString(R.string.close_dialog)).performClick()
        compose.onNodeWithTag("levels_migration_finale").assertDoesNotExist()
        compose.onNodeWithTag("levels_progress").assertTextEquals(context.getString(R.string.levels_campaign_progress, 0, 2, 0, 1))
        compose.onNodeWithText(context.getString(R.string.campaign_history_master)).assertExists()
    }

    @Test
    fun installedCampaignMasterShowsFortyNineOfFortyNineFromModel() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val campaign = CampaignJson.decode(
            context.assets.open("campaign.json").bufferedReader().use { it.readText() },
        )
        val completed = CampaignProgress(
            levels = campaign.levels.associate { level ->
                level.word to CampaignLevelProgress(completedTaskIds = level.tasks.map { it.id }.toSet())
            },
            highestUnlockedLevel = campaign.levels.size,
            finaleReached = true,
        )
        val summary = CampaignRules.summary(campaign, completed)
        // Число 49 — контракт установленной Обычной; экран получает его из summary.
        assertEquals(49, summary.maxStars)
        assertEquals(summary.maxStars, summary.stars)
        assertTrue(summary.isMaster)

        val state = LevelsUiState(
            loading = false,
            summary = summary,
            stages = campaign.stages,
            levels = campaign.levels.map { level ->
                LevelUiState(level.number, level.word, level.maxStars, unlocked = true,
                    maxStars = level.maxStars, requiredStars = level.requiredStars)
            },
            finaleReached = true,
        )
        compose.setContent { WordsTheme { LevelsScreen(state, {}, {}) } }
        val expected = context.resources.getString(R.string.levels_campaign_progress,
            summary.stars, summary.maxStars, summary.passedLevels, summary.totalLevels)
        compose.onNodeWithTag("levels_progress").assertTextEquals(expected)
        compose.onNodeWithTag("levels_finale_banner").assertTextEquals(context.getString(R.string.levels_master))
    }
}
