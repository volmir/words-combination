package com.example.sostavslova.ui.game

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.R
import com.example.sostavslova.core.*
import com.example.sostavslova.data.CampaignProgressSlot
import com.example.sostavslova.data.InputMode
import com.example.sostavslova.ui.assertTextLayoutFits
import com.example.sostavslova.ui.theme.WordsTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GameAchievementsUiTest {
    @get:Rule val compose = createComposeRule()

    private val level = CampaignLevel(
        number = 1,
        word = "картотека",
        stage = 1,
        requiredStars = 0,
        tasks = emptyList(),
    )
    private val game = GameState("картотека", listOf("кот", "крот", "торт", "рот", "карта"))

    private fun state(
        earned: Set<LevelAchievement> = setOf(LevelAchievement.NO_HINTS),
        visible: Set<LevelAchievement> = setOf(LevelAchievement.NO_HINTS, LevelAchievement.EXPERT),
        input: String = "кот",
        hintPanel: HintPanelModel? = null,
    ) = GameUiState(
        loading = false,
        game = game,
        campaignLevel = CurrentCampaignLevel(level, game),
        totalLevels = 2,
        earnedAchievements = earned,
        visibleAchievements = visible,
        admissibleWordCount = 111,
        campaignIdentity = "words:synthetic",
        input = input,
        inputMode = InputMode.TOUCH,
        hintPanel = hintPanel,
    )

    private fun hintPanel() = HintPanelModel(
        target = HintPanelTask(), options = emptyList(), selectedTaskId = null,
        selectionLocked = false, pattern = null, openedLetters = 0, wordLength = 0,
        ladderComplete = false, cost = 1, remaining = 10)

    @Test fun compactRowShowsCounterProgressAndOpensTheLevelDialog() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent { WordsTheme { GameScreen(state(), {}, {}, {}, {}) } }

        val row = compose.onNodeWithTag("game_achievements")
            .assertIsDisplayed().assertHasClickAction()
            .assertContentDescriptionEquals(context.getString(R.string.level_achievements, 1, 2))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ProgressBarRangeInfo))
            .assertHeightIsAtLeast(48.dp)
        assertTrue(row.fetchSemanticsNode().boundsInRoot.width > 0f)
        compose.onNodeWithTag("game_achievements_compact", useUnmergedTree = true)
            .assertHasNoClickAction()
            .assertTextEquals(context.getString(R.string.level_achievements_compact, 1, 2))
        compose.onNodeWithTag("game_achievements_progress", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(0.5f, 0f..1f)))

        // Нажатие на текст внутри строки принадлежит единственному действию всей строки.
        compose.onNodeWithTag("game_achievements_compact", useUnmergedTree = true)
            .performTouchInput { click() }
        compose.onNodeWithTag("level_achievements_dialog").assertIsDisplayed()
        compose.onNodeWithTag("game_found_share_goal").assertDoesNotExist()
        compose.onAllNodesWithText("До ", substring = true).assertCountEquals(0)
        compose.onNodeWithText(context.getString(R.string.level_achievements_dialog_title, 1)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.achievement_expert)).assertIsDisplayed()
        compose.onNodeWithText("Найти 14 слов из 111").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.achievement_not_earned)).assertExists()
        compose.onNodeWithText(context.getString(R.string.achievement_earned)).assertExists()
        val noHints = compose.onNodeWithTag("level_achievement_1_no_hints", useUnmergedTree = true)
            .assertHasNoClickAction().fetchSemanticsNode()
        val expert = compose.onNodeWithTag("level_achievement_1_expert", useUnmergedTree = true)
            .assertHasNoClickAction().fetchSemanticsNode()
        assertTrue(noHints.boundsInRoot.top < expert.boundsInRoot.top)
        compose.onNodeWithText("Отличник").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.close_dialog)).performClick()
        compose.onNodeWithTag("level_achievements_dialog").assertDoesNotExist()
        compose.onNodeWithTag("game_input_display").assertTextEquals("кот")
    }

    @Test fun progressReflectsZeroSomeAndAllOfTheVisibleAchievements() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val current = mutableStateOf(state(visible = emptySet(), earned = emptySet()))
        compose.setContent { WordsTheme { GameScreen(current.value, {}, {}, {}, {}) } }
        compose.onNodeWithTag("game_achievements").assertDoesNotExist()

        val visible = LevelAchievement.active.toSet()
        for (earned in listOf(0, 3, visible.size)) {
            compose.runOnIdle {
                current.value = current.value.copy(earnedAchievements = visible.take(earned).toSet(),
                    visibleAchievements = visible)
            }
            compose.onNodeWithTag("game_achievements_compact", useUnmergedTree = true)
                .assertTextEquals(context.getString(R.string.level_achievements_compact, earned, visible.size))
            compose.onNodeWithTag("game_achievements_progress", useUnmergedTree = true)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
                    ProgressBarRangeInfo(earned.toFloat() / visible.size, 0f..1f)))
        }
    }

    @Test fun rowSitsAfterHintsAndBeforeFoundWordsWhenLevelIsLoaded() {
        compose.setContent { WordsTheme { GameScreen(state(hintPanel = hintPanel()), {}, {}, {}, {}) } }
        compose.onNodeWithTag("game_hint").performScrollTo().assertIsDisplayed()
        val hint = compose.onNodeWithTag("game_hint").fetchSemanticsNode().boundsInRoot
        val row = compose.onNodeWithTag("game_achievements").fetchSemanticsNode().boundsInRoot
        val found = compose.onNodeWithTag("game_found_words").fetchSemanticsNode().boundsInRoot
        assertTrue("Строка достижений должна быть после подсказок", row.top >= hint.bottom - 1f)
        assertTrue("Строка достижений должна быть до найденных слов", row.bottom <= found.top + 1f)
    }

    @Test fun narrowScreenWithLargeFontKeepsCounterReadableInBothThemes() {
        val dark = mutableStateOf(false)
        compose.setContent {
            val density = LocalDensity.current
            val config = Configuration(LocalConfiguration.current).apply {
                val nightMode = if (dark.value) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
            }
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f),
                LocalConfiguration provides config) {
                WordsTheme {
                    Box(Modifier.width(320.dp)) { GameScreen(state(), {}, {}, {}, {}) }
                }
            }
        }
        for (isDark in listOf(false, true)) {
            compose.runOnIdle { dark.value = isDark }
            compose.onNodeWithTag("game_achievements").performScrollTo().assertIsDisplayed()
            val label = compose.onNodeWithTag("game_achievements_compact", useUnmergedTree = true)
                .assertIsDisplayed().fetchSemanticsNode()
            assertTrue(label.size.width > 0f)
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            label.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult]
                .action?.invoke(layouts)
            assertTrue(layouts.isNotEmpty())
            layouts.forEach { assertTextLayoutFits(it) }
            val screen = compose.onNodeWithTag("game_screen").fetchSemanticsNode().boundsInRoot
            assertTrue(label.boundsInRoot.left >= screen.left - 1f)
            assertTrue(label.boundsInRoot.right <= screen.right + 1f)
            compose.onNodeWithTag("game_achievements_progress", useUnmergedTree = true).assertExists()
        }
    }

    @Test fun blockingDialogClosesTheOpenAchievementsDialog() {
        val current = mutableStateOf(state())
        compose.setContent { WordsTheme { GameScreen(current.value, {}, {}, {}, {}) } }
        compose.onNodeWithTag("game_achievements").performScrollTo().performClick()
        compose.onNodeWithTag("level_achievements_dialog").assertIsDisplayed()
        compose.runOnIdle {
            current.value = current.value.copy(explanations = listOf(TaskType.T1))
        }
        compose.onNodeWithTag("level_achievements_dialog").assertDoesNotExist()
        compose.onNodeWithText("Новые задания этапа").assertIsDisplayed()
    }

    @Test fun levelCompletionClosesAchievementsAndTheyCanBeReopenedAfterStaying() {
        val current = mutableStateOf(state())
        val summary = requireNotNull(LevelCompleteSummary.build(CurrentCampaignLevel(level, game),
            CampaignLevelProgress(), totalLevels = 2, levelPassedNow = true))
        compose.setContent {
            WordsTheme {
                GameScreen(current.value, {}, {}, {}, {}, onCloseLevelComplete = {
                    current.value = current.value.copy(levelComplete = null)
                })
            }
        }
        val progress = compose.onNodeWithTag("game_achievements_progress", useUnmergedTree = true)
        val dialog = compose.onNodeWithTag("level_achievements_dialog")
        compose.onNodeWithTag("game_achievements").performScrollTo()
        progress.performTouchInput { click() }
        dialog.assertIsDisplayed()
        compose.runOnIdle { current.value = current.value.copy(levelComplete = LevelComplete(summary)) }
        dialog.assertDoesNotExist()
        compose.onNodeWithTag("level_complete_stay").performScrollTo().performClick()
        dialog.assertDoesNotExist()
        progress.performTouchInput { click() }
        dialog.assertIsDisplayed()
    }

    @Test fun openingAchievementsCallsTheNoticeBlockerAndChangingLevelOrSlotClosesTheDialog() {
        val current = mutableStateOf(state())
        var blocked = 0
        compose.setContent {
            WordsTheme {
                GameScreen(current.value, {}, {}, {}, {}, onAchievementBlocked = { blocked++ })
            }
        }
        val row = compose.onNodeWithTag("game_achievements")
        val dialog = compose.onNodeWithTag("level_achievements_dialog")
        row.performScrollTo().performClick()
        dialog.assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, blocked)
            current.value = current.value.copy(campaignLevel = CurrentCampaignLevel(level.copy(number = 2), game))
        }
        dialog.assertDoesNotExist()
        row.performClick()
        compose.onNodeWithText("Достижения уровня 2").assertIsDisplayed()
        compose.runOnIdle { current.value = current.value.copy(campaignSlot = CampaignProgressSlot.LONG) }
        dialog.assertDoesNotExist()
    }
}
