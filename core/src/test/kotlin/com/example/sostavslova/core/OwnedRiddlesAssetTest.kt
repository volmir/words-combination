package com.example.sostavslova.core

import java.io.File
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OwnedRiddlesAssetTest {
    @Test fun exactApprovedTextsCoverAllTenTasksAndSeventeenTargets() {
        val reference = requireNotNull(TestData.normalCampaign).riddles
        val json = JSONObject(TestData.checkedText(reference))
        assertEquals("owned-riddles", json.getString("schema"))
        assertEquals(1, json.getInt("version"))
        assertEquals("CC0-1.0", json.getString("license"))
        val texts = json.getJSONObject("riddles")
        val campaign = requireNotNull(TestData.campaign)
        val tasks = campaign.levels.flatMap { it.tasks }.filterIsInstance<CampaignTask.T4>()
        assertEquals(10, tasks.size)
        assertEquals(17, texts.length())
        assertEquals(tasks.flatMap { it.targets }.toSet(), texts.keys().asSequence().toSet())
        val entries = JSONObject(File("../docs/dictionary_campaign_review/int-02-sources/owned-hints-candidate.json").readText()).getJSONArray("entries")
        val source = (0 until entries.length()).associate { i ->
            entries.getJSONObject(i).let { it.getString("word") to it.getString("hint") }
        }
        for (word in texts.keys()) {
            assertEquals(Alphabet.normalize(word), word)
            val text = texts.getString(word)
            assertTrue(text.isNotBlank())
            assertEquals(source[word], text)
            assertEquals(text, DefinitionHint.prepare(word, text))
        }
        val level = campaign.levels.single { it.number == 12 }
        assertEquals("проблематика", level.word)
        assertEquals(8, level.tasks.filterIsInstance<CampaignTask.T3>().single().minLength)
        assertEquals(listOf("ракета", "билет"), level.tasks.filterIsInstance<CampaignTask.T4>().single().targets)
    }
}
