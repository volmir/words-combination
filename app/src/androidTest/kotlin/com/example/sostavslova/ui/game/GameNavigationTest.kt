package com.example.sostavslova.ui.game

import com.example.sostavslova.ui.gameKeyboardInput
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.MainActivity
import com.example.sostavslova.data.CampaignProgressSlot.NORMAL
import com.example.sostavslova.R
import com.example.sostavslova.core.RussianPlural
import com.example.sostavslova.ui.dismissWelcomeIfShown
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.RuleChain
import com.example.sostavslova.ui.IsolatedGameStorageRule

@RunWith(AndroidJUnit4::class)
class GameNavigationTest {
    private val diagnostics = GameRootDiagnostics()
    private val storage = IsolatedGameStorageRule(NORMAL)
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(diagnostics).around(storage).around(compose).around(diagnostics.failure)
    private val container get() = storage.container
    @Before fun setUp() = runTest {
        container.wordRepository.ensureLoaded()
        compose.waitUntil(10_000) { compose.onNodeWithTag("level_card_1").isEnabled() }
        compose.dismissWelcomeIfShown()
    }
    private suspend fun source() = container.campaignRegistry.context(NORMAL.campaignKey).campaign.levels.first().word
    private fun validAnswer(source: String) = if (source == "чемпионство") "нос" else "пар"
    // Заведомо отсутствующее в словаре слово: реальное «пар» даёт отказ по буквам,
    // а не проверяемую здесь ветку «слово не распознано».
    private fun unknownAnswer() = "щщщ"
    private suspend fun foundAnswers(source: String): List<String> =
        container.progressRepository.observeCampaignProgress().first().levels[source]?.found.orEmpty()
    private fun SemanticsNodeInteraction.isEnabled() = runCatching { assertIsEnabled() }.isSuccess
    private fun awaitText(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text, substring = true).performScrollTo().assertIsDisplayed()
    }
    private fun start() {
        compose.onNodeWithTag("level_card_1").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("game_tasks_summary").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        if (compose.onAllNodesWithText("Новые задания этапа").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Закрыть").performClick()
        }
        awaitText("Найденные слова · 0/")
    }
    private fun answer(raw: String) {
        compose.gameKeyboardInput().performScrollTo().performTextReplacement(raw)
        compose.gameKeyboardInput().performImeAction()
    }
    private suspend fun awaitCorrectAnswer(answer: String) {
        if (InstrumentationRegistry.getArguments().getString("g12Trace") == "true") {
            diagnostics.capture("before-feedback")
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val message = if (answer.length == 3) {
            val minimum = container.campaignRegistry.context(NORMAL.campaignKey).campaign.countMinLength
            val letterForm = RussianPlural.form(minimum,
                context.getString(R.string.hint_letter_genitive_one),
                context.getString(R.string.hint_letter_genitive_many),
                context.getString(R.string.hint_letter_genitive_many))
            context.getString(R.string.correct_three_letter_answer, minimum, letterForm)
        } else context.getString(R.string.correct_answer)
        awaitText(message)
    }
    private suspend fun awaitOpenedHint() {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("game_hint_pattern").fetchSemanticsNodes().isNotEmpty() }
    }
    private suspend fun openHint() {
        // Feedback can render before the submission coroutine clears busy.
        compose.waitUntil(10_000) { compose.onNodeWithTag("game_hint_button").isEnabled() }
        compose.onNodeWithTag("game_hint_button").performScrollTo().assertIsEnabled().performClick()
        awaitOpenedHint()
    }
    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    @Test fun unsubmittedAnswerIsDiscardedOnBackAndRecreation() = runTest {
        val source = source()
        start()
        val saved = container.progressRepository.observeCampaignProgress().first()
        compose.gameKeyboardInput().performScrollTo().performTextReplacement("Без отправки")
        back()
        start()
        compose.gameKeyboardInput().performScrollTo().assertTextEquals("")
        compose.gameKeyboardInput().performTextReplacement("Снова без отправки")
        compose.activityRule.scenario.recreate()
        awaitText("Найденные слова · 0/")
        compose.gameKeyboardInput().performScrollTo().assertTextEquals("")
        assertTrue(foundAnswers(source).isEmpty())
        assertEquals(saved, container.progressRepository.observeCampaignProgress().first())
    }

    @Test fun levelAnswersShowLengthTotalsAndNonInteractiveFoundWordsRemainAvailable() = runTest {
        start()
        val source = source()
        val valid = validAnswer(source)
        answer(valid); awaitCorrectAnswer(valid)
        compose.gameKeyboardInput().assertTextEquals("").assertIsFocused()
        assertEquals(listOf(valid), foundAnswers(source))
        awaitText("Найденные слова · 1/")
        answer(valid.uppercase()); awaitText("Вы уже нашли слово $valid")
        // Зачёт и повтор уже найденного очищают поле, отказы — нет.
        compose.gameKeyboardInput().assertTextEquals("")
        answer("пaр"); awaitText("Допустимы только русские буквы, без пробелов и знаков")
        compose.gameKeyboardInput().assertTextEquals("пaр")
        val unknown = unknownAnswer()
        answer(unknown); awaitText("Слово «$unknown» не распознано словарём")
        compose.gameKeyboardInput().assertTextEquals(unknown)
        val total = container.wordRepository.startGame(source).statistics().rows
            .single { it.length == valid.length }.total
        compose.onNodeWithTag("level_found_group_${valid.length}").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Раскрыта"))
            .assertTextContains("1/$total")
        compose.onNodeWithText(valid).performScrollTo().assertIsDisplayed().assertHasNoClickAction()
        compose.onNodeWithText(valid).performTouchInput { click() }
        compose.onNodeWithText("Значение слова").assertDoesNotExist()
        compose.onNodeWithTag("game_screen").assertExists()
        assertEquals(listOf(valid), foundAnswers(source))
        val group = compose.onNodeWithTag("level_found_group_${valid.length}")
        group.performScrollTo()
        val toggle = requireNotNull(group.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.runOnIdle {
            repeat(3) { toggle() }
            compose.activity.onBackPressedDispatcher.onBackPressed()
        }
        compose.onNodeWithTag("level_card_1").performClick()
        awaitText("Найденные слова · 1/")
        val collapsed = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Свёрнута")
        group.performScrollTo().assert(collapsed)
        compose.onNodeWithTag("game_found_words_${valid.length}").assertDoesNotExist()
        compose.activityRule.scenario.recreate()
        awaitText("Найденные слова · 1/")
        group.performScrollTo().assert(collapsed).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("game_found_words_${valid.length}").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf(valid), foundAnswers(source))
    }

    @Test fun earnedCardSurvivesRecreationAndOpensStatisticsWithoutRepeatingOnReturn() = runTest {
        val source = source()
        val answer = container.wordRepository.startGame(source).allWords.first { it.length == 7 }
        start()
        val used = mutableSetOf<Int>()
        answer.forEach { letter ->
            val index = source.indices.first { it !in used && source[it] == letter }
            used += index
            compose.onNodeWithTag("source_word_tile_${index + 1}").performScrollTo().performClick()
        }
        compose.onNodeWithTag("game_submit").performScrollTo().performClick()
        awaitCorrectAnswer(answer)
        compose.onNodeWithTag("game_tasks_summary").performScrollTo()
        val card = compose.onNodeWithTag("game_achievement_card")
        compose.waitUntil(5_000) { card.isDisplayed() }
        compose.activityRule.scenario.recreate()
        compose.waitUntil(5_000) { card.isDisplayed() }
        val saved = container.progressRepository.observeCampaignProgress().first()
        compose.onNodeWithTag("game_achievement_statistics").performClick()
        compose.waitUntil(5_000) { compose.onNodeWithTag("stats_title").isDisplayed() }
        assertEquals(listOf(answer), foundAnswers(source))
        card.assertDoesNotExist()
        back()
        compose.onNodeWithTag("game_tasks_summary").performScrollTo().assertIsDisplayed()
        card.assertDoesNotExist()
        assertEquals(saved, container.progressRepository.observeCampaignProgress().first())
    }

    @Test fun hintAndBackKeepSavedAnswers() = runTest {
        val source = source()
        val valid = validAnswer(source)
        start(); answer(valid); awaitCorrectAnswer(valid)
        openHint()
        compose.onNodeWithTag("game_hint").performScrollTo().assertIsDisplayed()
        back()
        compose.onNodeWithTag("levels_screen").assertExists()
        assertEquals(listOf(valid), foundAnswers(source))
    }

    @Test fun recreationAndBackKeepAnswersAndDiscardDraft() = runTest {
        val source = source()
        val valid = validAnswer(source)
        start(); answer(valid); awaitCorrectAnswer(valid)
        openHint()
        val saved = container.progressRepository.observeCampaignProgress().first()
        compose.gameKeyboardInput().performScrollTo().performTextReplacement("ЧеРнОвИк")
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Найденные слова · 1/", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.gameKeyboardInput().performScrollTo().assertTextEquals("")
        assertEquals(saved, container.progressRepository.observeCampaignProgress().first())
        compose.gameKeyboardInput().performTextReplacement("После пересоздания")
        back()
        compose.onNodeWithTag("level_card_1").performClick()
        awaitText("Найденные слова · 1/")
        compose.gameKeyboardInput().performScrollTo().assertTextEquals("")
        awaitOpenedHint()
        assertEquals(listOf(valid), foundAnswers(source))
        assertEquals(saved, container.progressRepository.observeCampaignProgress().first())
        val total = container.wordRepository.startGame(source).statistics().rows
            .single { it.length == valid.length }.total
        compose.onNodeWithTag("level_found_group_${valid.length}").performScrollTo()
            .assertTextContains("1/$total")
        compose.onNodeWithText(valid).performScrollTo().assertIsDisplayed()
        container.campaignRegistry.context(NORMAL.campaignKey).campaign?.levels?.first()?.let { level ->
            val saved = container.progressRepository.observeCampaignProgress().first().levels[source]
            val completed = level.tasks.count { it.id in saved?.completedTaskIds.orEmpty() }
            compose.onNodeWithTag("game_tasks_summary").performScrollTo()
                .assertTextEquals("Задания · $completed из ${level.tasks.size}")
            level.tasks.forEach { task ->
                compose.onNodeWithTag("level_task_${task.type.name.lowercase()}").assertExists()
            }
        }
        val beforeReturn = container.progressRepository.observeCampaignProgress().first()
        compose.gameKeyboardInput().performScrollTo().performTextReplacement("Перед выходом")
        compose.onNodeWithTag("game_back").performClick()
        compose.onNodeWithTag("level_card_1").performClick()
        awaitText("Найденные слова · 1/")
        compose.gameKeyboardInput().performScrollTo().assertTextEquals("")
        awaitOpenedHint()
        assertEquals(beforeReturn, container.progressRepository.observeCampaignProgress().first())
    }

    @Test fun mapRecreationDiscardsDraftsWithoutTransferringThemBetweenLevels() = runTest {
        val campaign = container.campaignRegistry.context(NORMAL.campaignKey).campaign
        com.example.sostavslova.core.TaskType.entries.forEach {
            container.progressRepository.markCampaignExplanationSeen(it)
        }
        val index = container.wordRepository.requireIndex()
        for (word in container.wordRepository.startGame(campaign.levels.first().word).allWords) {
            container.progressRepository.submitCampaignAnswerWithTransitions(campaign, 1, word, index)
        }
        compose.waitUntil(10_000) { compose.onNodeWithTag("level_card_2").isEnabled() }
        for ((number, draft) in listOf(1 to "Первый черновик", 2 to "Второй черновик")) {
            compose.onNodeWithTag("level_card_$number").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("game_submit").fetchSemanticsNodes().isNotEmpty() }
            compose.gameKeyboardInput().performScrollTo().assertTextEquals("")
                .performTextReplacement(draft)
            compose.onNodeWithTag("game_back").performClick()
        }
        val saved = container.progressRepository.observeCampaignProgress().first()
        val first = campaign.levels.first()
        assertTrue(saved.levels[first.word]?.completedTaskIds.orEmpty().size >= first.requiredStars)
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("level_card_1").fetchSemanticsNodes().isNotEmpty() }
        for (number in listOf(1, 2)) {
            compose.onNodeWithTag("level_card_$number").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("game_submit").fetchSemanticsNodes().isNotEmpty() }
            compose.gameKeyboardInput().performScrollTo().assertTextEquals("")
            back()
        }
        assertEquals(saved, container.progressRepository.observeCampaignProgress().first())
    }

    @Test fun repeatedResumeKeepsSessionAndRecreationDiscardsDraft() = runTest {
        val source = source()
        val valid = validAnswer(source)
        start(); answer(valid); awaitCorrectAnswer(valid)
        openHint()
        fun hintText() = compose.onAllNodes(hasAnyAncestor(hasTestTag("game_hint")), useUnmergedTree = true)
            .fetchSemanticsNodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
        val hint = hintText()
        compose.gameKeyboardInput().performScrollTo().performTextReplacement("ЧеРнОвИк")
        val saved = foundAnswers(source)
        repeat(3) {
            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            compose.gameKeyboardInput().performScrollTo().assertTextEquals("ЧеРнОвИк")
            assertEquals(hint, hintText())
        }
        compose.activityRule.scenario.recreate()
        awaitOpenedHint()
        compose.gameKeyboardInput().performScrollTo().assertTextEquals("")
        assertEquals(hint, hintText())
        assertEquals(saved, foundAnswers(source))
    }
}
