package com.example.sostavslova.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Регрессии контента и игрового поведения Обычной кампании. */
class Short15ProductionCampaignTest {
    private val normal = requireNotNull(TestData.normalCampaign) { "В манифесте нет Обычной кампании" }
    private val campaign = normal.campaign

    private fun earn(progress: CampaignProgress, level: CampaignLevel, tasks: Int): CampaignProgress {
        val current = CurrentCampaignLevel(
            level = level,
            game = GameState(level.word, emptyList()),
            completedTaskIds = level.tasks.take(tasks).map { it.id }.toSet(),
        )
        return CampaignRules.recordLevel(campaign, progress, current)
    }

    @Test fun installedCampaignHasFifteenLevelsSixStagesAndOriginalTaskTypes() {
        assertEquals(15, campaign.levels.size)
        assertEquals(52, campaign.maxStars)
        assertEquals(listOf(3, 2, 3, 2, 3, 2), campaign.stages.map { it.lastLevel - it.firstLevel + 1 })
        assertEquals(setOf(TaskType.T1, TaskType.T2, TaskType.T3, TaskType.T4, TaskType.T5, TaskType.T6, TaskType.T7),
            campaign.levels.flatMap { it.tasks }.map { it.type }.toSet())
        assertEquals(List(5) { 5 } + List(5) { 4 } + List(5) { 3 }, campaign.levels.map { it.initialHintBudget })
        assertEquals(17, campaign.levels.flatMap { it.tasks.filterIsInstance<CampaignTask.T4>() }.sumOf { it.targets.size })
        assertEquals(5, campaign.levels.last().requiredStars)
        assertTrue(campaign.levels.all { it.requiredStars == it.maxStars })
        assertEquals(if (TestData.manifest.has("campaigns")) "normal15-all-stars-v1" else "short15-all-stars-v1",
            normal.profile)
        assertTrue(ProductionCampaignValidator.validate(campaign, normal.profile).isEmpty())
        assertEquals(listOf("чемпионство", "вегетарианец", "аккумулятор"), campaign.levels.take(3).map { it.word })
    }

    @Test fun ordinaryProfileCanValidateT8InAnInMemoryCampaign() {
        val first = campaign.levels.first()
        val withT8 = first.copy(tasks = first.tasks + CampaignTask.T8("l1-t8", 1),
            requiredStars = first.requiredStars + 1)
        val candidate = campaign.copy(levels = listOf(withT8) + campaign.levels.drop(1))
        assertEquals(emptyList(), ProductionCampaignValidator.validate(candidate, normal.profile))
    }

    @Test fun ordinaryEndingsKeepTheirOriginalSingleAnswerPredicates() {
        val levels = campaign.levels.filter { level -> level.tasks.any { it is CampaignTask.T5 } }
        assertEquals(5, levels.size)
        for (level in levels) {
            val task = level.tasks.filterIsInstance<CampaignTask.T5>().single()
            assertEquals(1, task.n)
            val game = GameState.start(level.word, TestData.index)
            val current = CurrentCampaignLevel(level, game)
            for (answer in game.allWords) {
                val expected = answer.length >= task.minLength && answer.endsWith(task.ending)
                val progress = TaskRules.submit(current, answer, campaign.countMinLength)
                    .evaluation.progress.single { it.id == task.id }
                assertEquals(TaskProgress(task.id, if (expected) 1 else 0, 1, expected), progress, answer)
            }
        }
    }

