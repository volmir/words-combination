package com.example.sostavslova.ui.levels

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.sostavslova.MainActivity
import com.example.sostavslova.R
import com.example.sostavslova.data.CampaignProgressSlot.NORMAL
import com.example.sostavslova.ui.IsolatedGameStorageRule
import com.example.sostavslova.ui.dismissWelcomeIfShown
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LevelsNavigationTest {
    private val storage = IsolatedGameStorageRule(NORMAL)
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(storage).around(compose)
    private val container get() = storage.container

    @Test fun drawerOpensLevelsScrollSurvivesRecreationAndSelectionOpensRealGame() = runTest {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("level_card_1").fetchSemanticsNodes().isNotEmpty() }
        compose.dismissWelcomeIfShown()
        compose.onNodeWithTag("level_card_1").assertIsEnabled()
        compose.onNodeWithTag("level_card_2").assertIsEnabled()
            .assert(hasContentDescription("Уровень недоступен"))
        compose.onNodeWithTag("level_card_2").performClick()
        compose.onNodeWithText("Чтобы открыть этот уровень, выполните все задания на уровне 1.").assertExists()
        compose.onNodeWithTag("game_screen").assertDoesNotExist()
        compose.onNodeWithText("Закрыть").performClick()
        val campaign = container.campaignRegistry.context(NORMAL.campaignKey).campaign
        assertEquals(15, campaign.levels.size)
        compose.onNodeWithTag("levels_grid").performScrollToKey(campaign.levels.last().word)
        compose.onNodeWithTag("level_card_15").assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("level_card_15").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("levels_welcome").assertDoesNotExist()
        compose.onNodeWithTag("level_card_15").assertIsDisplayed()
        compose.onNodeWithTag("levels_grid").performScrollToKey(campaign.levels.first().word)
        compose.onNodeWithTag("level_achievements_1", useUnmergedTree = true)
            .assertHasNoClickAction().performTouchInput { click() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Найденные слова · 0 из", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("level_achievements_dialog").assertDoesNotExist()
        compose.onNodeWithTag("game_screen").assertIsDisplayed()
        val close = compose.activity.getString(R.string.close_dialog)
        if (compose.onAllNodesWithText(close).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText(close).performClick()
        }
        compose.onNodeWithTag("game_achievements").performScrollTo().performClick()
        compose.onNodeWithTag("level_achievements_dialog").assertIsDisplayed()
        Espresso.pressBack()
        compose.onNodeWithTag("level_achievements_dialog").assertDoesNotExist()
        compose.onNodeWithTag("game_achievements").assertIsDisplayed()
        compose.onNodeWithContentDescription("К карте уровней").assertExists()
        repeat(2) {
            compose.onNodeWithTag("game_back").performClick()
            compose.onNodeWithTag("levels_screen").assertIsDisplayed()
            compose.onNodeWithTag("level_card_1").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Найденные слова · 0 из", substring = true).fetchSemanticsNodes().isNotEmpty() }
        }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("levels_screen").assertIsDisplayed()
        compose.onNodeWithTag("levels_welcome").assertDoesNotExist()
        compose.onNodeWithTag("level_card_1").assertIsEnabled()
    }
}
