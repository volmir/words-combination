package com.example.sostavslova.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.core.AnswerResult
import com.example.sostavslova.core.CampaignIdentity
import com.example.sostavslova.core.CampaignProgress
import com.example.sostavslova.core.CampaignRules
import com.example.sostavslova.core.CampaignStatisticsAssembler
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.GameState
import com.example.sostavslova.core.HintRules
import com.example.sostavslova.core.HintStatus
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.core.TaskRules
import com.example.sostavslova.core.TaskType
import com.example.sostavslova.data.CampaignProgressSlot.LONG
import com.example.sostavslova.data.CampaignProgressSlot.NORMAL
import com.example.sostavslova.data.CampaignProgressSlot.SHORT
import com.example.sostavslova.data.CampaignProgressSlot.THEMES
import com.example.sostavslova.data.CampaignProgressSlot.TRIALS
import com.example.sostavslova.data.jsonstore.PreferencesSerializer
import com.example.sostavslova.data.jsonstore.stringPreferencesKey
import com.example.sostavslova.di.AppContainer
import java.io.File
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InstalledCampaignProgressTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun bothSingleTaskCampaignsReachMasterAndKeepAcceptingWordsAfterRestart() = runTest {
        withInstalledProgress { current, restart, _ ->
            val index = current().wordRepository.requireIndex()
            val finished = mutableMapOf<CampaignProgressSlot, CampaignProgress>()
            assertEquals(SHORT, current().selectedSlot())
            for (slot in listOf(THEMES, TRIALS)) {
                current().campaignSelection.select(slot.campaignKey)
                assertEquals(slot, current().selectedSlot())
                val context = current().campaignRegistry.context(slot.campaignKey)
                val campaign = context.campaign
                val expectedTypes = if (slot == THEMES) List(10) { TaskType.T6 } else listOf(
                    TaskType.T1, TaskType.T2, TaskType.T4, TaskType.T7, TaskType.T6,
                    TaskType.T5, TaskType.T9, TaskType.T3, TaskType.T8,
                )
                assertEquals(expectedTypes, campaign.levels.map { it.tasks.single().type })
                assertTrue(campaign.stages.isEmpty())
                val witnesses = installedWitnesses(slot)
                assertEquals(expectedTypes.size, witnesses.length())
                val progress = current().progressRepository
                val extras = linkedMapOf<Int, String>()

                for (level in campaign.levels) {
                    val number = level.number
                    val label = "${slot.campaignKey} L$number"
                    val task = level.tasks.single()
                    assertEquals(1, level.requiredStars)
                    assertEquals(1, level.maxStars)
                    val before = progress.observeCampaignProgress(slot).first()
                    assertEquals(number, CampaignRules.frontier(campaign, before))
                    assertFalse(CampaignRules.isUnlocked(campaign, before, number + 1))
                    assertFalse(CampaignRules.summary(campaign, before).isMaster)
                    val start = requireNotNull(CampaignRules.openLevel(campaign, before, number, index))
                    val witness = witnesses.getJSONObject(number - 1)
                    assertEquals(number, witness.getInt("number"))
                    assertEquals(level.word, witness.getString("source"))
                    val words = witness.getJSONArray("words").strings()
                    extras[number] = start.game.allWords.first { it !in words && it != level.word }

                    val hint = requireNotNull(progress.requestCampaignHint(
                        campaign, number, 0, index, context.wordRepository.hintWordData(start.game.allWords), slot,
                    ))
                    assertEquals(label, HintStatus.SHOWN, hint.status)
                    assertEquals(level.initialHintBudget, HintRules.budget(start).remaining)
                    val target = requireNotNull(hint.state.hints.ladder.target)
                    assertEquals(task.id, target.taskId)
                    assertEquals(task.type, target.taskType)
                    assertTrue(label, target.word in start.game.allWords)
                    assertTrue(target.word !in level.excludedHintTargets)
                    val hintedAnswer = TaskRules.submit(start, target.word, campaign.countMinLength, index)
                    assertEquals(AnswerResult.CORRECT, hintedAnswer.result)
                    assertEquals(1, hintedAnswer.evaluation.progress.single().current)
                    assertTrue(hint.state.hints.ladder.revealedPositions.isNotEmpty())
                    val cost = if (task is CampaignTask.T4) 0 else 1
                    assertEquals(cost, HintRules.budget(hint.state).spent)
                    if (task is CampaignTask.T4) {
                        assertTrue(target.word in task.targets)
                        assertTrue(task.targets.all { context.riddlesRepository.textFor(it).isNotBlank() })
                        val second = requireNotNull(progress.requestCampaignHint(campaign, number, 1, index, slot = slot))
                        assertEquals(HintStatus.SHOWN, second.status)
                        assertEquals(1, HintRules.budget(second.state).spent)
                    }
                    assertEquals(before.highestUnlockedLevel, progress.observeCampaignProgress(slot).first().highestUnlockedLevel)
                    val source = progress.submitCampaignAnswerWithTransitions(campaign, number, level.word, index, slot = slot)
                    assertEquals(label, AnswerResult.SAME_AS_SOURCE, source.submission.result)

                    for ((position, word) in words.withIndex()) {
                        val update = progress.submitCampaignAnswerWithTransitions(campaign, number, word, index, slot = slot)
                        val passed = position == words.lastIndex
                        assertEquals("$label: $word", AnswerResult.CORRECT, update.submission.result)
                        assertEquals(label, passed, update.levelPassedNow)
                        assertEquals(label, passed && number < campaign.levels.size, update.openedNextLevel)
                        assertEquals(label, passed && number == campaign.levels.size, update.reachedFinale)
                        assertEquals(if (passed) setOf(task.id) else emptySet<String>(), update.levelProgress.completedTaskIds)
                    }
                    val saved = progress.observeCampaignProgress(slot).first()
                    assertEquals(1, CampaignRules.stars(level, saved))
                    val levelProgress = saved.levels.getValue(level.word)
                    assertEquals(words, levelProgress.found)
                    assertTrue(levelProgress.hasPaidHints)
                    assertFalse(LevelAchievement.NO_HINTS in levelProgress.achievements)
                }

                val pending = progress.observeCampaignProgress(slot).first()
                val summary = CampaignRules.summary(campaign, pending)
                assertEquals(expectedTypes.size, summary.stars)
                assertEquals(expectedTypes.size, summary.passedLevels)
                assertTrue(summary.isMaster)
                assertTrue(pending.finaleReached)
                assertFalse(pending.finaleShown)
                restart()
                assertEquals(slot, current().selectedSlot())
                val reopened = current().progressRepository
                assertEquals(pending, reopened.observeCampaignProgress(slot).first())
                assertTrue(reopened.consumeCampaignFinaleDialog(slot))
                assertFalse(reopened.consumeCampaignFinaleDialog(slot))
                for ((number, word) in extras) {
                    val extra = reopened.submitCampaignAnswerWithTransitions(campaign, number, word, index, slot = slot)
                    assertEquals(AnswerResult.CORRECT, extra.submission.result)
                    assertTrue(word in extra.levelProgress.found)
                    assertFalse(extra.levelPassedNow)
                    assertFalse(extra.openedNextLevel)
                    assertFalse(extra.reachedFinale)
                }
                val complete = reopened.observeCampaignProgress(slot).first()
                assertEquals(summary.copy(foundWords = summary.foundWords + extras.size),
                    CampaignRules.summary(campaign, complete))
                finished[slot] = complete
                for ((other, snapshot) in finished) {
                    assertEquals(snapshot, reopened.observeCampaignProgress(other).first())
                }
            }
            current().progressRepository.resetCampaignProgress(TRIALS)
            restart()
            assertEquals(TRIALS, current().selectedSlot())
            val repository = current().progressRepository
            assertTrue(repository.observeCampaignProgress(TRIALS).first().levels.isEmpty())
            assertEquals(finished.getValue(THEMES), repository.observeCampaignProgress(THEMES).first())
        }
    }

    @Test fun threePreExtensionSnapshotsKeepTheirOwnWordsStarsHintsAwardsAndGroups() = runTest {
        val originalSlots = linkedMapOf(
            SHORT to "campaignProgressV2.short10",
            NORMAL to "campaignProgressV2",
            LONG to "campaignProgressV2.long20",
        )
        val data = JSONObject()
        fun putPreference(key: String, type: String, value: Any) {
            data.put(key, JSONObject().put("type", type).put("value", value))
        }

        withInstalledProgress(prepare = { app, file ->
            for ((slot, key) in originalSlots) {
                val campaign = app.campaignRegistry.context(slot.campaignKey).campaign
                val level = campaign.levels.first()
                val words = installedWitnesses(slot).getJSONObject(0).getJSONArray("words")
                val savedLevel = JSONObject().put("found", words)
                    .put("completedTaskIds", JSONArray(listOf(level.tasks.single().id)))
                    .put("hints", JSONObject().put("shownSteps", 1).put("paidUnits", 1))
                    .put("achievements", JSONArray(listOf("STRAIGHT_A", "NO_HINTS")))
                val raw = JSONObject().put("version", 2)
                    .put("campaignId", CampaignIdentity.of(campaign))
                    .put("highestUnlockedLevel", 2).put("lastVisitedLevel", 2)
                    .put("levels", JSONObject().put(level.word, savedLevel)).toString()
                putPreference(key, "string", raw)
                putPreference(key.replace("ProgressV2", "ProgressV2Archive"), "string", raw)
                putPreference("collapsedFoundGroupsV1.${slot.campaignKey}.${level.word}", "stringSet",
                    JSONArray(listOf(words.getString(0).length.toString())))
            }
            putPreference("activeCampaignKeyV1", "string", LONG.campaignKey)
            file.writeText(JSONObject().put("schema", 1).put("values", data).toString())
        }) { current, restart, file ->
            assertEquals(LONG, current().selectedSlot())
            val snapshots = originalSlots.keys.associateWith { slot ->
                current().campaignSelection.select(slot.campaignKey)
                assertEquals(slot, current().selectedSlot())
                val campaign = current().campaignRegistry.context(slot.campaignKey).campaign
                val level = campaign.levels.first()
                val words = installedWitnesses(slot).getJSONObject(0).getJSONArray("words").strings()
                val saved = current().progressRepository.observeCampaignSnapshot(campaign, slot, level.word).first()
                assertEquals(words, saved.progress.levels.getValue(level.word).found)
                assertEquals(1, CampaignRules.stars(level, saved.progress))
                assertEquals(2, saved.progress.highestUnlockedLevel)
                assertEquals(2, saved.progress.lastVisitedLevel)
                assertEquals(setOf(words.first().length), saved.collapsedFoundLengths)
                val savedLevel = saved.progress.levels.getValue(level.word)
                assertEquals(1, savedLevel.hints.shownSteps)
                assertEquals(1, savedLevel.hints.paidUnits)
                assertTrue(savedLevel.hasPaidHints)
                assertTrue(savedLevel.achievements.containsAll(listOf(LevelAchievement.STRAIGHT_A, LevelAchievement.NO_HINTS)))
                val statistics = CampaignStatisticsAssembler.assemble(campaign, saved.progress, current().wordRepository.requireIndex())
                assertTrue(LevelAchievement.NO_HINTS in statistics.levels.first().achievements)
                assertFalse(LevelAchievement.STRAIGHT_A in statistics.levels.first().achievements)
                saved
            }
            for (slot in listOf(THEMES, TRIALS)) {
                current().campaignSelection.select(slot.campaignKey)
                assertEquals(slot, current().selectedSlot())
                val campaign = current().campaignRegistry.context(slot.campaignKey).campaign
                val progress = current().progressRepository
                assertTrue(progress.observeCampaignProgress(slot).first().levels.isEmpty())
                val answer = installedWitnesses(slot).getJSONObject(0).getJSONArray("words").getString(0)
                assertEquals(AnswerResult.CORRECT,
                    progress.submitCampaignAnswer(campaign, 1, answer, current().wordRepository.requireIndex(), slot = slot).result)
            }
            current().progressRepository.resetCampaignProgress(TRIALS)
            restart()
            assertEquals(TRIALS, current().selectedSlot())
            assertTrue(current().progressRepository.observeCampaignProgress(TRIALS).first().levels.isEmpty())
            assertTrue(current().progressRepository.observeCampaignProgress(THEMES).first().levels.isNotEmpty())
            for ((slot, before) in snapshots) {
                current().campaignSelection.select(slot.campaignKey)
                assertEquals(slot, current().selectedSlot())
                val campaign = current().campaignRegistry.context(slot.campaignKey).campaign
                assertEquals(before, current().progressRepository.observeCampaignSnapshot(
                    campaign, slot, campaign.levels.first().word,
                ).first())
            }
            val saved = file.inputStream().use { PreferencesSerializer.readFrom(it) }
            for (key in originalSlots.values) {
                val archive = key.replace("ProgressV2", "ProgressV2Archive")
                assertEquals(data.getJSONObject(archive).getString("value"), saved[stringPreferencesKey(archive)])
            }
        }
    }

    private suspend fun withInstalledProgress(
        prepare: suspend (AppContainer, File) -> Unit = { _, _ -> },
        run: suspend (() -> AppContainer, suspend () -> Unit, File) -> Unit,
    ) {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val file = temporaryFolder.newFolder().resolve("progress.json")
        var app = AppContainer(target, progressFile = { file })
        suspend fun close() {
            app.awaitSaved()
            app.applicationScope.coroutineContext.job.cancelAndJoin()
        }
        try {
            prepare(app, file)
            run({ app }, {
                close()
                app = AppContainer(target, progressFile = { file })
            }, file)
        } finally {
            close()
        }
    }

    private suspend fun AppContainer.selectedSlot(): CampaignProgressSlot {
        val selection = campaignSelection.state.first { !it.busy }
        check(selection.error == null) { selection.error.toString() }
        return requireNotNull(selection.session).context.progressSlot
    }

    private fun installedWitnesses(slot: CampaignProgressSlot): JSONArray =
        JSONArray(InstrumentationRegistry.getInstrumentation().context.assets.open("witness_${slot.campaignKey}.json")
            .bufferedReader().use { it.readText() })

    private fun JSONArray.strings() = List(length(), ::getString)

    @Test fun installedAssetsAndProgressSurviveReopeningTheSameVersion() = runTest {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val progressFile = temporaryFolder.newFolder().resolve("progress.json")
        fun openApp() = AppContainer(instrumentation.targetContext, progressFile = { progressFile })
        var app = openApp()
        suspend fun closeApp() {
            app.awaitSaved()
            app.applicationScope.cancel()
            app.applicationScope.coroutineContext.job.join()
        }
        try {
            val campaign = app.campaignRegistry.context("normal15").campaign
            val index = app.wordRepository.requireIndex()
            val witnesses = JSONArray(instrumentation.context.assets.open("witness_normal15.json")
                .bufferedReader().use { it.readText() })
            var repository = app.progressRepository
            suspend fun snapshot() = repository.observeCampaignProgress().first()
            suspend fun submit(level: Int, word: String) =
                repository.submitCampaignAnswerWithTransitions(campaign, level, word, index)
            suspend fun restart() {
                closeApp()
                app = openApp()
                assertEquals(campaign, app.campaignRegistry.context("normal15").campaign)
                repository = app.progressRepository
            }

            assertFalse(progressFile.exists())
            val initial = repository.migrateCampaign(campaign, index)
            assertEquals(1, initial.highestUnlockedLevel)
            assertTrue(initial.levels.isEmpty())
            assertEquals("words:4af712b70b4e6e4c3b7c2a8a6528c6ab8705468204056afaf657c3272bc3f6bb",
                initial.campaignId)
            assertEquals(CampaignIdentity.of(campaign), initial.campaignId)
            assertNotEquals(CampaignIdentity.LEGACY_SHORT15_RELEASE_SHA, campaign.contentSha256)
            assertEquals(campaign.levels.size, witnesses.length())

            val issued = mutableSetOf<Pair<Int, LevelAchievement>>()
            var firstLevelHintTarget = ""
            suspend fun submitAndRecord(level: Int, word: String) = submit(level, word).also { update ->
                update.newAchievements.forEach { award ->
                    assertEquals(level, award.first)
                    assertTrue(award.second.isActive)
                    assertTrue("Повторная выдача: $award", issued.add(award))
                }
            }
            for (level in campaign.levels) {
                val number = level.number
                val witness = witnesses.getJSONObject(number - 1)
                assertEquals(number, witness.getInt("number"))
                assertEquals(level.word, witness.getString("source"))
                val words = witness.getJSONArray("words").let { array -> List(array.length(), array::getString) }
                assertEquals(level.requiredStars, level.maxStars)
                assertEquals(number, snapshot().highestUnlockedLevel)
                assertTrue(CampaignRules.isUnlocked(campaign, snapshot(), campaign.stages.single { it.number == level.stage }.firstLevel))
                assertFalse(CampaignRules.isUnlocked(campaign, snapshot(), number + 1))

                val excluded = mapOf(12 to "проблема", 15 to "документ")[number]
                val start = requireNotNull(CampaignRules.openLevel(campaign, snapshot(), number, index))
                if (excluded != null) {
                    val t3 = level.tasks.filterIsInstance<CampaignTask.T3>().single()
                    val preferred = HintRules.selectTask(start, t3.id)
                    val hint = requireNotNull(HintRules.next(preferred).state.hints.ladder.target)
                    assertEquals(t3.id, hint.taskId)
                    assertNotEquals(excluded, hint.word)
                    val onlyExcluded = start.copy(game = GameState(level.word, listOf(excluded)))
                    assertEquals(HintStatus.NO_TARGET, HintRules.next(onlyExcluded).status)

                    val answer = submitAndRecord(number, excluded)
                    assertEquals(AnswerResult.CORRECT, answer.submission.result)
                    assertTrue(excluded in answer.levelProgress.found)
                    val count = level.tasks.filterIsInstance<CampaignTask.T1>().single()
                    assertEquals(1, answer.submission.evaluation.progress.single { it.id == count.id }.current)
                    assertFalse(t3.id in answer.levelProgress.completedTaskIds)
                }
                if (number == 12) {
                    assertEquals(listOf("ракета", "билет"), level.tasks.filterIsInstance<CampaignTask.T4>().single().targets)
                    assertTrue(app.campaignRegistry.context("normal15").riddlesRepository.textFor("ракета").isNotBlank())
                    assertTrue(runCatching { app.campaignRegistry.context("normal15").riddlesRepository.textFor("проблема") }.isFailure)
                }

                // Reorder the approved witness set to observe N−1 before the final answer.
                val last = words.first { candidate ->
                    val found = (words - candidate) + listOfNotNull(excluded)
                    val state = start.copy(game = start.game.copy(found = found))
                    TaskRules.evaluate(state, campaign.countMinLength).state.completedTaskIds.size == level.maxStars - 1
                }
                val acceptedBeforeLast = words - last
                for (word in acceptedBeforeLast) {
                    val update = submitAndRecord(number, word)
                    assertEquals(AnswerResult.CORRECT, update.submission.result)
                    assertFalse(update.levelPassedNow)
                    assertFalse(update.openedNextLevel)
                    assertFalse(update.reachedFinale)
                }
                val partial = snapshot()
                assertEquals("L$number", level.maxStars - 1, CampaignRules.stars(level, partial))
                assertEquals(number, CampaignRules.frontier(campaign, partial))
                assertFalse(partial.finaleReached)
                assertFalse(CampaignRules.summary(campaign, partial).isMaster)
                assertFalse(CampaignRules.isUnlocked(campaign, partial, number + 1))
                if (number == 15) {
                    assertEquals(48, CampaignRules.summary(campaign, partial).stars)
                    restart()
                    assertEquals(partial, repository.migrateCampaign(campaign, index))
                    assertFalse(repository.consumeCampaignFinaleDialog())
                }

                val complete = submitAndRecord(number, last)
                assertEquals(AnswerResult.CORRECT, complete.submission.result)
                assertTrue(complete.levelPassedNow)
                assertEquals(number < 15, complete.openedNextLevel)
                assertEquals(number == 15, complete.reachedFinale)
                assertEquals(level.maxStars, CampaignRules.stars(level, snapshot()))
                assertEquals((number + 1).coerceAtMost(15), snapshot().highestUnlockedLevel)

                if (number == 1) {
                    val purchase = requireNotNull(repository.requestCampaignHint(campaign, number, 0, index))
                    assertEquals(HintStatus.SHOWN, purchase.status)
                    val target = requireNotNull(purchase.state.hints.ladder.target)
                    firstLevelHintTarget = target.word
                    assertFalse(target.word in purchase.state.game.found)
                }
            }

            val pending = snapshot()
            val summary = CampaignRules.summary(campaign, pending)
            assertEquals(49, summary.stars)
            assertEquals(15, summary.passedLevels)
            assertTrue(summary.isMaster)
            assertTrue(pending.finaleReached)
            assertFalse(pending.finaleShown)
            assertEquals(CampaignIdentity.of(campaign), pending.campaignId)
            assertEquals(setOf(firstLevelHintTarget), pending.hintedWords)
            val first = campaign.levels.first()
            val savedLevel = pending.levels.getValue(first.word)
            assertTrue(savedLevel.hintsUsed)
            assertTrue(savedLevel.hasPaidHints)
            assertTrue(LevelAchievement.NO_HINTS in savedLevel.achievements)
            assertEquals(1, savedLevel.hints.paidUnits)
            assertTrue(savedLevel.hints.ladder.revealedPositions.isNotEmpty())
            assertEquals(issued, campaign.levels.flatMap { level ->
                pending.levels.getValue(level.word).achievements.map { level.number to it }
            }.toSet())

            restart()
            val restored = repository.migrateCampaign(campaign, index)
            assertEquals(pending, restored)
            val statistics = CampaignStatisticsAssembler.assemble(campaign, restored, index)
            // Награды по утверждённому witness_normal15.json и калибровке BAL-P02 для L1–L15.
            assertEquals(listOf(1, 1, 1, 1, 2, 2, 3, 2, 3, 3, 4, 3, 2, 3, 4),
                statistics.levels.map { it.achievements.size })
            assertEquals(listOf(5, 6, 5, 7, 6, 6, 7, 7, 7, 6, 7, 6, 7, 7, 7),
                statistics.levels.map { it.achievementsAvailable.size })
            assertTrue(statistics.levels.all { it.achievementsAvailable.containsAll(it.achievements) })
            assertEquals(35, statistics.achievementsEarned)
            assertEquals(96, statistics.achievementsTotal)
            assertTrue(repository.consumeCampaignFinaleDialog())
            val completed = snapshot()
            restart()
            assertEquals(completed, repository.migrateCampaign(campaign, index))
            assertFalse(repository.consumeCampaignFinaleDialog())
            val reopened = requireNotNull(CampaignRules.openLevel(campaign, completed, first.number, index))
            assertEquals(savedLevel.found, reopened.game.found)
            assertEquals(savedLevel.hints, reopened.hints)
            val budget = HintRules.budget(reopened)
            assertEquals(1, budget.spent)
            assertEquals(budget.initial + budget.earned - 1, budget.remaining)
            assertNull(repository.requestCampaignHint(campaign, first.number, 0, index))
            val repeated = submit(first.number, savedLevel.found.first())
            assertEquals(AnswerResult.ALREADY_FOUND, repeated.submission.result)
            assertTrue(repeated.submission.evaluation.newlyCompletedTaskIds.isEmpty())
            assertTrue(repeated.newAchievements.isEmpty())
            assertFalse(repeated.levelPassedNow)
            assertFalse(repeated.reachedFinale)
            assertEquals(completed, snapshot())

            val more = submit(first.number, "чемпион")
            assertEquals(AnswerResult.CORRECT, more.submission.result)
            assertEquals(listOf(first.number to LevelAchievement.LONG_WORD), more.newAchievements)
            assertFalse(more.reachedFinale)
            assertEquals(49, CampaignRules.summary(campaign, snapshot()).stars)
        } finally {
            closeApp()
        }
    }
}
