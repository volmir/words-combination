package com.example.sostavslova.core

import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.json.JSONObject

class SingleTaskCampaignTest {
    private val fixture = JSONObject(File("../app/src/androidTest/assets/nc01-single-task.json").readText())
    private val campaign = CampaignDatasetAudit.decode(fixture.getJSONObject("campaign"))
    private val index = WordIndex(fixture.getJSONArray("dictionary").toList().map { it as String })

    @Test fun eachTypeWorksAsTheOnlyTaskOfAnUngroupedFirstLevel() {
        assertEquals(TaskType.entries.toSet(), campaign.levels.map { it.tasks.single().type }.toSet())
        for ((position, level) in campaign.levels.withIndex()) {
            val standalone = campaign.copy(levels = listOf(level.copy(number = 1)))
            assertEquals(emptyList(), CampaignValidator.validate(standalone), level.word)
            val initial = assertNotNull(CampaignRules.openLevel(standalone, CampaignProgress(), 1, index))
            val task = initial.level.tasks.single()
            assertEquals(listOf(task), HintRules.taskOptions(initial), task.id)
            assertTrue(HintPanelModel.of(initial, HintRules.nextCost(initial), level.initialHintBudget, 4)
                .options.isEmpty(), task.id)
            val firstHint = HintRules.next(initial, random = Random(42))
            assertEquals(HintStatus.SHOWN, firstHint.status, task.id)
            val target = assertNotNull(firstHint.state.hints.ladder.target)
            assertEquals(task.id, target.taskId)
            assertEquals(task.type, target.taskType)
            assertTrue(target.word in initial.game.allWords && target.word.length >= 3)
            assertTrue(TaskRules.wordPredicate(task, 4)(target.word), task.id)
            assertEquals(if (task.type == TaskType.T4) 0 else 1, firstHint.state.hints.paidUnits)

            val completed = playRoute(position, initial)
            assertTrue(HintRules.taskOptions(completed).isEmpty(), task.id)
            val fallback = HintRules.next(completed, random = Random(42))
            assertEquals(HintStatus.SHOWN, fallback.status, task.id)
            val fallbackTarget = assertNotNull(fallback.state.hints.ladder.target)
            assertNull(fallbackTarget.taskId, task.id)
            assertTrue(fallbackTarget.word in completed.game.allWords &&
                fallbackTarget.word !in completed.game.found && fallbackTarget.word.length >= 3, task.id)
        }
    }

    @Test fun oneStarUnlocksExactlyOneLevelAndNinthStarGrantsFinaleAndMaster() {
        assertTrue(campaign.stages.isEmpty())
        assertEquals(emptyList(), CampaignValidator.validate(campaign))
        assertEquals(9, campaign.maxStars)
        var saved = CampaignProgress()
        for ((position, level) in campaign.levels.withIndex()) {
            val next = level.number + 1
            assertEquals(level.number, saved.highestUnlockedLevel)
            assertEquals(level, CampaignRules.continueLevel(campaign, saved))
            assertNull(CampaignRules.openLevel(campaign, saved, next, index))
            val initial = assertNotNull(CampaignRules.openLevel(campaign, saved, level.number, index))
            val completed = playRoute(position, initial)
            saved = CampaignRules.recordLevel(campaign, saved, completed)
            assertEquals(next.coerceAtMost(9), saved.highestUnlockedLevel)
            assertFalse(CampaignRules.isUnlocked(campaign, saved, next + 1))
            val restored = assertNotNull(CampaignRules.openLevel(campaign, saved, level.number, index))
            assertEquals(completed.game.found, restored.game.found)
            assertEquals(completed.completedTaskIds, restored.completedTaskIds)
            assertEquals(level.number, CampaignRules.summary(campaign, saved).stars)
            assertEquals(level.number == 9, saved.finaleReached)
            assertEquals(saved.finaleReached, CampaignRules.summary(campaign, saved).isMaster)
            assertEquals(saved.finaleReached, CampaignRules.consumeFinaleDialog(saved).showDialog)
        }
        val presentation = CampaignRules.consumeFinaleDialog(saved)
        assertTrue(presentation.state.finaleShown)
        assertFalse(CampaignRules.consumeFinaleDialog(presentation.state).showDialog)
        val finalLevel = assertNotNull(CampaignRules.openLevel(campaign, presentation.state, 9, index))
        val voluntary = TaskRules.submit(finalLevel, "карта", 4, index)
        assertEquals(AnswerResult.CORRECT, voluntary.result)
        assertTrue(voluntary.evaluation.newlyCompletedTaskIds.isEmpty())
        val continued = CampaignRules.recordLevel(campaign, presentation.state, voluntary.evaluation.state)
        assertTrue(continued.finaleShown)
        val stats = CampaignStatisticsAssembler.assemble(campaign, continued, index)
        assertEquals(9, stats.stars)
        assertEquals(9, stats.passedLevels)
        assertTrue(stats.stages.isEmpty())
        assertEquals((1..9).toList(), stats.levels.map { it.number })
        assertEquals(saved.levels.values.sumOf { it.found.size } + 1, stats.foundWords)
    }

