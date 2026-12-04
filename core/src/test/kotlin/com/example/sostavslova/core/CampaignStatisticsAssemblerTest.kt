package com.example.sostavslova.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CampaignStatisticsAssemblerTest {
    private val campaign = Campaign(
        stages = listOf(Stage(1, 1, 2, "stage_long"), Stage(2, 3, 3, "stage_warmup")),
        levels = listOf(
            CampaignLevel(1, "торт", 1, 1, listOf(CampaignTask.T1("a", 1), CampaignTask.T1("b", 2))),
            CampaignLevel(2, "порт", 1, 2, listOf(
                CampaignTask.T1("a", 1), CampaignTask.T1("b", 2), CampaignTask.T1("c", 3))),
            CampaignLevel(3, "кот", 2, 1, listOf(CampaignTask.T1("a", 1))),
        ),
        contentSha256 = "a".repeat(64),
    )
    private val index = WordIndex(listOf("рот", "тор", "тот", "пот", "топ", "ток", "кто"))

    private fun progress(vararg levels: Pair<Int, CampaignLevelProgress>): CampaignProgress =
        CampaignProgress(levels = levels.associate { (number, value) ->
            campaign.levels.single { it.number == number }.word to value
        }, campaignId = CampaignIdentity.of(campaign))

    private fun assemble(progress: CampaignProgress = CampaignProgress()) =
        CampaignStatisticsAssembler.assemble(campaign, progress, index)

    @Test fun unplayedLevelHasWordTotals() {
        val result = assemble()
        assertEquals(3, result.levels.size)
        assertEquals(0, result.stars)
        assertEquals(6, result.maxStars)
        assertEquals(0, result.passedLevels)
        assertEquals(0, result.hintsShown)
        val first = result.levels.first()
        assertEquals(0, first.found)
        assertEquals(3, first.total)
        assertEquals(0, first.percent)
        assertEquals(listOf(LengthStat(3, 0, 3)), first.byLength)
        assertFalse(first.passed)
        assertEquals(0, result.foundWords)
        assertEquals(9, result.totalWords)
    }

    @Test fun partiallyPlayedLevelUsesSavedWordsAndHints() {
        val saved = CampaignLevelProgress(
            found = listOf("рот", "рот", "нос"),
            completedTaskIds = setOf("a"),
            hints = HintState(shownSteps = 2),
        )
        val result = assemble(progress(1 to saved))
        val row = result.levels.first()
        assertEquals(1, row.found)
        assertEquals(3, row.total)
        assertEquals(33, row.percent)
        assertEquals(listOf(LengthStat(3, 1, 3)), row.byLength)
        assertEquals(2, row.hintsShown)
        assertEquals(1, row.stars)
        assertTrue(row.passed)
        assertEquals(1, result.stars)
        assertEquals(1, result.passedLevels)
        assertEquals(1, result.foundWords)
        assertEquals(2, result.hintsShown)
    }

    @Test fun levelPassedByRequiredThresholdAndLevelWithAllStarsAreDifferentRows() {
        val result = assemble(
            progress(
                1 to CampaignLevelProgress(completedTaskIds = setOf("a"), found = listOf("рот")),
                2 to CampaignLevelProgress(completedTaskIds = setOf("a", "b", "c"),
                    found = listOf("пот", "топ")),
            ),
        )
        val byRequired = result.levels[0]
        val allStars = result.levels[1]
        assertTrue(byRequired.passed)
        assertEquals(1, byRequired.stars)
        assertEquals(2, byRequired.maxStars)
        assertFalse(byRequired.stars >= byRequired.maxStars)
        assertTrue(allStars.passed)
        assertEquals(3, allStars.stars)
        assertEquals(3, allStars.maxStars)
        assertTrue(allStars.stars >= allStars.maxStars)
        assertEquals(4, result.stars)
        assertEquals(2, result.passedLevels)
    }

    @Test fun sameWordCountsOncePerLevelWhereItWasFound() {
        val result = assemble(progress(
            1 to CampaignLevelProgress(found = listOf("рот", "рот")),
            2 to CampaignLevelProgress(found = listOf("рот")),
        ))

        assertEquals(listOf(1, 1, 0), result.levels.map { it.found })
        assertEquals(2, result.foundWords)
    }

    @Test fun earnedStarsAreKeptForEverySavedLevel() {
        val result = assemble(
            progress(1 to CampaignLevelProgress(completedTaskIds = setOf("a"))),
        )
        assertEquals(1, result.levels[0].stars)
        assertTrue(result.levels[0].passed)
        assertEquals(0, result.levels[1].stars)
        assertEquals(0, result.levels[2].stars)
        assertEquals(1, result.stars)
    }

    @Test fun stageNamesAreGroupedForEveryStage() {
        val result = assemble(progress(1 to CampaignLevelProgress(completedTaskIds = setOf("a"))))
        assertEquals(listOf("stage_long", "stage_warmup"), result.stages.map { it.stage.titleKey })
        assertEquals(listOf(1, 2), result.stages.first().levels.map { it.number })
        assertEquals(listOf(3), result.stages.last().levels.map { it.number })
    }

    @Test fun ungroupedStatisticsRetainEveryRowAndTotal() {
        val saved = progress(1 to CampaignLevelProgress(found = listOf("тор"), completedTaskIds = setOf("a"),
            achievements = setOf(LevelAchievement.EXPERT)))
        val basis = CampaignStatisticsAssembler.prepare(campaign, index)
        val ungrouped = campaign.copy(stages = emptyList(), levels = campaign.levels.map { it.copy(stage = null) })
        assertEquals(assemble(saved).copy(stages = emptyList()),
            CampaignStatisticsAssembler.assemble(ungrouped, saved, basis))
    }

    @Test fun preparedBasisCanBeReusedWithoutRepeatingDictionarySearch() {
        val basis = CampaignStatisticsAssembler.prepare(campaign, index)
        val empty = CampaignStatisticsAssembler.assemble(campaign, CampaignProgress(), basis)
        val played = CampaignStatisticsAssembler.assemble(campaign,
            progress(1 to CampaignLevelProgress(found = listOf("тор"), completedTaskIds = setOf("a"))),
            basis)
        assertEquals(0, empty.levels.first().found)
        assertEquals(1, played.levels.first().found)
        assertEquals(empty.levels.first().total, played.levels.first().total)
        assertEquals(3, empty.levels.first().admissibleWordCount)
        assertEquals(3, played.levels.first().admissibleWordCount)
    }

    @Test fun statisticsShowEarnedAndAvailableAchievementsPerLevel() {
        val earned = setOf(LevelAchievement.EXPERT, LevelAchievement.LONG_WORD)
        val result = assemble(progress(1 to CampaignLevelProgress(
            found = listOf("рот"), completedTaskIds = setOf("a", "b"), achievements = earned)))
        val row = result.levels.first()
        assertEquals(earned, row.achievements)
        // Полученное «Длинное слово» остаётся видимым, хотя на этом словаре цель недоступна.
        assertEquals(setOf(LevelAchievement.NO_HINTS, LevelAchievement.EXPERT, LevelAchievement.COLLECTOR,
            LevelAchievement.EXPLORER, LevelAchievement.LONG_WORD), row.achievementsAvailable)
        assertEquals(2, result.achievementsEarned)
        assertEquals(13, result.achievementsTotal)
        assertTrue(result.levels.all { it.achievements.size <= it.achievementsAvailable.size })
        assertEquals(emptySet<LevelAchievement>(), result.levels[1].achievements)

        val withoutWords = CampaignStatisticsAssembler.assemble(campaign, CampaignProgress(), WordIndex(emptyList()))
        assertEquals(0, withoutWords.achievementsTotal)
        assertEquals(0, withoutWords.achievementsEarned)
        assertTrue(withoutWords.levels.all { it.admissibleWordCount == 0 })
    }

    @Test fun earnedButUnavailableAchievementIsVisibleAndCountedWithoutExceedingTotal() {
        val result = assemble(progress(
            1 to CampaignLevelProgress(achievements = setOf(LevelAchievement.GIANT)),
            2 to CampaignLevelProgress(achievements = setOf(LevelAchievement.LONG_WORD_MASTER)),
        ))
        val first = result.levels[0]
        val second = result.levels[1]
        assertTrue(LevelAchievement.GIANT in first.achievementsAvailable)
        assertTrue(LevelAchievement.LONG_WORD_MASTER in second.achievementsAvailable)
        assertEquals(first.achievements, first.achievements.intersect(first.achievementsAvailable))
        assertEquals(second.achievements, second.achievements.intersect(second.achievementsAvailable))
        assertEquals(2, result.achievementsEarned)
        assertEquals(14, result.achievementsTotal)
        assertTrue(result.achievementsEarned <= result.achievementsTotal)
    }

    @Test fun savedRetiredAchievementIsNotCountedShownOrAddedToAvailable() {
        val result = assemble(progress(1 to CampaignLevelProgress(
            found = listOf("рот"), completedTaskIds = setOf("a", "b"),
            achievements = setOf(LevelAchievement.EXPERT, LevelAchievement.STRAIGHT_A))))
        val row = result.levels.first()
        assertEquals(setOf(LevelAchievement.EXPERT), row.achievements)
        assertFalse(LevelAchievement.STRAIGHT_A in row.achievementsAvailable)
        // Числитель — только активная награда; знаменатель — только активные доступные виды.
        assertEquals(1, result.achievementsEarned)
        assertEquals(12, result.achievementsTotal)
        assertTrue(result.levels.all { LevelAchievement.STRAIGHT_A !in it.achievements })
        assertTrue(result.levels.all { LevelAchievement.STRAIGHT_A !in it.achievementsAvailable })
    }
}
