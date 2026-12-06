package com.example.sostavslova.core

import java.io.StringWriter
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class CampaignBalancePlayerTest {
    private val words = listOf("ак", "елка", "лак", "лес", "самолет", "самолетка")
    private val riddle = CampaignTask.T4("r", listOf("елка"))
    private val policy = CampaignBalancePlayer.Policy(32, 32, 32, 2, 1, 1.0, 0.0)
    private val seed = CampaignBalancePlayer.seed(2026120601L, "short10", "самолетка", 0)

    private fun play(
        tasks: List<CampaignTask>,
        strategy: String = "targeted",
        mode: String = "no_letters",
        knowledge: (String) -> Double = { 0.0 },
        player: CampaignBalancePlayer.Policy = policy,
        clarity: Double = 0.0,
        budget: Int = 0,
        sessionSeed: Long = seed,
    ): CampaignBalancePlayer.Trial {
        val level = CampaignLevel(1, "самолетка", 1, tasks.size, tasks, initialHintBudget = budget)
        val state = CurrentCampaignLevel(level, GameState.start(level.word, WordIndex(words)))
        val board = CampaignBalancePlayer.Board(state, 4, emptyMap(), mapOf("елка" to clarity))
        return board.play(words.associateWith(knowledge), player, strategy, mode, sessionSeed)
    }

    @Test fun noHiddenAnswerFromCardOrMaskEvenWhenWordsAreKnown() {
        val noSearch = policy.copy(views = 0)
        val knownButUnrecalled = play(listOf(riddle), knowledge = { 1.0 }, player = noSearch)
        assertFalse(knownButUnrecalled.won)
        assertEquals(1, knownButUnrecalled.riddleProbes)
        assertEquals(0, knownButUnrecalled.attempts)
        val masked = play(listOf(riddle), mode = "free_t4", player = noSearch)
        assertFalse(masked.won)
        assertEquals(1, masked.freeShows)
        assertEquals(0, masked.paidShows)
        assertEquals(0, masked.attempts)
        assertEquals(0, masked.reveals)
    }

    @Test fun modeledSemanticsAndActuallyShownAnswerAreDifferentPaths() {
        val semantic = play(listOf(riddle), clarity = 1.0)
        assertTrue(semantic.won)
        assertEquals(1, semantic.attempts)
        assertEquals(0, semantic.freeShows + semantic.paidShows)
        val revealed = play(listOf(riddle), mode = "economy", budget = 3)
        assertTrue(revealed.won)
        assertEquals(1, revealed.freeShows)
        assertEquals(3, revealed.paidShows)
        assertEquals(3, revealed.paidUnits)
        assertEquals(1, revealed.reveals)
        assertEquals(1, revealed.attempts)
        assertTrue(revealed.balanceEmpty)
    }

    @Test fun targetPolicyFocusesOnVisibleDeficitAndT9UsesInitials() {
        val t2 = CampaignTask.T2("s", 'е', 1)
        val t1 = CampaignTask.T1("n", 1)
        val strategySeed = CampaignBalancePlayer.seed(2026120601L, "short10", "самолетка", 1)
        val targeted = play(listOf(t1, t2), knowledge = { 1.0 }, player = policy.copy(views = 1),
            sessionSeed = strategySeed)
        assertTrue(targeted.won)
        assertEquals(1, targeted.views)
        assertEquals(1, targeted.firstStarAttempt)
        val uniform = play(listOf(t1, t2), strategy = "uniform", knowledge = { 1.0 }, player = policy.copy(views = 1),
            sessionSeed = strategySeed)
        assertFalse(uniform.won)
        assertFalse(play(listOf(t1, t2), player = policy.copy(views = 1)).won)
        val t9 = CampaignTask.T9("initials", 2)
        val sameInitial = play(listOf(t9), knowledge = { word ->
            if (word in setOf("ак", "лак", "лес")) 1.0 else 0.0
        })
        assertFalse(sameInitial.won)
        assertEquals(3, sameInitial.found2)
        assertEquals(2, sameInitial.found3)
        assertEquals(listOf(1), sameInitial.deficits)
    }

    @Test fun excludedLengthAnchorAndHiddenThemeCannotDirectSearch() {
        val noFind = policy.copy(views = 1)
        val themeA = CampaignTask.T6("theme", "animals", 1, listOf("лак"))
        val themeB = themeA.copy(words = listOf("лес"))
        val general = play(listOf(themeA), strategy = "uniform", knowledge = { 1.0 }, player = noFind)
        val targetedA = play(listOf(themeA), knowledge = { 1.0 }, player = noFind)
        val targetedB = play(listOf(themeB), knowledge = { 1.0 }, player = noFind)
        assertEquals(general.found, targetedA.found)
        assertEquals(targetedA.found, targetedB.found)

        val lengthA = CampaignTask.T3("length", 4, "елка")
        val lengthB = lengthA.copy(hintTarget = "самолет", excludedWords = listOf("елка"))
        assertEquals(play(listOf(lengthA), knowledge = { 1.0 }, player = noFind).found,
            play(listOf(lengthB), knowledge = { 1.0 }, player = noFind).found)
    }

    @Test fun syntheticBundleMatchesPythonSeedAndSessionContract() {
        val input = JSONObject("""
            {
              "schema":"campaign-balance-jvm-v1","seed_version":"sha256-keyed-splitmix64-v1",
              "slot":"short10","profile":"short10-all-stars-v1","roots":[2026120601],"runs":1,
              "dictionary":["ак","елка","самолетка"],"familiarity":"1\n3\n2\n",
              "campaign":{"version":2,"countMinLength":4,"stages":[],"levels":[
                {"number":1,"word":"самолетка","requiredStars":1,"initialHintBudget":0,
                 "tasks":[{"type":"T9","id":"initial","n":1}]}
              ]},
              "knowledge":{"middle":{"ак":1,"елка":1,"самолетка":1}},
              "riddle_probabilities":{},
              "scenarios":[{"id":"middle/targeted/economy","cohort":"middle","strategy":"targeted","hint_mode":"economy",
                  "policy":{"views":2,"inputs":4,"shows":0,"focus_every":2,"riddle_retries":2,
                            "riddle_scale":1,"mask_boost":0}}]
            }
        """.trimIndent())
        fun run(): String = StringWriter().apply { CampaignBalanceAudit.evaluate(input, this) }.toString()
        val trace = run()
        assertEquals(trace, run())
        val row = JSONObject(trace.lineSequence().elementAt(1))
        assertEquals("b0989ea3005ebe95f8397e43e99bb81d12d9e217c58f0da8af5d2bb1325acb66", row.getString("seed_sha256"))
        assertEquals("[0,1,1,1,1,1,1,0,0,0,0,0,0,0,1,0,0,1,[0],0,[0,0],[0,0],[0,0]]",
            row.getJSONArray("sessions").getJSONArray(0).toString())
        input.put("runs", "1")
        assertFailsWith<IllegalArgumentException> { run() }
    }

    @Test fun seedsAndTrialAreRepeatableAcrossStrategiesAndRoots() {
        assertEquals(play(listOf(riddle)), play(listOf(riddle)))
        val roots = listOf(2026120601L, 2026120602L, 2026120691L, 2026120692L)
        val seeds = roots.flatMap { root -> (0 until 500).map { CampaignBalancePlayer.seed(root, "short10", "самолетка", it) } }
        assertEquals(2000, seeds.toSet().size)
        assertEquals("17667317442116374081", seed.toULong().toString())
        assertFailsWith<IllegalArgumentException> { play(listOf(riddle), player = policy.copy(views = -1)) }
        assertFailsWith<IllegalArgumentException> { play(listOf(riddle), mode = "unknown") }
    }
}
