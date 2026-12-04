package com.example.sostavslova.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.json.JSONArray
import org.json.JSONObject

class T3ExclusionsTest {
    private data class Example(
        val number: Int,
        val source: String,
        val fragment: String,
        val anchor: String,
        val answer: String,
    ) {
        val t1 = CampaignTask.T1("l$number-t1", 1)
        val t3 = CampaignTask.T3("l$number-t3", 8, anchor, listOf(fragment))
        val level = CampaignLevel(number, source, if (number == 12) 5 else 6, 2, listOf(t1, t3), listOf(fragment))
        val index = WordIndex(listOf(source, fragment, anchor, answer))
        fun open(level: CampaignLevel = this.level, index: WordIndex = this.index) =
            CurrentCampaignLevel(level, GameState.start(source, index))
    }

    private val cases = listOf(
        Example(12, "проблематика", "проблема", "километр", "материал"),
        Example(15, "документалист", "документ", "методика", "студентка"),
    )

    @Test fun fragmentsCountForT1WhileOtherLongWordsCompleteT3() {
        for (case in cases) {
            val first = TaskRules.submit(case.open(), case.fragment, 4)
            assertEquals(AnswerResult.CORRECT, first.result)
            assertEquals(listOf(case.fragment), first.evaluation.state.game.found)
            assertEquals(setOf(case.t1.id), first.evaluation.newlyCompletedTaskIds)
            assertEquals(0, first.evaluation.progress.single { it.id == case.t3.id }.current)
            val second = TaskRules.submit(first.evaluation.state, case.answer, 4)
            assertEquals(setOf(case.t3.id), second.evaluation.newlyCompletedTaskIds)
        }
    }

    @Test fun hintOnlyExclusionDoesNotChangeOrdinaryT3() {
        for (case in cases) {
            val task = case.t3.copy(excludedWords = emptyList())
            val level = case.level.copy(tasks = listOf(case.t1, task))
            for (excluded in listOf(level.excludedHintTargets, emptyList())) {
                val current = case.open(level.copy(excludedHintTargets = excluded))
                assertEquals(setOf(case.t1.id, task.id), TaskRules.submit(current, case.fragment, 4).evaluation.newlyCompletedTaskIds)
            }
        }
    }

    @Test fun onlyAllowedWordsAreOfferedThroughPreferredAutomaticAndFallbackPaths() {
        for (case in cases) {
            val current = case.open()
            val preferFragment = mapOf(case.anchor to HintWordData(familiar = false), case.answer to HintWordData(familiar = false))
            for (task in case.level.tasks + listOf(null)) {
                val selected = HintRules.selectTask(current, task?.id)
                val hint = HintRules.next(selected, preferFragment, random = Random(0))
                assertEquals(HintStatus.SHOWN, hint.status)
                val target = assertNotNull(hint.state.hints.ladder.target)
                assertTrue(target.word in listOf(case.anchor, case.answer))
                if (task != null) assertEquals(task.id, target.taskId)
            }
            val finished = current.copy(completedTaskIds = case.level.tasks.map { it.id }.toSet())
            val fallback = HintRules.next(finished, preferFragment, random = Random(0))
            val fallbackTarget = assertNotNull(fallback.state.hints.ladder.target)
            assertNull(fallbackTarget.taskId)
            assertTrue(fallbackTarget.word in listOf(case.anchor, case.answer))

            val onlyFragment = case.open(index = WordIndex(listOf(case.fragment)))
            assertTrue(HintRules.taskOptions(onlyFragment).isEmpty())
            assertNull(HintRules.nextCost(onlyFragment))
            for (preferred in listOf(null, case.t1.id, case.t3.id)) {
                val request = onlyFragment.copy(hints = HintState(preferredTaskId = preferred))
                assertEquals(HintStatus.NO_TARGET, HintRules.next(request).status)
            }

            val t3OnlyExclusion = onlyFragment.copy(level = case.level.copy(excludedHintTargets = emptyList()))
            assertEquals(listOf(case.t1), HintRules.taskOptions(t3OnlyExclusion))
        }
    }

    @Test fun reopeningKeepsPurchasedAllowedLadderBudgetAndFoundWords() {
        for (case in cases) {
            val level = case.level.copy(number = 1)
            val campaign = Campaign(listOf(Stage(requireNotNull(level.stage), 1, 1)), listOf(level))
            val found = TaskRules.submit(case.open(level), case.fragment, 4).evaluation.state
            val hinted = HintRules.next(found, random = Random(0)).state
            val saved = CampaignRules.recordLevel(campaign, CampaignProgress(), hinted)
            val reconciled = CampaignProgressReconciler.reconcile(saved, campaign, case.index, campaign).state
            val reopened = assertNotNull(CampaignRules.openLevel(campaign, reconciled, 1, case.index))
            assertEquals(listOf(case.fragment), reopened.game.found)
            assertEquals(hinted.hints, reopened.hints)
            assertEquals(1, HintRules.budget(reopened).spent)
            assertEquals(HintRules.currentStep(hinted), HintRules.currentStep(reopened))
            assertNotNull(HintRules.nextCost(reopened))
            assertEquals(reopened, HintRules.restore(reopened))
        }
    }

