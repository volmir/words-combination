package com.example.sostavslova.data

import androidx.datastore.core.DataStore
import com.example.sostavslova.core.AnswerResult
import com.example.sostavslova.core.Campaign
import com.example.sostavslova.core.CampaignIdentity
import com.example.sostavslova.core.CampaignLevel
import com.example.sostavslova.core.CampaignProgress
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.InstallEvidence
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.core.TaskType
import com.example.sostavslova.core.WelcomeState
import com.example.sostavslova.core.WordIndex
import com.example.sostavslova.data.CampaignProgressSlot.LONG
import com.example.sostavslova.data.CampaignProgressSlot.NORMAL
import com.example.sostavslova.data.CampaignProgressSlot.SHORT
import com.example.sostavslova.data.jsonstore.PreferenceDataStoreFactory
import com.example.sostavslova.data.jsonstore.Preferences
import com.example.sostavslova.data.jsonstore.PreferencesSerializer
import com.example.sostavslova.data.jsonstore.edit
import com.example.sostavslova.data.jsonstore.stringPreferencesKey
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
import kotlinx.coroutines.test.runTest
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
            assertEquals("normal15", repository.observeActiveCampaignKey().first())
            slots.forEach { repository.migrateCampaign(campaign, index, it) }
            val empty = CampaignProgress(campaignId = CampaignIdentity.of(campaign))
            val slotA = CampaignProgressSlot.forKey(repository.observeActiveCampaignKey().first())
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
            assertEquals("long20", repository.observeActiveCampaignKey().first())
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
            assertEquals("short10", repository.observeActiveCampaignKey().first())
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
            assertEquals("short10", repository.observeActiveCampaignKey().first())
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
            assertEquals("normal15", repository.observeActiveCampaignKey().first())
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

    private suspend fun ProgressRepository.snapshot(slot: CampaignProgressSlot) = observeCampaignProgress(slot).first()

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
