package com.example.sostavslova.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.core.AnswerResult
import com.example.sostavslova.core.CampaignIdentity
import com.example.sostavslova.core.CampaignRules
import com.example.sostavslova.core.CampaignStatisticsAssembler
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.GameState
import com.example.sostavslova.core.HintRules
import com.example.sostavslova.core.HintStatus
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.core.TaskRules
import com.example.sostavslova.di.AppContainer
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InstalledCampaignProgressTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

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
