package com.example.sostavslova.core

import org.json.JSONArray
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class InstalledCampaignDatasetTest {
    @Test fun trialsLevelSixNeedsTwoDistinctLongWordsOtherThanPolozhenie() {
        val campaign = TestData.installedCampaigns.single { it.id == "trials9" }.campaign
        val level = campaign.levels[5]
        assertEquals("расположение", level.word)
        val task = level.tasks.single() as CampaignTask.T5
        assertEquals(CampaignTask.T5("trials9-t5", ending = "ние", minLength = 8, n = 2,
            excludedWords = listOf("положение")), task)
        assertEquals(emptyList(), CampaignValidator.validate(campaign))
        val index = TestData.index
        val saved = CampaignProgress(highestUnlockedLevel = 6)
        var current = assertNotNull(CampaignRules.openLevel(campaign, saved, 6, index))
        assertEquals(setOf("опасение", "пожелание", "поражение", "послание", "сложение", "сожаление", "сражение"),
            current.game.allWords.filter(task::accepts).toSet())
        assertFalse(HintRules.canRestoreTarget(level, HintTarget("положение", task.id, task.type), task))
        val onlyExcluded = current.copy(game = GameState.start(level.word, WordIndex(listOf("положение"))))
        assertTrue(HintRules.taskOptions(onlyExcluded).isEmpty())
        val excluded = TaskRules.submit(current, "положение", campaign.countMinLength, index)
        assertEquals(AnswerResult.CORRECT, excluded.result)
        assertTrue("положение" in excluded.evaluation.state.game.found)
        assertEquals(TaskProgress(task.id, 0, 2, completed = false), excluded.evaluation.progress.single())
        val first = TaskRules.submit(excluded.evaluation.state, "сложение", campaign.countMinLength, index)
        assertEquals(AnswerResult.CORRECT, first.result)
        assertEquals(TaskProgress(task.id, 1, 2, completed = false), first.evaluation.progress.single())
        assertTrue(first.evaluation.newlyCompletedTaskIds.isEmpty())
        current = first.evaluation.state

        val duplicate = TaskRules.submit(current, "СЛОЖЕНИЕ", campaign.countMinLength, index)
        assertEquals(AnswerResult.ALREADY_FOUND, duplicate.result)
        assertEquals(current, duplicate.evaluation.state)
        assertEquals(first.evaluation.progress, duplicate.evaluation.progress)
        val short = TaskRules.submit(current, "желание", campaign.countMinLength, index)
        assertEquals(AnswerResult.CORRECT, short.result)
        assertEquals(first.evaluation.progress, short.evaluation.progress)
        current = short.evaluation.state

        val submission = TaskRules.submit(current, "послание", campaign.countMinLength, index)
        assertEquals(AnswerResult.CORRECT, submission.result)
        assertEquals(TaskProgress(task.id, 2, 2, completed = true), submission.evaluation.progress.single())
        assertEquals(setOf(task.id), submission.evaluation.newlyCompletedTaskIds)
        val recorded = CampaignRules.recordLevel(campaign, saved, submission.evaluation.state)
        assertTrue(CampaignRules.isPassed(level, recorded))
        assertTrue(CampaignRules.isUnlocked(campaign, recorded, 7))
        assertFalse(recorded.finaleReached)
    }

    @Test fun everyInstalledCampaignReachesFinaleWithItsOwnWitnesses() {
        val entries = TestData.installedCampaigns
        assertEquals(listOf("short10", "normal15", "long20", "themes10", "trials9"), entries.map { it.id })
        assertEquals(entries.map { "${it.id}-all-stars-v1" }, entries.map { it.profile })
        assertEquals(listOf(Triple(10, 28, 4), Triple(15, 49, 16), Triple(20, 61, 13),
            Triple(10, 10, 0), Triple(9, 9, 3)),
            entries.map { Triple(it.levels, it.maxStars, it.riddles.getInt("count")) })
        val dictionary = JSONArray(TestData.wordsText.lineSequence().filter { it.isNotEmpty() }.toList())
        for (entry in entries) {
            val campaign = entry.campaign
            assertEquals(entry.levels, campaign.levels.size, entry.id)
            assertEquals(entry.maxStars, campaign.maxStars, entry.id)
            assertTrue(campaign.levels.all { TestData.index.contains(it.word) }, entry.id)
            val riddles = JSONObject(TestData.checkedText(entry.riddles))
            assertEquals(setOf("schema", "version", "license", "riddles"), riddles.keySet(), entry.id)
            assertEquals("owned-riddles", riddles.getString("schema"), entry.id)
            assertEquals(1, riddles.getInt("version"), entry.id)
            assertEquals("CC0-1.0", riddles.getString("license"), entry.id)
            val texts = riddles.getJSONObject("riddles")
            assertEquals(entry.riddles.getInt("count"), texts.length(), entry.id)
            val targets = campaign.levels.flatMap { level ->
                level.tasks.filterIsInstance<CampaignTask.T4>().flatMap { it.targets }
            }.toSet()
            assertEquals(targets, texts.keySet(), entry.id)
            val hints = JSONObject()
            for (word in texts.keySet()) {
                hints.put(word, JSONObject().put("forms", JSONArray(listOf(word))).put("related", JSONArray())
                    .put("definitions", JSONArray(listOf(texts.getString(word)))))
            }
            val result = CampaignDatasetAudit.audit(JSONObject()
                .put("campaign", entry.campaignJson).put("profile", entry.profile).put("dictionary", dictionary)
                .put("hintInputs", hints).put("witnesses", entry.witnesses))
            val errors = result.getJSONArray("errors")
            assertEquals(0, errors.length(), "${entry.id}: $errors")
            assertTrue(result.getBoolean("finale_reached"), entry.id)
            assertEquals(entry.levels, result.getInt("r_combinations_checked"), entry.id)
            assertEquals(entry.maxStars, result.getInt("all_answer_stars"), entry.id)
            assertEquals(entry.maxStars, result.getInt("witness_stars"), entry.id)
            println("${entry.id}: ${entry.levels} уровней, ${entry.maxStars} звёзд, ${texts.length()} загадок")
        }
    }
}
