package com.example.sostavslova.data

import androidx.datastore.core.DataStore
import com.example.sostavslova.data.jsonstore.PreferenceDataStoreFactory
import com.example.sostavslova.data.jsonstore.Preferences
import com.example.sostavslova.data.jsonstore.PreferencesSerializer
import androidx.datastore.core.okio.OkioStorage
import com.example.sostavslova.data.jsonstore.edit
import com.example.sostavslova.data.jsonstore.stringPreferencesKey
import com.example.sostavslova.core.AnswerResult
import com.example.sostavslova.core.Campaign
import com.example.sostavslova.core.CampaignLevel
import com.example.sostavslova.core.CampaignProgress
import com.example.sostavslova.core.CampaignRules
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.GameState
import com.example.sostavslova.core.HintRules
import com.example.sostavslova.core.HintStatus
import com.example.sostavslova.core.HintWordData
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.core.Level
import com.example.sostavslova.core.Stage
import com.example.sostavslova.core.TaskType
import com.example.sostavslova.core.WordIndex
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import okio.Path.Companion.toPath
import okio.FileSystem

/** Реальный файловый DataStore (OkioStorage); тесты также запускаются обычным JUnit на JVM. */
class CampaignProgressRepositoryTest {
    @get:Rule val temporaryFolder = TemporaryFolder()
    private lateinit var directory: File
    private lateinit var scope: CoroutineScope
    private lateinit var store: ControlledStore
    private lateinit var repository: ProgressRepository
    private val key = stringPreferencesKey("campaignProgressV2")
    private val index = WordIndex(listOf("кот", "торт", "крот", "карта", "река", "актер"))
    private val campaign = Campaign(listOf(Stage(1, 1, 2)), listOf("картотека", "электрокарта").mapIndexed { i, word ->
        CampaignLevel(i + 1, word, 1, 2, listOf(
            CampaignTask.T1("count", 1), CampaignTask.T2("initial", 'к', 1),
            CampaignTask.T4("riddle", listOf("кот", "торт")),
        ))
    })

    @Test fun campaignHintReceivesLocalFamiliarityAndFallsBackWhenFileIsMissing() = runTest {
        val readers: List<suspend () -> String?> = listOf({ "2\n1\n" }, { null }, { "invalid" })
        for ((attempt, reader) in readers.withIndex()) {
            repository.clearAll()
            val words = WordRepository(readWords = { "колея\nстанция\n" }, readFamiliarity = reader)
            val hintIndex = words.requireIndex()
            val sourceWord = "колеястанция"
            val fixture = Campaign(listOf(Stage(1, 1, 1)), listOf(
                CampaignLevel(1, sourceWord, 1, 1, listOf(CampaignTask.T1("count", 1))),
            ))
            repository.migrateCampaign(fixture, hintIndex)
            val current = checkNotNull(CampaignRules.openLevel(fixture, snapshot(), 1, hintIndex))
            val metadata = words.hintWordData(current.game.allWords)
            assertEquals(current.game.allWords.toSet(), metadata.keys)
            val hint = checkNotNull(repository.requestCampaignHint(fixture, 1, 0, hintIndex, metadata))
            assertEquals(if (attempt == 0) "колея" else "станция", hint.state.hints.ladder.target?.word)
            assertEquals(1, hint.state.hints.paidUnits)
            assertEquals(hint.state.hints, checkNotNull(snapshot().levels[sourceWord]).hints)
            assertNull(repository.requestCampaignHint(fixture, 1, 0, hintIndex, metadata))
        }
    }

    @Test fun missingLettersKeepExactDetailsAndDoNotChangeSavedProgress() = runTest {
        val exactIndex = WordIndex(listOf("бык", "тир", "ветеран"))
        val fixture = Campaign(listOf(Stage(1, 1, 1)), listOf(
            CampaignLevel(1, "вегетарианец", 1, 1, listOf(CampaignTask.T1("count", 1))),
        ))
        repository.migrateCampaign(fixture, exactIndex)
        val before = store.data.first()
        repeat(2) {
            val result = repository.submitCampaignAnswerWithTransitions(fixture, 1, "бык", exactIndex)
            assertEquals(AnswerResult.LETTERS_MISSING, result.submission.result)
            assertEquals(com.example.sostavslova.core.MissingLetter('б', 0, 1), result.submission.missingLetter)
            assertFalse(result.submission.probabilistic)
            assertTrue(result.submission.evaluation.state.game.found.isEmpty())
            assertTrue(result.submission.evaluation.newlyCompletedTaskIds.isEmpty())
            assertFalse(result.openedNextLevel)
            assertEquals(before, store.data.first())
        }
    }

    @Before fun setUp() {
        directory = temporaryFolder.newFolder()
        openStore()
    }

