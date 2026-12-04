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

    @Test fun distinctInitialsCountOnlyWordsOfAtLeastThreeLettersWithoutChangingT2OrT7() {
        val t9 = CampaignTask.T9("initials", 3)
        val current = start(CampaignTask.T2("initial", 'к', 2), CampaignTask.T7("letter", 'т', 3), t9)
            .let { it.copy(game = GameState.start(source, WordIndex(index.findBuildable(source) + "то"))) }
        val short = accept(current, "то")
        assertEquals(0, short.task(t9.id).current)
        val first = accept(short.state, "кот")
        val duplicateInitial = accept(first.state, "крот")
        assertEquals(TaskProgress(t9.id, 1, 3, false), duplicateInitial.task(t9.id))
        assertEquals(1, duplicateInitial.task("initial").current)
        assertEquals(2, duplicateInitial.task("letter").current)
        val almost = accept(duplicateInitial.state, " ЁЛКА ")
        assertEquals(TaskProgress(t9.id, 2, 3, false), almost.task(t9.id))
        assertEquals(AnswerResult.ALREADY_FOUND, TaskRules.submit(almost.state, "елка", 4).result)
        val completed = accept(almost.state, "торт")
        assertEquals(TaskProgress(t9.id, 3, 3, true), completed.task(t9.id))
        assertEquals(setOf(t9.id, "letter"), completed.newlyCompletedTaskIds)
        assertEquals(1, completed.task("initial").current)
    }

    @Test fun t9CoveredLadderRemainsVisibleUntilExplicitChangeOrSuccessfulPurchase() {
        val t9 = CampaignTask.T9("l1-t9", 3)
        val t2 = CampaignTask.T2("l1-t2", 'к', 1)
        val level = CampaignLevel(1, source, null, 2, listOf(t9, t2))
        val game = GameState.start(source, WordIndex(listOf("кот", "крот", "ок", "рост", "торт", "ток")))
        val current = CurrentCampaignLevel(level, game)
        val selected = HintRules.selectTask(current, t9.id)
        val paid = HintRules.next(selected, hintedWords = setOf("кот", "крот", "рост", "ток"))
        assertEquals(HintTarget("торт", t9.id, TaskType.T9), paid.state.hints.ladder.target)
        assertEquals(1, paid.state.hints.paidUnits)
        assertEquals(paid.state, HintRules.selectTask(paid.state, t2.id))

        val covered = accept(paid.state, "ток").state
        assertEquals(covered.hints, HintRules.restore(covered).hints)
        assertEquals(paid.step, HintRules.currentStep(covered))
        val panel = HintPanelModel.of(covered, HintRules.nextCost(covered), 2, 4)
        assertEquals("т___", panel.pattern)
        assertFalse(panel.selectionLocked)
        assertEquals(1, panel.cost)
        assertTrue(panel.targetNeedsReplacement)

        val explicit = HintRules.selectTask(covered, t2.id)
        assertEquals(t2.id, explicit.hints.preferredTaskId)
        assertEquals(covered.hints.paidUnits, explicit.hints.paidUnits)
        assertEquals(t2.id, HintRules.next(explicit).state.hints.ladder.target?.taskId)

        val exhausted = covered.copy(hints = covered.hints.copy(paidUnits = HintRules.budget(covered).initial))
        val failed = HintRules.next(exhausted)
        assertEquals(HintStatus.BUDGET_EXHAUSTED, failed.status)
        assertEquals(exhausted, failed.state)

        val noReplacement = covered.copy(level = level.copy(tasks = listOf(t9)),
            game = covered.game.copy(allWords = listOf("ок", "торт", "ток")))
        assertNull(HintRules.nextCost(noReplacement))
        val unavailable = HintRules.next(noReplacement)
        assertEquals(HintStatus.NO_TARGET, unavailable.status)
        assertEquals(noReplacement, unavailable.state)
        assertEquals(paid.step, HintRules.currentStep(unavailable.state))

        for (invalidWord in listOf("ок", "станция")) {
            val invalid = covered.copy(hints = covered.hints.copy(
                ladder = covered.hints.ladder.copy(target = HintTarget(invalidWord, t9.id, TaskType.T9))))
            val restored = HintRules.restore(invalid)
            assertNull(restored.hints.ladder.target)
            assertEquals(1, restored.hints.paidUnits)
            assertEquals(1, restored.hints.shownSteps)
        }

        val replacement = HintRules.next(covered, hintedWords = setOf("кот", "крот", "торт"))
        assertEquals(HintTarget("рост", t9.id, TaskType.T9), replacement.state.hints.ladder.target)
        assertEquals(1, replacement.state.hints.ladder.nextStepIndex)
        assertEquals(1, replacement.state.hints.ladder.paidSteps)
        assertEquals(2, replacement.state.hints.paidUnits)
        assertEquals(2, replacement.state.hints.shownSteps)
    }

    @Test fun t9FiltersAutomaticTargetsAndAvailabilityWithoutRestrictingOtherTasksOrClosedFallback() {
        val t9 = CampaignTask.T9("l1-t9", 2)
        val t2 = CampaignTask.T2("l1-t2", 'к', 2)
        val t7 = CampaignTask.T7("l1-t7", 'р', 2)
        val level = CampaignLevel(1, source, null, 1, listOf(t9))
        val game = GameState.start(source, WordIndex(listOf("кот", "крот", "то", "рост")), listOf("кот"))
        val current = CurrentCampaignLevel(level, game)
        assertEquals(HintTarget("рост", t9.id, TaskType.T9), HintRules.next(current).state.hints.ladder.target)
        val unavailable = current.copy(level = level.copy(excludedHintTargets = listOf("рост")))
        assertTrue(HintRules.taskOptions(unavailable).isEmpty())
        assertNull(HintRules.nextCost(unavailable))
        assertEquals(HintStatus.NO_TARGET, HintRules.next(unavailable).status)

        val otherTasks = unavailable.copy(level = unavailable.level.copy(tasks = listOf(t9, t2, t7)))
        assertEquals(listOf(t2, t7), HintRules.taskOptions(otherTasks))
        for (task in listOf(t2, t7)) {
            val result = HintRules.next(HintRules.selectTask(otherTasks, task.id))
            assertEquals("крот", result.state.hints.ladder.target?.word)
            assertEquals(task.type, result.state.hints.ladder.target?.taskType)
        }

        val paid = HintRules.next(current)
        // The last initial is found through a different word while the paid target is still unsolved.
        val anotherAnswer = paid.state.copy(game = GameState.start(source,
            WordIndex(listOf("кот", "крот", "то", "рост", "рот")), listOf("кот")))
        val complete = accept(anotherAnswer, "рот").state
        assertTrue(HintRules.taskOptions(complete).isEmpty())
        assertEquals(paid.step, HintRules.currentStep(complete))
        val fallback = HintRules.next(complete)
        assertEquals(HintTarget("крот"), fallback.state.hints.ladder.target)
        assertEquals(2, fallback.state.hints.paidUnits)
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

    @Test fun twoEndingAnswersCountOnceEachAndAwardOneStar() {
        val task = CampaignTask.T5("ending", "ка", 4, n = 2)
        val dictionary = WordIndex(listOf("ока", "нота", "елка", "леска", "стенка"))
        val current = start(task).copy(game = GameState.start(source, dictionary))
        val short = accept(current, "ока")
        val wrongEnding = accept(short.state, "нота")
        assertEquals(TaskProgress(task.id, 0, 2, false), wrongEnding.task(task.id))

        val first = accept(wrongEnding.state, "ЁЛКА")
        assertEquals(TaskProgress(task.id, 1, 2, false), first.task(task.id))
        assertEquals(0, first.stars)
        val duplicate = TaskRules.submit(first.state, "елка", 4)
        assertEquals(AnswerResult.ALREADY_FOUND, duplicate.result)
        assertEquals(first.progress, duplicate.evaluation.progress)

        val second = accept(first.state, "леска")
        assertEquals(TaskProgress(task.id, 2, 2, true), second.task(task.id))
        assertEquals(setOf(task.id), second.newlyCompletedTaskIds)
        assertEquals(1, second.stars)
        val third = accept(second.state, "стенка")
        assertEquals(second.progress, third.progress)
        assertTrue(third.newlyCompletedTaskIds.isEmpty())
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
