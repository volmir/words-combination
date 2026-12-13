package com.example.sostavslova.ui.game

import androidx.datastore.core.DataStore
import com.example.sostavslova.data.jsonstore.PreferenceDataStoreFactory
import com.example.sostavslova.data.jsonstore.Preferences
import com.example.sostavslova.data.jsonstore.edit
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.R
import com.example.sostavslova.core.AchievementRules
import com.example.sostavslova.core.AnswerResult
import com.example.sostavslova.core.Campaign
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.core.CampaignIdentity
import com.example.sostavslova.core.CampaignStatisticsAssembler
import com.example.sostavslova.data.*
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlin.time.TimeSource
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GameViewModelTest {
    private lateinit var directory: File
    private lateinit var scope: CoroutineScope
    private lateinit var store: DataStore<Preferences>
    private lateinit var progress: ProgressRepository
    private val owners = mutableListOf<ViewModelStoreOwner>()
    private val words = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
    private var route = "1"
    private val levels = LevelsRepository(readCampaign = { miniCampaignJson })
    private val noDefinitions = RiddlesRepository { "Синтетическое существо для проверки подсказок." }

    @Before fun setUp() {
        directory = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "game-test-${UUID.randomUUID()}").apply { mkdirs() }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        store = PreferenceDataStoreFactory.create(scope = scope) { File(directory, "progress.json") }
        progress = ProgressRepository(store)
    }

    @After fun tearDown() = runTest {
        withContext(Dispatchers.Main) { owners.forEach { it.viewModelStore.clear() } }
        scope.cancel(); scope.coroutineContext.job.join()
        directory.deleteRecursively()
    }

    private suspend fun model(handle: SavedStateHandle = SavedStateHandle(mapOf("index" to route)),
        repository: ProgressRepository = progress, meanings: RiddlesRepository = noDefinitions,
        wordRepository: WordRepository = words, levelRepository: LevelsRepository = levels,
        retainedOwner: ViewModelStoreOwner? = null, shuffleSeed: () -> Long = { 17L },
        achievementClock: TimeSource = TimeSource.Monotonic): GameViewModel = withContext(Dispatchers.Main) {
        val owner = retainedOwner ?: object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        if (owner !in owners) owners.add(owner)
        ViewModelProvider(owner, viewModelFactory { initializer {
            GameViewModel(handle, wordRepository, levelRepository, repository, meanings, shuffleSeed = shuffleSeed,
                achievementClock = achievementClock)
        } })[GameViewModel::class.java]
    }

    private suspend fun GameViewModel.await(predicate: (GameUiState) -> Boolean): GameUiState =
        withContext(Dispatchers.Default) { withTimeout(10_000) { uiState.first(predicate) } }
    private suspend fun GameViewModel.ready() = await { it.canPlay }
    private suspend fun GameViewModel.answer(raw: String): GameUiState {
        withContext(Dispatchers.Main) { onInputChanged(raw); onSubmit() }
        return await { !it.busy }
    }
    private suspend fun GameViewModel.event() = withContext(Dispatchers.Default) {
        withTimeout(10_000) { events.first() }
    }
    private fun assertStarEvent(message: GameMessage, count: Int) {
        assertEquals(awardMessage(count, false), message)
    }

    @Test fun levelCompleteIsRetainedUntilDismissedAndDoesNotRepeatOrDuplicateBanner() = runTest {
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val model = model(retainedOwner = owner)
        model.ready()
        val completed = model.answer("карта")
        val event = requireNotNull(completed.levelComplete)
        assertEquals(1, event.summary.levelNumber)
        assertEquals(2, event.summary.stars)
        assertTrue(LevelAchievement.NO_HINTS in event.summary.newAchievements)
        assertFalse(completed.canPlay)
        assertNull(completed.achievementNotice)
        assertNull(completed.message)
        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(200) { model.events.first() } })
        // Тот же ViewModelStore, как при повороте Activity.
        assertSame(model, model(retainedOwner = owner))
        withContext(Dispatchers.Main) { repeat(3) { model.onGameOpened() } }
        assertEquals(event, model.uiState.value.levelComplete)
        withContext(Dispatchers.Main) { model.onCloseLevelComplete(false) }
        assertTrue(model.ready().canPlay)
        assertNull(model.uiState.value.levelComplete)
        assertNull(model.answer("КАРТА").levelComplete)
        assertNull(model.answer("крот").levelComplete)
        assertNull(model().ready().levelComplete)
    }

    @Test fun levelCompleteNextNavigatesToCommittedNextLevelOnlyOnce() = runTest {
        val model = model()
        model.ready()
        assertNotNull(model.answer("карта").levelComplete)
        withContext(Dispatchers.Main) { repeat(3) { model.onCloseLevelComplete(true) } }
        val state = model.await { it.nextLevelNavigation != null }
        assertEquals(2, state.nextLevelNavigation)
        assertNull(state.levelComplete)
        assertEquals(2, model(SavedStateHandle(mapOf("index" to "2"))).ready().campaignLevel?.level?.number)
    }

    @Test fun tileTapsUseAvailableLettersAndBackspaceAndLongPressReleaseThem() = runTest {
        val model = model()
        val ready = model.ready()
        assertEquals(InputMode.TOUCH, ready.inputMode)
        assertEquals(com.example.sostavslova.core.LetterOrder.natural("картотека"), ready.tileOrder)
        withContext(Dispatchers.Main) {
            model.onTileTap('к'); model.onTileTap('к'); model.onTileTap('к')
            model.onTileTap('я')
        }
        assertEquals("кк", model.uiState.value.input)
        assertEquals(2, com.example.sostavslova.core.TileUsage.usedMask("картотека",
            ready.tileOrder, model.uiState.value.input).count { it })
        withContext(Dispatchers.Main) { model.onBackspace(); model.onTileTap('о') }
        assertEquals("ко", model.uiState.value.input)
        withContext(Dispatchers.Main) { model.onClearInput(); model.onBackspace() }
        assertEquals("", model.uiState.value.input)
        withContext(Dispatchers.Main) { "картотека".forEach(model::onTileTap); model.onTileTap('к') }
        assertEquals("картотека", model.uiState.value.input)
        assertFalse(com.example.sostavslova.core.TileUsage.canTake("картотека",
            ready.tileOrder, model.uiState.value.input))
    }

    @Test fun shuffleUsesInjectedSeedPreservesInputAndSurvivesProgressUpdates() = runTest {
        val seeds = ArrayDeque(listOf(31L, 47L))
        val model = model(shuffleSeed = { seeds.removeFirst() })
        val ready = model.ready()
        withContext(Dispatchers.Main) { "кот".forEach(model::onTileTap); model.onShuffle() }
        val first = com.example.sostavslova.core.LetterOrder.shuffled("картотека", 31L, ready.tileOrder)
        assertEquals("кот", model.uiState.value.input)
        assertEquals(first, model.uiState.value.tileOrder)
        withContext(Dispatchers.Main) { model.onShuffle() }
        val second = com.example.sostavslova.core.LetterOrder.shuffled("картотека", 47L, first)
        assertEquals(second, model.uiState.value.tileOrder)
        assertEquals("кот", model.uiState.value.input)
        val correct = model.answer("карта")
        assertEquals("", correct.input)
        assertEquals(second, correct.tileOrder)
        val next = model(SavedStateHandle(mapOf("index" to "2"))).ready()
        assertEquals(com.example.sostavslova.core.LetterOrder.natural(requireNotNull(next.game).word), next.tileOrder)
    }

    @Test fun inputModeIsRememberedAcrossModelsAndCampaignResetWithoutChangingDraftOrCampaign() = runTest {
        val model = model()
        model.ready()
        val before = progress.observeCampaignProgress().first()
        withContext(Dispatchers.Main) { model.onInputChanged("Кот"); model.onToggleInputMode() }
        model.await { it.inputMode == InputMode.KEYBOARD && !it.inputModeSaving }
        assertEquals("Кот", model.uiState.value.input)
        assertEquals(before, progress.observeCampaignProgress().first())
        assertEquals(InputMode.KEYBOARD, model().ready().inputMode)
        // Плитки работают также при редактируемом вводе, с той же нормализацией.
        withContext(Dispatchers.Main) { model.onTileTap('к'); model.onTileTap('к') }
        assertEquals("Котк", model.uiState.value.input)
        progress.resetCampaignProgress()
        assertEquals(InputMode.KEYBOARD, progress.observeInputMode().first())
        withContext(Dispatchers.Main) { model.onToggleInputMode() }
        model.await { it.inputMode == InputMode.TOUCH && !it.inputModeSaving }
        assertEquals(InputMode.TOUCH, model().ready().inputMode)
    }

    @Test fun nextLevelUsesCommittedUnlockAllowsMoreStarsAndWaitsForSaveBarrier() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val model = model(wordRepository = campaignWords, levelRepository = campaignLevels)
        assertNull(model.ready().nextLevelNumber)
        withContext(Dispatchers.Main) { model.onNextLevel() }
        assertNull(model.uiState.value.nextLevelNavigation)
        val opened = model.answer("карта")
        assertEquals(2, opened.nextLevelNumber)
        assertEquals(2, opened.campaignLevel?.completedTaskIds?.size)
        assertTrue(requireNotNull(opened.campaignLevel).completedTaskIds.size < requireNotNull(opened.campaignLevel).level.maxStars)
        withContext(Dispatchers.Main) { model.onCloseLevelComplete(false) }
        val extra = model.answer("крот")
        assertEquals(3, extra.campaignLevel?.completedTaskIds?.size)
        val saved = progress.observeCampaignProgress().first()
        val release = CompletableDeferred<Unit>()
        val pending = scope.launch { release.await() }
        progress.trackOperation(pending)
        try {
            withContext(Dispatchers.Main) {
                model.onInputChanged("Черновик")
                repeat(4) { model.onNextLevel() }
            }
            assertTrue(model.uiState.value.navigatingNext)
            assertFalse(model.uiState.value.canPlay)
            assertNull(model.uiState.value.nextLevelNavigation)
            release.complete(Unit)
            val navigating = model.await { it.nextLevelNavigation != null }
            assertEquals(2, navigating.nextLevelNavigation)
            assertEquals("", navigating.input)
            assertEquals(saved, progress.observeCampaignProgress().first())
            val returned = model(wordRepository = campaignWords, levelRepository = campaignLevels).ready()
            assertEquals(2, returned.nextLevelNumber)
            assertEquals(listOf("карта", "крот"), returned.game?.found)
            assertEquals(extra.campaignLevel?.completedTaskIds, returned.campaignLevel?.completedTaskIds)
            val last = model(SavedStateHandle(mapOf("index" to "2")),
                wordRepository = campaignWords, levelRepository = campaignLevels).ready()
            assertNull(last.nextLevelNumber)
        } finally { release.complete(Unit) }
    }

    @Test fun nextLevelOfferWaitsForDurableUnlockAndIgnoresTransitionDuringSubmission() = runTest {
        val pause = AtomicBoolean(false)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val wrapped = object : DataStore<Preferences> {
            override val data = store.data
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                if (pause.get()) { entered.complete(Unit); release.await() }
                return store.updateData(transform)
            }
        }
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val model = model(repository = ProgressRepository(wrapped), wordRepository = campaignWords,
            levelRepository = campaignLevels)
        model.ready()
        pause.set(true)
        try {
            withContext(Dispatchers.Main) { model.onInputChanged("карта"); model.onSubmit(); model.onNextLevel() }
            withContext(Dispatchers.Default) { withTimeout(10_000) { entered.await() } }
            assertTrue(model.uiState.value.busy)
            assertNull(model.uiState.value.nextLevelNumber)
            assertNull(model.uiState.value.nextLevelNavigation)
            assertEquals(1, progress.observeCampaignProgress().first().highestUnlockedLevel)
            release.complete(Unit)
            val committed = model.await { !it.busy && it.nextLevelNumber == 2 }
            assertEquals(listOf("карта"), committed.game?.found)
            assertEquals(2, progress.observeCampaignProgress().first().highestUnlockedLevel)
            assertNotNull(committed.levelComplete)
            withContext(Dispatchers.Main) { model.onCloseLevelComplete(false) }
            assertTrue(model.uiState.value.canPlay)
        } finally { release.complete(Unit) }
    }

    @Test fun nextLevelSaveFailureKeepsDraftAndProgressAndCanBeRetried() = runTest {
        val fail = AtomicBoolean(false)
        val wrapped = object : DataStore<Preferences> {
            override val data = store.data
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                if (fail.get()) throw IOException("Synthetic exit barrier failure")
                return store.updateData(transform)
            }
        }
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val model = model(repository = ProgressRepository(wrapped), wordRepository = campaignWords,
            levelRepository = campaignLevels)
        model.ready(); model.answer("карта")
        withContext(Dispatchers.Main) { model.onCloseLevelComplete(false) }
        val saved = progress.observeCampaignProgress().first()
        fail.set(true)
        withContext(Dispatchers.Main) { model.onInputChanged("Черновик"); model.onNextLevel() }
        val rejected = model.await { !it.navigatingNext && it.message?.text == R.string.game_save_error }
        assertNull(rejected.nextLevelNavigation)
        assertEquals("Черновик", rejected.input)
        assertEquals(saved, progress.observeCampaignProgress().first())
        fail.set(false)
        withContext(Dispatchers.Main) { model.onNextLevel() }
        assertEquals(2, model.await { it.nextLevelNavigation != null }.nextLevelNavigation)
        assertEquals(saved, progress.observeCampaignProgress().first())
    }

    @Test fun campaignMissingLettersReachMessageAndRepeatedSubmitDoesNotLeaveBusy() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val exactWords = WordRepository({ context.assets.open("words.txt").bufferedReader().use { it.readText() } })
        val campaignLevels = LevelsRepository(readCampaign = {
            """{"version":2,"countMinLength":4,
                "stages":[{"number":1,"firstLevel":1,"lastLevel":1}],
                "levels":[{"number":1,"word":"вегетарианец","stage":1,"requiredStars":1,
                "tasks":[{"id":"count","type":"T1","n":1}]}]}"""
        })
        val model = model(wordRepository = exactWords, levelRepository = campaignLevels)
        val initial = model.ready()
        repeat(2) {
            val state = model.answer("бык")
            assertEquals(R.string.answer_letters_missing, state.message?.text)
            assertEquals("бык", state.message?.word)
            assertEquals("бык", state.input)
            assertEquals(com.example.sostavslova.core.MissingLetter('б', 0, 1), state.message?.missingLetter)
            assertFalse(state.busy)
            assertTrue(state.canPlay)
            assertEquals(initial.game, state.game)
            assertEquals(initial.campaignLevel, state.campaignLevel)
        }
        assertEquals(R.string.answer_unknown, model.answer("ыыыыы").message?.text)
        assertEquals(R.string.word_too_short, model.answer("в").message?.text)
        assertEquals("в", model.uiState.value.input)
        assertEquals(R.string.answer_same_as_source, model.answer("вегетарианец").message?.text)
        assertEquals("вегетарианец", model.uiState.value.input)
        assertEquals(R.string.correct_three_letter_answer, model.answer("тир").message?.text)
        assertEquals("", model.uiState.value.input)
        assertEquals(R.string.answer_already_found, model.answer("тир").message?.text)
        assertEquals(listOf("тир"), model.uiState.value.game?.found)
        assertEquals(0, model.uiState.value.campaignLevel?.completedTaskIds?.size)
        assertFalse(model.uiState.value.busy)
    }

    @Test fun onlyCorrectAndAlreadyFoundClearInput() {
        val expected = mapOf(
            AnswerResult.CORRECT to true,
            AnswerResult.ALREADY_FOUND to true,
            AnswerResult.NOT_FOUND to false,
            AnswerResult.NOT_COUNTED to false,
            AnswerResult.LETTERS_MISSING to false,
            AnswerResult.TOO_SHORT to false,
            AnswerResult.SAME_AS_SOURCE to false,
            AnswerResult.EMPTY to false,
        )
        // Новое значение AnswerResult не должно молча стирать ввод.
        assertEquals(AnswerResult.entries.toSet(), expected.keys)
        expected.forEach { (result, clears) ->
            assertEquals("Очистка ввода после $result", clears, submissionClearsInput(result))
        }
    }

    @Test fun emptySubmissionExplainsItselfAndLongInputIsKeptWhole() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val model = model(wordRepository = campaignWords, levelRepository = campaignLevels)
        model.ready()
        val before = progress.observeCampaignProgress().first().levels
        val state = model.answer("")
        // Пустой ввод не отправляется на проверку и не выглядит сломанной кнопкой.
        assertEquals(R.string.answer_empty, state.message?.text)
        assertEquals("", state.input)
        assertEquals(before, progress.observeCampaignProgress().first().levels)
        val spaces = model.answer("   ")
        assertEquals(R.string.answer_empty, spaces.message?.text)
        assertEquals("   ", spaces.input)
        assertEquals(before, progress.observeCampaignProgress().first().levels)
        withContext(Dispatchers.Main) { model.onInputChanged("а") }
        assertEquals("а", model.uiState.value.input)
        val tooShort = model.answer("а")
        assertEquals(R.string.word_too_short, tooShort.message?.text)

        val handle = SavedStateHandle(mapOf("index" to "1"))
        val long = "а".repeat(31)
        withContext(Dispatchers.Main) { model.onInputChanged(long) }
        assertEquals(long, model.uiState.value.input)
        assertFalse(handle.contains("game.input"))
        val snapshot = withContext(Dispatchers.Main) { handle.keys().associateWith { handle.get<Any?>(it) } }
        val restored = model(SavedStateHandle(snapshot), wordRepository = campaignWords,
            levelRepository = campaignLevels)
        assertEquals("", restored.ready().input)
    }

    @Test fun invalidCharactersAreRejectedBeforeSubmissionAndKeepInput() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val model = model(wordRepository = campaignWords, levelRepository = campaignLevels)
        val initial = model.ready()
        val before = progress.observeCampaignProgress().first().levels
        for (raw in listOf("что-то", "кот пёс", "cat", "кот1", "123--")) {
            val state = model.answer(raw)
            assertEquals(R.string.answer_invalid_characters, state.message?.text)
            assertEquals(raw, state.input)
            assertFalse(state.busy)
            assertTrue(state.canPlay)
            assertEquals(initial.game, state.game)
            assertEquals(before, progress.observeCampaignProgress().first().levels)
        }
        // Пробелы по краям допустимы: корректное слово проверяется как обычно.
        val accepted = model.answer(" карта ")
        assertNull(accepted.message)
        assertEquals(2, requireNotNull(accepted.levelComplete).summary.stars)
        assertEquals(listOf("карта"), progress.observeCampaignProgress().first().levels.getValue("картотека").found)
    }

    @Test fun campaignAnswerWithoutNewStarsGroupsAchievementsInOneCard() = runTest {
        val model = model()
        assertEquals(AchievementRules.ShareGoal(LevelAchievement.EXPERT, 1), model.ready().nextShareGoal)
        val answered = model.answer("рот")
        assertEquals(listOf("рот"), answered.game?.found)
        assertEquals(0, answered.campaignLevel?.completedTaskIds?.size)
        val card = requireNotNull(answered.achievementNotice)
        assertEquals(listOf(LevelAchievement.EXPERT, LevelAchievement.COLLECTOR), card.achievements.toList())
        assertEquals(5, card.admissibleWordCount)
        assertEquals(AchievementRules.ShareGoal(LevelAchievement.EXPLORER, 1), answered.nextShareGoal)
        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(200) { model.events.first() } })
    }

    @Test fun gameStateUpdatesAchievementsAfterAnAnswerAndRestoresThemOnReopen() = runTest {
        val model = model()
        val initial = model.ready()
        val availability = AchievementRules.levelAvailability(requireNotNull(initial.game))
        assertEquals(availability.admissibleWordCount, initial.admissibleWordCount)
        assertEquals(AchievementRules.visible(availability.achievements, emptySet()), initial.visibleAchievements)
        assertTrue(initial.earnedAchievements.isEmpty())
        assertTrue(requireNotNull(initial.campaignIdentity).startsWith(CampaignIdentity.PREFIX))

        val answered = model.answer("рот")
        assertTrue(LevelAchievement.EXPERT in answered.earnedAchievements)
        assertTrue(LevelAchievement.COLLECTOR in answered.earnedAchievements)
        assertTrue(LevelAchievement.EXPERT in answered.visibleAchievements)
        assertFalse(LevelAchievement.STRAIGHT_A in answered.earnedAchievements)
        assertFalse(LevelAchievement.STRAIGHT_A in answered.visibleAchievements)
        assertEquals(2, answered.earnedAchievements.count { it in answered.visibleAchievements })
        val reopened = model().ready()
        assertEquals(answered.earnedAchievements, reopened.earnedAchievements)
        assertEquals(answered.visibleAchievements, reopened.visibleAchievements)
        assertEquals(answered.admissibleWordCount, reopened.admissibleWordCount)
        assertNull(reopened.achievementNotice)
    }

    @Test fun legacyAchievementStaysInSavedProgressButNeverInActiveRewards() = runTest {
        val seeded = org.json.JSONObject().put("version", 2).put("highestUnlockedLevel", 1)
        val savedLevels = org.json.JSONObject()
        savedLevels.put("картотека",
            org.json.JSONObject().put("achievements", org.json.JSONArray(listOf("STRAIGHT_A", "GIANT"))))
        seeded.put("levels", savedLevels)
        store.edit {
            it[com.example.sostavslova.data.jsonstore.stringPreferencesKey("campaignProgressV2")] =
                seeded.toString()
        }

        val model = model(achievementClock = TestTimeSource())
        val ready = model.ready()
        val availability = AchievementRules.levelAvailability(requireNotNull(ready.game))
        assertFalse(LevelAchievement.GIANT in availability.achievements)
        assertEquals(setOf(LevelAchievement.GIANT), ready.earnedAchievements)
        assertEquals(5, ready.visibleAchievements.size)
        assertTrue(LevelAchievement.GIANT in ready.visibleAchievements)
        assertFalse(LevelAchievement.STRAIGHT_A in ready.earnedAchievements)
        assertFalse(LevelAchievement.STRAIGHT_A in ready.visibleAchievements)
        assertEquals(1, ready.earnedAchievements.count { it in ready.visibleAchievements })
        assertNull(ready.achievementNotice)

        val answered = model.answer("рот")
        val newAchievements = setOf(LevelAchievement.EXPERT, LevelAchievement.COLLECTOR)
        val activeAchievements = newAchievements + LevelAchievement.GIANT
        assertEquals(newAchievements, requireNotNull(answered.achievementNotice).achievements)
        assertEquals(activeAchievements, answered.earnedAchievements)

        val saved = progress.observeCampaignProgress().first()
        assertEquals(listOf("рот"), saved.levels.getValue("картотека").found)
        assertEquals(activeAchievements + LevelAchievement.STRAIGHT_A,
            saved.levels.getValue("картотека").achievements)
        val statistics = CampaignStatisticsAssembler.assemble(
            requireNotNull(levels.getCampaign()), saved, words.requireIndex())
        assertEquals(activeAchievements.size, statistics.achievementsEarned)
        assertEquals(activeAchievements, statistics.levels.first().achievements)
        assertEquals(ready.visibleAchievements, statistics.levels.first().achievementsAvailable)

        val reopened = model().ready()
        assertEquals(activeAchievements, reopened.earnedAchievements)
        assertEquals(ready.visibleAchievements, reopened.visibleAchievements)
        assertNull(reopened.achievementNotice)
    }

    @Test fun campaignAnswerWithOneStarEmitsOnePluralNoticeAlongsideTheCard() = runTest {
        val model = model()
        model.ready()
        val answered = model.answer("торт")
        assertEquals(setOf("long"), answered.campaignLevel?.completedTaskIds)
        assertNotNull(answered.achievementNotice)
        assertStarEvent(model.event(), 1)
        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(200) { model.events.first() } })
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun achievementCardsWaitInOrderAndKeepRemainingTimeAcrossRecreation() = runTest {
        val clock = TestTimeSource()
        val model = model(achievementClock = clock)
        val owner = owners.last()
        model.ready()
        val first = requireNotNull(model.answer("торт").achievementNotice)
        assertStarEvent(model.event(), 1)
        assertEquals(first, model.answer("рот").achievementNotice)
        assertEquals(first, model.answer("рот").achievementNotice)
        // Ожидание свободного места не расходует время показа.
        advanceTimeBy(10_000)
        assertEquals(first, model.uiState.value.achievementNotice)
        val showing = launch { model.showAchievement(first.id) }
        advanceTimeBy(2_000)
        clock += 2.seconds
        showing.cancelAndJoin()
        withContext(Dispatchers.Main) { model.onScreenClosed() }
        val retained = model(retainedOwner = owner)
        assertSame(model, retained)
        assertEquals(first, retained.uiState.value.achievementNotice)
        launch { retained.showAchievement(first.id) }
        advanceTimeBy(2_999)
        assertEquals(first, retained.uiState.value.achievementNotice)
        advanceTimeBy(1)
        runCurrent()
        val second = requireNotNull(retained.uiState.value.achievementNotice)
        assertEquals(setOf(LevelAchievement.EXPLORER), second.achievements)
        withContext(Dispatchers.Main) {
            retained.dismissAchievement(first.id)
            assertEquals(second, retained.uiState.value.achievementNotice)
            retained.dismissAchievement(second.id)
            retained.onGameOpened()
        }
        assertNull(retained.uiState.value.achievementNotice)
        assertNull(model().ready().achievementNotice)
    }

    @Test fun completionClearsQueuedCardsAndKeepsRewardsInTheSummary() = runTest {
        val model = model()
        model.ready()
        assertNotNull(model.answer("торт").achievementNotice)
        val completed = model.answer("карта")
        assertNull(completed.achievementNotice)
        val summary = requireNotNull(completed.levelComplete).summary
        assertTrue(LevelAchievement.NO_HINTS in summary.newAchievements)
        assertTrue(LevelAchievement.EXPERT in summary.achievements)
        withContext(Dispatchers.Main) { model.onCloseLevelComplete(false) }
        assertNull(model.ready().achievementNotice)
    }

    @Test fun campaignAnswerWithTwoStarsEmitsOnePluralNotice() = runTest {
        val noUnlock = miniCampaignJson.replace("\"requiredStars\": 2", "\"requiredStars\": 5")
        val campaignLevels = LevelsRepository(readCampaign = { noUnlock })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val model = model(wordRepository = campaignWords, levelRepository = campaignLevels)
        model.ready()
        val answered = model.answer("карта")
        assertEquals(setOf("initial", "long"), answered.campaignLevel?.completedTaskIds)
        assertStarEvent(model.event(), 2)
        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(200) { model.events.first() } })
    }

    @Test fun campaignAnswerWithStarAndOpenedLevelShowsDialogInsteadOfNotice() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val model = model(wordRepository = campaignWords, levelRepository = campaignLevels)
        model.ready()
        val answered = model.answer("карта")
        assertEquals(setOf("initial", "long"), answered.campaignLevel?.completedTaskIds)
        assertEquals(2, requireNotNull(answered.levelComplete).summary.stars)
        assertTrue(LevelAchievement.NO_HINTS in requireNotNull(answered.levelComplete).summary.newAchievements)
        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(200) { model.events.first() } })
        withContext(Dispatchers.Main) { model.onCloseLevelComplete(false) }
        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(200) { model.events.first() } })
    }

    @Test fun campaignAnswerWithStarAndFinalWordKeepsFinalNoticeSeparate() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = {
            """{"version":2,"countMinLength":4,
                "stages":[{"number":1,"firstLevel":1,"lastLevel":1}],
                "levels":[{"number":1,"word":"кот","stage":1,"requiredStars":1,
                "tasks":[{"id":"riddle","type":"T4","targets":["ток"]}]}]}"""
        })
        val campaignWords = WordRepository({ "кот\nток" })
        val model = model(wordRepository = campaignWords, levelRepository = campaignLevels)
        model.ready()
        model.answer("ток")
        assertStarEvent(model.event(), 1)
        assertEquals(R.string.all_words_found, model.event().text)
        assertTrue(checkNotNull(model.uiState.value.game).isFinished)
        assertNotNull(model.uiState.value.finaleSummary)
        assertNull(model.uiState.value.levelComplete)
        assertEquals(4, model.uiState.value.finaleAchievements)
        assertNull(model.uiState.value.achievementNotice)
        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(200) { model.events.first() } })
    }

    @Test fun fifteenthLevelShowsOnlyFinaleWithoutCompletionDialogOrDuplicateAwards() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { firstAppearanceCampaignJson(allStars = true) })
        val campaign = requireNotNull(campaignLevels.getCampaign())
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val seeded = org.json.JSONObject().put("version", 2).put("highestUnlockedLevel", 15)
        val savedLevels = org.json.JSONObject()
        campaign.levels.take(14).forEach { level ->
            val savedLevel = org.json.JSONObject().put("completedTaskIds", org.json.JSONArray(level.tasks.map { it.id }))
            if (level.number == 1) {
                savedLevel.put("achievements", org.json.JSONArray(listOf("STRAIGHT_A", "GIANT")))
            }
            savedLevels.put(level.word, savedLevel)
        }
        seeded.put("levels", savedLevels)
        store.edit { it[com.example.sostavslova.data.jsonstore.stringPreferencesKey("campaignProgressV2")] = seeded.toString() }

        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val model = model(SavedStateHandle(mapOf("index" to "15")), retainedOwner = owner,
            wordRepository = campaignWords, levelRepository = campaignLevels)
        val ready = model.ready()
        assertEquals(15, ready.totalLevels)
        assertEquals(15, ready.campaignLevel?.level?.number)
        withContext(Dispatchers.Main) { model.onDismissExplanations() }
        withContext(Dispatchers.Main) { model.onInputChanged("карта"); model.onSubmit() }
        val answered = model.await { !it.busy && it.finaleSummary != null }
        assertEquals(listOf("карта"), answered.game?.found)
        assertEquals(2, answered.campaignLevel?.completedTaskIds?.size)
        // Последний уровень не показывает обычный диалог прохождения.
        assertNull(answered.levelComplete)
        val finale = requireNotNull(answered.finaleSummary)
        assertEquals(15, finale.totalLevels)
        assertNull(answered.achievementNotice)
        val saved = progress.observeCampaignProgress().first()
        val statistics = CampaignStatisticsAssembler.assemble(campaign, saved, campaignWords.requireIndex())
        val firstLevel = saved.levels.getValue(campaign.levels.first().word)
        assertTrue(LevelAchievement.STRAIGHT_A in firstLevel.achievements)
        assertFalse(LevelAchievement.STRAIGHT_A in statistics.levels.first().achievementsAvailable)
        assertTrue(LevelAchievement.GIANT in statistics.levels.first().achievements)
        assertEquals(saved.levels.values.sumOf { it.achievements.size } - 1, answered.finaleAchievements)
        assertEquals(statistics.achievementsEarned, answered.finaleAchievements)
        assertStarEvent(model.event(), 2)
        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(200) { model.events.first() } })

        // Поворот и повторный onGameOpened не открывают второй диалог и не выдают награды снова.
        assertSame(model, model(SavedStateHandle(mapOf("index" to "15")), retainedOwner = owner,
            wordRepository = campaignWords, levelRepository = campaignLevels))
        withContext(Dispatchers.Main) { repeat(3) { model.onGameOpened() } }
        assertEquals(finale, model.uiState.value.finaleSummary)
        assertNull(model.uiState.value.levelComplete)
        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(200) { model.events.first() } })

        // Повторное открытие восстанавливает игру и награды без победного события.
        val restored = model(SavedStateHandle(mapOf("index" to "15")),
            wordRepository = campaignWords, levelRepository = campaignLevels)
        val restoredState = restored.ready()
        assertNull(restoredState.finaleSummary)
        assertNull(restoredState.levelComplete)
        assertNull(restoredState.achievementNotice)
        assertEquals(2, restoredState.campaignLevel?.completedTaskIds?.size)
        assertFalse(withContext(Dispatchers.Main) { restored.takeVictoryFireworks() })
        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(200) { restored.events.first() } })

        // После подтверждения на уровне 15 нет ни финала, ни обычного диалога прохождения.
        withContext(Dispatchers.Main) { model.onCloseFinale(false) }
        model.await { it.finaleSummary == null }
        assertNull(model.uiState.value.levelComplete)
        val reopened = model(SavedStateHandle(mapOf("index" to "15")),
            wordRepository = campaignWords, levelRepository = campaignLevels)
        val reopenedState = reopened.ready()
        assertNull(reopenedState.finaleSummary)
        assertNull(reopenedState.levelComplete)
        assertNull(reopenedState.achievementNotice)
        assertEquals(2, reopenedState.campaignLevel?.completedTaskIds?.size)
    }

    @Test fun installedMinimalAssetSuppliesEveryMandatoryRiddleToGameUi() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        suspend fun asset(name: String) = withContext(Dispatchers.IO) {
            context.assets.open(name).bufferedReader().use { it.readText() }
        }
        val campaignLevels = LevelsRepository(readCampaign = { asset("campaign.json") })
        val campaignWords = WordRepository({ asset("words.txt") })
        val campaign = requireNotNull(campaignLevels.getCampaign())
        val meanings = JsonRiddlesRepository(
            { context.assets.open("owned_riddles.json").use { it.readBytes() } },
            campaignLevels::getCampaign,
        )
        val exact = org.json.JSONObject(asset("owned_riddles.json")).getJSONObject("riddles")
        val riddlesChecked = mutableSetOf<String>()
        try {
            for (level in campaign.levels.filter { row -> row.tasks.any { it is com.example.sostavslova.core.CampaignTask.T4 } }) {
                val earlier = org.json.JSONObject()
                for (previous in campaign.levels.filter { it.number < level.number }) {
                    earlier.put(previous.word, org.json.JSONObject().put("completedTaskIds",
                        org.json.JSONArray(previous.tasks.map { it.id })))
                }
                val seed = org.json.JSONObject().put("version", 2).put("highestUnlockedLevel", level.number)
                    .put("campaignId", CampaignIdentity.of(campaign)).put("levels", earlier)
                store.edit { it[com.example.sostavslova.data.jsonstore.stringPreferencesKey("campaignProgressV2")] = seed.toString() }
                val game = model(SavedStateHandle(mapOf("index" to level.number.toString())), meanings = meanings,
                    wordRepository = campaignWords, levelRepository = campaignLevels)
                val initial = game.ready()
                val riddles = initial.riddles.values.flatten()
                assertTrue(riddles.isNotEmpty())
                assertTrue(riddles.all { it.text.isNotBlank() })
                level.tasks.filterIsInstance<com.example.sostavslova.core.CampaignTask.T4>().forEach { task ->
                    task.targets.forEachIndexed { index, word ->
                        assertEquals(exact.getString(word), initial.riddles.getValue(task.id)[index].text)
                        riddlesChecked += word
                    }
                }
                withContext(Dispatchers.Main) { game.onHint() }
                val hinted = game.await { !it.hintLoading && it.campaignHint != null }
                assertTrue(checkNotNull(hinted.campaignLevel).hints.ladder.steps.all {
                    it.stage in setOf(com.example.sostavslova.core.HintStage.FIRST_LETTER,
                        com.example.sostavslova.core.HintStage.PATTERN, com.example.sostavslova.core.HintStage.ANSWER)
                })
                assertTrue(hinted.game?.found.orEmpty().isEmpty())
                assertEquals(0, hinted.campaignLevel?.hints?.paidUnits)
                withContext(Dispatchers.Main) { owners.last().viewModelStore.clear() }
            }
            assertEquals(exact.keys().asSequence().toSet(), riddlesChecked)
        } finally {
            withContext(Dispatchers.Main) { owners.forEach { it.viewModelStore.clear() } }
        }
    }

    @Test fun hintPanelIsPublishedWithLevelAndReusedWhileTyping() = runTest {
        val model = model()
        val ready = model.ready()
        val initial = requireNotNull(ready.hintPanel)
        assertEquals(ready.hintCost, initial.cost)
        assertEquals(ready.hintRemaining, initial.remaining)
        withContext(Dispatchers.Main) { model.onInputChanged("к"); model.onInputChanged("кр") }
        assertSame(initial, model.uiState.value.hintPanel)
        withContext(Dispatchers.Main) { model.onHintTask("initial") }
        val selected = model.await { !it.hintLoading && it.campaignLevel?.hints?.preferredTaskId == "initial" }
        val panel = requireNotNull(selected.hintPanel)
        assertNotSame(initial, panel)
        assertEquals("initial", panel.selectedTaskId)
        assertEquals("initial", panel.target.taskId)
        withContext(Dispatchers.Main) { model.onHint() }
        val hinted = model.await { !it.hintLoading && it.campaignHint != null }
        val paid = requireNotNull(hinted.hintPanel)
        assertTrue(paid.selectionLocked)
        assertEquals(hinted.campaignHint?.text, paid.pattern)
        assertEquals(hinted.hintRemaining, paid.remaining)
        withContext(Dispatchers.Main) { model.onInputChanged("кро") }
        assertSame(paid, model.uiState.value.hintPanel)
    }

    @Test fun onHintTaskChangesTargetBeforePaidStepAndIgnoresAfter() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val model = model(wordRepository = campaignWords, levelRepository = campaignLevels)
        model.ready()
        withContext(Dispatchers.Main) { model.onHintTask("initial") }
        val selected = model.await { !it.hintLoading && it.campaignLevel?.hints?.preferredTaskId == "initial" }
        assertEquals("initial", selected.campaignLevel?.hints?.preferredTaskId)
        withContext(Dispatchers.Main) { model.onHint() }
        val hinted = model.await { !it.hintLoading && it.campaignHint != null }
        val target = checkNotNull(hinted.campaignLevel).hints.ladder.target
        // Заголовок в CampaignHint строится по этой задаче, поэтому он совпадает с target.taskId.
        assertEquals("initial", target?.taskId)
        assertTrue(checkNotNull(hinted.campaignLevel).hints.ladder.paidSteps > 0)
        val before = hinted.campaignLevel?.hints
        withContext(Dispatchers.Main) { model.onHintTask("long") }
        assertFalse(model.uiState.value.hintLoading)
        assertEquals(before, model.uiState.value.campaignLevel?.hints)
        assertEquals("initial", model.uiState.value.campaignLevel?.hints?.preferredTaskId)
    }

    @Test fun onHintTaskUnlocksAfterTheHintedWordIsFound() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val model = model(wordRepository = campaignWords, levelRepository = campaignLevels)
        model.ready()
        withContext(Dispatchers.Main) { model.onHintTask("initial") }
        model.await { !it.hintLoading && it.campaignLevel?.hints?.preferredTaskId == "initial" }
        withContext(Dispatchers.Main) { model.onHint() }
        val hinted = model.await { !it.hintLoading && it.campaignHint != null }
        val target = checkNotNull(hinted.campaignLevel?.hints?.ladder?.target)
        val paidUnits = checkNotNull(hinted.campaignLevel).hints.paidUnits
        assertTrue(checkNotNull(hinted.campaignLevel).hints.ladder.paidSteps > 0)

        withContext(Dispatchers.Main) {
            model.onInputChanged(target.word)
            model.onSubmit()
        }
        val found = model.await { !it.busy && target.word in it.game?.found.orEmpty() }
        assertTrue(checkNotNull(found.campaignLevel).hints.ladder.paidSteps > 0)

        withContext(Dispatchers.Main) {
            model.onCloseLevelComplete(false)
            model.onHintTask("count")
        }
        val changed = model.await { !it.hintLoading && it.campaignLevel?.hints?.preferredTaskId == "count" }
        assertNull(changed.campaignLevel?.hints?.ladder?.target)
        assertEquals(paidUnits, checkNotNull(changed.campaignLevel).hints.paidUnits)
    }

    @Test fun onHintTaskAllowsChangingPreferenceAfterAnotherWordCoversT9Initial() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { """
            {"version":2,"countMinLength":4,"stages":[],"levels":[
              {"number":1,"word":"картотека","initialHintBudget":3,"requiredStars":2,"tasks":[
                {"id":"count","type":"T1","n":2},{"id":"initials","type":"T9","n":2}
              ]}
            ]}
        """.trimIndent() })
        val campaignWords = WordRepository(readWords = { "крот\nток\nторт\n" },
            readFamiliarity = { "1\n1\n2\n" })
        val model = model(wordRepository = campaignWords, levelRepository = campaignLevels)
        model.ready()
        withContext(Dispatchers.Main) { model.onHintTask("initials") }
        model.await { !it.hintLoading && it.hintPanel?.selectedTaskId == "initials" }
        withContext(Dispatchers.Main) { model.onHint() }
        val hinted = model.await { !it.hintLoading && it.campaignHint != null }
        assertEquals("торт", hinted.campaignLevel?.hints?.ladder?.target?.word)
        assertTrue(hinted.hintPanel?.selectionLocked == true)
        model.answer("ток")
        val covered = model.await { it.hintPanel?.targetNeedsReplacement == true }
        assertEquals(hinted.campaignHint, covered.campaignHint)
        assertFalse(requireNotNull(covered.hintPanel).selectionLocked)

        withContext(Dispatchers.Main) { model.onHintTask("count") }
        val changed = model.await { !it.hintLoading && it.hintPanel?.selectedTaskId == "count" }
        assertEquals(hinted.campaignHint, changed.campaignHint)
        assertEquals(1, changed.campaignLevel?.hints?.paidUnits)
    }

    @Test fun onHintTaskAutoRestoresAutomaticChoiceBeforePaidStep() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val model = model(wordRepository = campaignWords, levelRepository = campaignLevels)
        model.ready()
        withContext(Dispatchers.Main) { model.onHintTask("initial") }
        model.await { !it.hintLoading && it.campaignLevel?.hints?.preferredTaskId == "initial" }
        withContext(Dispatchers.Main) { model.onHintTask(null) }
        val automatic = model.await { !it.hintLoading && it.campaignLevel?.hints?.preferredTaskId == null }
        assertNull(automatic.campaignLevel?.hints?.ladder?.target)
    }

    @Test fun hintLadderAccumulatesAndRestoresAcrossReturnRotationAndNewStore() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val reads = AtomicInteger()
        val meanings = RiddlesRepository { reads.incrementAndGet(); "Синтетическое существо для проверки подсказок." }
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val model = model(meanings = meanings, wordRepository = campaignWords, levelRepository = campaignLevels,
            retainedOwner = owner)
        model.ready()
        val riddleReads = reads.get()
        repeat(2) {
            withContext(Dispatchers.Main) { repeat(20) { model.onHint() } }
            model.await { state -> !state.hintLoading && state.campaignHints.size == it + 1 }
        }
        val shown = model.uiState.value
        assertEquals(listOf(com.example.sostavslova.core.HintStage.FIRST_LETTER,
            com.example.sostavslova.core.HintStage.PATTERN),
            shown.campaignHints.map { it.stage })
        assertFalse(shown.campaignHints[1].wiktionary)
        assertEquals(1, shown.campaignLevel?.hints?.paidUnits)
        assertEquals(riddleReads, reads.get())
        assertEquals(1, shown.hintCost)
        assertEquals(3, shown.campaignLevel?.hints?.ladder?.steps?.size)
        assertEquals("кот", shown.campaignLevel?.hints?.ladder?.target?.word)
        assertTrue(shown.campaignHints.none { it.text?.contains("https://") == true })
        // Повторный вход с тем же владельцем (поворот) не производит событий.
        val rotated = model(meanings = meanings, wordRepository = campaignWords, levelRepository = campaignLevels,
            retainedOwner = owner)
        assertSame(model, rotated)
        withContext(Dispatchers.Main) { rotated.onGameOpened() }
        assertEquals(shown.campaignHints, rotated.uiState.value.campaignHints)
        assertEquals(shown.hintCost, rotated.uiState.value.hintCost)
        assertEquals(shown.hintRemaining, rotated.uiState.value.hintRemaining)
        val returned = model(wordRepository = campaignWords, levelRepository = campaignLevels).ready()
        assertEquals(shown.campaignHints, returned.campaignHints)
        assertEquals(shown.campaignLevel?.hints, returned.campaignLevel?.hints)
        // Закрываем все VM и файловый DataStore, читаем файл новым экземпляром.
        withContext(Dispatchers.Main) { owners.forEach { it.viewModelStore.clear() } }
        scope.cancel(); scope.coroutineContext.job.join()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        store = PreferenceDataStoreFactory.create(scope = scope) { File(directory, "progress.json") }
        progress = ProgressRepository(store)
        val fresh = model(wordRepository = campaignWords, levelRepository = campaignLevels)
        val restored = fresh.ready()
        assertEquals(shown.campaignHints, restored.campaignHints)
        assertEquals(shown.campaignLevel?.hints, restored.campaignLevel?.hints)
        withContext(Dispatchers.Main) { fresh.onHint() }
        val paid = fresh.await { !it.hintLoading && it.campaignHints.size == 3 }
        assertEquals(2, paid.campaignLevel?.hints?.paidUnits)
        assertEquals(com.example.sostavslova.core.HintStage.ANSWER, paid.campaignHint?.stage)
        fresh.answer("кот")
        assertTrue(fresh.uiState.value.campaignHints.isEmpty())
        withContext(Dispatchers.Main) { fresh.onHint() }
        val another = fresh.await { !it.hintLoading && it.campaignHint != null }
        assertNotEquals("кот", another.campaignLevel?.hints?.ladder?.target?.word)
    }

    @Test fun campaignHintStartsWithUnknownPositionWithoutDatabase() = runTest {
        val json = miniCampaignJson.replace(
            """{"id": "ending", "type": "T5", "ending": "ка", "minLength": 3}""",
            """{"id": "theme_first", "type": "T6", "category": "animals", "n": 1, "words": ["кот"]}""")
        val campaignLevels = LevelsRepository(readCampaign = { json })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val model = model(wordRepository = campaignWords, levelRepository = campaignLevels)
        model.ready()
        withContext(Dispatchers.Main) { model.onHint() }
        val state = model.await { !it.hintLoading && it.campaignHint != null }
        assertEquals(com.example.sostavslova.core.HintStage.FIRST_LETTER, state.campaignHint?.stage)
        assertEquals(3, state.campaignHint?.text?.length)
        assertEquals(1, state.campaignHint?.revealedPositions?.size)
        assertTrue(0 in checkNotNull(state.campaignHint).revealedPositions)
        assertEquals(0, state.campaignLevel?.hints?.paidUnits)
    }

    @Test fun noDatabaseFreeT4UnknownLetterWorksAtZero() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val campaign = requireNotNull(campaignLevels.getCampaign())
        progress.migrateCampaign(campaign, campaignWords.requireIndex())
        // Запись fixture через тот же совместимый DTO.
        store.edit { it[com.example.sostavslova.data.jsonstore.stringPreferencesKey("campaignProgressV2")] =
            """{"version":2,"levels":{"картотека":{"hints":{"paidUnits":5,"shownSteps":5}}}}""" }
        val model = model(wordRepository = campaignWords, levelRepository = campaignLevels)
        val ready = model.ready()
        assertEquals(0, ready.hintRemaining)
        assertEquals(0, ready.hintCost)
        withContext(Dispatchers.Main) { model.onHint() }
        val free = model.await { !it.hintLoading && it.campaignHint != null }
        assertEquals(com.example.sostavslova.core.HintStage.FIRST_LETTER, free.campaignHint?.stage)
        assertEquals(1, free.campaignHint?.revealedPositions?.size)
        assertEquals(5, free.campaignLevel?.hints?.paidUnits)
        assertEquals(6, free.campaignLevel?.hints?.shownSteps)
        assertEquals(1, free.hintCost)
        withContext(Dispatchers.Main) { model.onHint() }
        model.await { !it.hintLoading && it.message?.text == R.string.hint_budget_exhausted }
        assertEquals(free.campaignLevel?.hints, model.uiState.value.campaignLevel?.hints)
    }

    @Test fun v2RouteRestoresSnapshotAndSavesEachAnswerAndHintThroughSave01() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val handle = SavedStateHandle(mapOf("index" to "1"))
        val model = model(handle, wordRepository = campaignWords, levelRepository = campaignLevels)
        assertEquals("картотека", model.ready().game?.word)
        val completed = model.answer("карта")
        assertEquals(2, requireNotNull(completed.levelComplete).summary.stars)
        assertNull(completed.message)
        withContext(Dispatchers.Main) { model.onCloseLevelComplete(false) }
        val snapshot = progress.observeCampaignProgress().first()
        assertEquals(listOf("карта"), snapshot.levels.getValue("картотека").found)
        assertEquals(setOf("initial", "long"), snapshot.levels.getValue("картотека").completedTaskIds)
        assertEquals(2, snapshot.highestUnlockedLevel)
        withContext(Dispatchers.Main) { model.onHint() }
        model.await { !it.hintLoading && it.campaignHint != null }
        val hinted = progress.observeCampaignProgress().first()
        assertEquals(1, hinted.levels.getValue("картотека").hints.shownSteps)
        val recreated = model(SavedStateHandle(mapOf("index" to "1")),
            wordRepository = campaignWords, levelRepository = campaignLevels)
        val state = recreated.ready()
        assertEquals(listOf("карта"), state.game?.found)
        assertEquals(model.uiState.value.campaignHint, state.campaignHint)
        assertEquals(hinted.levels, progress.observeCampaignProgress().first().levels)
        val second = model(SavedStateHandle(mapOf("index" to "2")),
            wordRepository = campaignWords, levelRepository = campaignLevels)
        assertEquals("трактор", second.ready().game?.word)
        assertNull(store.data.first()[com.example.sostavslova.data.jsonstore.stringPreferencesKey("currentGame")])
    }

    /** 30 синтетических уровней, суммарно 100 звёзд; последний имеет порог 4/5. */
    private fun finaleCampaignJson(): String {
        val levels = (1..30).joinToString(",") { number ->
            val suffix = "а" + ('а' + number)
            val source = if (number == 30) "картотека" else "картотека$suffix"
            val count = minOf((number - 1) / 5 + 1, 5)
            val tasks = listOf(
                """{"id":"count$number","type":"T1","n":2}""",
                """{"id":"initial$number","type":"T2","letter":"к","n":1}""",
                """{"id":"ending$number","type":"T5","ending":"${if (number == 30) "от" else suffix}","minLength":3}""",
                """{"id":"theme$number","type":"T6","category":"test$number","n":1,"words":["кот"]}""",
                """{"id":"contains$number","type":"T7","letter":"р","n":1}""",
            ).take(count).joinToString(",")
            """{"number":$number,"word":"$source","stage":1,"requiredStars":${if (number == 30) 4 else 1},"tasks":[$tasks]}"""
        }
        return """{"version":2,"countMinLength":4,"stages":[{"number":1,"firstLevel":1,"lastLevel":30}],"levels":[$levels]}"""
    }

    @Test fun legacyPartialThresholdNeverShowsCampaignVictory() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { finaleCampaignJson() })
        val campaign = requireNotNull(campaignLevels.getCampaign())
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт" })
        val seeded = org.json.JSONObject().put("version", 2).put("highestUnlockedLevel", 30)
        val savedLevels = org.json.JSONObject()
        campaign.levels.dropLast(1).forEach { level ->
            savedLevels.put(level.word, org.json.JSONObject().put("completedTaskIds",
                org.json.JSONArray(level.tasks.map { it.id })))
        }
        seeded.put("levels", savedLevels)
        store.edit { it[com.example.sostavslova.data.jsonstore.stringPreferencesKey("campaignProgressV2")] = seeded.toString() }
        suspend fun open(number: String = "30", repository: ProgressRepository = progress) = model(
            SavedStateHandle(mapOf("index" to number)), repository = repository,
            wordRepository = campaignWords, levelRepository = campaignLevels)
        val model = open(); model.ready()
        assertNull(model.uiState.value.finaleSummary)
        model.answer("крот") // T2, T5, T7: ровно 3/5, финала ещё нет.
        assertEquals(3, model.uiState.value.campaignLevel?.completedTaskIds?.size)
        assertNull(model.uiState.value.finaleSummary)
        withContext(Dispatchers.Main) { model.onHint() }
        model.await { !it.hintLoading }
        model.answer("кот") // T6: ровно 4/5.
        val pending = progress.observeCampaignProgress().first()
        val partial = com.example.sostavslova.core.CampaignRules.summary(campaign, pending)
        assertTrue(pending.finaleReached)
        assertEquals(99, partial.stars)
        assertEquals(100, partial.maxStars)
        assertEquals(2, partial.foundWords)
        assertEquals(1, partial.shownHintSteps)
        assertNull(model.uiState.value.finaleSummary)
        assertFalse(withContext(Dispatchers.Main) { model.takeVictoryFireworks() })
        val restarted = open(repository = ProgressRepository(store))
        assertNull(restarted.ready().finaleSummary)
        val previous = open("1"); previous.ready()
        previous.answer("кот")
        assertNull(previous.uiState.value.finaleSummary)
        assertEquals(3, com.example.sostavslova.core.CampaignRules.summary(campaign,
            progress.observeCampaignProgress().first()).foundWords)
        restarted.answer("карта") // T1: последняя звезда всей кампании.
        val summary = com.example.sostavslova.core.CampaignRules.summary(campaign, progress.observeCampaignProgress().first())
        assertEquals(100, summary.stars)
        assertEquals(4, summary.foundWords)
        assertTrue(summary.isMaster)
        assertNull(restarted.uiState.value.finaleSummary)
        assertFalse(withContext(Dispatchers.Main) { restarted.takeVictoryFireworks() })
        assertNull(open().ready().finaleSummary)
    }

    @Test fun finaleLevelsActionAcknowledgesBeforeNavigationAndDoesNotRepeat() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = {
            miniCampaignJson.replace("\"requiredStars\": 2", "\"requiredStars\": 5")
                .replace("\"requiredStars\": 1", "\"requiredStars\": 2")
        })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nрека\nторт\nрот" })
        val campaign = requireNotNull(campaignLevels.getCampaign())
        val migrated = progress.migrateCampaign(campaign, campaignWords.requireIndex())
        assertEquals(CampaignIdentity.of(campaign), migrated.campaignId)
        assertFalse(migrated.finaleReached)
        suspend fun open(number: String, repository: ProgressRepository = progress) =
            model(SavedStateHandle(mapOf("index" to number)), repository = repository,
                wordRepository = campaignWords, levelRepository = campaignLevels)
        suspend fun GameViewModel.takeFireworks() = withContext(Dispatchers.Main) { takeVictoryFireworks() }
        suspend fun finishCampaign(): GameViewModel {
            val first = open("1")
            first.ready()
            first.answer("карта")
            first.answer("река")
            val partial = first.answer("кот")
            assertNotNull(partial.levelComplete)
            assertNull(partial.finaleSummary)
            assertFalse(first.takeFireworks())

            val last = open("2")
            last.ready()
            last.answer("торт")
            assertTrue(last.await { it.finaleSummary != null }.finaleSummary?.isMaster == true)
            return last
        }

        val winner = finishCampaign()
        val reached = progress.observeCampaignProgress().first()
        assertTrue(reached.finaleReached)
        assertFalse(reached.finaleShown)
        assertTrue(winner.takeFireworks())
        assertFalse(winner.takeFireworks())
        val restored = open("2", ProgressRepository(store))
        assertNull(restored.ready().finaleSummary)
        assertFalse(restored.takeFireworks())
        withContext(Dispatchers.Main) { winner.onCloseFinale(true) }
        winner.await { it.returnLevels }
        assertTrue(progress.observeCampaignProgress().first().finaleShown)
        val reopened = open("1")
        assertNull(reopened.ready().finaleSummary)
        assertFalse(reopened.takeFireworks())
        val acknowledged = progress.observeCampaignProgress().first()
        assertTrue(acknowledged.finaleReached)
        assertTrue(acknowledged.finaleShown)
        progress.resetCampaignProgress()
        assertTrue(finishCampaign().takeFireworks())
        assertFalse(progress.observeCampaignProgress().first().finaleShown)

        // Повторный запуск открывает файл с победой, диалог которой не закрывали.
        withContext(Dispatchers.Main) { owners.forEach { it.viewModelStore.clear() } }
        scope.cancel()
        scope.coroutineContext.job.join()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        store = PreferenceDataStoreFactory.create(scope = scope) { File(directory, "progress.json") }
        progress = ProgressRepository(store)
        val restarted = open("2")
        assertNull(restarted.ready().finaleSummary)
        assertFalse(restarted.takeFireworks())

        // Миграция может пересчитать все звёзды без выставления флагов диалога.
        val key = com.example.sostavslova.data.jsonstore.stringPreferencesKey("campaignProgressV2")
        store.edit { preferences ->
            preferences[key] = org.json.JSONObject(requireNotNull(preferences[key]))
                .put("finaleReached", false).put("finaleShown", false).toString()
        }
        val recalculated = open("2")
        recalculated.ready()
        assertNull(recalculated.answer("рот").finaleSummary)
        assertFalse(recalculated.takeFireworks())
    }

    @Test fun v2ClosedRouteIsRejectedAndCorruptCampaignNeverFallsBack() = runTest {
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val closed = model(SavedStateHandle(mapOf("index" to "2")),
            wordRepository = campaignWords, levelRepository = campaignLevels)
        assertEquals(R.string.level_closed, closed.await { it.returnLevels }.levelsMessage)
        val corrupt = model(SavedStateHandle(mapOf("index" to "1")),
            levelRepository = LevelsRepository(readCampaign = { "broken" }))
        assertTrue(corrupt.await { it.loadError }.loadError)
        assertNull(corrupt.uiState.value.game)
    }

    @Test fun saveFailureKeepsAnswerRetryableAndDoesNotFinishOrDoubleWrite() = runTest {
        var fail = false
        val gate = CompletableDeferred<Unit>()
        var writes = 0
        val wrapped = object : DataStore<Preferences> {
            override val data = store.data
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                if (fail) { writes++; gate.await(); throw IOException("Synthetic write failure") }
                return store.updateData(transform)
            }
        }
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val campaign = requireNotNull(campaignLevels.getCampaign())
        val repository = ProgressRepository(wrapped)
        repository.migrateCampaign(campaign, campaignWords.requireIndex())
        val model = model(repository = repository, wordRepository = campaignWords,
            levelRepository = campaignLevels)
        model.ready()
        fail = true
        withContext(Dispatchers.Main) { model.onInputChanged("карта"); model.onSubmit(); model.onSubmit() }
        withContext(Dispatchers.Default) { withTimeout(10_000) { while (writes == 0) delay(10) } }
        assertTrue(model.uiState.value.busy)
        gate.complete(Unit)
        model.await { !it.busy }
        assertEquals(1, writes)
        assertEquals("карта", model.uiState.value.input)
        assertEquals(0, model.uiState.value.game?.foundCount)
        assertEquals(R.string.game_save_error, model.uiState.value.message?.text)
        assertFalse(model.uiState.value.returnLevels)
        fail = false
        model.answer("карта")
        assertEquals(listOf("карта"), progress.observeCampaignProgress().first().levels.getValue("картотека").found)
    }

    @Test fun repeatedSubmitAndHintDuringBusyAwardOnceAndSpendNothing() = runTest {
        val writes = AtomicInteger()
        val counted = object : DataStore<Preferences> {
            override val data = store.data
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                writes.incrementAndGet()
                return store.updateData(transform)
            }
        }
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val repository = ProgressRepository(counted)
        val model = model(repository = repository, wordRepository = campaignWords, levelRepository = campaignLevels)
        model.ready()
        writes.set(0)
        withContext(Dispatchers.Main) {
            model.onInputChanged("карта")
            repeat(4) { model.onSubmit() }
            repeat(4) { model.onHint() }
        }
        val state = model.await { !it.busy }
        // Повторные нажатия во время busy не создают вторую транзакцию ответа.
        assertEquals(1, writes.get())
        assertEquals(2, state.campaignLevel?.completedTaskIds?.size)
        assertEquals(2, requireNotNull(state.levelComplete).summary.stars)
        assertEquals(listOf(LevelAchievement.NO_HINTS, LevelAchievement.EXPERT,
            LevelAchievement.COLLECTOR),
            requireNotNull(state.levelComplete).summary.newAchievements.toList())
        // Подсказка во время busy не расходует бюджет и не открывает ступень.
        assertEquals(0, state.campaignLevel?.hints?.shownSteps)
        assertEquals(0, state.campaignLevel?.hints?.paidUnits)
        assertNull(state.campaignHint)
        val saved = repository.observeCampaignProgress().first().levels.getValue("картотека")
        assertEquals(listOf("карта"), saved.found)
        assertEquals(2, saved.completedTaskIds.size)
        assertEquals(setOf(LevelAchievement.NO_HINTS, LevelAchievement.EXPERT,
            LevelAchievement.COLLECTOR), saved.achievements)

        withContext(Dispatchers.Main) { model.onCloseLevelComplete(false) }
        val before = repository.observeCampaignProgress().first()
        val repeated = model.answer("КАРТА")
        assertEquals(R.string.answer_already_found, repeated.message?.text)
        assertEquals(before, repository.observeCampaignProgress().first())
        assertEquals(2, repeated.campaignLevel?.completedTaskIds?.size)
        assertNull(repeated.levelComplete)
    }

    @Test fun invalidAndClosedRouteReturnToMapWithoutWritingGame() = runTest {
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        for (index in listOf("bad", "0", "-1", "3", "999999999999")) {
            val model = model(SavedStateHandle(mapOf("index" to index)),
                wordRepository = campaignWords, levelRepository = campaignLevels)
            assertEquals(R.string.level_invalid, model.await { it.returnLevels }.levelsMessage)
        }
        val closed = model(SavedStateHandle(mapOf("index" to "2")),
            wordRepository = campaignWords, levelRepository = campaignLevels)
        assertEquals(R.string.level_closed, closed.await { it.returnLevels }.levelsMessage)
        assertTrue(progress.observeCampaignProgress().first().levels.isEmpty())
        assertNull(store.data.first()[com.example.sostavslova.data.jsonstore.stringPreferencesKey("currentGame")])
    }

    @Test fun routeAndProgressRestoreButOldDraftIsIgnoredAfterViewModelRecreation() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val campaign = requireNotNull(campaignLevels.getCampaign())
        progress.migrateCampaign(campaign, campaignWords.requireIndex())
        progress.submitCampaignAnswer(campaign, 1, "карта", campaignWords.requireIndex())
        val handle = SavedStateHandle(mapOf("index" to "1"))
        val model = model(handle, wordRepository = campaignWords, levelRepository = campaignLevels)
        model.ready()
        withContext(Dispatchers.Main) { model.onInputChanged("ЧеРнОвИк") }
        val snapshot = withContext(Dispatchers.Main) { handle.keys().associateWith { handle.get<Any?>(it) } }
        // Снимок старой версии с сохранённым черновиком также не восстанавливает ввод.
        val restored = model(SavedStateHandle(snapshot + mapOf(
            "game.input" to "Старый черновик", "game.source" to "картотека")),
            wordRepository = campaignWords, levelRepository = campaignLevels)
        val state = restored.ready()
        assertEquals("картотека", state.game?.word)
        assertEquals(listOf("карта"), state.game?.found)
        assertEquals("", state.input)
    }

    @Test fun onlyCommittedNewAnswerReopensItsGroupAndFailedToggleLeavesSavedState() = runTest {
        val campaign = requireNotNull(levels.getCampaign())
        val index = words.requireIndex()
        val source = campaign.levels.first().word
        val slot = CampaignProgressSlot.NORMAL
        progress.migrateCampaign(campaign, index)
        progress.submitCampaignAnswer(campaign, 1, "рот", index)
        progress.submitCampaignAnswer(campaign, 1, "торт", index)
        val model = model()
        assertEquals(emptySet<Int>(), model.ready().collapsedFoundLengths)
        withContext(Dispatchers.Main) {
            model.onToggleFoundGroup(3)
            model.onToggleFoundGroup(4)
        }
        model.await { it.collapsedFoundLengths == setOf(3, 4) }
        val reopened = model()
        assertEquals(setOf(3, 4), reopened.ready().collapsedFoundLengths)
        assertEquals(R.string.answer_already_found, reopened.answer("торт").message?.text)
        assertEquals(R.string.answer_unknown, reopened.answer("щщщ").message?.text)
        withContext(Dispatchers.Main) { reopened.onHint() }
        val hinted = reopened.await { !it.hintLoading }
        assertTrue(hinted.campaignHints.isNotEmpty())
        assertEquals(setOf(3, 4), hinted.collapsedFoundLengths)
        val accepted = reopened.answer("крот")
        assertEquals(listOf("рот", "торт", "крот"), accepted.game?.found?.toList())
        assertEquals(setOf(3), accepted.collapsedFoundLengths)
        assertEquals(setOf(3), progress.observeCampaignSnapshot(campaign, slot, source).first().collapsedFoundLengths)

        val fail = AtomicBoolean(false)
        val wrapped = object : DataStore<Preferences> {
            override val data = store.data
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                if (fail.get()) throw IOException("Synthetic group preference write failure")
                return store.updateData(transform)
            }
        }
        val repository = ProgressRepository(wrapped)
        val failingModel = model(repository = repository)
        failingModel.ready()
        val before = store.data.first()
        fail.set(true)
        withContext(Dispatchers.Main) { failingModel.onToggleFoundGroup(3) }
        val failure = failingModel.await { it.message?.text == R.string.game_save_error }
        assertTrue(failure.canPlay)
        assertEquals(setOf(3), failure.collapsedFoundLengths)
        fail.set(false)
        repository.awaitSaved()
        assertEquals(before, store.data.first())
    }

    @Test fun repeatedOpenDuringLoadAndRetainedOwnerDoNotSearchAgain() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaign = requireNotNull(campaignLevels.getCampaign())
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        progress.migrateCampaign(campaign, campaignWords.requireIndex())
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val reads = AtomicInteger()
        val computations = AtomicInteger()
        val countingDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                computations.incrementAndGet()
                Dispatchers.Default.dispatch(context, block)
            }
        }
        val countedWords = WordRepository({
            reads.incrementAndGet()
            entered.complete(Unit)
            release.await()
            "карта\nкрот\nкот\nторт\nрот"
        }, computationDispatcher = countingDispatcher)
        val handle = SavedStateHandle(mapOf("index" to "1"))
        val first = model(handle, wordRepository = countedWords, levelRepository = campaignLevels)
        val owner = owners.last()
        entered.await()
        withContext(Dispatchers.Main) { repeat(5) { first.onGameOpened() } }
        release.complete(Unit)
        val initial = first.ready()
        val count = computations.get()
        withContext(Dispatchers.Main) {
            first.onInputChanged("черновик")
            repeat(5) { first.onGameOpened() }
        }
        // Activity уничтожает экран, но сохраняет NavBackStackEntry и ViewModelStore.
        withContext(Dispatchers.Main) { first.onScreenClosed() }
        val retained = model(handle, wordRepository = countedWords, levelRepository = campaignLevels,
            retainedOwner = owner)
        assertSame(first, retained)
        progress.submitCampaignAnswer(campaign, 1, "карта", campaignWords.requireIndex())
        val updated = first.await { it.game?.foundCount == 1 }
        assertSame(initial.game?.allWords, updated.game?.allWords)
        assertEquals(listOf("карта"), updated.game?.found)
        assertEquals(1, updated.statistics.totalFound)
        assertEquals("", updated.input)
        assertEquals(1, reads.get())
        assertEquals(count, computations.get())
    }

    @Test fun lateHintResultCannotOverwriteNewerCampaignAnswerOrSpendOnResume() = runTest {
        val pauseNext = AtomicBoolean(false)
        val committed = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val wrapped = object : DataStore<Preferences> {
            override val data = store.data
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                val result = store.updateData(transform)
                if (pauseNext.compareAndSet(true, false)) {
                    committed.complete(Unit)
                    release.await()
                }
                return result
            }
        }
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val campaign = checkNotNull(campaignLevels.getCampaign())
        val model = model(repository = ProgressRepository(wrapped), wordRepository = campaignWords,
            levelRepository = campaignLevels)
        val initial = model.ready()
        pauseNext.set(true)
        withContext(Dispatchers.Main) { model.onHint() }
        committed.await()
        progress.submitCampaignAnswer(campaign, 1, "карта", campaignWords.requireIndex())
        val newer = model.await { "карта" in it.game?.found.orEmpty() }
        val snapshot = progress.observeCampaignProgress().first()
        withContext(Dispatchers.Main) {
            model.onInputChanged("новый ввод")
            repeat(5) { model.onGameOpened() }
        }
        release.complete(Unit)
        val state = model.await { !it.hintLoading }
        assertEquals(newer.campaignLevel, state.campaignLevel)
        assertEquals("новый ввод", state.input)
        assertSame(initial.game?.allWords, state.game?.allWords)
        assertEquals(snapshot, progress.observeCampaignProgress().first())
        assertEquals(1, snapshot.levels.getValue("картотека").hints.shownSteps)
    }

    @Test fun delayedLoadFromRemovedRouteCannotChangeNextLevelOrReturn() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaign = requireNotNull(campaignLevels.getCampaign())
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        progress.migrateCampaign(campaign, campaignWords.requireIndex())
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val readFinished = CompletableDeferred<Unit>()
        val delayedWords = WordRepository({
            withContext(NonCancellable) {
                entered.complete(Unit)
                release.await()
                readFinished.complete(Unit)
                "карта\nкрот\nкот\nторт\nрот"
            }
        })
        val first = model(SavedStateHandle(mapOf("index" to "1")),
            wordRepository = delayedWords, levelRepository = campaignLevels)
        val firstOwner = owners.last()
        entered.await()
        withContext(Dispatchers.Main) { firstOwner.viewModelStore.clear() }
        val second = model(SavedStateHandle(mapOf("index" to "1")),
            wordRepository = campaignWords, levelRepository = campaignLevels)
        second.ready()
        withContext(Dispatchers.Main) { second.onInputChanged("пар") }
        val before = second.uiState.value
        release.complete(Unit)
        readFinished.await()
        withContext(Dispatchers.Main) { first.onGameOpened() }
        assertEquals(before, second.uiState.value)
        assertEquals("картотека", second.uiState.value.game?.word)
        val returned = model(SavedStateHandle(mapOf("index" to "1")),
            wordRepository = campaignWords, levelRepository = campaignLevels)
        assertTrue(returned.ready().game?.found.orEmpty().isEmpty())
        assertEquals("", returned.uiState.value.input)
    }

    @Test fun missingOrCorruptMandatoryJsonFailsWithoutFallbackOrProgressReset() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val campaign = requireNotNull(campaignLevels.getCampaign())
        progress.migrateCampaign(campaign, campaignWords.requireIndex())
        val before = progress.observeCampaignProgress().first()
        for (failure in listOf(IOException("Missing JSON"), IllegalArgumentException("Corrupt JSON"))) {
            val model = model(meanings = RiddlesRepository { throw failure }, wordRepository = campaignWords, levelRepository = campaignLevels)
            val state = model.await { it.loadError }
            assertFalse(state.canPlay)
            assertTrue(state.riddles.isEmpty())
            val after = progress.observeCampaignProgress().first()
            // Открытие экрана отмечает визит и просмотренные объяснения, но не
            // сбрасывает и не переписывает сам прогресс кампании.
            assertEquals(before.levels, after.levels)
            assertEquals(before.highestUnlockedLevel, after.highestUnlockedLevel)
            assertEquals(before.finaleReached, after.finaleReached)
            assertEquals(before.finaleShown, after.finaleShown)
            assertEquals(before.campaignId, after.campaignId)
        }
    }

    @Test fun campaignSafeRiddleTextHasNoMetadataAndProgressSurvivesRecreation() = runTest {
        val meanings = RiddlesRepository { "Условное безопасное описание для синтетического теста" }
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val model = model(meanings = meanings, wordRepository = campaignWords, levelRepository = campaignLevels)
        val riddle = model.ready().riddles.getValue("riddle").single()
        assertNotNull(riddle.text)
        assertFalse(riddle.toString().contains("кот"))
        assertFalse(riddle.toString().contains("https"))
        model.answer("кот")
        val restored = model(meanings = meanings, wordRepository = campaignWords, levelRepository = campaignLevels).ready()
        assertTrue(restored.riddles.getValue("riddle").single().solved)
    }

    @Test fun oneCampaignAnswerWritesOnceAndShowsOneCompleteDialog() = runTest {
        val writes = AtomicInteger()
        val counted = object : DataStore<Preferences> {
            override val data = store.data
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                writes.incrementAndGet()
                return store.updateData(transform)
            }
        }
        val campaignLevels = LevelsRepository(readCampaign = { miniCampaignJson })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val model = model(repository = ProgressRepository(counted), wordRepository = campaignWords, levelRepository = campaignLevels)
        model.ready()
        writes.set(0)
        val answered = model.answer("карта")
        assertEquals(1, writes.get())
        assertEquals(2, answered.campaignLevel?.completedTaskIds?.size)
        assertEquals(2, requireNotNull(answered.levelComplete).summary.stars)
        assertTrue(LevelAchievement.NO_HINTS in requireNotNull(answered.levelComplete).summary.newAchievements)
        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(200) { model.events.first() } })
        withContext(Dispatchers.Main) { model.onCloseLevelComplete(false) }
        assertEquals(2, progress.observeCampaignProgress().first().highestUnlockedLevel)
        model.answer("КАРТА")
        withContext(Dispatchers.Main) { repeat(3) { model.onGameOpened() } }
        assertNull(withTimeoutOrNull(200) { model.events.first() })
    }

    @Test fun newTaskTypesAreExplainedAtTheirFirstActualLevelAndNeverRepeat() = runTest {
        val campaignLevels = LevelsRepository(readCampaign = { firstAppearanceCampaignJson() })
        val campaignWords = WordRepository({ "карта\nкрот\nкот\nторт\nрот" })
        val campaign = requireNotNull(campaignLevels.getCampaign())
        val seeded = org.json.JSONObject().put("version", 2).put("highestUnlockedLevel", 15)
        val savedLevels = org.json.JSONObject()
        campaign.levels.take(14).forEach { level ->
            savedLevels.put(level.word, org.json.JSONObject().put("completedTaskIds",
                org.json.JSONArray(level.tasks.map { it.id })))
        }
        seeded.put("levels", savedLevels)
        store.edit { it[com.example.sostavslova.data.jsonstore.stringPreferencesKey("campaignProgressV2")] = seeded.toString() }

        val fourteenth = model(SavedStateHandle(mapOf("index" to "14")),
            wordRepository = campaignWords, levelRepository = campaignLevels)
        val first = fourteenth.ready()
        assertEquals(listOf(com.example.sostavslova.core.TaskType.T6), first.explanations)
        assertEquals(setOf(com.example.sostavslova.core.TaskType.T6),
            progress.observeCampaignProgress().first().seenExplanations)
        withContext(Dispatchers.Main) { fourteenth.onDismissExplanations() }
        assertTrue(fourteenth.uiState.value.explanations.isEmpty())

        val reopened = model(SavedStateHandle(mapOf("index" to "14")),
            wordRepository = campaignWords, levelRepository = campaignLevels).ready()
        assertTrue(reopened.explanations.isEmpty())

        val fifteenth = model(SavedStateHandle(mapOf("index" to "15")),
            wordRepository = campaignWords, levelRepository = campaignLevels)
        val last = fifteenth.ready()
        assertEquals(listOf(com.example.sostavslova.core.TaskType.T7), last.explanations)
        assertEquals(setOf(com.example.sostavslova.core.TaskType.T6, com.example.sostavslova.core.TaskType.T7),
            progress.observeCampaignProgress().first().seenExplanations)

        val lastAgain = model(SavedStateHandle(mapOf("index" to "15")),
            wordRepository = campaignWords, levelRepository = campaignLevels).ready()
        assertTrue(lastAgain.explanations.isEmpty())
    }

    /** 15 уровней: T1 знаком с первого уровня, T6 впервые на 14, T7 — на 15. */
    private fun firstAppearanceCampaignJson(allStars: Boolean = false): String {
        val suffixes = "бвгдзлмнпсфхцчшщ"
        val levels = (1..15).joinToString(",") { number ->
            val word = "картотека" + suffixes[number - 1]
            val stage = when {
                number <= 3 -> 1
                number <= 5 -> 2
                number <= 8 -> 3
                number <= 10 -> 4
                number <= 13 -> 5
                else -> 6
            }
            val tasks = when (number) {
                14 -> """{"id":"count14","type":"T1","n":1},
                    {"id":"theme14","type":"T6","category":"test","n":1,"words":["кот"]}"""
                15 -> """{"id":"count15","type":"T1","n":1},
                    {"id":"contains15","type":"T7","letter":"р","n":1}"""
                else -> """{"id":"count$number","type":"T1","n":1}"""
            }
            val requiredStars = if (allStars && number >= 14) 2 else 1
            """{"number":$number,"word":"$word","stage":$stage,"requiredStars":$requiredStars,"tasks":[$tasks]}"""
        }
        val stages = """[{"number":1,"firstLevel":1,"lastLevel":3},
            {"number":2,"firstLevel":4,"lastLevel":5},
            {"number":3,"firstLevel":6,"lastLevel":8},
            {"number":4,"firstLevel":9,"lastLevel":10},
            {"number":5,"firstLevel":11,"lastLevel":13},
            {"number":6,"firstLevel":14,"lastLevel":15}]"""
        return """{"version":2,"countMinLength":4,"stages":$stages,"levels":[$levels]}"""
    }

}
