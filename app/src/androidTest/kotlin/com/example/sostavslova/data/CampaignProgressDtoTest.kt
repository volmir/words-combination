package com.example.sostavslova.data

import com.example.sostavslova.core.CampaignLevelProgress
import com.example.sostavslova.core.CampaignRules
import com.example.sostavslova.core.HintRules
import com.example.sostavslova.core.HintTarget
import com.example.sostavslova.core.TaskRules
import com.example.sostavslova.core.TaskType
import com.example.sostavslova.core.WordIndex
import com.example.sostavslova.core.CampaignProgress
import com.example.sostavslova.core.HintState
import com.example.sostavslova.core.LevelAchievement
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** совместимость JSON: неизвестные имена и отсутствующие поля не ломают чтение. */
class CampaignProgressDtoTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun core() = CampaignProgress(levels = mapOf(
        "первый" to CampaignLevelProgress(
            found = listOf("кот"),
            achievements = setOf(LevelAchievement.EXPERT, LevelAchievement.COLLECTOR,
                LevelAchievement.LONG_WORD),
            hintsUsed = true,
            achievementLevelNumber = 1,
        ),
        "второй" to CampaignLevelProgress(achievements = setOf(LevelAchievement.EXPERT), achievementLevelNumber = 2),
    ))

    @Test fun t5RestoresPartialProgressAndPurchasedLadderUsingExistingFields() {
        val campaign = CampaignJson.decode("""
            {"version":2,"countMinLength":4,"stages":[],"levels":[
              {"number":1,"word":"электростанция","initialHintBudget":3,"requiredStars":1,"tasks":[
                {"id":"l1-t5","type":"T5","ending":"ка","minLength":4,"n":2}
              ]}
            ]}
        """.trimIndent())
        val index = WordIndex(listOf("елка", "леска", "нота"))
        val empty = CampaignProgress(seenExplanations = setOf(TaskType.T5))
        val current = requireNotNull(CampaignRules.openLevel(campaign, empty, 1, index))
        val found = TaskRules.submit(current, "ЁЛКА", campaign.countMinLength).evaluation.state
        val purchased = HintRules.next(found).state
        assertEquals(HintTarget("леска", "l1-t5", TaskType.T5), purchased.hints.ladder.target)

        val saved = CampaignRules.recordLevel(campaign, empty, purchased)
        val raw = json.encodeToString(CampaignProgressDto.fromCore(saved))
        val decoded = json.decodeFromString<CampaignProgressDto>(raw).toCore()
        assertEquals(saved, decoded)
        val restored = requireNotNull(CampaignRules.openLevel(campaign, decoded, 1, index))
        assertEquals(purchased.hints, restored.hints)
        val progress = TaskRules.evaluate(restored, campaign.countMinLength).progress.single()
        assertEquals(1, progress.current)
        assertEquals(2, progress.target)
        assertFalse(progress.completed)
        val finished = TaskRules.submit(restored, "леска", campaign.countMinLength).evaluation
        assertEquals(setOf("l1-t5"), finished.newlyCompletedTaskIds)
        assertEquals(1, finished.stars)
    }

    @Test fun t8RestoresFoundProgressStarsExplanationsAndPurchasedLadder() {
        val campaign = CampaignJson.decode("""
            {"version":2,"countMinLength":4,"stages":[],"levels":[
              {"number":1,"word":"электростанция","initialHintBudget":3,"requiredStars":2,"tasks":[
                {"id":"l1-t1","type":"T1","n":1},
                {"id":"l1-t8","type":"T8","n":2,"minLength":6}
              ]}
            ]}
        """.trimIndent())
        val index = WordIndex(listOf("лектор", "электрон"))
        val empty = CampaignProgress(seenExplanations = setOf(TaskType.T8))
        val current = requireNotNull(CampaignRules.openLevel(campaign, empty, 1, index))
        val found = TaskRules.submit(current, "лектор", campaign.countMinLength).evaluation.state
        val purchased = HintRules.next(found).state
        assertEquals(HintTarget("электрон", "l1-t8", TaskType.T8), purchased.hints.ladder.target)

        val saved = CampaignRules.recordLevel(campaign, empty, purchased)
        val raw = json.encodeToString(CampaignProgressDto.fromCore(saved))
        val decoded = json.decodeFromString<CampaignProgressDto>(raw).toCore()
        assertEquals(saved, decoded)
        assertEquals(setOf(TaskType.T8), decoded.seenExplanations)
        val restored = requireNotNull(CampaignRules.openLevel(campaign, decoded, 1, index))
        assertEquals(listOf("лектор"), restored.game.found)
        assertEquals(setOf("l1-t1"), restored.completedTaskIds)
        assertEquals(purchased.hints, restored.hints)
        val progress = TaskRules.evaluate(restored, campaign.countMinLength).progress.single { it.id == "l1-t8" }
        assertEquals(1, progress.current)
        assertEquals(2, progress.target)
    }

    @Test fun hintedWordsRoundTripAndLegacyDefault() {
        val original = core().copy(hintedWords = setOf("станция", "колея"))
        val raw = json.encodeToString(CampaignProgressDto.fromCore(original))
        assertEquals(original, json.decodeFromString<CampaignProgressDto>(raw).toCore())
        assertTrue(json.decodeFromString<CampaignProgressDto>("""{"version":2}""").toCore().hintedWords.isEmpty())
        val unnormalized = """{"hintedWords":[" ЁЛКА ","елка",""]}"""
        assertEquals(setOf("елка"), json.decodeFromString<CampaignProgressDto>(unnormalized).toCore().hintedWords)
    }

    @Test fun roundTripKeepsAchievementsSeparatePerLevel() {
        val decoded = json.decodeFromString<CampaignProgressDto>(json.encodeToString(CampaignProgressDto.fromCore(core()))).toCore()
        assertEquals(setOf(LevelAchievement.EXPERT, LevelAchievement.COLLECTOR, LevelAchievement.LONG_WORD),
            decoded.levels.getValue("первый").achievements)
        assertEquals(setOf(LevelAchievement.EXPERT), decoded.levels.getValue("второй").achievements)
        assertTrue(decoded.levels.getValue("первый").hintsUsed)
        assertFalse(decoded.levels.getValue("второй").hintsUsed)
        assertEquals(core(), decoded)
    }

    @Test fun roundTripKeepsFreeAndPaidHintHistorySeparate() {
        val original = CampaignProgress(levels = mapOf(
            "первый" to CampaignLevelProgress(
                hints = HintState(shownSteps = 2), hintsUsed = true, paidHintsUsed = false,
            ),
            "второй" to CampaignLevelProgress(
                hints = HintState(shownSteps = 2, paidUnits = 1), hintsUsed = true, paidHintsUsed = true,
            ),
        ))
        val raw = json.encodeToString(CampaignProgressDto.fromCore(original))
        val decoded = json.decodeFromString<CampaignProgressDto>(raw).toCore()
        assertEquals(original, decoded)
        assertFalse(decoded.levels.getValue("первый").hasPaidHints)
        assertTrue(decoded.levels.getValue("второй").hasPaidHints)
    }

    @Test fun unknownAchievementNamesAreIgnoredWithoutFailingRead() {
        val raw = """{"version":2,"levels":{"уровень":{"achievements":["EXPERT","STRAIGHT_A","FUTURE_ACHIEVEMENT"],
            "hints":{"shownSteps":0,"paidUnits":0}}}}"""
        val decoded = json.decodeFromString<CampaignProgressDto>(raw).toCore()
        val earned = decoded.levels.getValue("уровень").achievements
        assertEquals(setOf(LevelAchievement.EXPERT, LevelAchievement.STRAIGHT_A), earned)
        assertFalse(decoded.levels.getValue("уровень").hintsUsed)
        assertEquals(setOf("EXPERT", "STRAIGHT_A"),
            CampaignProgressDto.fromCore(decoded).levels.getValue("уровень").achievements)
    }

    @Test fun oldSaveWithoutNewFieldsReadsHintsUsedFromCounters() {
        val raw = """{"version":2,"levels":{"уровень":{"found":["кот"],
            "hints":{"shownSteps":2,"paidUnits":0}}}}"""
        val spent = json.decodeFromString<CampaignProgressDto>(raw).toCore().levels.getValue("уровень")
        assertTrue(spent.hintsUsed)
        assertTrue(spent.achievements.isEmpty())

        val ladderReset = """{"version":2,"levels":{"уровень":{
            "hints":{"shownSteps":0,"paidUnits":3}}}}"""
        assertTrue(json.decodeFromString<CampaignProgressDto>(ladderReset).toCore()
            .levels.getValue("уровень").hintsUsed)

        val untouched = """{"version":2,"levels":{"уровень":{
            "hints":{"shownSteps":0,"paidUnits":0}}}}"""
        assertFalse(json.decodeFromString<CampaignProgressDto>(untouched).toCore()
            .levels.getValue("уровень").hintsUsed)
    }
}
