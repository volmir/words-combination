package com.example.sostavslova.ui

import com.example.sostavslova.ui.gameKeyboardInput
import androidx.annotation.StringRes
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.MainActivity
import com.example.sostavslova.data.CampaignProgressSlot.NORMAL
import com.example.sostavslova.R
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** Основные сценарии кампании: выбор уровня, ответы, подсказка и возврат. */
@RunWith(AndroidJUnit4::class)
class MainScenariosUiTest {
    private val storage = IsolatedGameStorageRule(NORMAL)
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(storage).around(compose)

    private val container
        get() = storage.container

    @Before
    fun setUp() = runTest {
        container.random = Random(42)
        container.wordRepository.ensureLoaded()
        compose.waitUntil(10_000) { compose.onNodeWithTag("level_card_1").isEnabled() }
        compose.dismissWelcomeIfShown()
    }

    private fun SemanticsNodeInteraction.isEnabled() = runCatching { assertIsEnabled() }.isSuccess

    private fun awaitText(text: String, substring: Boolean = false) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithText(text, substring = substring).performScrollTo().assertIsDisplayed()
    }

    private fun string(@StringRes id: Int, vararg args: Any): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private fun awaitString(@StringRes id: Int, vararg args: Any) =
        awaitText(string(id, *args))

    private fun startLevel() {
        compose.onNodeWithTag("level_card_1").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("game_screen").fetchSemanticsNodes().isNotEmpty() &&
            compose.onAllNodesWithTag("game_submit").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        if (compose.onAllNodesWithText("Новые задания этапа").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Закрыть").performClick()
        }
        compose.onNodeWithText(string(R.string.check_answer)).assertIsEnabled()
    }
    private suspend fun source() = container.campaignRegistry.context(NORMAL.campaignKey).campaign.levels.first().word

    // Обычное «Правильно!» проверяем на слове от четырёх букв.
    // У трёхбуквенного ответа кампании своё сообщение и отдельный сценарий ниже.
    private suspend fun validAnswer(source: String) =
        container.wordRepository.startGame(source).allWords.first { it.length >= 4 }
    // Заведомо отсутствующее в словаре слово для проверки ветки NOT_FOUND.
    private fun unknownAnswer() = "щщщ"

    private suspend fun foundAnswers(source: String): List<String> =
        container.progressRepository.observeCampaignProgress().first().levels[source]?.found.orEmpty()

    private fun answerWord(word: String) {
        compose.gameKeyboardInput().performScrollTo().performTextReplacement(word)
        compose.gameKeyboardInput().performImeAction()
    }

    /**
     * Доступный уровень → ответ → сохранённый счёт.
     */
    @Test
    fun levelAnswerIsSavedAndScoreUpdated() = runTest {
        startLevel()
        val source = source()
        val game = container.wordRepository.startGame(source)
        awaitText("Найденные слова · 0/", substring = true)
        val valid = validAnswer(source)
        assertTrue(valid in game.allWords)

        answerWord(valid)
        awaitString(R.string.correct_answer)
        awaitText("Найденные слова · 1/", substring = true)
        assertEquals(listOf(valid), foundAnswers(source))
    }

    @Test
    fun threeLetterAnswerAndRepeatKeepFeedbackCountAndSavedProgress() = runTest {
        startLevel()
        val source = source()
        val answer = container.wordRepository.startGame(source).allWords.first { it.length == 3 }
        answerWord(answer)
        awaitString(R.string.correct_three_letter_answer, 4, "букв")
        awaitText("Найденные слова · 1/", substring = true)
        compose.gameKeyboardInput().assertTextEquals("").assertIsEnabled()
        assertEquals(listOf(answer), foundAnswers(source))
        val saved = container.progressRepository.observeCampaignProgress().first()
        assertTrue(saved.levels.getValue(source).completedTaskIds.isEmpty())

        answerWord(answer.uppercase())
        awaitText("Вы уже нашли слово $answer")
        awaitText("Найденные слова · 1/", substring = true)
        compose.gameKeyboardInput().assertTextEquals("").assertIsEnabled()
        assertEquals(saved, container.progressRepository.observeCampaignProgress().first())
        compose.onNodeWithTag("game_back").performClick()
        startLevel()
        awaitText("Найденные слова · 1/", substring = true)
        assertEquals(saved, container.progressRepository.observeCampaignProgress().first())
    }

    /**
     * Сценарий 2: Неизвестное слово → «Слово … не распознано словарём»;
     * повтор верного → «Вы уже нашли слово …».
     */
    @Test
    fun scenario2_incorrectWordNotFoundAndRepeatedWordAlreadyFound() = runTest {
        startLevel()
        val source = source()
        val valid = validAnswer(source)
        answerWord(valid)
        awaitString(R.string.correct_answer)

        val unknown = unknownAnswer()
        answerWord(unknown)
        awaitText("Слово «$unknown» не распознано словарём")

        answerWord(valid)
        awaitText("Вы уже нашли слово $valid")
        awaitText("Найденные слова · 1/", substring = true)
        compose.gameKeyboardInput().assertTextEquals("").assertIsEnabled()
        assertEquals(listOf(valid), foundAnswers(source))
    }

    /**
     * Сценарий 3: Подсказка не раскрывает слово (текст подсказки не содержит ни одного из ещё не найденных слов целиком).
     */
    @Test
    fun scenario3_hintDoesNotRevealUnfoundWords() = runTest {
        startLevel()
        val source = source()
        val valid = validAnswer(source)
        answerWord(valid)
        awaitString(R.string.correct_answer)

        val found = foundAnswers(source)
        val allBuildable = container.wordRepository.search(source)?.words ?: emptyList()
        val unrevealedWords = (allBuildable - found).filter { it.length >= 3 }
        assertTrue("Должны быть неотгаданные слова", unrevealedWords.isNotEmpty())

        compose.onNodeWithTag("game_hint_button").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("game_hint_pattern").fetchSemanticsNodes().isNotEmpty()
        }
        val hints = container.progressRepository.observeCampaignProgress().first().levels.getValue(source).hints
        val pattern = requireNotNull(hints.ladder.shown.last().text)
        compose.onNodeWithTag("game_hint_caption")
            .assertTextEquals("Слово из ${pattern.length} ${com.example.sostavslova.core.RussianPlural.form(pattern.length, "буквы", "букв", "букв")} · открыто ${pattern.count { it != '_' }}")
        compose.onNodeWithTag("game_hint_task_change").assertDoesNotExist() // На первом уровне одно задание.
        compose.onNodeWithTag("game_hint_task_dialog").assertDoesNotExist()
        val hintNode = compose.onNodeWithTag("game_hint").performScrollTo()
        hintNode.assertIsDisplayed()

        // Извлекаем отображаемый текст из блока подсказки
        val semantics = hintNode.fetchSemanticsNode()
        val textList = semantics.children.flatMap { child ->
            child.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }
        }.map { it.text } + semantics.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.map { it.text }
        val fullHintText = textList.joinToString(" ").lowercase()

        // Разбиваем подсказку на токены слов
        val hintTokens = fullHintText.split(Regex("[^а-яёa-z0-9]+")).filter { it.isNotBlank() }.toSet()

        // Проверяем, что ни одно из неотгаданных слов целиком не содержится в подсказке как отдельное слово
        for (unrevealed in unrevealedWords) {
            assertFalse(
                "Подсказка не должна содержать неотгаданное слово '$unrevealed' целиком: '$fullHintText'",
                hintTokens.contains(unrevealed)
            )
        }
    }

    @Test
    fun backToMapAndReopenPreservesAnswers() = runTest {
        val source = source()
        val valid = validAnswer(source)
        startLevel(); answerWord(valid); awaitString(R.string.correct_answer)
        compose.onNodeWithText("Завершить игру").assertDoesNotExist()
        compose.onNodeWithTag("game_back").performClick()
        compose.onNodeWithTag("levels_screen").assertIsDisplayed()
        startLevel()
        awaitText("Найденные слова · 1/", substring = true)
        assertEquals(listOf(valid), foundAnswers(source))
    }

    /**
     * Сценарий 5: карта уровней: уровень 2 заблокирован на чистых данных.
     */
    @Test
    fun scenario5_levelsLevel2IsLockedOnCleanData() = runTest {
        compose.onNodeWithTag("app_title").assertTextEquals("Составь слова")
        // Убеждаемся, что данные чистые
        container.progressRepository.clearAll()

        compose.onNodeWithContentDescription("Открыть меню").performClick()
        val campaign = hasTestTag("drawer_campaign_normal15") and hasText("Звёзды 0/49")
        compose.waitUntil(10_000) { compose.onAllNodes(campaign).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(campaign).assertIsSelected().assertTextContains("Обычная (15)")
        compose.onNodeWithTag("drawer_campaign_short10").assertIsNotSelected()
            .assertTextContains("Короткая (10)").assertTextContains("Звёзды 0/28")
        compose.onNodeWithTag("drawer_campaign_long20").assertIsNotSelected()
            .assertTextContains("Длинная (20)").assertTextContains("Звёзды 0/61")
        compose.onNode(hasText("Карта уровней") and hasClickAction()).performClick()

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("level_card_1").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("level_card_1").assertIsEnabled()
        compose.onNodeWithTag("level_card_2").assertIsEnabled()
            .assert(hasContentDescription("Уровень недоступен"))
    }
    @Test
    fun opensEachInstalledCampaignFromTheDrawer() {
        for ((key, title, summary) in listOf(
            Triple("short10", "Короткая", "Звёзд 0 из 28 · пройдено 0 из 10"),
            Triple("normal15", "Обычная", "Звёзд 0 из 49 · пройдено 0 из 15"),
            Triple("long20", "Длинная", "Звёзд 0 из 61 · пройдено 0 из 20"),
            Triple("themes10", "Путешествие по темам", "Звёзд 0 из 10 · пройдено 0 из 10"),
            Triple("trials9", "Девять испытаний", "Звёзд 0 из 9 · пройдено 0 из 9"),
        )) {
            compose.onNodeWithContentDescription("Открыть меню").performClick()
            compose.onNodeWithTag("drawer_campaign_$key").performScrollTo().performClick()
            val progress = hasTestTag("levels_progress") and hasText(summary)
            compose.waitUntil(10_000) { compose.onAllNodes(progress).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("app_campaign_title").assertTextEquals(title)
            compose.onNode(progress).assertIsDisplayed()
            compose.onNodeWithTag("level_card_1").assertIsEnabled()
        }
    }

    @Test fun installedSingleTaskMapsAndGamesShowNoStageOrExtraTask() {
        for ((key, levels, task) in listOf(Triple("themes10", 10, "t6"), Triple("trials9", 9, "t1"))) {
            compose.onNodeWithTag("app_menu").performClick()
            compose.onNodeWithTag("drawer_campaign_$key").performScrollTo().performClick()
            val map = hasTestTag("levels_progress") and hasText("Звёзд 0 из $levels · пройдено 0 из $levels")
            compose.waitUntil(10_000) { compose.onAllNodes(map).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("levels_stage_1").assertDoesNotExist()
            compose.onNodeWithTag("level_card_1").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("level_task_$task").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("level_header").performScrollTo().assertTextEquals("Уровень 1 из $levels")
            compose.onNodeWithTag("game_tasks_summary").assertTextEquals(string(R.string.game_tasks_summary, 0, 1))
            compose.onNodeWithTag("level_task_$task").performScrollTo().assertIsDisplayed()
            if (task == "t6") compose.onNodeWithTag("level_task_t1").assertDoesNotExist()
            compose.onNodeWithContentDescription(string(R.string.back_to_levels)).performClick()
            compose.waitUntil(10_000) { compose.onAllNodes(map).fetchSemanticsNodes().isNotEmpty() }
        }
    }

}