    @Test fun forbiddenSavedLadderIsResetWithoutRechargingOrLosingFoundWords() {
        for (case in cases) {
            val level = case.level.copy(number = 1)
            val found = TaskRules.submit(case.open(level), case.fragment, 4).evaluation.state
            val ladder = HintLadder.build(
                HintTarget(case.fragment, case.t3.id, TaskType.T3),
                case.t3, HintWordData(), Random(0),
            )
            val saved = found.copy(hints = HintState(ladder = ladder, shownSteps = 1, paidUnits = 1))
            val restored = HintRules.restore(saved)
            assertNull(restored.hints.ladder.target)
            assertEquals(1, restored.hints.paidUnits)
            assertEquals(1, HintRules.budget(restored).spent)
            assertEquals(listOf(case.fragment), restored.game.found)
        }
    }

    @Test fun legacyJsonWithoutNewFieldsUsesEmptyExclusions() {
        val campaign = CampaignDatasetAudit.decode(JSONObject()
            .put("version", 2).put("countMinLength", 4)
            .put("stages", JSONArray().put(JSONObject()
                .put("number", 1).put("firstLevel", 1).put("lastLevel", 1)))
            .put("levels", JSONArray().put(JSONObject()
                .put("number", 1).put("word", "картотека").put("stage", 1).put("requiredStars", 1)
                .put("tasks", JSONArray().put(JSONObject()
                    .put("id", "long").put("type", "T3").put("minLength", 5).put("hintTarget", "карта"))))))
        val level = campaign.levels.single()
        assertTrue(level.excludedHintTargets.isEmpty())
        assertEquals(emptyList(), assertNotNull(level.tasks.single() as? CampaignTask.T3).excludedWords)
    }

    @Test fun validatorRejectsExcludedAssignmentsAndInvalidLists() {
        val case = cases.first()
        val level = case.level.copy(number = 1)
        fun validate(value: CampaignLevel) =
            CampaignValidator.validate(Campaign(listOf(Stage(requireNotNull(level.stage), 1, 1)), listOf(value)))
        assertTrue(validate(level).isEmpty())
        for ((task, field) in listOf(
            case.t3.copy(hintTarget = case.fragment, excludedWords = emptyList()) to "hintTarget",
            CampaignTask.T4("riddle", listOf(case.fragment)) to "targets",
            CampaignTask.T6("theme", "test", 1, listOf(case.fragment)) to "words",
        )) {
            assertTrue(validate(level.copy(tasks = listOf(case.t1, task))).any { it.field == field })
        }
        assertTrue(validate(level.copy(excludedHintTargets = emptyList(),
            tasks = listOf(case.t1, case.t3.copy(hintTarget = case.fragment)))).any { it.field == "hintTarget" })
        assertTrue(validate(level.copy(excludedHintTargets = listOf(case.anchor),
            tasks = listOf(case.t1, case.t3.copy(hintTarget = case.anchor, excludedWords = emptyList()))))
            .any { it.field == "hintTarget" })
        for (invalid in listOf(listOf(case.fragment, case.fragment), listOf("Проблема"), listOf("шар"))) {
            assertTrue(validate(level.copy(excludedHintTargets = invalid)).any { it.field == "excludedHintTargets" })
            assertTrue(validate(level.copy(tasks = listOf(case.t1, case.t3.copy(excludedWords = invalid))))
                .any { it.field == "excludedWords" })
        }
    }

    @Test fun reconciliationComparesT3ScoringRulesAndIgnoresHintOnlyChanges() {
        val case = cases.first()
        val level = case.level.copy(number = 1)
        val campaign = Campaign(listOf(Stage(requireNotNull(level.stage), 1, 1)), listOf(level))
        val oldTask = case.t3.copy(hintTarget = case.answer, excludedWords = emptyList())
        val old = campaign.copy(levels = listOf(level.copy(tasks = listOf(case.t1, oldTask),
            excludedHintTargets = emptyList())))
        val found = TaskRules.submit(case.open(old.levels.single()), case.fragment, 4).evaluation.state
        val saved = CampaignRules.recordLevel(old, CampaignProgress(), found)
        val onlyHints = campaign.copy(levels = listOf(level.copy(tasks = listOf(case.t1,
            case.t3.copy(excludedWords = emptyList())))))
        val kept = CampaignProgressReconciler.reconcile(saved, onlyHints, case.index, old).state
        assertEquals(setOf(case.t1.id, case.t3.id), kept.levels.getValue(case.source).completedTaskIds)
        val recalculated = CampaignProgressReconciler.reconcile(saved, campaign, case.index, old).state
        assertEquals(setOf(case.t1.id), recalculated.levels.getValue(case.source).completedTaskIds)
        assertEquals(listOf(case.fragment), recalculated.levels.getValue(case.source).found)
    }
}
