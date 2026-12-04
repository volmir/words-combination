package com.example.sostavslova.core

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExplicitCampaignParityTest {
    private fun vectors() = JSONObject(File("../tools/campaign_explicit_vectors.json").readText())
    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)

    @Test fun explicitCandidateMatchesSharedAnswerAndTargetVectors() {
        val input = vectors()
        val result = CampaignDatasetAudit.audit(input)
        assertEquals(0, result.getJSONArray("errors").length(), result.toString(2))
        assertTrue(result.getBoolean("finale_reached"))
        val levels = result.getJSONArray("levels").objects()
        assertEquals(10, result.getInt("r_combinations_checked"))
        assertEquals(input.getJSONArray("expectedAnswers").toList(), levels.first().getJSONArray("answers").toList())
        val tasks = levels.flatMap { it.getJSONArray("tasks").objects() }.associateBy { it.getString("id") }
        val expectedTasks = input.getJSONObject("expectedTasks")
        for (id in expectedTasks.keySet()) {
            val expected = expectedTasks.getJSONObject(id)
            val task = tasks.getValue(id)
            assertEquals(expected.getInt("needed"), task.getInt("target"), id)
            assertEquals(expected.getJSONArray("accepted").toList(), task.getJSONArray("accepted").toList(), id)
        }

        val campaign = CampaignDatasetAudit.decode(input.getJSONObject("campaign"), ProductionCampaignProfile.SHORT10_ALL_STARS_V1)
        val index = WordIndex(input.getJSONArray("dictionary").toList().map { it as String })
        val level = campaign.levels[1]
        val initial = CurrentCampaignLevel(level, GameState.start(level.word, index))
        val witness = input.getJSONArray("expectedT9Witness").toList().map { it as String }
        val found = (listOf("ка", "кот", "кто") + witness).fold(initial) { state, word ->
            TaskRules.submit(state, word, campaign.countMinLength, index).evaluation.state
        }
        assertEquals(witness.size, TaskRules.evaluate(found, campaign.countMinLength)
            .progress.single { it.id == "l2-t9" }.current)
        assertTrue("l2-t9" in found.completedTaskIds)
    }

    @Test fun explicitCandidateRejectsSharedNegativeVectors() {
        for (example in vectors().getJSONArray("negative").objects()) {
            val input = vectors()
            val level = input.getJSONObject("campaign").getJSONArray("levels").getJSONObject(example.getInt("level") - 1)
            val row = if (example.has("task")) {
                level.getJSONArray("tasks").objects().single { it.getString("id") == example.getString("task") }
            } else {
                level
            }
            row.put(example.getString("field"), example.get("value"))
            input.put("structureOnly", !example.optBoolean("reachability"))
            val errors = CampaignDatasetAudit.audit(input).getJSONArray("errors").objects()
            assertTrue(errors.any { error ->
                error.getString("reason").contains(example.getString("jvmError")) &&
                    (!example.optBoolean("reachability") || error.optString("task") == example.getString("task"))
            }, "Vector $example returned $errors")
        }
    }

    @Test fun submittedWitnessMustReachEveryStarWithoutPurchases() {
        val input = vectors()
        val campaign = input.getJSONObject("campaign").getJSONArray("levels").objects()
        val baseline = CampaignDatasetAudit.audit(input)
        val witness = JSONArray()
        for ((level, row) in campaign.zip(baseline.getJSONArray("levels").objects())) {
            val words = row.getJSONArray("tasks").objects().flatMap { task ->
                val accepted = task.getJSONArray("accepted").toList().map { it as String }
                val pool = if (task.getString("id") == "l2-t9") accepted.distinctBy { it.first() } else accepted
                pool.take(task.getInt("target"))
            }.distinct()
            witness.put(JSONObject().put("number", level.getInt("number")).put("source", level.getString("word"))
                .put("words", words))
        }
        val checked = CampaignDatasetAudit.audit(input.put("witnesses", witness))
        assertEquals(0, checked.getJSONArray("errors").length(), checked.toString(2))
        assertEquals(checked.getInt("all_answer_stars"), checked.getInt("witness_stars"))
        assertTrue(checked.getJSONArray("levels").objects().all { it.getBoolean("witness_no_hints") })
        val initials = checked.getJSONArray("levels").getJSONObject(1).getJSONArray("tasks").getJSONObject(2)
        assertEquals(5, initials.getInt("coverage"))
        witness.getJSONObject(1).put("words", listOf("ка", "кара", "карта", "карета", "кот", "крот"))
        val bad = CampaignDatasetAudit.audit(input).getJSONArray("errors").objects()
        assertTrue(bad.any { it.getString("reason").contains("Invalid witness answer") })
        assertTrue(bad.any { it.getString("reason").contains("R branch fails") })
    }
}
