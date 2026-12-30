package com.example.sostavslova.data

import androidx.datastore.core.DataStore
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.R
import com.example.sostavslova.core.AnswerResult
import com.example.sostavslova.core.Campaign
import com.example.sostavslova.core.CampaignIdentity
import com.example.sostavslova.core.CampaignLevel
import com.example.sostavslova.core.CampaignProgress
import com.example.sostavslova.core.CampaignRevisionMigration
import com.example.sostavslova.core.CampaignRules
import com.example.sostavslova.core.CampaignStatisticsAssembler
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.HintStatus
import com.example.sostavslova.core.InstallEvidence
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.core.TaskType
import com.example.sostavslova.core.TaskRules
import com.example.sostavslova.core.WelcomeState
import com.example.sostavslova.core.WordIndex
import com.example.sostavslova.data.CampaignProgressSlot.LONG
import com.example.sostavslova.data.CampaignProgressSlot.NORMAL
import com.example.sostavslova.data.CampaignProgressSlot.SHORT
import com.example.sostavslova.data.CampaignProgressSlot.TRIALS
import com.example.sostavslova.data.jsonstore.PreferenceDataStoreFactory
import com.example.sostavslova.data.jsonstore.Preferences
import com.example.sostavslova.data.jsonstore.PreferencesSerializer
import com.example.sostavslova.data.jsonstore.edit
import com.example.sostavslova.data.jsonstore.stringPreferencesKey
import com.example.sostavslova.di.AppContainer
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CampaignProgressSlotsTest {
    @get:Rule val temporary = TemporaryFolder()

    // The same source words, identity, task IDs and answer pools can exist in all test slots.
    private val slots = listOf(NORMAL, SHORT, LONG)
    private val words = listOf("карта", "крот", "кот", "торт")
    private val index = WordIndex(words)
    private val campaign = Campaign(emptyList(), listOf(
        CampaignLevel(1, "картотека", null, 2, listOf(CampaignTask.T1("count", 1), CampaignTask.T4("riddle", listOf("кот")))),
        CampaignLevel(2, "трактор", null, 1, listOf(CampaignTask.T1("count", 1))),
    ))

    @Test fun delayedAndRetriedWritesKeepTheirSlotAfterSelectionChanges() = runTest {
        withStore(progressFile("delayed")) { store ->
            val failing = FailingStore(store)
            val commits = mutableListOf<Pair<CampaignProgressSlot, CampaignProgress>>()
            val repository = ProgressRepository(failing, onCampaignCommitted = { slot, state ->
                commits += slot to state
            })
            assertEquals("short10", repository.observeActiveCampaignKey(SHORT.campaignKey).first())
            slots.forEach { repository.migrateCampaign(campaign, index, it) }
            val empty = CampaignProgress(campaignId = CampaignIdentity.of(campaign))
            val slotA = CampaignProgressSlot.forKey(repository.observeActiveCampaignKey(SHORT.campaignKey).first())
            assertEquals(AnswerResult.CORRECT, repository.submitCampaignAnswer(campaign, 1, "карта", index, slot = slotA).result)
            assertEquals(empty, repository.snapshot(SHORT))

            val prepared = CompletableDeferred<Unit>()
            val late = launch {
                prepared.await()
                assertEquals(AnswerResult.CORRECT,
                    repository.submitCampaignAnswer(campaign, 1, "кот", index, slot = slotA).result)
            }
            repository.trackOperation(late)
            repository.setActiveCampaignSlot(SHORT)
            repository.markCampaignExplanationSeen(TaskType.T4, SHORT)
            val shortBeforeLateWrite = repository.snapshot(SHORT)
            prepared.complete(Unit)
            repository.awaitSaved()
            val normal = repository.snapshot(NORMAL)
            assertEquals(listOf("карта", "кот"), normal.levels.getValue("картотека").found)
            assertEquals(2, normal.highestUnlockedLevel)
            assertEquals(slotA to normal, commits.last())
            assertEquals(shortBeforeLateWrite, repository.snapshot(SHORT))
            assertEquals(empty, repository.snapshot(LONG))

            val callbacks = commits.size
            failing.failNext = true
            assertTrue(runCatching {
                repository.submitCampaignAnswer(campaign, 2, "торт", index, slot = slotA)
            }.exceptionOrNull() is IOException)
            assertEquals(callbacks, commits.size)
            assertEquals(normal, repository.snapshot(NORMAL))
            repository.setActiveCampaignSlot(LONG)
            repository.awaitSaved()
            val retried = repository.snapshot(NORMAL)
            assertTrue(retried.finaleReached)
            assertEquals(slotA to retried, commits.last())
            assertEquals(shortBeforeLateWrite, repository.snapshot(SHORT))
            assertEquals(empty, repository.snapshot(LONG))

            failing.failNext = true
            assertTrue(runCatching { repository.setActiveCampaignSlot(SHORT) }.exceptionOrNull() is IOException)
            repository.awaitSaved()
            assertEquals("long20", repository.observeActiveCampaignKey(SHORT.campaignKey).first())
        }
    }

    @Test fun progressArchivesAndSharedSettingsTravelInOneFileAndResetOnlyTheirSlot() = runTest {
        val source = progressFile("source")
        val expected = withStore(source) { store ->
            val repository = ProgressRepository(store, installEvidence = { InstallEvidence.FRESH_INSTALL },
                hadLocalStateAtStartup = false)
            assertEquals(WelcomeState.SHOW, repository.resolveWelcomeState())
            assertTrue(repository.markWelcomeDone())
            repository.setInputMode(InputMode.KEYBOARD)
            for (slot in slots) {
                repository.migrateCampaign(campaign, index, slot)
                repository.submitCampaignAnswer(campaign, 1, "крот", index, slot = slot)
            }
            // Removing one found word archives only the slot being reconciled.
            val filtered = WordIndex(words - "крот")
            for (slot in slots) {
                val oldRaw = store.data.first()[slot.progressKey]
                repository.migrateCampaign(campaign, filtered, slot)
                assertEquals(oldRaw, store.data.first()[slot.archiveKey])
            }
            repository.submitCampaignAnswer(campaign, 1, "карта", filtered, slot = NORMAL)
            repository.submitCampaignAnswer(campaign, 1, "кот", filtered, slot = NORMAL)
            repository.visitCampaignLevel(campaign, 2, NORMAL)
            val finished = repository.submitCampaignAnswerWithTransitions(campaign, 2, "торт", filtered, slot = NORMAL)
            val victory = requireNotNull(finished.victory)
            assertEquals(3, victory.summary.stars)
            assertEquals(3, victory.summary.maxStars)
            assertTrue(repository.consumeCampaignFinaleDialog(NORMAL))

            repository.selectCampaignHintTask(campaign, 1, "riddle", filtered, LONG)
            assertNotNull(repository.requestCampaignHint(campaign, 1, 0, filtered, slot = LONG))
            repository.markCampaignExplanationSeen(TaskType.T4, LONG)
            repository.submitCampaignAnswer(campaign, 1, "карта", filtered, slot = SHORT)
            // A second reconciliation archives into the numbered namespace of Short.
            val withoutCard = WordIndex(words - setOf("крот", "карта"))
            repository.migrateCampaign(campaign, withoutCard, SHORT)
            repository.setActiveCampaignSlot(SHORT)
            repository.awaitSaved()
            slots.associateWith { repository.snapshot(it) }
        }
        val normal = expected.getValue(NORMAL)
        assertTrue(normal.finaleShown)
        assertEquals(2, normal.lastVisitedLevel)
        assertEquals(setOf("count", "riddle"), normal.levels.getValue("картотека").completedTaskIds)
        assertTrue(LevelAchievement.NO_HINTS in normal.levels.getValue("картотека").achievements)
        val long = expected.getValue(LONG)
        assertEquals(setOf("кот"), long.hintedWords)
        assertEquals(1, long.levels.getValue("картотека").hints.shownSteps)
        assertEquals(setOf(TaskType.T4), long.seenExplanations)
        assertFalse(long.finaleShown)

        val copy = progressFile("destination")
        source.copyTo(copy)
        assertArrayEquals(source.readBytes(), copy.readBytes())
        val before = PreferencesSerializer.decode(copy.readBytes())
        val progressKeys = listOf("campaignProgressV2", "campaignProgressV2.short10", "campaignProgressV2.long20")
            .map(::stringPreferencesKey)
        assertTrue(progressKeys.all { before[it] != null })
        assertEquals("short10", before[stringPreferencesKey("activeCampaignKeyV1")])
        val archiveKeys = listOf(
            "campaignProgressV2Archive", "campaignProgressV2Archive.short10",
            "campaignProgressV2Archive.short10.2", "campaignProgressV2Archive.long20",
        ).map(::stringPreferencesKey)
        assertTrue(archiveKeys.all { before[it] != null })
        withStore(copy) { store ->
            val failing = FailingStore(store)
            val repository = ProgressRepository(failing)
            assertEquals(expected, slots.associateWith { repository.snapshot(it) })
            assertEquals(InputMode.KEYBOARD, repository.observeInputMode().first())
            assertEquals(WelcomeState.DONE, repository.resolveWelcomeState())
            assertEquals("short10", repository.observeActiveCampaignKey(SHORT.campaignKey).first())
            val repeated = repository.submitCampaignAnswerWithTransitions(
                campaign, 2, "торт", WordIndex(words - "крот"), slot = NORMAL,
            )
            assertEquals(AnswerResult.ALREADY_FOUND, repeated.submission.result)
            assertNull(repeated.victory)
            assertEquals(normal, repository.snapshot(NORMAL))
            failing.failNext = true
            assertTrue(runCatching { repository.resetCampaignProgress(SHORT) }.exceptionOrNull() is IOException)
            repository.awaitSaved()
            assertEquals(expected, slots.associateWith { repository.snapshot(it) })
            // A reset must also prevent failed writes in that slot from resurrecting progress.
            failing.failNext = true
            assertTrue(runCatching { repository.markCampaignExplanationSeen(TaskType.T1, SHORT) }.isFailure)
            repository.resetCampaignProgress(SHORT)
            repository.awaitSaved()
            assertEquals(CampaignProgress(), repository.snapshot(SHORT))
            assertEquals(normal, repository.snapshot(NORMAL))
            assertEquals(long, repository.snapshot(LONG))
            assertEquals("short10", repository.observeActiveCampaignKey(SHORT.campaignKey).first())
            val afterShortReset = store.data.first()
            assertNull(afterShortReset[archiveKeys[1]])
            assertNull(afterShortReset[archiveKeys[2]])
            assertEquals(before[archiveKeys[0]], afterShortReset[archiveKeys[0]])
            assertEquals(before[archiveKeys[3]], afterShortReset[archiveKeys[3]])
            store.edit { it[archiveKeys[1]] = requireNotNull(before[archiveKeys[1]]) }
            repository.resetCampaignProgress(NORMAL)
            assertEquals(CampaignProgress(), repository.snapshot(NORMAL))
            assertEquals(before[archiveKeys[1]], store.data.first()[archiveKeys[1]])
            assertEquals(before[archiveKeys[3]], store.data.first()[archiveKeys[3]])
            assertEquals(InputMode.KEYBOARD, repository.observeInputMode().first())
            assertEquals(WelcomeState.DONE, repository.resolveWelcomeState())

            repository.clearAll()
            assertTrue(store.data.first().asMap().isEmpty())
            assertEquals("short10", repository.observeActiveCampaignKey(SHORT.campaignKey).first())
            assertEquals(InputMode.TOUCH, repository.observeInputMode().first())
            assertEquals(WelcomeState.UNKNOWN, repository.resolveWelcomeState())
        }
        withStore(copy) { store ->
            val repository = ProgressRepository(store)
            assertTrue(slots.all { repository.snapshot(it) == CampaignProgress() })
        }
    }

    @Test fun onlyNormalTouchesLegacyJsonKeys() = runTest {
        withStore(progressFile("legacy")) { store ->
            val legacyKeys = listOf("currentGame", "levelProgress", "levelAnswers", "levelSessionV1")
                .map(::stringPreferencesKey)
            store.edit { preferences -> legacyKeys.forEach { preferences[it] = "malformed" } }
            val repository = ProgressRepository(store)
            repository.markCampaignExplanationSeen(TaskType.T4, SHORT)
            repository.migrateCampaign(campaign, index, SHORT)
            repository.migrateCampaign(campaign, index, LONG)
            repository.resetCampaignProgress(SHORT)
            assertEquals(CampaignProgress(campaignId = CampaignIdentity.of(campaign)), repository.snapshot(LONG))
            assertTrue(legacyKeys.all { store.data.first()[it] == "malformed" })
            assertTrue(runCatching { repository.migrateCampaign(campaign, index, NORMAL) }.isFailure)
            repository.awaitSaved()
            assertTrue(legacyKeys.all { store.data.first()[it] == "malformed" })
            repository.resetCampaignProgress(NORMAL)
            repository.awaitSaved()
            assertTrue(legacyKeys.all { store.data.first()[it] == null })
            assertEquals(CampaignProgress(), repository.snapshot(NORMAL))
        }
    }

    @Test fun revisedTasksRecountCompletedAndPartialSnapshotsWithoutMixingSlots() = runTest {
        val source = "картотека"
        val dictionary = WordIndex(words + "река")
        val old = campaign.copy(levels = listOf(
            campaign.levels.first().copy(requiredStars = 3, initialHintBudget = 6, tasks = listOf(
                CampaignTask.T1("count", 1),
                CampaignTask.T2("l1-t2", 'т', 1),
                CampaignTask.T4("riddle", listOf("карта", "кот")),
            )),
            campaign.levels.last(),
        ))
        val revised = old.copy(levels = listOf(
            old.levels.first().copy(tasks = listOf(
                CampaignTask.T1("count", 1),
                CampaignTask.T7("l1-bal-t7", 'е', 1),
                CampaignTask.T4("l1-bal-t4", listOf("карта")),
            )),
            old.levels.last(),
        ))
        assertEquals(CampaignIdentity.of(old), CampaignIdentity.of(revised))
        val file = progressFile("revised-tasks")
        val expected = withStore(file) { store ->
            val repository = ProgressRepository(store)
            slots.forEach { repository.migrateCampaign(old, dictionary, it) }
            listOf("торт", "карта", "кот").forEach {
                assertEquals(AnswerResult.CORRECT, repository.submitCampaignAnswer(old, 1, it, dictionary, slot = NORMAL).result)
            }
            assertEquals(AnswerResult.CORRECT,
                repository.submitCampaignAnswer(old, 2, "торт", dictionary, slot = NORMAL).result)
            assertTrue(repository.consumeCampaignFinaleDialog(NORMAL))
            val complete = repository.snapshot(NORMAL)
            assertTrue(CampaignRules.summary(old, complete).isMaster)

            repository.selectCampaignHintTask(old, 1, "l1-t2", dictionary, SHORT)
            requireNotNull(repository.requestCampaignHint(old, 1, 0, dictionary, slot = SHORT))
            repository.submitCampaignAnswer(old, 1, "кот", dictionary, slot = SHORT)
            val partial = repository.snapshot(SHORT)
            val shortHints = partial.levels.getValue(source).hints
            assertTrue(shortHints.paidUnits > 0)
            assertEquals("l1-t2", shortHints.ladder.target?.taskId)

            repository.submitCampaignAnswer(old, 1, "крот", dictionary, slot = LONG)
            val longBefore = repository.snapshot(LONG)
            val longRaw = store.data.first()[LONG.progressKey]
            assertNotNull(longRaw)
            store.edit { it[LONG.archiveKey] = requireNotNull(longRaw) }
            repository.setActiveCampaignSlot(LONG)

            val migrated = repository.migrateCampaign(revised, dictionary, NORMAL)
            val completeLevel = migrated.levels.getValue(source)
            assertEquals(setOf("count", "l1-bal-t4"), completeLevel.completedTaskIds)
            assertEquals(setOf("карта"), completeLevel.solvedRiddleTargets)
            assertEquals(complete.levels.getValue(source).found, completeLevel.found)
            assertTrue(completeLevel.achievements.containsAll(complete.levels.getValue(source).achievements))
            assertEquals(2, migrated.highestUnlockedLevel)
            assertTrue(migrated.finaleReached)
            assertTrue(migrated.finaleShown)
            assertFalse(repository.consumeCampaignFinaleDialog(NORMAL))
            val stats = CampaignStatisticsAssembler.assemble(revised, migrated, dictionary)
            assertEquals(3, stats.stars)
            assertEquals(4, stats.maxStars)
            assertEquals(1, stats.passedLevels)
            assertEquals(4, stats.foundWords)
            assertFalse(CampaignRules.summary(revised, migrated).isMaster)
            // Срез со снятым ID сейчас перезаписывается без архивной копии.
            assertNull(store.data.first()[NORMAL.archiveKey])
            assertEquals(partial, repository.snapshot(SHORT))

            val shortAfter = repository.migrateCampaign(revised, dictionary, SHORT)
            val shortLevel = shortAfter.levels.getValue(source)
            assertEquals(listOf("кот"), shortLevel.found)
            assertTrue(shortLevel.completedTaskIds.isEmpty())
            assertTrue(shortLevel.solvedRiddleTargets.isEmpty())
            assertEquals(shortHints.paidUnits, shortLevel.hints.paidUnits)
            assertEquals(shortHints.shownSteps, shortLevel.hints.shownSteps)
            assertEquals(partial.hintedWords, shortAfter.hintedWords)
            assertTrue(shortLevel.hintsUsed)
            assertEquals(true, shortLevel.paidHintsUsed)
            assertNull(shortLevel.hints.preferredTaskId)
            assertNull(shortLevel.hints.ladder.target)
            assertFalse(shortAfter.finaleReached)
            assertEquals(1, shortAfter.highestUnlockedLevel)
            assertEquals(longBefore, repository.snapshot(LONG))
            assertEquals(longRaw, store.data.first()[LONG.archiveKey])
            assertEquals(migrated, repository.migrateCampaign(revised, dictionary, NORMAL))
            assertEquals(shortAfter, repository.migrateCampaign(revised, dictionary, SHORT))
            assertEquals(LONG.campaignKey, repository.observeActiveCampaignKey(SHORT.campaignKey).first())
            store.data.first()
        }
        withStore(file) { reopened ->
            val observed = reopened.data.first()
            for (slot in slots) {
                assertEquals(expected[slot.progressKey], observed[slot.progressKey])
                assertEquals(expected[slot.archiveKey], observed[slot.archiveKey])
            }
        }
    }

    private suspend fun ProgressRepository.snapshot(slot: CampaignProgressSlot) = observeCampaignProgress(slot).first()

    @Test fun revisionCommitKeepsArchiveOnRetryAndRestoresHistoryAfterReopen() = runTest {
        val source = "картотека"
        val old = campaign.copy(contentSha256 = "old")
        val revised = old.copy(contentSha256 = "new", levels = listOf(
            old.levels.first().copy(requiredStars = 1, tasks = old.levels.first().tasks.take(1)), old.levels.last(),
        ))
        val file = progressFile("revision-archive")
        lateinit var oldRaw: String
        val migration = CampaignRevisionMigration(listOf(old))
        val selectMigration: suspend (CampaignProgressSlot, Campaign) -> CampaignRevisionMigration? = { slot, target ->
            migration.takeIf { slot == NORMAL && target.contentSha256 == revised.contentSha256 }
        }
        withStore(file) { store ->
            val failing = FailingStore(store)
            val repository = ProgressRepository(failing, campaignRevisionMigration = selectMigration)
            slots.forEach { repository.migrateCampaign(old, index, it) }
            listOf("карта", "кот").forEach { repository.submitCampaignAnswer(old, 1, it, index, slot = NORMAL) }
            repository.submitCampaignAnswer(old, 2, "торт", index, slot = NORMAL)
            repository.visitCampaignLevel(old, 2, NORMAL)
            repository.markCampaignExplanationSeen(TaskType.T4, NORMAL)
            repository.setActiveCampaignSlot(LONG)
            val original = store.data.first()
            oldRaw = requireNotNull(original[NORMAL.progressKey])
            val priorArchive = stringPreferencesKey("${NORMAL.archiveKey.name}.2")
            store.edit { it[NORMAL.archiveKey] = "previous archive" }

            failing.failNext = true
            assertTrue(runCatching { repository.migrateCampaign(revised, index, NORMAL) }.exceptionOrNull() is IOException)
            assertEquals(oldRaw, store.data.first()[NORMAL.progressKey])
            assertNull(store.data.first()[NORMAL.revisionKey])
            assertNull(store.data.first()[priorArchive])

            val migrated = repository.migrateCampaign(revised, index, NORMAL)
            assertEquals(2, migrated.lastVisitedLevel)
            assertTrue(TaskType.T4 in migrated.seenExplanations)
            assertEquals(setOf("count"), migrated.levels.getValue(source).completedTaskIds)
            assertTrue(migrated.finaleReached)
            assertFalse(migrated.finaleShown)
            val now = store.data.first()
            assertEquals(oldRaw, now[priorArchive])
            assertEquals("previous archive", now[NORMAL.archiveKey])
            assertEquals(original[SHORT.progressKey], now[SHORT.progressKey])
            assertEquals(original[LONG.progressKey], now[LONG.progressKey])
            assertEquals(LONG.campaignKey, repository.observeActiveCampaignKey(SHORT.campaignKey).first())
            assertEquals(migrated, repository.migrateCampaign(revised, index, NORMAL))
            assertEquals(now, store.data.first())
        }
        withStore(file) { store ->
            val repository = ProgressRepository(store, campaignRevisionMigration = selectMigration)
            val (state, revision) = repository.observeCampaignSnapshot(revised, NORMAL).first()
            assertEquals(3, revision?.finaleSummary(revised, state)?.stars)
            assertTrue(revision?.history?.isMaster == true)
            assertTrue(repository.consumeCampaignFinaleDialog(NORMAL))
            assertFalse(repository.consumeCampaignFinaleDialog(NORMAL))
            val shown = repository.observeCampaignSnapshot(revised, NORMAL).first()
            assertNull(shown.revision?.finaleSummary(revised, shown.progress))

            // Проверяем откат на отдельном файле из точных байтов архивного снимка.
            val archived = store.data.first()[stringPreferencesKey("${NORMAL.archiveKey.name}.2")]
            withStore(progressFile("revision-rollback")) { rollback ->
                rollback.edit { it[NORMAL.progressKey] = requireNotNull(archived) }
                assertEquals(oldRaw, rollback.data.first()[NORMAL.progressKey])
                val oldRepository = ProgressRepository(rollback)
                assertTrue(CampaignRules.summary(old, oldRepository.migrateCampaign(old, index, NORMAL)).isMaster)
            }
            repository.resetCampaignProgress(NORMAL)
            assertNull(repository.observeCampaignSnapshot(revised, NORMAL).first().revision)
            assertNull(store.data.first()[NORMAL.archiveKey])
        }
    }

    @Test fun knownTargetsLoadVerifiedHistoricalCampaignsOnlyInTheirSlots() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val assets = CampaignRevisionAssets { id -> context.resources.openRawResource(id).use { it.readBytes() } }
        val targets = mapOf(
            NORMAL to ("campaign.json" to "d23abe0b098beadfff24d0795144c02474c5be5a0fd31da1740d8cc2d02970fb"),
            SHORT to ("campaign_short10.json" to "1b9efd2aa1a380732540c375bce84ec6637315924b7d2cc9cc0a21b89f98ce6b"),
            LONG to ("campaign_long20.json" to "1c5f0c21cd2a14c039e98063db8262bd838a81a4c637f90f00ccf7cc6bd296c9"),
        )
        for ((slot, pair) in targets) {
            val (asset, sha) = pair
            val baseline = CampaignJson.decode(context.assets.open(asset).bufferedReader().use { it.readText() })
            val target = baseline.copy(contentSha256 = sha)
            assertNotNull(assets.migrationFor(slot, target))
            assertNull(assets.migrationFor(slot, baseline))
            assertNull(assets.migrationFor(slots.first { it != slot }, target))
        }
    }

    @Test fun trialsRevisionRecountsTheStarFromSavedAnswersAndKeepsTheOldResult() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val assets = CampaignRevisionAssets { id -> context.resources.openRawResource(id).use { it.readBytes() } }
        val oldJson = context.resources.openRawResource(R.raw.nc10_trials9)
            .bufferedReader().use { it.readText() }
        val newJson = context.assets.open("campaign_trials9.json").bufferedReader().use { it.readText() }
        val old = CampaignJson.decode(oldJson).copy(contentSha256 = sha256(oldJson.toByteArray()))
        val revised = CampaignJson.decode(newJson).copy(contentSha256 = sha256(newJson.toByteArray()))
        val level = revised.levels[5]
        val task = level.tasks.single() as CampaignTask.T5
        assertEquals(2, (old.levels[5].tasks.single() as CampaignTask.T5).n)
        assertEquals(2, task.n)
        assertEquals(listOf("положение"), task.excludedWords)
        assertEquals(CampaignIdentity.of(old), CampaignIdentity.of(revised))
        assertNull(assets.migrationFor(TRIALS, old))
        assertNotNull(assets.migrationFor(TRIALS, revised))

        val index = context.assets.open("words.txt").bufferedReader().use { WordIndex.fromText(it.readText()) }
        val answers = listOf("положение", "сложение", "послание")
        for (oldCount in listOf(2, 3)) {
            withStore(progressFile("trials-$oldCount")) { store ->
                val repository = ProgressRepository(store, campaignRevisionMigration = assets::migrationFor)
                val initial = CampaignProgress(campaignId = CampaignIdentity.of(old), highestUnlockedLevel = 6)
                store.edit { it[TRIALS.progressKey] = Json.encodeToString(CampaignProgressDto.fromCore(initial)) }
                assertNotNull(repository.requestCampaignHint(old, 6, 0, index, slot = TRIALS))
                for (word in answers.take(oldCount)) {
                    repository.submitCampaignAnswer(old, 6, word, index, slot = TRIALS)
                }
                val before = repository.snapshot(TRIALS)
                val oldRaw = store.data.first()[TRIALS.progressKey]
                val savedLevel = before.levels.getValue(level.word)
                assertEquals(1, savedLevel.hints.paidUnits)
                assertEquals(setOf(task.id), savedLevel.completedTaskIds)

                val migrated = repository.migrateCampaign(revised, index, TRIALS)
                val restored = migrated.levels.getValue(level.word)
                assertEquals(before.campaignId, migrated.campaignId)
                assertEquals(answers.take(oldCount), restored.found)
                assertEquals(savedLevel.hints, restored.hints)
                assertTrue(restored.hasPaidHints)
                assertEquals(before.hintedWords, migrated.hintedWords)
                assertEquals(7, migrated.highestUnlockedLevel)
                assertEquals(oldCount == 3, CampaignRules.isPassed(level, migrated))
                val revision = repository.observeCampaignSnapshot(revised, TRIALS).first().revision
                assertEquals(setOf(task.id), revision?.history?.levels?.get(level.word)?.taskIds)
                assertEquals(oldRaw, store.data.first()[TRIALS.archiveKey])
                assertEquals(migrated, repository.migrateCampaign(revised, index, TRIALS))

                if (oldCount == 2) {
                    val retry = repository.submitCampaignAnswerWithTransitions(revised, 6, answers[0], index, slot = TRIALS)
                    assertEquals(1, retry.submission.evaluation.progress.single().current)
                    assertFalse(retry.levelPassedNow)
                    val second = repository.submitCampaignAnswerWithTransitions(revised, 6, answers[2], index, slot = TRIALS)
                    assertTrue(second.levelPassedNow)
                    assertEquals(setOf(task.id), second.levelProgress.completedTaskIds)
                }
            }
        }
    }

    @Test fun fourthTrialsRiddleLoadsAndRecountsTransferredProgress() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val game = AppContainer(context).campaignRegistry.context(TRIALS.campaignKey)
        val revised = game.campaign
        val level = revised.levels[2]
        val task = level.tasks.single() as CampaignTask.T4
        val previousAnswers = listOf("роза", "народ", "вода")
        val answer = "парад"
        assertEquals(4, game.descriptor.riddles.count)
        assertEquals(previousAnswers + answer, task.targets)
        for (word in task.targets) assertTrue(game.riddlesRepository.textFor(word).isNotBlank())
        val text = game.riddlesRepository.textFor(answer)
        assertEquals("196ec997c6100454aba69759ae16b1ebc1af469624bcafd43de472856ea0ce56", sha256(text.toByteArray()))

        val assets = CampaignRevisionAssets { id -> context.resources.openRawResource(id).use { it.readBytes() } }
        val sources = listOf(R.raw.nc10_trials9, R.raw.trials02_trials9).map { resource ->
            val bytes = context.resources.openRawResource(resource).use { it.readBytes() }
            CampaignJson.decode(bytes.decodeToString(), game.descriptor.profile).copy(contentSha256 = sha256(bytes))
        }
        val (original, old) = sources
        val words = game.wordRepository.requireIndex()
        val firstSave = progressFile("trials02")
        val transferred = progressFile("trials03")
        val previous = withStore(firstSave) { store ->
            val repository = ProgressRepository(store, campaignRevisionMigration = { _, _ ->
                CampaignRevisionMigration(listOf(original))
            })
            val initial = CampaignProgress(campaignId = CampaignIdentity.of(original), highestUnlockedLevel = 6)
            store.edit { it[TRIALS.progressKey] = Json.encodeToString(CampaignProgressDto.fromCore(initial)) }
            assertNotNull(repository.requestCampaignHint(original, 3, 0, words, slot = TRIALS))
            assertNotNull(repository.requestCampaignHint(original, 3, 1, words, slot = TRIALS))
            for (word in previousAnswers) {
                assertEquals(AnswerResult.CORRECT, repository.submitCampaignAnswer(original, 3, word, words, slot = TRIALS).result)
            }
            for (word in listOf("положение", "сложение")) {
                repository.submitCampaignAnswer(original, 6, word, words, slot = TRIALS)
            }
            val before = repository.migrateCampaign(old, words, TRIALS)
            assertEquals(7, before.highestUnlockedLevel)
            assertEquals(setOf(task.id), before.levels.getValue(level.word).completedTaskIds)
            assertFalse(CampaignRules.isPassed(old.levels[5], before))
            before
        }
        firstSave.copyTo(transferred)
        val saved = previous.levels.getValue(level.word)
        assertEquals(1, saved.hints.paidUnits)

        withStore(transferred) { store ->
            val repository = ProgressRepository(store, campaignRevisionMigration = assets::migrationFor)
            val oldRaw = store.data.first()[TRIALS.progressKey]
            val oldArchive = store.data.first()[TRIALS.archiveKey]
            assertNotNull(oldArchive)
            val migrated = repository.migrateCampaign(revised, words, TRIALS)
            val restored = migrated.levels.getValue(level.word)
            assertEquals(previousAnswers, restored.found)
            assertEquals(saved.hints, restored.hints)
            assertEquals(previous.highestUnlockedLevel, migrated.highestUnlockedLevel)
            assertFalse(CampaignRules.isPassed(level, migrated))
            val current = requireNotNull(CampaignRules.openLevel(revised, migrated, 3, words))
            assertEquals(3, TaskRules.evaluate(current, revised.countMinLength).progress.single().current)
            val history = repository.observeCampaignSnapshot(revised, TRIALS).first().revision?.history
            assertEquals(setOf(task.id), history?.levels?.get(level.word)?.taskIds)
            assertEquals(setOf("trials9-t5"), history?.levels?.get(revised.levels[5].word)?.taskIds)
            assertEquals(oldArchive, store.data.first()[TRIALS.archiveKey])
            assertEquals(oldRaw, store.data.first()[stringPreferencesKey("${TRIALS.archiveKey.name}.2")])
            assertEquals(migrated, repository.migrateCampaign(revised, words, TRIALS))

            val free = requireNotNull(repository.requestCampaignHint(revised, 3, restored.hints.shownSteps, words, slot = TRIALS))
            assertEquals(HintStatus.SHOWN, free.status)
            assertEquals(answer, free.state.hints.ladder.target?.word)
            assertEquals(setOf(0), free.step?.revealedPositions)
            assertEquals(restored.hints.paidUnits, free.state.hints.paidUnits)
            val paid = requireNotNull(repository.requestCampaignHint(revised, 3, free.state.hints.shownSteps, words, slot = TRIALS))
            assertEquals(HintStatus.SHOWN, paid.status)
            assertEquals(restored.hints.paidUnits + 1, paid.state.hints.paidUnits)
            val solved = repository.submitCampaignAnswerWithTransitions(revised, 3, answer, words, slot = TRIALS)
            assertTrue(solved.levelPassedNow)
            assertEquals(4, solved.submission.evaluation.progress.single().current)
            assertEquals(setOf(task.id), solved.levelProgress.completedTaskIds)
        }
    }

    private fun progressFile(parent: String): File =
        File(temporary.newFolder(parent, "datastore"), "progress.json")

    private suspend fun <T> withStore(file: File, use: suspend (DataStore<Preferences>) -> T): T {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            return use(PreferenceDataStoreFactory.create(scope) { file })
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    private class FailingStore(private val store: DataStore<Preferences>) : DataStore<Preferences> by store {
        var failNext = false

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            store.updateData {
                val changed = transform(it)
                if (failNext) {
                    failNext = false
                    throw IOException("Injected failure before commit")
                }
                changed
            }
    }
}