    private fun openStore() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        store = ControlledStore(PreferenceDataStoreFactory.create(
            storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) {
                File(directory, "campaign.json").absolutePath.toPath()
            },
            scope = scope,
        ))
        repository = ProgressRepository(store)
    }

    private suspend fun restart() {
        scope.cancel()
        scope.coroutineContext.job.join()
        openStore()
    }

    @After fun tearDown() = runTest {
        scope.cancel()
        scope.coroutineContext.job.join()
    }

    private suspend fun snapshot() = repository.observeCampaignProgress().first()
    private suspend fun answer(word: String, level: Int = 1) =
        repository.submitCampaignAnswer(campaign, level, word, index)

    @Test fun oldSavedDefinitionIsRemovedWithoutResettingWordsStarsOrHintCounters() = runTest {
        val raw = """{"version":2,"highestUnlockedLevel":2,"lastVisitedLevel":1,"levels":{"картотека":{
            "found":["крот"],"completedTaskIds":["count","initial"],"hints":{
            "target":{"word":"торт","taskId":"riddle","taskType":"T4"},
            "steps":[{"stage":"DEFINITION","text":"Синтетическое прежнее описание","wiktionary":false},
                     {"stage":"LENGTH","length":4},
                     {"stage":"FIRST_LETTER","text":"т","revealedPositions":[0]},
                     {"stage":"ANSWER","text":"торт","revealedPositions":[0,1,2,3]}],
            "nextStepIndex":3,"revealedPositions":[0],"shownSteps":7,"paidUnits":2}}}}"""
        val unrelatedTime = com.example.sostavslova.data.jsonstore.longPreferencesKey("synthetic_play_time")
        store.edit { it[key] = raw; it[unrelatedTime] = 1234L }
        val migrated = snapshot()
        val saved = migrated.levels.getValue("картотека")
        assertEquals(listOf("крот"), saved.found)
        assertEquals(setOf("count", "initial"), saved.completedTaskIds)
        assertEquals(2, migrated.highestUnlockedLevel)
        assertEquals(1, migrated.lastVisitedLevel)
        assertEquals(7, saved.hints.shownSteps)
        assertEquals(2, saved.hints.paidUnits)
        assertEquals("торт", saved.hints.ladder.target?.word)
        assertEquals(2, saved.hints.ladder.nextStepIndex)
        assertEquals(setOf(0), saved.hints.ladder.revealedPositions)
        assertTrue(saved.hints.ladder.steps.none { it.stage == com.example.sostavslova.core.HintStage.DEFINITION })
        repository.markCampaignExplanationSeen(TaskType.T4) // Persist sanitized DTO.
        assertFalse(checkNotNull(store.data.first()[key]).contains("Синтетическое прежнее описание"))
        assertEquals(1234L, store.data.first()[unrelatedTime])
        restart()
        assertEquals(saved, snapshot().levels.getValue("картотека"))
        assertEquals(1234L, store.data.first()[unrelatedTime])
    }

    @Test fun oldLetterPurchaseMigratesWithoutReplayChargeAndSurvivesNewStore() = runTest {
        store.edit { it[key] = """{"version":2,"highestUnlockedLevel":2,"levels":{"картотека":{
            "found":["крот"],"completedTaskIds":["count","initial"],"hints":{
            "ownedContentVersion":1,
            "target":{"word":"торт","taskId":"riddle","taskType":"T4"},
            "steps":[{"stage":"THEME","text":"Синтетическая тема"},
                     {"stage":"DEFINITION","text":"Синтетическое описание"},
                     {"stage":"LENGTH","length":4},
                     {"stage":"FIRST_LETTER","text":"т","revealedPositions":[0]},
                     {"stage":"PATTERN","text":"т__т","revealedPositions":[0,3]},
                     {"stage":"ANSWER","text":"торт","revealedPositions":[0,1,2,3]}],
            "nextStepIndex":4,"revealedPositions":[0],"shownSteps":7,"paidUnits":2}}}}""" }
        val before = snapshot()
        val restored = checkNotNull(CampaignRules.openLevel(campaign, before, 1, index))
        assertEquals(listOf("т___"), restored.hints.ladder.shown.map { it.text })
        assertEquals(4, restored.hints.ladder.steps.size)
        assertEquals(2, restored.hints.paidUnits)
        assertEquals(1, HintRules.nextCost(restored))
        val bought = checkNotNull(repository.requestCampaignHint(campaign, 1, 7, index))
        assertEquals(HintStatus.SHOWN, bought.status)
        assertEquals("т__т", bought.step?.text)
        assertEquals(3, bought.state.hints.paidUnits)
        assertEquals(8, bought.state.hints.shownSteps)
        val persisted = snapshot()
        assertEquals(before.levels.getValue("картотека").found, persisted.levels.getValue("картотека").found)
        assertEquals(before.levels.getValue("картотека").completedTaskIds,
            persisted.levels.getValue("картотека").completedTaskIds)
        assertEquals(2, persisted.highestUnlockedLevel)
        assertFalse(checkNotNull(store.data.first()[key]).contains("Синтетическое"))
        assertNull(repository.requestCampaignHint(campaign, 1, 7, index))
        assertEquals(persisted, snapshot())
        restart()
        assertEquals(persisted, snapshot())
        assertEquals(bought.state.hints, CampaignRules.openLevel(campaign, snapshot(), 1, index)?.hints)
        assertNull(repository.requestCampaignHint(campaign, 1, 7, index))
        assertEquals(persisted, snapshot())
        val next = checkNotNull(repository.requestCampaignHint(campaign, 1, 8, index))
        assertEquals(3, next.step?.revealedPositions?.size)
        assertEquals(4, next.state.hints.paidUnits)
    }

    @Test fun achievementsAreGrantedInAnswerTransactionAndNeverRepeated() = runTest {
        val first = repository.submitCampaignAnswerWithTransitions(campaign, 1, "крот", index)
        assertEquals(AnswerResult.CORRECT, first.submission.result)
        assertEquals(listOf(1 to LevelAchievement.NO_HINTS, 1 to LevelAchievement.EXPERT),
            first.newAchievements)
        assertEquals(1, store.calls.get())

        val second = repository.submitCampaignAnswerWithTransitions(campaign, 1, "карта", index)
        assertEquals(listOf(1 to LevelAchievement.COLLECTOR, 1 to LevelAchievement.EXPLORER),
            second.newAchievements)
        val third = repository.submitCampaignAnswerWithTransitions(campaign, 1, "река", index)
        assertTrue(third.newAchievements.isEmpty())
        val saved = snapshot().levels.getValue("картотека")
        assertEquals(setOf(LevelAchievement.NO_HINTS, LevelAchievement.EXPERT,
            LevelAchievement.COLLECTOR, LevelAchievement.EXPLORER), saved.achievements)
        assertEquals(listOf("крот", "карта", "река"), saved.found)
        // Выдача только читает звёзды, доступ и бюджет подсказок.
        val after = snapshot()
        assertEquals(2, CampaignRules.summary(campaign, after).stars)
        assertEquals(2, after.highestUnlockedLevel)
        val open = checkNotNull(CampaignRules.openLevel(campaign, after, 1, index))
        assertEquals(5, HintRules.budget(open).remaining)

        val repeated = repository.submitCampaignAnswerWithTransitions(campaign, 1, "карта", index)
        assertEquals(AnswerResult.ALREADY_FOUND, repeated.submission.result)
        assertTrue(repeated.newAchievements.isEmpty())
        assertEquals(saved, snapshot().levels.getValue("картотека"))

        val otherLevel = repository.submitCampaignAnswerWithTransitions(campaign, 2, "крот", index)
        assertEquals(listOf(2 to LevelAchievement.NO_HINTS, 2 to LevelAchievement.EXPERT),
            otherLevel.newAchievements)
        assertEquals(saved, snapshot().levels.getValue("картотека"))
        assertEquals(setOf(LevelAchievement.NO_HINTS, LevelAchievement.EXPERT),
            snapshot().levels.getValue("электрокарта").achievements)
    }

    @Test fun firstHintStepSetsPersistentFlagInTheSameWrite() = runTest {
        val hint = checkNotNull(repository.requestCampaignHint(campaign, 1, 0, index))
        assertEquals(HintStatus.SHOWN, hint.status)
        val saved = snapshot().levels.getValue("картотека")
        assertTrue(saved.hintsUsed)
        assertEquals(1, saved.hints.shownSteps)
        repository.submitCampaignAnswerWithTransitions(campaign, 1, "карта", index)
        assertTrue(snapshot().levels.getValue("картотека").hintsUsed)
        restart()
        assertTrue(snapshot().levels.getValue("картотека").hintsUsed)
    }

    @Test fun achievementsSurviveFileReopenAndSourceReplacementIndependentlyPerLevel() = runTest {
        val words = WordIndex(listOf("абв", "абвгдеж"))
        val original = Campaign(listOf(Stage(1, 1, 2)), listOf("абвгдежзий", "абвгдежзийк").mapIndexed { i, word ->
            CampaignLevel(i + 1, word, 1, 1, listOf(CampaignTask.T1("count", 1)))
        })
        val expected = setOf(LevelAchievement.NO_HINTS, LevelAchievement.EXPERT,
            LevelAchievement.COLLECTOR, LevelAchievement.EXPLORER, LevelAchievement.LONG_WORD)
        for (number in 1..2) {
            val update = repository.submitCampaignAnswerWithTransitions(original, number, "абвгдеж", words)
            assertEquals(expected.map { number to it }, update.newAchievements)
        }
        val before = snapshot()
        restart()
        assertEquals(before, snapshot())
        val replacement = original.copy(levels = original.levels.map {
            if (it.number == 1) it.copy(word = "хлопкопункт") else it
        })
        val migrated = repository.migrateCampaign(replacement, words)
        assertEquals(expected, migrated.levels.getValue("хлопкопункт").achievements)
        assertTrue(migrated.levels.getValue("хлопкопункт").found.isEmpty())
        assertTrue(migrated.levels.getValue("хлопкопункт").completedTaskIds.isEmpty())
        assertEquals(before.levels.getValue("абвгдежзийк"), migrated.levels.getValue("абвгдежзийк"))
        restart()
        assertEquals(migrated, repository.migrateCampaign(replacement, words))
        val repeat = repository.submitCampaignAnswerWithTransitions(replacement, 2, "абв", words)
        assertTrue(repeat.newAchievements.isEmpty())
        assertEquals(expected, snapshot().levels.getValue("хлопкопункт").achievements)
    }

    @Test fun twoFreeT4HintsAllowNoHintsAfterRestartAndReconciliation() = runTest {
        val level = campaign.levels.first().let { it.copy(requiredStars = it.maxStars) }
        val strict = campaign.copy(stages = listOf(Stage(1, 1, 1)), levels = listOf(level))
        repository.migrateCampaign(strict, index)
        repeat(2) { step ->
            val hint = checkNotNull(repository.requestCampaignHint(strict, 1, step, index))
            assertEquals(HintStatus.SHOWN, hint.status)
            assertEquals(0, hint.state.hints.paidUnits)
            assertEquals(5, HintRules.budget(hint.state).remaining)
            val target = checkNotNull(hint.state.hints.ladder.target).word
            val update = repository.submitCampaignAnswerWithTransitions(strict, 1, target, index)
            assertFalse(update.newAchievements.any { it.second == LevelAchievement.NO_HINTS })
        }
        val hinted = snapshot()
        val saved = hinted.levels.getValue(level.word)
        assertTrue(saved.hintsUsed)
        assertEquals(false, saved.paidHintsUsed)
        assertEquals(2, saved.hints.shownSteps)
        restart()
        assertEquals(hinted, snapshot())
        assertEquals(hinted, repository.migrateCampaign(strict, index))
        val passed = repository.submitCampaignAnswerWithTransitions(strict, 1, "крот", index)
        assertTrue(passed.levelPassedNow)
        assertTrue(1 to LevelAchievement.NO_HINTS in passed.newAchievements)
        repository.submitCampaignAnswerWithTransitions(strict, 1, "карта", index)
        val open = checkNotNull(CampaignRules.openLevel(strict, snapshot(), 1, index))
        assertEquals(1, HintRules.budget(open).earned)
        assertEquals(6, HintRules.budget(open).remaining)
        val completed = snapshot()
        restart()
        assertEquals(completed, repository.migrateCampaign(strict, index))
        repository.resetCampaignProgress()
        assertTrue(snapshot().levels.isEmpty())
        repository.submitCampaignAnswerWithTransitions(campaign, 1, "крот", index)
        val fresh = snapshot().levels.getValue("картотека")
        assertFalse(fresh.hintsUsed)
        assertEquals(false, fresh.paidHintsUsed)
        assertEquals(setOf(LevelAchievement.NO_HINTS, LevelAchievement.EXPERT), fresh.achievements)
    }

    @Test fun repeatedMigrationOfUnaddressableAchievementsDoesNotCreateMoreArchives() = runTest {
        store.edit { it[key] = """{"version":2,"levels":{"прежнее":{
            "found":["кот"],"achievements":["GIANT"],"hintsUsed":true}}}""" }
        val migrated = repository.migrateCampaign(campaign, index)
        assertEquals(setOf(LevelAchievement.GIANT), migrated.levels.getValue("прежнее").achievements)
        val persisted = store.data.first()
        restart()
        assertEquals(migrated, repository.migrateCampaign(campaign, index))
        assertEquals(persisted, store.data.first())
    }

    @Test fun oneAnswerPersistsSeveralStarsAndUnlockInOneTransactionAndOneSnapshot() = runTest {
        assertEquals(CampaignProgress(), snapshot())
        val result = answer(" КРОТ ")
        assertEquals(AnswerResult.CORRECT, result.result)
        assertEquals(setOf("count", "initial"), result.evaluation.newlyCompletedTaskIds)
        assertEquals(1, store.calls.get())
        assertEquals(1, store.committed.size)
        val observed = snapshot()
        assertEquals(listOf("крот"), observed.levels.getValue("картотека").found)
        assertEquals(2, observed.highestUnlockedLevel)
        assertNull(observed.lastVisitedLevel)
        val summary = CampaignRules.summary(campaign, observed)
        assertEquals(2, summary.stars)
        assertEquals(1, summary.foundWords)
        assertEquals(1, summary.passedLevels)
        assertEquals(setOf(key), store.committed.single().asMap().keys)
    }

    @Test fun completeSnapshotIncludingHintLadderAndFinaleSurvivesRestart() = runTest {
        answer("крот")
        repeat(3) { step ->
            assertEquals(HintStatus.SHOWN,
                repository.requestCampaignHint(campaign, 1, step, index)?.status)
        }
        answer("кот")
        answer("торт")
        answer("крот", 2)
        repository.visitCampaignLevel(campaign, 2)
        repository.visitCampaignLevel(campaign, 1)
        assertTrue(repository.markCampaignExplanationSeen(TaskType.T4))
        assertTrue(repository.consumeCampaignFinaleDialog())
        val before = snapshot()
        assertEquals(setOf("кот", "торт"), before.levels.getValue("картотека").solvedRiddleTargets)
        val hints = before.levels.getValue("картотека").hints
        assertEquals(3, hints.shownSteps)
        assertEquals(2, hints.paidUnits)
        assertNotNull(hints.ladder.target)
        assertTrue(hints.ladder.revealedPositions.isNotEmpty())
        assertTrue(before.finaleReached)
        assertTrue(before.finaleShown)
        restart()
        assertEquals(before, snapshot())
        assertEquals(1, snapshot().lastVisitedLevel)
        assertEquals(2, snapshot().highestUnlockedLevel)
        assertEquals(setOf(TaskType.T4), snapshot().seenExplanations)
        assertFalse(repository.consumeCampaignFinaleDialog())
        assertFalse(repository.markCampaignExplanationSeen(TaskType.T4))
        assertNull(repository.requestCampaignHint(campaign, 1, 2, index))
        assertEquals(before, snapshot())
    }

    @Test fun pendingFinaleSurvivesStoreRestartAndFailedAcknowledgementUntilClosed() = runTest {
        assertFalse(repository.consumeCampaignFinaleDialog())
        answer("крот")
        assertFalse(snapshot().finaleReached)
        answer("крот", 2)
        val pending = snapshot()
        assertTrue(pending.finaleReached)
        assertFalse(pending.finaleShown)
        restart()
        assertEquals(pending, snapshot())
        store.failNext.set(true)
        assertTrue(runCatching { repository.consumeCampaignFinaleDialog() }.exceptionOrNull() is IOException)
        assertEquals(pending, snapshot())
        assertTrue(repository.consumeCampaignFinaleDialog())
        restart()
        assertTrue(snapshot().finaleShown)
        repository.visitCampaignLevel(campaign, 1)
        answer("кот")
        answer("торт")
        answer("кот", 2)
        answer("торт", 2)
        val summary = CampaignRules.summary(campaign, snapshot())
        assertTrue(summary.isMaster)
        assertEquals(6, summary.foundWords)
        assertFalse(repository.consumeCampaignFinaleDialog())
        assertTrue(snapshot().finaleReached)
    }

    @Test fun sameAnswerOnTwoLevelsIsIndependentAndReplacedSourceHasNoStars() = runTest {
        answer("крот")
        answer("крот", 2)
        val saved = snapshot()
        assertEquals(listOf("крот"), saved.levels.getValue("картотека").found)
        assertEquals(listOf("крот"), saved.levels.getValue("электрокарта").found)
        assertEquals(2, CampaignRules.summary(campaign, saved).foundWords)
        assertEquals(4, CampaignRules.summary(campaign, saved).stars)
        val replaced = campaign.copy(levels = listOf(campaign.levels[0].copy(word = "картограф")) + campaign.levels.drop(1))
        assertEquals(0, CampaignRules.stars(replaced.levels.first(), saved))
        assertEquals(2, CampaignRules.summary(replaced, saved).stars)
    }

    @Test fun hundredConcurrentDistinctAnswersAcrossTwoRepositoryInstancesNeverLoseUpdates() = runTest {
        val letters = "бвгдежзийк"
        val words = letters.flatMap { a -> letters.filter { it != a }.flatMap { b ->
            letters.filter { it != a && it != b }.map { c -> "а$a$b$c" }
        } }.take(100)
        val dictionary = WordIndex(words)
        val level = CampaignLevel(1, "а$letters", 1, 2,
            listOf(CampaignTask.T1("hundred", 100), CampaignTask.T2("initial", 'а', 100)))
        val model = Campaign(listOf(Stage(1, 1, 1)), listOf(level))
        val otherRepository = ProgressRepository(store)
        val observedFinal = async(Dispatchers.Default) {
            repository.observeCampaignProgress().first { state ->
                val count = state.levels[level.word]?.found.orEmpty().size
                assertEquals(if (count == 100) 2 else 0, CampaignRules.summary(model, state).stars)
                assertEquals(count == 100, state.finaleReached)
                count == 100
            }
        }
        coroutineScope {
            words.forEachIndexed { i, word -> launch(Dispatchers.Default) {
                val writer = if (i % 2 == 0) repository else otherRepository
                assertEquals(AnswerResult.CORRECT, writer.submitCampaignAnswer(model, 1, word, dictionary).result)
            } }
        }
        val saved = snapshot()
        assertEquals(saved, observedFinal.await())
        assertEquals(words.toSet(), saved.levels.getValue(level.word).found.toSet())
        assertEquals(100, saved.levels.getValue(level.word).found.size)
        assertEquals(2, CampaignRules.summary(model, saved).stars)
        assertTrue(saved.finaleReached)
        assertEquals(100, store.calls.get())
        restart()
        assertEquals(saved, snapshot())
    }

    @Test fun concurrentAnswerAndPaidHintPreserveBothUpdatesAndEarnedBudget() = runTest {
        val level = campaign.levels.first().copy(requiredStars = 1, tasks = listOf(CampaignTask.T1("count", 10)))
        val model = campaign.copy(levels = listOf(level))
        for (word in listOf("кот", "торт", "карта")) repository.submitCampaignAnswer(model, 1, word, index)
        val otherRepository = ProgressRepository(store)
        coroutineScope {
            val submitted = async(Dispatchers.Default) { repository.submitCampaignAnswer(model, 1, "крот", index) }
            val hinted = async(Dispatchers.Default) { otherRepository.requestCampaignHint(model, 1, 0, index) }
            assertEquals(AnswerResult.CORRECT, submitted.await().result)
            assertEquals(HintStatus.SHOWN, hinted.await()?.status)
        }
        val current = requireNotNull(CampaignRules.openLevel(model, snapshot(), 1, index))
        assertEquals(setOf("кот", "торт", "карта", "крот"), current.game.found.toSet())
        assertEquals(1, current.hints.shownSteps)
        assertEquals(1, current.hints.paidUnits)
        assertEquals(1, HintRules.budget(current).earned)
        assertEquals(5, HintRules.budget(current).remaining)
    }

    @Test fun repeatedAnswerAndConcurrentReplayOfHintDoNotAwardOrSpendTwice() = runTest {
        answer("крот")
        val before = snapshot()
        assertEquals(AnswerResult.ALREADY_FOUND, answer("КРОТ").result)
        assertEquals(before, snapshot())
        val results = coroutineScope {
            List(20) { async(Dispatchers.Default) { repository.requestCampaignHint(campaign, 1, 0, index) } }.map { it.await() }
        }
        assertEquals(1, results.count { it?.status == HintStatus.SHOWN })
        val once = snapshot()
        assertEquals(1, once.levels.getValue("картотека").hints.shownSteps)
        assertEquals(false, once.levels.getValue("картотека").paidHintsUsed)
        restart()
        assertNull(repository.requestCampaignHint(campaign, 1, 0, index))
        assertEquals(once, snapshot())
        val paidResults = coroutineScope {
            List(20) { async(Dispatchers.Default) { repository.requestCampaignHint(campaign, 1, 1, index) } }.map { it.await() }
        }
        assertEquals(1, paidResults.count { it?.status == HintStatus.SHOWN })
        val paid = snapshot().levels.getValue("картотека")
        assertEquals(2, paid.hints.shownSteps)
        assertEquals(1, paid.hints.paidUnits)
        assertEquals(true, paid.paidHintsUsed)
        assertTrue(LevelAchievement.NO_HINTS in paid.achievements)
        restart()
        assertEquals(paid, repository.migrateCampaign(campaign, index).levels.getValue("картотека"))
    }

    @Test fun writeFailureDoesNotPublishAnswerStarsUnlockOrHintCostAndRetrySucceeds() = runTest {
        store.failNext.set(true)
        assertTrue(runCatching { answer("крот") }.exceptionOrNull() is IOException)
        assertEquals(CampaignProgress(), snapshot())
        assertTrue(store.committed.isEmpty())
        assertEquals(AnswerResult.CORRECT, answer("крот").result)
        repository.requestCampaignHint(campaign, 1, 0, index) // Бесплатная первая буква T4.
        val before = snapshot()
        assertEquals(false, before.levels.getValue("картотека").paidHintsUsed)
        store.failNext.set(true)
        assertTrue(runCatching { repository.requestCampaignHint(campaign, 1, 1, index) }.exceptionOrNull() is IOException)
        assertEquals(before, snapshot())
        assertEquals(HintStatus.SHOWN, repository.requestCampaignHint(campaign, 1, 1, index)?.status)
        assertEquals(1, snapshot().levels.getValue("картотека").hints.paidUnits)
        assertEquals(true, snapshot().levels.getValue("картотека").paidHintsUsed)
    }

    @Test fun t9ReplacesCoveredTargetAndChargesExactlyOnceAfterRestart() = runTest {
        val task = CampaignTask.T9("l1-t9", 2)
        val level = CampaignLevel(1, "картотека", null, 1, listOf(task))
        val fixture = Campaign(emptyList(), listOf(level))
        val words = WordIndex(listOf("крот", "ток", "торт"))
        val metadata = mapOf("крот" to HintWordData(), "ток" to HintWordData(),
            "торт" to HintWordData(familiar = true))
        repository.migrateCampaign(fixture, words)
        assertTrue(repository.markCampaignExplanationSeen(task.type))
        val bought = checkNotNull(repository.requestCampaignHint(fixture, 1, 0, words, metadata))
        assertEquals("торт", bought.state.hints.ladder.target?.word)
        val covered = repository.submitCampaignAnswerWithTransitions(fixture, 1, "ток", words)
        assertFalse(covered.levelPassedNow)
        val before = snapshot()
        restart()
        assertEquals(before, repository.migrateCampaign(fixture, words))
        val reopened = checkNotNull(CampaignRules.openLevel(fixture, snapshot(), 1, words))
        assertEquals(bought.step, HintRules.currentStep(reopened))
        assertEquals(1, reopened.hints.paidUnits)
        assertNull(repository.requestCampaignHint(fixture, 1, 0, words))

        store.failNext.set(true)
        assertTrue(runCatching { repository.requestCampaignHint(fixture, 1, 1, words) }.exceptionOrNull() is IOException)
        assertEquals(before, snapshot())
        val replacement = checkNotNull(repository.requestCampaignHint(fixture, 1, 1, words))
        assertEquals(HintStatus.SHOWN, replacement.status)
        assertEquals("крот", replacement.state.hints.ladder.target?.word)
        assertEquals(2, replacement.state.hints.paidUnits)
        assertEquals(1, replacement.state.hints.ladder.nextStepIndex)
        assertNull(repository.requestCampaignHint(fixture, 1, 1, words))
        val after = snapshot()
        assertEquals(replacement.state.hints, after.levels.getValue(level.word).hints)
        assertEquals(setOf("торт", "крот"), after.hintedWords)
        assertEquals(true, after.levels.getValue(level.word).paidHintsUsed)
        assertEquals(setOf(TaskType.T9), after.seenExplanations)
        restart()
        assertEquals(after, snapshot())
        assertTrue(repository.submitCampaignAnswerWithTransitions(fixture, 1, "крот", words).levelPassedNow)
    }

    @Test fun hintRefusedForEmptyBudgetDoesNotRecordAnotherPayment() = runTest {
        val target = "электрокарт"
        val words = WordIndex(listOf(target))
        val level = CampaignLevel(1, "электрокарта", 1, 1, listOf(CampaignTask.T4("riddle", listOf(target))))
        val model = Campaign(listOf(Stage(1, 1, 1)), listOf(level))
        repository.selectCampaignHintTask(model, 1, "riddle", words)
        assertEquals(false, snapshot().levels.getValue(level.word).paidHintsUsed)
        repeat(6) { step ->
            val hint = checkNotNull(repository.requestCampaignHint(model, 1, step, words))
            assertEquals(HintStatus.SHOWN, hint.status)
            assertEquals(step, hint.state.hints.paidUnits)
            assertEquals(5 - step, HintRules.budget(hint.state).remaining)
        }
        val before = snapshot()
        val refused = checkNotNull(repository.requestCampaignHint(model, 1, 6, words))
        assertEquals(HintStatus.BUDGET_EXHAUSTED, refused.status)
        assertNull(refused.step)
        assertEquals(before, snapshot())
    }

    @Test fun cancellationWhileAnswerWaitsForCommitCannotLoseAcceptedWrite() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        store.beforeCommit = { entered.complete(Unit); release.await() }
        val ui = launch(Dispatchers.Default) { answer("крот") }
        entered.await()
        assertEquals(CampaignProgress(), snapshot())
        ui.cancel()
        release.complete(Unit)
        ui.join()
        store.beforeCommit = null
        assertEquals(listOf("крот"), snapshot().levels.getValue("картотека").found)
        assertEquals(2, snapshot().highestUnlockedLevel)
        restart()
        assertEquals(2, CampaignRules.summary(campaign, snapshot()).stars)
    }

    @Test fun hintResultIsNotReturnedBeforeCommitAndNavigationCancellationPreservesCost() = runTest {
        repository.requestCampaignHint(campaign, 1, 0, index)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val returned = AtomicBoolean(false)
        store.beforeCommit = { entered.complete(Unit); release.await() }
        val ui = launch(Dispatchers.Default) {
            repository.requestCampaignHint(campaign, 1, 1, index)
            returned.set(true)
        }
        entered.await()
        assertFalse(returned.get())
        assertEquals(0, snapshot().levels.getValue("картотека").hints.paidUnits)
        ui.cancel()
        release.complete(Unit)
        ui.join()
        store.beforeCommit = null
        restart()
        assertEquals(2, snapshot().levels.getValue("картотека").hints.shownSteps)
        assertEquals(1, snapshot().levels.getValue("картотека").hints.paidUnits)
        assertNull(repository.requestCampaignHint(campaign, 1, 1, index))
    }

    @Test fun explanationAndFinaleFlagsAreCommittedOnceAndFailureAllowsRetry() = runTest {
        store.failNext.set(true)
        assertTrue(runCatching { repository.markCampaignExplanationSeen(TaskType.T2) }.exceptionOrNull() is IOException)
        assertTrue(snapshot().seenExplanations.isEmpty())
        val before = store.calls.get()
        assertTrue(repository.markCampaignExplanationSeen(TaskType.T2))
        assertEquals(before + 1, store.calls.get())
        assertFalse(repository.markCampaignExplanationSeen(TaskType.T2))
        assertFalse(repository.consumeCampaignFinaleDialog())
        answer("крот")
        answer("крот", 2)
        store.failNext.set(true)
        assertTrue(runCatching { repository.consumeCampaignFinaleDialog() }.exceptionOrNull() is IOException)
        assertFalse(snapshot().finaleShown)
        assertTrue(repository.consumeCampaignFinaleDialog())
        assertFalse(repository.consumeCampaignFinaleDialog())
    }

    @Test fun absentDtoFieldsDefaultAndLegacySaveRemainsReadableAndIndependent() = runTest {
        store.edit {
            it[stringPreferencesKey("currentGame")] = """{"word":"торт","found":["рот"]}"""
            it[key] = """{"levels":{"картотека":{"found":["крот"]}}}"""
        }
        val legacy = store.data.first()[stringPreferencesKey("currentGame")]
        assertEquals("""{"word":"торт","found":["рот"]}""", legacy)
        val saved = snapshot()
        assertEquals(1, saved.highestUnlockedLevel)
        assertNull(saved.lastVisitedLevel)
        assertTrue(saved.seenExplanations.isEmpty())
        assertTrue(saved.levels.getValue("картотека").completedTaskIds.isEmpty())
        repository.markCampaignExplanationSeen(TaskType.T1)
        assertEquals(legacy, store.data.first()[stringPreferencesKey("currentGame")])
        store.edit { it[stringPreferencesKey("currentGame")] = """{"word":"торт","found":["рот"]}""" }
        assertEquals(saved.levels, snapshot().levels)
    }

    @Test fun closedRoutesInvalidAnswersAndUnreadableVersionsCannotOverwriteProgress() = runTest {
        assertTrue(runCatching { answer("крот", 2) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { repository.visitCampaignLevel(campaign, 2) }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(AnswerResult.TOO_SHORT, answer("к").result)
        assertEquals(AnswerResult.NOT_FOUND, answer("выдумка").result)
        assertEquals(CampaignProgress(), snapshot())
        for (raw in listOf("broken", """{"version":3}""")) {
            store.edit { it[key] = raw }
            assertTrue(runCatching { repository.markCampaignExplanationSeen(TaskType.T1) }.isFailure)
            assertEquals(raw, store.data.first()[key])
        }
    }

    @Test fun repeatedReadsSeeOtherRepositoryWritesCorruptionRestoreAndClear() = runTest {
        answer("крот")
        val initial = snapshot()
        val initialRaw = requireNotNull(store.data.first()[key])
        assertEquals(initial, snapshot())
        val other = ProgressRepository(store)
        other.markCampaignExplanationSeen(TaskType.T1)
        assertEquals(initial.copy(seenExplanations = setOf(TaskType.T1)), snapshot())
        // Прежний разобранный снимок не должен скрывать повреждение нового JSON.
        store.edit { it[key] = "broken" }
        assertTrue(runCatching { snapshot() }.isFailure)
        store.edit { it[key] = initialRaw }
        assertEquals(initial, snapshot())
        other.clearAll()
        assertEquals(CampaignProgress(), snapshot())
    }

    @Test fun clearAllRemovesCampaignAndLegacyDataAndSurvivesRestart() = runTest {
        store.edit { it[stringPreferencesKey("currentGame")] = """{"word":"торт","found":["рот"]}""" }
        repository.saveLevelResult(Level(1, "торт", answers = 2, words = 3, letter = 'т', letterCount = 2),
            listOf("тор", "тот"))
        assertFalse(repository.observeLevelProgress().first().isEmpty())
        assertFalse(repository.levelAnswers("торт").isEmpty())
        repository.migrateCampaign(campaign, index)
        answer("крот")
        repository.requestCampaignHint(campaign, 1, 0, index)
        repository.visitCampaignLevel(campaign, 2)
        repository.markCampaignExplanationSeen(TaskType.T4)
        answer("крот", 2)
        repository.consumeCampaignFinaleDialog()
        // После миграции проверяем сброс и при одновременном наличии обеих версий.
        store.edit { it[stringPreferencesKey("currentGame")] = """{"word":"торт","found":["рот"]}""" }
        repository.saveLevelResult(Level(1, "торт", answers = 2, words = 3, letter = 'т', letterCount = 2),
            listOf("тор", "тот"))
        assertNotNull(store.data.first()[stringPreferencesKey("currentGame")])
        assertFalse(repository.observeLevelProgress().first().isEmpty())
        assertFalse(repository.levelAnswers("торт").isEmpty())
        val before = store.calls.get()
        repository.clearAll()
        assertEquals(before + 1, store.calls.get())
        assertEquals(CampaignProgress(), snapshot())
        assertNull(store.data.first()[stringPreferencesKey("currentGame")])
        assertTrue(repository.observeLevelProgress().first().isEmpty())
        assertTrue(repository.levelAnswers("картотека").isEmpty())
        assertTrue(repository.levelAnswers("торт").isEmpty())
        restart()
        assertEquals(CampaignProgress(), snapshot())
        assertTrue(repository.markCampaignExplanationSeen(TaskType.T4))
        assertEquals(AnswerResult.CORRECT, answer("крот").result)
        assertEquals(HintStatus.SHOWN, repository.requestCampaignHint(campaign, 1, 0, index)?.status)
    }

    @Test fun answerTransitionsComeFromCommittedFrontierAndFinaleRatherThanStarThresholdAlone() = runTest {
        val before = store.calls.get()
        val first = repository.submitCampaignAnswerWithTransitions(campaign, 1, "крот", index)
        assertEquals(before + 1, store.calls.get())
        assertEquals(2, first.submission.evaluation.newlyCompletedTaskIds.size)
        assertTrue(first.openedNextLevel)
        assertTrue(first.levelPassedNow)
        assertFalse(first.reachedFinale)
        val repeated = repository.submitCampaignAnswerWithTransitions(campaign, 1, "КРОТ", index)
        assertTrue(repeated.submission.evaluation.newlyCompletedTaskIds.isEmpty())
        assertFalse(repeated.openedNextLevel)
        assertFalse(repeated.levelPassedNow)
        assertFalse(repeated.reachedFinale)
        val last = repository.submitCampaignAnswerWithTransitions(campaign, 2, "крот", index)
        assertFalse(last.openedNextLevel)
        assertTrue(last.reachedFinale)
        assertTrue(last.levelPassedNow)
        assertFalse(repository.submitCampaignAnswerWithTransitions(campaign, 2, "КРОТ", index).reachedFinale)
        // Например, доступ сохранён миграцией, а новые задания ещё не выполнены.
        store.edit { it[key] = """{"version":2,"highestUnlockedLevel":2}""" }
        val alreadyOpen = repository.submitCampaignAnswerWithTransitions(campaign, 1, "крот", index)
        assertEquals(2, alreadyOpen.submission.evaluation.newlyCompletedTaskIds.size)
        assertFalse(alreadyOpen.openedNextLevel)
        assertTrue(alreadyOpen.levelPassedNow)
        assertFalse(alreadyOpen.reachedFinale)
    }

    @Test fun allStarsCampaignSurvivesRestartAndAwardsFinaleOnce() = runTest {
        val strict = campaign.copy(
            stages = listOf(Stage(1, 1, 1), Stage(2, 2, 2)),
            levels = campaign.levels.map { it.copy(stage = it.number, requiredStars = it.maxStars) },
        )
        val longAnswers = listOf("электрокарт", "электрокар", "электрокат",
            "электрократ", "электрокатр", "электрокара")
        val words = WordIndex(listOf("крот", "кот", "торт", "карта", "река", "актер") + longAnswers)
        suspend fun submit(level: Int, word: String) =
            repository.submitCampaignAnswerWithTransitions(strict, level, word, words)

        repository.migrateCampaign(strict, words)
        val partial = submit(1, "крот")
        assertEquals(setOf("count", "initial"), partial.submission.evaluation.newlyCompletedTaskIds)
        assertFalse(partial.levelPassedNow)
        assertFalse(partial.openedNextLevel)
        assertNull(CampaignRules.openLevel(strict, snapshot(), strict.stages[1].firstLevel, words))
        assertEquals(HintStatus.SHOWN, repository.requestCampaignHint(strict, 1, 0, words)?.status)
        assertEquals(0, snapshot().levels.getValue("картотека").hints.paidUnits)
        assertEquals(HintStatus.SHOWN, repository.requestCampaignHint(strict, 1, 1, words)?.status)
        val hinted = snapshot()
        val hints = hinted.levels.getValue("картотека").hints
        assertEquals(true, hinted.levels.getValue("картотека").paidHintsUsed)
        assertEquals(2, hints.shownSteps)
        assertEquals(1, hints.paidUnits)
        restart()
        assertEquals(hinted, snapshot())
        assertNull(repository.requestCampaignHint(strict, 1, 1, words))

        val boughtTarget = checkNotNull(hints.ladder.target).word
        submit(1, boughtTarget)
        val otherRiddle = listOf("кот", "торт").single { it != boughtTarget }
        val nextLadder = checkNotNull(repository.requestCampaignHint(strict, 1, 2, words))
        assertEquals(HintStatus.SHOWN, nextLadder.status)
        assertEquals(otherRiddle, nextLadder.state.hints.ladder.target?.word)
        assertEquals(0, nextLadder.state.hints.ladder.paidSteps)
        assertEquals(1, nextLadder.state.hints.paidUnits)
        val switched = snapshot()
        restart()
        assertEquals(switched, repository.migrateCampaign(strict, words))
        val firstPassed = submit(1, otherRiddle)
        assertTrue(firstPassed.levelPassedNow)
        assertTrue(firstPassed.openedNextLevel)
        assertFalse(firstPassed.reachedFinale)
        assertFalse(LevelAchievement.NO_HINTS in firstPassed.levelProgress.achievements)
        assertNotNull(CampaignRules.openLevel(strict, snapshot(), strict.stages[1].firstLevel, words))

        // На втором уровне загадка решается до задания на начальную букву.
        submit(2, "торт")
        val beforeFinale = submit(2, "кот")
        // «Кот» закрывает T4, а T2 засчитывает только слова от четырёх букв.
        assertEquals(2, beforeFinale.levelProgress.completedTaskIds.size)
        assertFalse(beforeFinale.reachedFinale)
        assertFalse(LevelAchievement.NO_HINTS in beforeFinale.levelProgress.achievements)
        val finished = submit(2, "крот")
        assertTrue(finished.reachedFinale)
        assertTrue(finished.levelPassedNow)
        assertTrue(LevelAchievement.NO_HINTS in finished.levelProgress.achievements)
        assertFalse(LevelAchievement.GIANT in finished.levelProgress.achievements)
        val summary = CampaignRules.summary(strict, snapshot())
        assertEquals(strict.maxStars, summary.stars)
        assertTrue(summary.isMaster)
        assertTrue(repository.consumeCampaignFinaleDialog())

        val completed = snapshot()
        restart()
        assertEquals(completed, snapshot())
        assertEquals(completed, repository.migrateCampaign(strict, words))
        assertFalse(repository.consumeCampaignFinaleDialog())
        assertFalse(submit(2, "КРОТ").reachedFinale)
        repository.visitCampaignLevel(strict, 1)
        val reopened = checkNotNull(CampaignRules.openLevel(strict, snapshot(), 1, words))
        assertEquals(listOf("крот", boughtTarget, otherRiddle), reopened.game.found)
        assertEquals(AnswerResult.CORRECT, submit(1, "карта").submission.result)
        for (word in longAnswers) assertFalse(submit(2, word).reachedFinale)
        val enriched = snapshot()
        assertEquals(LevelAchievement.active.toSet(), enriched.levels.getValue("электрокарта").achievements)
        assertFalse(enriched.levels.values.any { LevelAchievement.STRAIGHT_A in it.achievements })
        assertEquals(7, LevelAchievement.active.size)
        assertEquals(completed.levels.getValue("картотека").hints, enriched.levels.getValue("картотека").hints)
        assertEquals(enriched, repository.migrateCampaign(strict, words))
        restart()
        assertEquals(enriched, snapshot())
    }

    /** Сбой и барьер расположены после transform, но до реального коммита DataStore. */
    private class ControlledStore(private val delegate: DataStore<Preferences>) : DataStore<Preferences> {
        val calls = AtomicInteger()
        val failNext = AtomicBoolean(false)
        val committed = ConcurrentLinkedQueue<Preferences>()
        @Volatile var beforeCommit: (suspend () -> Unit)? = null
        override val data: Flow<Preferences> get() = delegate.data

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            calls.incrementAndGet()
            val result = delegate.updateData { previous ->
                val next = transform(previous)
                if (failNext.getAndSet(false)) throw IOException("Injected write failure")
                beforeCommit?.invoke()
                next
            }
            committed.add(result)
            return result
        }
    }
}
