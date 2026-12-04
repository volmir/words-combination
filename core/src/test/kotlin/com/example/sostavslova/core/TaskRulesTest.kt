package com.example.sostavslova.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TaskRulesTest {
    private val source = "электростанция"
    private val index = WordIndex(listOf("кот", "крот", "торт", "рост", "рот", "ток", "нота", "елка", "колея", "лектор", "электрон"))

    private fun start(vararg tasks: CampaignTask, word: String = source): CurrentCampaignLevel =
        CurrentCampaignLevel(
            CampaignLevel(1, word, 1, 1, tasks.toList()),
            GameState.start(word, index),
        )

    private fun accept(current: CurrentCampaignLevel, word: String, countMinLength: Int = 4): TaskEvaluation {
        val submission = TaskRules.submit(current, word, countMinLength)
        assertEquals(AnswerResult.CORRECT, submission.result)
        return submission.evaluation
    }

    private fun TaskEvaluation.task(id: String) = progress.single { it.id == id }

    @Test fun threeLetterAnswerIsFoundAndCountedInStatisticsButOnlyAdvancesEligibleTasks() {
        val result = accept(start(
            CampaignTask.T1("count", 1),
            CampaignTask.T2("initial", 'к', 1),
            CampaignTask.T6("theme", "animals", 1, listOf("кот", "крот")),
            CampaignTask.T7("letter", 'о', 1),
        ), " КОТ ")

        assertEquals(listOf("кот"), result.state.game.found)
        assertEquals(1, result.state.game.foundCount)
        assertEquals(1, result.state.game.statistics().totalFound)
        assertEquals(1, result.state.game.statistics().rows.single { it.length == 3 }.found)
        assertEquals(TaskProgress("count", 0, 1, false), result.task("count"))
        assertEquals(TaskProgress("initial", 0, 1, false), result.task("initial"))
        assertEquals(setOf("theme", "letter"), result.state.completedTaskIds)
        assertEquals(setOf("theme", "letter"), result.newlyCompletedTaskIds)
        assertEquals(2, result.stars)
    }

    @Test fun countingTasksUseConfiguredMinimumAndInitialLetterOnly() {
        var current = start(CampaignTask.T1("count", 2), CampaignTask.T2("initial", 'т', 2))
        current = accept(current, "кот").state
        val first = accept(current, "торт")
        assertEquals(TaskProgress("count", 1, 2, false), first.task("count"))
        assertEquals(TaskProgress("initial", 1, 2, false), first.task("initial"))
        val second = accept(first.state, "крот")
        assertEquals(TaskProgress("count", 2, 2, true), second.task("count"))
        assertEquals(TaskProgress("initial", 1, 2, false), second.task("initial"))

        val configured = TaskRules.evaluate(second.state.copy(completedTaskIds = emptySet()), 5)
        assertTrue(configured.progress.all { it.current == 0 && !it.completed })
        val longer = accept(configured.state, "колея", 5)
        assertEquals(1, longer.task("count").current)
        val initial = accept(start(CampaignTask.T2("initial", 'к', 1)), "колея", 5)
        assertEquals(TaskProgress("initial", 1, 1, true), initial.task("initial"))
    }

    @Test fun minimumLengthCountUsesUniqueWordsAndCanOverlapT1AndT3() {
        for ((minimum, shorter, exact) in listOf(Triple(5, "крот", "колея"), Triple(6, "колея", "лектор"))) {
            val current = start(CampaignTask.T1("count", 3), CampaignTask.T3("long", 8, "электрон"),
                CampaignTask.T8("long-count", 2, minimum))
            val below = accept(current, shorter)
            assertEquals(1, below.task("count").current)
            assertEquals(TaskProgress("long-count", 0, 2, false), below.task("long-count"))

            val first = accept(below.state, exact)
            val repeat = TaskRules.submit(first.state, exact.uppercase(), 4)
            assertEquals(AnswerResult.ALREADY_FOUND, repeat.result)
            val savedWithDuplicate = first.state.copy(game = first.state.game.copy(
                found = first.state.game.found + exact.uppercase()))
            assertEquals(TaskProgress("long-count", 1, 2, false),
                TaskRules.evaluate(savedWithDuplicate, 4).task("long-count"))

            val completed = accept(repeat.evaluation.state, "электрон")
            assertEquals(TaskProgress("long-count", 2, 2, true), completed.task("long-count"))
            assertEquals(setOf("count", "long", "long-count"), completed.newlyCompletedTaskIds)
        }
    }

    @Test fun t8HintsUseUnfoundEligibleWordsAndOnlyLevelWideExclusions() {
        val t3 = CampaignTask.T3("long", 6, "лектор", excludedWords = listOf("электрон"))
        val t8 = CampaignTask.T8("long-count", 3, 6)
        val index = WordIndex(listOf("колея", "лектор", "станция", "электрон"))
        val level = CampaignLevel(1, source, null, 2, listOf(t3, t8), excludedHintTargets = listOf("станция"))
        val game = GameState.start(source, index, listOf("лектор"))
        val current = CurrentCampaignLevel(level, game)

        val selected = HintRules.selectTask(current, t8.id)
        val next = HintRules.next(selected)
        assertEquals(HintStatus.SHOWN, next.status)
        assertEquals(HintTarget("электрон", t8.id, TaskType.T8), next.state.hints.ladder.target)
        assertEquals(HintStage.FIRST_LETTER, next.step?.stage)
        assertEquals(1, next.state.hints.paidUnits)
        val panel = HintPanelModel.of(next.state, cost = 1, remaining = 2, countMinLength = 4)
        assertEquals(HintPanelTask(t8.id, HintPanelLabel.MIN_LENGTH, number = 6), panel.target)

        val excludedFromT3 = accept(current.copy(game = game.copy(found = emptyList())), "электрон")
        assertEquals(0, excludedFromT3.task(t3.id).current)
        assertEquals(1, excludedFromT3.task(t8.id).current)
        assertEquals(2, accept(excludedFromT3.state, "станция").task(t8.id).current)
        val banned = current.copy(level = level.copy(excludedHintTargets = listOf("станция", "электрон")))
        assertTrue(HintRules.taskOptions(banned).isEmpty())
        val fallback = HintRules.next(banned).state.hints.ladder.target
        assertEquals(HintTarget("колея"), fallback)
        assertNull(HintRules.restore(banned.copy(hints = next.state.hints)).hints.ladder.target)
    }

    @Test fun longWordTaskAcceptsAnyAnswerAtLeastAsLongAsRequired() {
        val current = start(CampaignTask.T3("length", 4, "торт"))
        val short = accept(current, "кот")
        assertEquals(TaskProgress("length", 0, 1, false), short.task("length"))
        val alternative = accept(short.state, "крот")
        assertEquals(TaskProgress("length", 1, 1, true), alternative.task("length"))
        val longer = accept(current, "колея")
        assertEquals(setOf("length"), longer.newlyCompletedTaskIds)
        val assigned = accept(alternative.state, "торт")
        assertEquals(1, assigned.stars)
        assertTrue(assigned.newlyCompletedTaskIds.isEmpty())
    }

    @Test fun threeRiddlesRequireAllAssignedAnswersAndAwardOneStar() {
        val current = start(CampaignTask.T4("riddles", listOf("кот", "крот", "торт")))
        val unrelated = accept(current, "рост")
        assertEquals(TaskProgress("riddles", 0, 3, false), unrelated.task("riddles"))
        val first = accept(unrelated.state, "кот")
        val second = accept(first.state, "крот")
        assertEquals(TaskProgress("riddles", 2, 3, false), second.task("riddles"))
        assertEquals(0, second.stars)
        assertTrue(second.newlyCompletedTaskIds.isEmpty())
        val third = accept(second.state, "торт")
        assertEquals(TaskProgress("riddles", 3, 3, true), third.task("riddles"))
        assertEquals(setOf("riddles"), third.newlyCompletedTaskIds)
        assertEquals(1, third.stars)
    }

    @Test fun endingTaskRequiresBothSuffixAndMinimumLength() {
        val current = start(CampaignTask.T5("ending", "от", 4))
        val short = accept(current, "кот")
        val wrongEnding = accept(short.state, "торт")
        assertEquals(TaskProgress("ending", 0, 1, false), wrongEnding.task("ending"))
        val matched = accept(wrongEnding.state, "крот")
        assertEquals(TaskProgress("ending", 1, 1, true), matched.task("ending"))
        val threeLettersAllowed = accept(start(CampaignTask.T5("ending", "от", 3)), "кот")
        assertEquals(1, threeLettersAllowed.stars)
    }

    @Test fun themeUsesOnlyItsLocalSetAndAllowsThreeLetterAnswers() {
        val current = start(CampaignTask.T6("theme", "animals", 2, listOf("кот", "крот")))
        val unrelated = accept(current, "торт")
        assertEquals(0, unrelated.task("theme").current)
        val first = accept(unrelated.state, "кот")
        assertEquals(TaskProgress("theme", 1, 2, false), first.task("theme"))
        val second = accept(first.state, "крот")
        assertEquals(TaskProgress("theme", 2, 2, true), second.task("theme"))
    }

    @Test fun containedLetterCountsWordsNotOccurrencesOrOnlyInitials() {
        val current = start(CampaignTask.T7("letter", 'т', 2))
        val absent = accept(current, "елка")
        assertEquals(0, absent.task("letter").current)
        val twiceInOneWord = accept(absent.state, "торт")
        assertEquals(TaskProgress("letter", 1, 2, false), twiceInOneWord.task("letter"))
        val inside = accept(twiceInOneWord.state, "кот")
        assertEquals(TaskProgress("letter", 2, 2, true), inside.task("letter"))
    }

    @Test fun oneAnswerCanCompleteSeveralTasksTogether() {
        val result = accept(start(
            CampaignTask.T1("count", 1),
            CampaignTask.T2("initial", 'к', 1),
            CampaignTask.T3("length", 4, "торт"),
            CampaignTask.T4("riddle", listOf("крот")),
            CampaignTask.T5("ending", "от", 4),
        ), "крот")
        assertEquals(setOf("count", "initial", "length", "riddle", "ending"), result.newlyCompletedTaskIds)
        assertTrue(result.progress.all { it.completed })
        assertEquals(5, result.stars)
    }

    @Test fun repeatedAnswersAndRepeatedEvaluationNeverAwardAnotherStar() {
        val first = accept(start(CampaignTask.T1("count", 1)), "крот")
        val repeat = TaskRules.submit(first.state, " КРОТ ", 4)
        assertEquals(AnswerResult.ALREADY_FOUND, repeat.result)
        assertEquals(first.state, repeat.evaluation.state)
        assertTrue(repeat.evaluation.newlyCompletedTaskIds.isEmpty())
        val evaluated = TaskRules.evaluate(repeat.evaluation.state, 4)
        assertTrue(evaluated.newlyCompletedTaskIds.isEmpty())
        val another = accept(evaluated.state, "торт")
        assertEquals(TaskProgress("count", 1, 1, true), another.task("count"))
        assertEquals(1, another.stars)
        assertTrue(another.newlyCompletedTaskIds.isEmpty())
    }

    @Test fun yoAndYeAreOneAnswerAcrossAllPredicates() {
        val current = start(
            CampaignTask.T2("initial", 'е', 2),
            CampaignTask.T4("riddle", listOf("елка")),
            CampaignTask.T5("ending", "елка", 4),
            CampaignTask.T6("theme", "plants", 1, listOf("елка")),
            CampaignTask.T7("letter", 'е', 2),
        )
        val first = accept(current, " ЁЛКА ")
        assertEquals(listOf("елка"), first.state.game.found)
        assertEquals(setOf("riddle", "ending", "theme"), first.newlyCompletedTaskIds)
        val duplicate = TaskRules.submit(first.state, "елка", 4)
        assertEquals(AnswerResult.ALREADY_FOUND, duplicate.result)
        assertTrue(duplicate.evaluation.newlyCompletedTaskIds.isEmpty())

        val restored = TaskRules.evaluate(current.copy(game = current.game.copy(
            found = listOf("ёлка", "елка", " ЁЛКА "),
        )), 4)
        assertEquals(first.progress, restored.progress)
        assertEquals(first.state.completedTaskIds, restored.state.completedTaskIds)
    }

    @Test fun sourceAndRejectedInputsDoNotProgressTasks() {
        val current = start(CampaignTask.T1("count", 1), CampaignTask.T7("letter", 'т', 1))
        for ((raw, expected) in listOf(
            source.uppercase() to AnswerResult.SAME_AS_SOURCE,
            "слон" to AnswerResult.NOT_FOUND,
            "коттт" to AnswerResult.NOT_FOUND,
            "т" to AnswerResult.TOO_SHORT,
            "то" to AnswerResult.NOT_FOUND,
            "123" to AnswerResult.EMPTY,
        )) {
            val result = TaskRules.submit(current, raw, 4)
            assertEquals(expected, result.result)
            assertEquals(current, result.evaluation.state)
            assertTrue(result.evaluation.progress.all { it.current == 0 && !it.completed })
            assertTrue(result.evaluation.newlyCompletedTaskIds.isEmpty())
        }
    }

    @Test fun earnedStarsSurviveRestorationAndMergeWithNewlyCompletedTasks() {
        val current = start(CampaignTask.T1("count", 2), CampaignTask.T7("letter", 'т', 1))
            .copy(completedTaskIds = setOf("count"))
        val restored = TaskRules.evaluate(current, 4)
        assertEquals(TaskProgress("count", 0, 2, true), restored.task("count"))
        assertFalse(restored.task("letter").completed)
        assertEquals(1, restored.stars)
        assertTrue(restored.newlyCompletedTaskIds.isEmpty())
        val next = accept(restored.state, "кот")
        assertEquals(setOf("count", "letter"), next.state.completedTaskIds)
        assertEquals(setOf("letter"), next.newlyCompletedTaskIds)
        assertEquals(2, next.stars)
    }

    @Test fun restoredFoundCanRecoverMissingStarExactlyOnce() {
        val current = start(CampaignTask.T4("riddle", listOf("кот")))
        val restored = current.copy(game = GameState.start(source, index, listOf("кот")))
        val recovered = TaskRules.evaluate(restored, 4)
        assertEquals(setOf("riddle"), recovered.newlyCompletedTaskIds)
        assertEquals(1, recovered.stars)
        val again = TaskRules.evaluate(recovered.state, 4)
        assertEquals(1, again.stars)
        assertTrue(again.newlyCompletedTaskIds.isEmpty())
    }

    @Test fun answerFoundOnAnotherLevelIsAcceptedAndAdvancesItsOwnTasks() {
        val first = accept(start(CampaignTask.T7("first", 'т', 1)), "кот")
        val second = accept(start(CampaignTask.T7("second", 'т', 1), word = "картотека"), "кот")
        assertEquals(listOf("кот"), first.state.game.found)
        assertEquals(listOf("кот"), second.state.game.found)
        assertEquals(setOf("first"), first.state.completedTaskIds)
        assertEquals(setOf("second"), second.newlyCompletedTaskIds)
    }
}