    @Test fun onlyFourUniqueWordsFromThreeLettersReplenishBudgetOnThematicLevel() {
        var current = assertNotNull(CampaignRules.openLevel(campaign, CampaignProgress(), 1, index))
        val purchase = HintRules.next(current, random = Random(42))
        assertEquals("крот", purchase.state.hints.ladder.target?.word)
        current = purchase.state
        assertEquals(HintBudget(initial = 4, earned = 0, spent = 1), HintRules.budget(current))
        for (word in listOf("ар", "ре", "ток", "рок", "рот")) {
            val result = TaskRules.submit(current, word, 4, index)
            assertEquals(AnswerResult.CORRECT, result.result)
            current = result.evaluation.state
        }
        val duplicate = TaskRules.submit(current, "ТОК", 4, index)
        assertEquals(AnswerResult.ALREADY_FOUND, duplicate.result)
        assertEquals(current, duplicate.evaluation.state)
        assertEquals(HintBudget(4, 0, 1), HintRules.budget(current))
        current = TaskRules.submit(current, "кот", 4, index).evaluation.state
        assertEquals(HintBudget(4, 1, 1), HintRules.budget(current))
        current = TaskRules.submit(current, "крот", 4, index).evaluation.state
        val saved = CampaignRules.recordLevel(campaign, CampaignProgress(), current)
        val restored = assertNotNull(CampaignRules.openLevel(campaign, saved, 1, index))
        assertEquals(current.game.found, restored.game.found)
        assertEquals(current.hints, restored.hints)
        assertEquals(HintBudget(4, 1, 1), HintRules.budget(restored))
        assertTrue("крот" in saved.hintedWords)
        val paid = saved.levels.getValue(current.level.word)
        assertTrue(paid.hasPaidHints)
        assertFalse(LevelAchievement.NO_HINTS in AchievementRules.evaluate(current.level, current.game, paid))
        val clean = playRoute(0, assertNotNull(CampaignRules.openLevel(campaign, CampaignProgress(), 1, index)))
        val unpaid = CampaignRules.recordLevel(campaign, CampaignProgress(), clean).levels.getValue(current.level.word)
        assertTrue(LevelAchievement.NO_HINTS in AchievementRules.evaluate(clean.level, clean.game, unpaid))
    }

    @Test fun voluntarySearchAfterThematicFinaleCanEarnAnotherAchievement() {
        val level = campaign.levels.first()
        val standalone = campaign.copy(levels = listOf(level))
        val words = WordIndex(listOf("караоке", "кот", "крот", "рак"))
        var current = assertNotNull(CampaignRules.openLevel(standalone, CampaignProgress(), 1, words))
        for (word in listOf("кот", "крот")) {
            current = TaskRules.submit(current, word, 4, words).evaluation.state
        }
        val completed = CampaignRules.recordLevel(standalone, CampaignProgress(), current)
        val before = completed.levels.getValue(level.word)
        val earned = AchievementRules.evaluate(level, current.game, before)
        assertTrue(LevelAchievement.NO_HINTS in earned)
        assertFalse(LevelAchievement.LONG_WORD in earned)

        val shown = CampaignRules.consumeFinaleDialog(completed.copy(
            levels = mapOf(level.word to before.copy(achievements = earned)),
        )).state
        val result = TaskRules.submit(current, "караоке", 4, words)
        assertEquals(AnswerResult.CORRECT, result.result)
        assertTrue(result.evaluation.newlyCompletedTaskIds.isEmpty())
        val continued = CampaignRules.recordLevel(standalone, shown, result.evaluation.state)
        val after = continued.levels.getValue(level.word)
        val nextEarned = AchievementRules.evaluate(level, result.evaluation.state.game, after)
        assertEquals(setOf(LevelAchievement.LONG_WORD), nextEarned - earned)
        assertTrue(nextEarned.containsAll(earned))
        assertTrue(CampaignRules.summary(standalone, continued).isMaster)
        assertFalse(CampaignRules.consumeFinaleDialog(continued).showDialog)
    }

    private fun playRoute(position: Int, initial: CurrentCampaignLevel): CurrentCampaignLevel {
        val route = fixture.getJSONArray("routes").getJSONObject(position)
        val words = route.getJSONArray("words").toList().map { it as String }
        val counts = route.getJSONArray("counts").toList().map { it as Int }
        val task = initial.level.tasks.single()
        var state = initial
        for ((indexInRoute, word) in words.withIndex()) {
            val result = TaskRules.submit(state, word, 4, index)
            assertEquals(AnswerResult.CORRECT, result.result, "${task.id}: $word")
            val done = indexInRoute == words.lastIndex
            val progress = result.evaluation.progress.single()
            assertEquals(counts[indexInRoute], progress.current, "${task.id}: $word")
            assertEquals(counts.last(), progress.target, task.id)
            assertEquals(done, progress.completed, task.id)
            assertEquals(if (done) setOf(task.id) else emptySet(), result.evaluation.newlyCompletedTaskIds)
            state = result.evaluation.state
        }
        return state
    }
}
