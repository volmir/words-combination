package com.example.sostavslova.core

import org.json.JSONArray
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InstalledCampaignDatasetTest {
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
