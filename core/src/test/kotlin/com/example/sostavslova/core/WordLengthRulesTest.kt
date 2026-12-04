package com.example.sostavslova.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WordLengthRulesTest {
    private val source = "ежекотарктдсу"
    private val shortAnswers = listOf("ад", "еж", "ус")
    private val taskAnswers = listOf("кот", "рот", "ток", "крот")
    private val index = WordIndex(listOf("е", "жж", source) + shortAnswers + taskAnswers)

    private fun level(vararg tasks: CampaignTask) =
        CampaignLevel(1, source, null, tasks.size, tasks.toList(), initialHintBudget = 4)

    private fun current(vararg tasks: CampaignTask) = CurrentCampaignLevel(level(*tasks), GameState.start(source, index))

    @Test fun inputSearchAndGameShareTheTwoLetterMinimum() {
        assertEquals(WordInput.TooShort, parseWordInput("е"))
        assertEquals(WordInput.Ok("еж"), parseWordInput(" ЁЖ "))
        val search = WordSearch(index)
        assertNull(search.search("е"))
        assertEquals(emptyList(), assertNotNull(search.search("ёж")).words)
        assertEquals(shortAnswers + taskAnswers, assertNotNull(search.search(source)).words)
        assertEquals(shortAnswers + taskAnswers, search.searchNormalized(source).words)

        val game = GameState.start(source, index)
        val accepted = game.submit(" ЁЖ ", index)
        assertEquals(AnswerResult.CORRECT, accepted.result)
        assertEquals(listOf("еж"), accepted.state.found)
        assertEquals(AnswerResult.ALREADY_FOUND, accepted.state.submit("еж", index).result)
        assertEquals(AnswerResult.TOO_SHORT, game.submit("е", index).result)
        assertEquals(AnswerResult.NOT_FOUND, game.submit("ар", index).result)
        val missing = game.submit("жж", index)
        assertEquals(AnswerResult.LETTERS_MISSING, missing.result)
        assertEquals(MissingLetter('ж', 1, 2), missing.missingLetter)
        assertEquals(AnswerResult.SAME_AS_SOURCE, game.submit(source, index).result)
        assertEquals(LengthStat(2, 1, 3), accepted.state.statistics().rows.first())
    }

    @Test fun tasksRespectTheirOwnMinimums() {
        val current = current(
            CampaignTask.T1("count", 1),
            CampaignTask.T2("initial", 'к', 1),
            CampaignTask.T3("long", 4, "крот"),
            CampaignTask.T5("ending", "от", 4),
            CampaignTask.T7("letter", 'т', 1),
        )
        val short = TaskRules.submit(current, "еж", 4).evaluation
        assertEquals(listOf("еж"), short.state.game.found)
        assertEquals(emptySet(), short.newlyCompletedTaskIds)
        val three = TaskRules.submit(short.state, "кот", 4).evaluation
        assertEquals(setOf("letter"), three.newlyCompletedTaskIds)
        val four = TaskRules.submit(three.state, "крот", 4).evaluation
        assertEquals(setOf("count", "initial", "long", "ending"), four.newlyCompletedTaskIds)
    }

    @Test fun twoLettersCannotCompleteTasksEvenInUnvalidatedFixtures() {
        val current = current(
            CampaignTask.T3("long", 2, "еж"),
            CampaignTask.T4("riddle", listOf("еж")),
            CampaignTask.T5("ending", "ж", 2),
            CampaignTask.T6("theme", "animals", 1, listOf("еж")),
            CampaignTask.T7("letter", 'ж', 1),
        ).let { it.copy(game = it.game.copy(found = listOf("ЁЖ"))) }
        val evaluation = TaskRules.evaluate(current, 4)
        assertTrue(evaluation.progress.all { it.current == 0 && !it.completed })
        assertEquals(emptySet(), evaluation.newlyCompletedTaskIds)
        val errors = CampaignValidator.validate(Campaign(emptyList(), listOf(current.level)))
        assertTrue(listOf("hintTarget", "targets", "words").all { field -> errors.any { it.field == field } })
        assertEquals(setOf("long", "ending"), errors.filter { it.field == "minLength" }.map { it.taskId }.toSet())
    }

    @Test fun threeLetterRiddleAndThemeAnswersAreValidAndEarnStars() {
        val current = current(
            CampaignTask.T4("riddle", listOf("кот")),
            CampaignTask.T6("theme", "animals", 1, listOf("кот")),
        )
        assertTrue(CampaignValidator.validate(Campaign(emptyList(), listOf(current.level))).isEmpty())
        val short = TaskRules.submit(current, "ёж", 4).evaluation
        assertEquals(0, short.stars)
        val three = TaskRules.submit(short.state, "кот", 4).evaluation
        assertEquals(setOf("riddle", "theme"), three.newlyCompletedTaskIds)
    }

    @Test fun candidateSelectionAndPreviewSkipTwoLetterWords() {
        val tasks = listOf(
            CampaignTask.T3("long", 2, "еж"),
            CampaignTask.T4("riddle", listOf("еж", "кот")),
            CampaignTask.T6("theme", "animals", 2, listOf("еж", "кот")),
            CampaignTask.T7("letter", 'ж', 1),
        )
        for (task in tasks) {
            val current = current(task).let { it.copy(game = it.game.copy(allWords = listOf("еж", "кот"))) }
            for (preferred in listOf(null, task.id)) {
                val state = current.copy(hints = HintState(preferredTaskId = preferred))
                val next = HintRules.next(state, hintedWords = setOf("кот"), random = Random(0))
                assertEquals("кот", next.state.hints.ladder.target?.word, task.id)
                assertEquals(task.id.takeUnless { task is CampaignTask.T7 }, next.state.hints.ladder.target?.taskId)
                assertEquals(if (task is CampaignTask.T4) 0 else 1, HintRules.nextCost(state))
            }

            val onlyShort = current.copy(game = current.game.submit("кот").state,
                hints = HintState(preferredTaskId = task.id))
            assertTrue(HintRules.taskOptions(onlyShort).isEmpty(), task.id)
            assertNull(HintRules.nextCost(onlyShort), task.id)
            assertEquals(HintStatus.NO_TARGET, HintRules.next(onlyShort).status, task.id)
        }
    }

    @Test fun budgetAndSharesCountOnlyWordsOfAtLeastThreeLetters() {
        val current = current(CampaignTask.T7("letter", 'т', 4))
        val shortOnly = current.game.copy(found = shortAnswers)
        assertEquals(4, AchievementRules.levelAvailability(shortOnly).admissibleWordCount)
        assertEquals(AchievementRules.ShareGoal(LevelAchievement.EXPERT, 1),
            AchievementRules.nextShareGoal(shortOnly, emptySet()))
        assertTrue(AchievementRules.evaluate(current.level, shortOnly, CampaignLevelProgress()).isEmpty())

        val one = shortOnly.submit("кот").state
        val earned = AchievementRules.evaluate(current.level, one, CampaignLevelProgress())
        assertEquals(setOf(LevelAchievement.EXPERT, LevelAchievement.COLLECTOR), earned)
        assertEquals(AchievementRules.ShareGoal(LevelAchievement.EXPLORER, 1), AchievementRules.nextShareGoal(one, earned))
        val three = current.copy(game = shortOnly.copy(found = shortAnswers + taskAnswers.take(3) + "КОТ"))
        assertEquals(HintBudget(4, 0, 0), HintRules.budget(three))
        val four = three.copy(game = three.game.submit("крот").state)
        assertEquals(HintBudget(4, 1, 0), HintRules.budget(four))

        val noSharePool = shortOnly.copy(allWords = shortAnswers)
        assertNull(AchievementRules.nextShareGoal(noSharePool, emptySet()))
    }

    @Test fun freeT4AndNoHintsUseStarsAndPaymentHistory() {
        val current = current(CampaignTask.T4("riddle", listOf("кот")))
        val campaign = Campaign(emptyList(), listOf(current.level))
        val free = HintRules.next(current)
        assertEquals("кот", free.state.hints.ladder.target?.word)
        assertEquals(0, free.state.hints.paidUnits)

        fun earnedAfterAnswer(state: CurrentCampaignLevel, answer: String): Set<LevelAchievement> {
            val after = TaskRules.submit(state, answer, campaign.countMinLength).evaluation.state
            val progress = CampaignRules.recordLevel(campaign, CampaignProgress(), after).levels.getValue(source)
            return AchievementRules.evaluate(current.level, after.game, progress)
        }
        assertFalse(LevelAchievement.NO_HINTS in earnedAfterAnswer(free.state, "ёж"))
        assertTrue(LevelAchievement.NO_HINTS in earnedAfterAnswer(free.state, "кот"))
        assertFalse(LevelAchievement.NO_HINTS in earnedAfterAnswer(HintRules.next(free.state).state, "кот"))
    }

    @Test fun savedAnswersAndPaidLaddersAreRestoredWithIndependentMinimums() {
        val current = current(CampaignTask.T7("letter", 'т', 3))
        val campaign = Campaign(emptyList(), listOf(current.level))
        val paid = HintRules.next(current, random = Random(0)).state
        val accepted = TaskRules.submit(paid, "ёж", 4).evaluation.state
        val saved = CampaignRules.recordLevel(campaign, CampaignProgress(), accepted)
        val reopened = assertNotNull(CampaignRules.openLevel(campaign, saved, 1, index))
        assertEquals(accepted, reopened)
        val reconciled = CampaignProgressReconciler.reconcile(saved, campaign, index).state
        assertEquals(reopened, CampaignRules.openLevel(campaign, reconciled, 1, index))
        assertEquals(HintBudget(4, 0, 1), HintRules.budget(reopened))

        val stats = CampaignStatisticsAssembler.assemble(campaign, reconciled, index)
        assertEquals(1, stats.foundWords)
        assertEquals(7, stats.totalWords)
        assertEquals(4, stats.levels.single().admissibleWordCount)
        assertEquals(0, stats.stars)

        val shortTarget = paid.hints.ladder.copy(target = HintTarget("ад"))
        val badHints = paid.hints.copy(ladder = shortTarget)
        val invalid = reopened.copy(hints = badHints)
        assertNull(HintRules.currentStep(invalid))
        assertEquals(paid.hints.copy(ladder = HintLadder()), HintRules.restore(invalid).hints)
        val badSnapshot = saved.copy(levels = mapOf(source to saved.levels.getValue(source).copy(hints = badHints)))
        val repaired = CampaignProgressReconciler.reconcile(badSnapshot, campaign, index)
        assertEquals(paid.hints.copy(ladder = HintLadder()), repaired.state.levels.getValue(source).hints)
        assertTrue(repaired.changes.any { it.kind == ReconciliationChangeKind.HINT_LADDER_RESET })
    }
}
