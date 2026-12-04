package com.example.sostavslova.ui.game

import androidx.datastore.core.DataStore
import com.example.sostavslova.data.jsonstore.Preferences
import com.example.sostavslova.ui.gameKeyboardInput
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.sostavslova.data.jsonstore.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.R
import com.example.sostavslova.core.*
import com.example.sostavslova.data.*
import com.example.sostavslova.ui.stats.StatsScreen
import com.example.sostavslova.ui.stats.StatsUiState
import com.example.sostavslova.ui.stats.statsUiState
import com.example.sostavslova.ui.theme.WordsTheme
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GameSubmissionUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun t6CategoryNamesUseExistingThemesAndIdentifyUnknownKeys() {
        val labels = mapOf(
            "animals" to "Животные",
            "professions" to "Профессии и занятия",
            "food" to "Еда и продукты",
            "body" to "Тело",
            "clothing" to "Одежда и обувь",
            "family" to "Семья и отношения",
            "music" to "Музыка",
            "unknown_category" to "Неизвестная тема",
        )
        val category = mutableStateOf(labels.keys.first())
        compose.setContent { WordsTheme { Text(categoryName(category.value)) } }
        for ((key, label) in labels) {
            compose.runOnIdle { category.value = key }
            compose.onNodeWithText(label).assertExists()
        }
    }

    @Test fun twoLetterAnswersCountOnlyInGeneralStatisticsAndSurviveReload() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "share-goal-${UUID.randomUUID()}").apply { mkdirs() }
        val file = File(directory, "progress.json")
        var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        try {
            var repository = ProgressRepository(PreferenceDataStoreFactory.create(scope = scope) { file })
            val words = WordRepository({ "ар\nре\nкарта\nкрот\nкот\nторт\nрот\nарка\nрак\nкара\nтара\nакт\nток" })
            val levels = LevelsRepository(readCampaign = {
                """{"version":2,"countMinLength":4,
                    "stages":[{"number":1,"firstLevel":1,"lastLevel":2}],
                    "levels":[
                        {"number":1,"word":"картотека","stage":1,"requiredStars":2,
                         "tasks":[{"id":"count-1","type":"T1","n":1},
                                  {"id":"letter-1","type":"T7","letter":"а","n":2}]},
                        {"number":2,"word":"трактор","stage":1,"requiredStars":1,
                         "tasks":[{"id":"count-2","type":"T1","n":1}]}]}"""
            })
            suspend fun openLevel(number: Int): GameViewModel {
                val model = withContext(Dispatchers.Main) {
                    ViewModelProvider(owner, viewModelFactory { initializer {
                        GameViewModel(SavedStateHandle(mapOf("index" to number.toString())),
                            words, levels, repository, RiddlesRepository { error("No riddle task") })
                    } })[number.toString(), GameViewModel::class.java]
                }
                val loaded = withContext(Dispatchers.Default) {
                    withTimeout(10_000) { model.uiState.first { it.canPlay || it.loadError || it.returnLevels } }
                }
                assertTrue("Не удалось открыть уровень $number", loaded.canPlay)
                withContext(Dispatchers.Main) { model.onDismissExplanations() }
                return model
            }

            val levelOne = openLevel(1)
            val active = mutableStateOf(levelOne)
            val stats = mutableStateOf<StatsUiState?>(null)
            compose.setContent {
                WordsTheme {
                    val statistics = stats.value
                    if (statistics != null) {
                        StatsScreen(statistics)
                    } else {
                        val model = active.value
                        key(model) {
                            val state by model.uiState.collectAsState()
                            GameScreen(state, model::onInputChanged, model::onSubmit, {}, {},
                                onNextLevel = model::onNextLevel,
                                onTileTap = model::onTileTap,
                                onToggleInputMode = model::onToggleInputMode,
                                onCloseLevelComplete = model::onCloseLevelComplete)
                        }
                    }
                }
            }
            val goal = compose.onNodeWithTag("game_found_share_goal")
            fun assertGoal(text: String) = goal.performScrollTo().assertIsDisplayed().assertTextEquals(text)
            fun submitCurrentInput(foundCount: Int, message: Int?) {
                compose.onNodeWithTag("game_submit").performScrollTo().performClick()
                compose.waitUntil(10_000) {
                    val state = levelOne.uiState.value
                    !state.busy && state.game?.foundCount == foundCount && state.message?.text == message
                }
            }
            fun submit(word: String, foundCount: Int, message: Int? = R.string.correct_three_letter_answer) {
                compose.gameKeyboardInput().performScrollTo().performTextReplacement(word)
                submitCurrentInput(foundCount, message)
            }

            val initial = levelOne.uiState.value
            assertGoal("До «Знатока»: ещё 2 слова")
            compose.onNodeWithTag("source_word_tile_2").performScrollTo().performClick()
            compose.onNodeWithTag("source_word_tile_3").performScrollTo().performClick()
            compose.onNodeWithTag("game_input_display").assertContentDescriptionEquals("Введено: ар")
            submitCurrentInput(1, R.string.correct_found_only_answer)
            val accepted = context.getString(R.string.correct_found_only_answer)
            compose.onNodeWithText(accepted).performScrollTo().assertIsDisplayed()
            compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
                and (hasText(accepted) or hasAnyDescendant(hasText(accepted)))).assertExists()
            compose.onNodeWithTag("game_found_words_2").performScrollTo().assertIsDisplayed()
            compose.onNode(hasText("ар") and hasAnyAncestor(hasTestTag("game_found_words_2")))
                .assertIsDisplayed()
            compose.onNodeWithTag("game_found_summary").performScrollTo()
                .assertTextEquals("Найденные слова · 1 из 13")
            compose.onNodeWithTag("game_found_counted").performScrollTo()
                .assertTextEquals("Для заданий на число слов и на первую букву: 0 слов (от 4 букв)")
            val afterTouch = levelOne.uiState.value
            assertEquals(initial.taskProgress, afterTouch.taskProgress)
            assertEquals(initial.hintRemaining, afterTouch.hintRemaining)
            assertTrue(afterTouch.campaignLevel?.completedTaskIds.orEmpty().isEmpty())
            assertGoal("До «Знатока»: ещё 2 слова")
            submit("АР", 1, R.string.answer_already_found)
            submit("та", 1, R.string.answer_unknown)
            submit("кот", 2)
            assertGoal("До «Знатока»: ещё 1 слово")
            submit("рот", 3)
            assertGoal("До «Эрудита»: ещё 1 слово")
            submit("рак", 4)
            assertGoal("До «Энциклопедиста»: ещё 1 слово")
            val beforeKeyboard = levelOne.uiState.value
            submit("РЁ", 5, R.string.correct_found_only_answer)
            val afterKeyboard = levelOne.uiState.value
            assertEquals(listOf("ар", "кот", "рот", "рак", "ре"), afterKeyboard.game?.found)
            assertEquals(beforeKeyboard.taskProgress, afterKeyboard.taskProgress)
            assertEquals(initial.hintRemaining, afterKeyboard.hintRemaining)
            assertTrue(afterKeyboard.campaignHints.isEmpty())
            assertTrue(afterKeyboard.campaignLevel?.completedTaskIds.orEmpty().isEmpty())
            assertGoal("До «Энциклопедиста»: ещё 1 слово")
            submit("акт", 6)
            goal.assertDoesNotExist()

            submit("карта", 7, message = null)
            compose.onNodeWithTag("level_complete_stay").performScrollTo().performClick()
            compose.onNodeWithTag("game_next_level_button").performScrollTo().performClick()
            compose.waitUntil(10_000) { levelOne.uiState.value.nextLevelNavigation == 2 }
            val levelTwo = openLevel(2)
            compose.runOnIdle { active.value = levelTwo }
            assertGoal("До «Знатока»: ещё 1 слово")

            withContext(Dispatchers.Main) { owner.viewModelStore.clear() }
            scope.cancel()
            scope.coroutineContext.job.join()
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            repository = ProgressRepository(PreferenceDataStoreFactory.create(scope = scope) { file })
            val restored = openLevel(1)
            compose.runOnIdle { active.value = restored }
            compose.onNodeWithTag("game_found_summary").performScrollTo()
                .assertTextEquals("Найденные слова · 7 из 13")
            compose.onNodeWithTag("level_found_group_2").performScrollTo().performClick()
            compose.onNode(hasText("ре") and hasAnyAncestor(hasTestTag("game_found_words_2")))
                .performScrollTo().assertIsDisplayed()
            assertEquals(listOf("ар", "кот", "рот", "рак", "ре", "акт", "карта"), restored.uiState.value.game?.found)
            assertEquals(initial.hintRemaining + 1, restored.uiState.value.hintRemaining)
            assertTrue(restored.uiState.value.campaignHints.isEmpty())
            goal.assertDoesNotExist()
            val campaign = requireNotNull(levels.getCampaign())
            val restoredStats = statsUiState(campaign, CampaignStatisticsAssembler.prepare(campaign, words.requireIndex()),
                repository.observeCampaignProgress().first())
            compose.runOnIdle { stats.value = restoredStats }
            compose.onNodeWithTag("stats_found_words").assertTextEquals("Всего найдено слов: 7")
            compose.onNodeWithTag("stats_hints_total").assertTextEquals("Использовано подсказок: 0")
        } finally {
            withContext(Dispatchers.Main) { owner.viewModelStore.clear() }
            scope.cancel()
            scope.coroutineContext.job.join()
            directory.deleteRecursively()
        }
    }

    @Test fun exactDictionaryRejectionTravelsThroughRepositoryAndViewModelToAccessibleBanner() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "submission-${UUID.randomUUID()}").apply { mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        try {
            val repository = ProgressRepository(PreferenceDataStoreFactory.create(scope = scope) {
                File(directory, "progress.json")
            })
            val words = WordRepository({ context.assets.open("words.txt").bufferedReader().use { it.readText() } })
            val levels = LevelsRepository(readCampaign = {
                """{"version":2,"countMinLength":4,
                    "stages":[{"number":1,"firstLevel":1,"lastLevel":1}],
                    "levels":[{"number":1,"word":"вегетарианец","stage":1,"requiredStars":1,
                    "tasks":[{"id":"count","type":"T1","n":1}]}]}"""
            })
            val definitions = RiddlesRepository { error("No riddle task") }
            val model = withContext(Dispatchers.Main) {
                ViewModelProvider(owner, viewModelFactory { initializer {
                    GameViewModel(SavedStateHandle(mapOf("index" to "1")), words, levels, repository, definitions)
                } })[GameViewModel::class.java]
            }
            withContext(Dispatchers.Default) { withTimeout(10_000) { model.uiState.first { it.canPlay } } }
            withContext(Dispatchers.Main) { model.onDismissExplanations() }
            val before = repository.observeCampaignProgress().first()
            compose.setContent {
                val state by model.uiState.collectAsState()
                WordsTheme {
                    GameScreen(state, model::onInputChanged, model::onSubmit, {}, {},
                        onToggleInputMode = model::onToggleInputMode)
                }
            }
            val expected = "Слово «бык» есть в словаре, но его нельзя составить из букв этого уровня. Не хватает буквы «Б»: есть 0, нужно 1"
            repeat(2) {
                compose.gameKeyboardInput().performScrollTo().performTextReplacement("бык")
                compose.gameKeyboardInput().performImeAction()
                compose.waitUntil(10_000) { !model.uiState.value.busy && model.uiState.value.message != null }
                compose.onNodeWithText(expected).performScrollTo().assertIsDisplayed()
                compose.onNodeWithText(expected).assert(hasAnyAncestor(hasTestTag("game_feedback")))
                compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
                    and (hasText(expected) or hasAnyDescendant(hasText(expected)))).assertExists()
                // Отказ не стирает набранное слово: его можно исправить без повторного набора.
                compose.gameKeyboardInput().assertIsEnabled().assertTextEquals("бык")
                assertTrue(model.uiState.value.canPlay)
                assertEquals(before, repository.observeCampaignProgress().first())
            }
        } finally {
            withContext(Dispatchers.Main) { owner.viewModelStore.clear() }
            scope.cancel()
            scope.coroutineContext.job.join()
            directory.deleteRecursively()
        }
    }

    @Test fun keyboardSubmitButtonKeepsDraftTypedWhileBusyAgainstLateResult() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "submit-busy-${UUID.randomUUID()}").apply { mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val pause = java.util.concurrent.atomic.AtomicBoolean(false)
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope) {
                File(directory, "progress.json")
            }
            val wrapped = object : DataStore<Preferences> {
                override val data = store.data
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                    val result = store.updateData(transform)
                    if (pause.compareAndSet(true, false)) {
                        entered.complete(Unit)
                        release.await()
                    }
                    return result
                }
            }
            val repository = ProgressRepository(wrapped)
            val words = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
            val levels = LevelsRepository(readCampaign = { miniCampaignJson })
            val model = withContext(Dispatchers.Main) {
                ViewModelProvider(owner, viewModelFactory { initializer {
                    GameViewModel(SavedStateHandle(mapOf("index" to "1")), words, levels, repository,
                        RiddlesRepository { "Синтетическая загадка" })
                } })[GameViewModel::class.java]
            }
            withContext(Dispatchers.Default) { withTimeout(10_000) { model.uiState.first { it.canPlay } } }
            withContext(Dispatchers.Main) { model.onDismissExplanations() }
            compose.setContent {
                val state by model.uiState.collectAsState()
                WordsTheme {
                    GameScreen(state, model::onInputChanged, model::onSubmit, {}, {},
                        onToggleInputMode = model::onToggleInputMode)
                }
            }
            compose.gameKeyboardInput().performScrollTo().performTextReplacement("карта")
            pause.set(true)
            // Отправка именно кнопкой в режиме KEYBOARD, не IME.
            compose.onNodeWithTag("game_submit").performScrollTo().performClick()
            compose.waitUntil(10_000) { model.uiState.value.busy }
            withContext(Dispatchers.Default) { withTimeout(10_000) { entered.await() } }
            // Во время busy поле намеренно редактируемое: новый черновик не блокируется.
            compose.onNodeWithTag("game_input").assertIsEnabled().performTextReplacement("крот")
            assertEquals("крот", model.uiState.value.input)
            release.complete(Unit)
            compose.waitUntil(10_000) {
                !model.uiState.value.busy && model.uiState.value.game?.found == listOf("карта")
            }
            // Поздний результат старой отправки не очищает уже набранный новый черновик.
            assertEquals("крот", model.uiState.value.input)
            assertEquals(listOf("карта"), model.uiState.value.game?.found)
            assertEquals(2, requireNotNull(model.uiState.value.levelComplete).summary.stars)
            compose.onNodeWithTag("level_complete_stay").performScrollTo().performClick()
            compose.onNodeWithTag("game_input").performScrollTo().assertTextEquals("крот")
        } finally {
            release.complete(Unit)
            withContext(Dispatchers.Main) { owner.viewModelStore.clear() }
            scope.cancel()
            scope.coroutineContext.job.join()
            directory.deleteRecursively()
        }
    }

    @Test fun awardNoticeUsesPluralAndKeepsStarsAndOpeningInOneBanner() {
        val game = GameState("блокти", listOf("кот"))
        val initial = GameUiState(loading = false, game = game, statistics = game.statistics(),
            message = GameMessage(R.string.correct_answer))
        val notice = mutableStateOf<GameMessage?>(null)
        compose.setContent {
            WordsTheme { GameScreen(initial, {}, {}, {}, {}, notice = notice.value) }
        }
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        fun show(message: GameMessage, expected: String) {
            compose.runOnIdle { notice.value = message }
            compose.onNodeWithText(expected).performScrollTo().assertIsDisplayed()
        }
        show(requireNotNull(awardMessage(1, false)),
            resources.getQuantityString(R.plurals.stars_received, 1, 1))
        show(requireNotNull(awardMessage(2, false)),
            resources.getQuantityString(R.plurals.stars_received, 2, 2))
        show(requireNotNull(awardMessage(2, true)),
            listOf(resources.getQuantityString(R.plurals.stars_received, 2, 2),
                resources.getString(R.string.game_next_opened)).joinToString("\n"))
        compose.onNodeWithText(resources.getString(R.string.correct_answer)).assertDoesNotExist()
    }

    @Test fun rejectionMessagesKeepCategoriesCountsAndSafeFallback() {
        val game = GameState("блокти", listOf("кот"))
        val index = WordIndex(listOf("кот", "колокол", "блок"))
        val initial = GameUiState(loading = false, game = game, statistics = game.statistics())
        val state = mutableStateOf(initial)
        compose.setContent { WordsTheme { GameScreen(state.value, {}, {}, {}, {}) } }
        fun show(submission: Submission, answer: String, threeLetterCampaignAnswer: Boolean = false) {
            compose.runOnIdle {
                state.value = initial.copy(message = submissionMessage(submission, answer, threeLetterCampaignAnswer))
            }
        }
        fun checkText(text: String) {
            compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        }
        // Составимое слово из точного словаря, исключённое из allWords, не получает зачёт.
        val notCounted = game.submit("блок", index)
        assertEquals(AnswerResult.NOT_COUNTED, notCounted.result)
        show(notCounted, "блок")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        checkText(context.getString(R.string.answer_not_counted, "блок"))
        val missing = game.submit("колокол", index)
        assertEquals(MissingLetter('к', 1, 2), missing.missingLetter)
        show(missing, "колокол")
        checkText("Слово «колокол» есть в словаре, но его нельзя составить из букв этого уровня. Не хватает буквы «К»: есть 1, нужно 2")
        show(missing.copy(probabilistic = true), "колокол")
        checkText("Слово «колокол» нельзя составить из букв этого уровня. Не хватает буквы «К»: есть 1, нужно 2")
        compose.onNodeWithText("есть в словаре", substring = true).assertDoesNotExist()
        show(missing.copy(missingLetter = null), "колокол")
        checkText(context.getString(R.string.answer_letters_missing_error))
        show(game.submit("ыыыыы", index), "ыыыыы")
        checkText(context.getString(R.string.answer_unknown, "ыыыыы"))
        show(game.submit("кот", index), "кот", threeLetterCampaignAnswer = true)
        checkText("Слово записано в найденные. В заданиях на число слов и на первую букву учитываются слова от 4 букв.")
        show(game.submit("кот", index), "кот")
        checkText("Правильно!")
        show(game.submit("кот", index).state.submit("кот", index), "кот")
        checkText(context.getString(R.string.answer_already_found, "кот"))
        show(game.submit("к", index), "к")
        checkText("Введите слово из двух или более букв")
        show(game.submit(game.word, index), game.word)
        checkText(context.getString(R.string.answer_same_as_source))
    }
}