    @Test fun installedBalanceAndDictionaryMatchApprovedConditions() {
        assertEquals(listOf(9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 24),
            campaign.levels.flatMap { it.tasks.filterIsInstance<CampaignTask.T1>() }.map { it.n })
        assertEquals(listOf(3, 3, 3, 4, 5, 5, 6, 6, 7),
            campaign.levels.flatMap { it.tasks.filterIsInstance<CampaignTask.T2>() }.map { it.n })
        val level = campaign.levels.last()
        val answers = TestData.index.findBuildable(level.word)
        val game = GameState(level.word, answers)
        assertFalse(TestData.index.contains("менталист"))
        assertEquals(AnswerResult.NOT_FOUND, game.submit("менталист", TestData.index).result)
        val t3 = level.tasks.filterIsInstance<CampaignTask.T3>().single()
        assertEquals(8, t3.minLength)
        assertEquals("антитело", t3.hintTarget)
        assertEquals(31, answers.count(t3::accepts))
        assertEquals(AnswerResult.CORRECT, game.submit("антитело", TestData.index).result)
        val t5 = level.tasks.filterIsInstance<CampaignTask.T5>().single()
        assertEquals(7, t5.minLength)
        assertEquals("ист", t5.ending)
        val expected = "акмеист аметист атомист дантист дуалист каноист окулист танкист медалист мелодист методист моделист уклонист дуатлонист колумнист талмудист анекдотист".split(" ").toSet()
        assertEquals(expected, answers.filter { it.length >= t5.minLength && it.endsWith(t5.ending) }.toSet())
        val t7 = level.tasks.filterIsInstance<CampaignTask.T7>().single()
        assertEquals('у', t7.letter)
        assertEquals(8, t7.n)
        val short = answers.first { it.length == 3 && 'у' in it }
        val progress = TaskRules.evaluate(CurrentCampaignLevel(level, game.submit(short).state), campaign.countMinLength)
        assertEquals(1, progress.progress.single { it.id == t7.id }.current)
        assertEquals(0, progress.progress.single { it.id == level.tasks.filterIsInstance<CampaignTask.T1>().single().id }.current)
        val t6 = campaign.levels[13].tasks.filterIsInstance<CampaignTask.T6>().single()
        assertEquals(4, t6.n)
        assertEquals("professions", t6.category)
        assertEquals("артист артистка банкир бард бариста батрак радист акробат актриса ботаник дантист диктор санитар танкист каратист бортник канонир диакон".split(" ").toSet(), t6.words.toSet())
        assertEquals(18, t6.words.size)
        val animals = campaign.levels[9].tasks.filterIsInstance<CampaignTask.T6>().single()
        assertEquals("animals", animals.category)
        assertEquals(2, animals.n)
        assertEquals(25, animals.words.size)
        val professionAnswers = TestData.index.findBuildable(campaign.levels[13].word).toSet()
        assertTrue(t6.words.all { it in professionAnswers })
    }

    /**
     * ACH-01: калибровка `tools/achievement_calibration.py` и Kotlin на одних
     * установленных данных должны давать одинаковые пулы и длинные слова.
     */
    @Test fun achievementCalibrationTotalsMatchInstalledDictionary() {
        val expected = listOf(
            Triple(99, 3, 0),    // L1 чемпионство
            Triple(110, 12, 0),  // L2 вегетарианец
            Triple(123, 3, 0),   // L3 аккумулятор
            Triple(169, 14, 4),  // L4 благословение
            Triple(234, 11, 0),  // L5 благоразумие
            Triple(220, 10, 0),  // L6 безрассудство
            Triple(264, 25, 2),  // L7 журналистика
            Triple(292, 41, 5),  // L8 поздравление
            Triple(315, 29, 2),  // L9 благодарность
            Triple(377, 32, 1),  // L10 пуэрториканец
            Triple(468, 68, 4),  // L11 подстрекатель
            Triple(467, 37, 1),  // L12 проблематика
            Triple(465, 65, 4),  // L13 складирование
            Triple(456, 76, 4),  // L14 контрабандист
            Triple(571, 77, 10), // L15 документалист
        )
        val actual = campaign.levels.map { level ->
            val all = GameState.start(level.word, TestData.index).allWords
            Triple(all.size, all.count { it.length >= 7 }, all.count { it.length >= 9 })
        }
        assertEquals(expected, actual)
    }

    @Test fun finaleAndMasterBothRequireAllFiftyTwoStars() {
        var progress = CampaignProgress()
        for (level in campaign.levels.dropLast(1)) {
            progress = earn(progress, level, level.tasks.size)
        }
        assertEquals(15, progress.highestUnlockedLevel)
        assertFalse(progress.finaleReached)

        val finalLevel = campaign.levels.last()
        val four = earn(progress, finalLevel, 4)
        assertEquals(4, CampaignRules.stars(finalLevel, four))
        assertFalse(four.finaleReached)
        assertFalse(CampaignRules.summary(campaign, four).isMaster)
        assertEquals(51, CampaignRules.summary(campaign, four).stars)
        assertEquals(finalLevel, CampaignRules.continueLevel(campaign, four))

        // Повторный заход сохраняет звёзды и оставляет финал закрытым.
        val revisited = earn(four, campaign.levels.first(), 0)
        assertEquals(51, CampaignRules.summary(campaign, revisited).stars)
        assertFalse(revisited.finaleReached)

        val five = earn(revisited, finalLevel, 5)
        val summary = CampaignRules.summary(campaign, five)
        assertEquals(52, summary.stars)
        assertEquals(52, summary.maxStars)
        assertTrue(summary.isMaster)
        assertEquals(15, summary.passedLevels)
        assertTrue(five.finaleReached)
        assertEquals(15, five.highestUnlockedLevel)
        assertEquals(finalLevel, CampaignRules.continueLevel(campaign, five))
    }
}
