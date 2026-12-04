package com.example.sostavslova.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RuntimeCampaignSimulationTest {
    private val noKnowledge = mapOf("елка" to 0.0, "самолет" to 0.0, "самокат" to 0.0)
    private val policy = RuntimeCampaignSimulation.PlayerPolicy(
        searchWords = 0, inputAttempts = 6, hintRequests = 2, riddleGuess = 0.0,
        letterGuesses = mapOf(HintStage.FIRST_LETTER to 0.0, HintStage.PATTERN to 0.0, HintStage.ANSWER to 1.0),
    )

    private fun initial(task: CampaignTask): CurrentCampaignLevel {
        val level = CampaignLevel(1, "самолетка", 1, 1, listOf(task))
        return CurrentCampaignLevel(level, GameState.start(level.word, WordIndex(noKnowledge.keys.toList())))
    }

    @Test fun authoredRiddleAllowsOneGuessWithoutBuyingALetter() {
        val state = initial(CampaignTask.T4("riddle", listOf("елка")))
        val result = RuntimeCampaignSimulation.trial(state, 4, noKnowledge, emptyMap(), policy.copy(riddleGuess = 1.0), 0)
        assertEquals(setOf("riddle"), result.state.completedTaskIds)
        assertEquals(1, result.riddleAttempts)
        assertEquals(0, result.state.hints.shownSteps)
        assertEquals(0, result.state.hints.paidUnits)
    }

    @Test fun unsuccessfulRiddleGuessLeadsToFreeFirstLetterAndPaidPattern() {
        val state = initial(CampaignTask.T4("riddle", listOf("елка")))
        val result = RuntimeCampaignSimulation.trial(state, 4, noKnowledge, emptyMap(), policy, 0)
        assertEquals(1, result.riddleAttempts)
        assertEquals(1, result.state.hints.paidUnits)
        assertEquals(listOf(HintStage.FIRST_LETTER, HintStage.PATTERN),
            result.state.hints.ladder.shown.map { it.stage })
        assertEquals(emptySet(), result.state.completedTaskIds)
    }

    @Test fun longWordHintUsesRuntimeChoiceAndDoesNotFixTheEditorialAnchor() {
        val state = initial(CampaignTask.T3("long", 6, "самокат"))
        val familiarity = mapOf("самокат" to HintWordData(familiar = false), "самолет" to HintWordData(familiar = true))
        val result = RuntimeCampaignSimulation.trial(state, 4, noKnowledge, familiarity, policy, 0)
        assertEquals("самолет", result.state.hints.ladder.target?.word)
        assertEquals(0, result.riddleAttempts)
        assertEquals(2, result.state.hints.paidUnits)
    }

    @Test fun freeLetterCanCompleteRiddleWithNoHintsAward() {
        val result = RuntimeCampaignSimulation.trial(
            initial(CampaignTask.T4("riddle", listOf("елка"))), 4, noKnowledge, emptyMap(),
            policy.copy(letterGuesses = policy.letterGuesses + (HintStage.FIRST_LETTER to 1.0)), 1,
        )
        assertEquals(1, result.requests)
        assertEquals(0, result.state.hints.paidUnits)
        assertTrue(result.noHints)
    }

    @Test fun distinctInitialHintUsesFoundWordsAndExplicitBudget() {
        val answers = listOf("кот", "кто", "рак", "торт", "ток", "от")
        val level = CampaignLevel(1, "картотека", null, 1, listOf(CampaignTask.T9("initials", 3)),
            excludedHintTargets = listOf("рак", "торт"), initialHintBudget = 3)
        val game = GameState.start(level.word, WordIndex(answers), listOf("кот", "кто", "от"))
        val state = CurrentCampaignLevel(level, game)
        val first = RuntimeCampaignSimulation.trial(state, 4, answers.associateWith { 0.0 },
            emptyMap(), policy.copy(hintRequests = 6), 13)
        val repeated = RuntimeCampaignSimulation.trial(state, 4, answers.associateWith { 0.0 },
            emptyMap(), policy.copy(hintRequests = 6), 13)
        assertEquals(first, repeated)
        assertEquals(3, HintRules.budget(first.state).initial)
        assertEquals(0, HintRules.budget(first.state).earned)
        assertEquals(3, first.state.hints.paidUnits)
        assertEquals(setOf('к', 'т'), TaskRules.distinctInitials(first.state.game.found))
        assertEquals(emptySet(), first.state.completedTaskIds)
        assertEquals(false, first.noHints)
    }

    @Test fun paidInitialHintIsReplacedAfterAnotherWordCoversItsLetter() {
        val answers = listOf("кот", "кто", "крот", "ток", "от")
        val level = CampaignLevel(1, "картотека", null, 1, listOf(CampaignTask.T9("initials", 2)),
            initialHintBudget = 4)
        val initial = CurrentCampaignLevel(level, GameState.start(level.word, WordIndex(answers)))
        val bought = HintRules.next(initial, mapOf("крот" to HintWordData(familiar = true)), random = kotlin.random.Random(0))
        assertEquals("крот", bought.state.hints.ladder.target?.word)
        val covered = TaskRules.submit(bought.state, "кот", 4).evaluation.state
        assertEquals("крот", covered.hints.ladder.target?.word)
        val result = RuntimeCampaignSimulation.trial(covered, 4, answers.associateWith { 0.0 }, emptyMap(),
            policy.copy(letterGuesses = policy.letterGuesses + (HintStage.FIRST_LETTER to 1.0)), 1)
        assertEquals("ток", result.state.hints.ladder.target?.word)
        assertEquals(listOf("кот", "ток"), result.state.game.found)
        assertEquals(2, result.state.hints.shownSteps)
        assertEquals(2, result.state.hints.paidUnits)
        assertEquals(setOf("initials"), result.state.completedTaskIds)
        assertEquals(false, result.noHints)
    }
}
