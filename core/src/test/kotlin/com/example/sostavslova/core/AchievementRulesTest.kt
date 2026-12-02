package com.example.sostavslova.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Правила выдачи семи активных достижений за уровень; пороги берутся из AchievementRules. */
class AchievementRulesTest {
    private val sevenLetterWords = listOf("абвгдеж", "бвгдежз", "вгдежзи", "гдежзий", "дежзийк", "ежзийкл")
    private val nineLetterWords = listOf("абвгдежзи", "бвгдежзий")

    private fun level(requiredStars: Int = 1, taskCount: Int = 2) = CampaignLevel(
        number = 1,
        word = "образец",
        stage = 1,
        requiredStars = requiredStars,
        tasks = (1..taskCount).map { CampaignTask.T1("t$it", 1) },
    )

    private fun game(words: List<String>, found: List<String> = emptyList()) =
        GameState("образец", words, found)

    private fun words(count: Int): List<String> = (0 until count).map {
        "ба" + Alphabet.LETTERS[it / Alphabet.SIZE] + Alphabet.LETTERS[it % Alphabet.SIZE]
    }

    private fun evaluate(
        found: List<String>,
        total: Int,
        requiredStars: Int = 1,
        taskCount: Int = 2,
        completedTaskIds: Set<String> = emptySet(),
        paidHintsUsed: Boolean = true,
        alreadyEarned: Set<LevelAchievement> = emptySet(),
    ): Set<LevelAchievement> {
        val all = (found.distinct() + words(total)).distinct()
        return evaluatePool(all, found, requiredStars, taskCount, completedTaskIds, paidHintsUsed, alreadyEarned)
    }

    private fun evaluatePool(
        all: List<String>,
        found: List<String> = all,
        requiredStars: Int = 1,
        taskCount: Int = 2,
        completedTaskIds: Set<String> = emptySet(),
        paidHintsUsed: Boolean = true,
        alreadyEarned: Set<LevelAchievement> = emptySet(),
    ): Set<LevelAchievement> = AchievementRules.evaluate(
        level = level(requiredStars, taskCount),
        game = game(all, found),
        progress = CampaignLevelProgress(
            completedTaskIds = completedTaskIds,
            achievements = alreadyEarned,
            paidHintsUsed = paidHintsUsed,
        ),
    )

    @Test fun shareThresholdRoundsUpUsesLongArithmeticAndRejectsInvalidArguments() {
        assertNull(AchievementRules.shareThreshold(0, 1, 8))
        assertEquals(1, AchievementRules.shareThreshold(1, 1, 8))
        assertEquals(1, AchievementRules.shareThreshold(8, 1, 8))
        assertEquals(2, AchievementRules.shareThreshold(9, 1, 8))
        assertEquals(14, AchievementRules.shareThreshold(111, 1, 8))
        assertEquals(79, AchievementRules.shareThreshold(631, 1, 8))
        assertEquals(1, AchievementRules.shareThreshold(1, 1, 5))
        assertEquals(23, AchievementRules.shareThreshold(111, 1, 5))
        assertEquals(127, AchievementRules.shareThreshold(631, 1, 5))
        assertEquals(1, AchievementRules.shareThreshold(1, 1, 3))
        assertEquals(37, AchievementRules.shareThreshold(111, 1, 3))
        assertEquals(211, AchievementRules.shareThreshold(631, 1, 3))
        assertEquals(Int.MAX_VALUE,
            AchievementRules.shareThreshold(Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE))

        for (args in listOf(
            Triple(-1, 1, 3),
            Triple(1, -1, 3),
            Triple(1, 1, 0),
            Triple(1, 1, -3),
            Triple(1, 4, 3),
        )) {
            assertFailsWith<IllegalArgumentException>("$args") {
                AchievementRules.shareThreshold(args.first, args.second, args.third)
            }
        }
    }

    @Test fun fractionalThresholdsAreCeilAndNeverFireOnEmptyDictionary() {
        assertFalse(AchievementRules.meetsShare(12, 100, 1, 8))
        assertTrue(AchievementRules.meetsShare(13, 100, 1, 8))
        assertFalse(AchievementRules.meetsShare(19, 100, 1, 5))
        assertTrue(AchievementRules.meetsShare(20, 100, 1, 5))
        assertFalse(AchievementRules.meetsShare(33, 100, 1, 3))
        assertTrue(AchievementRules.meetsShare(34, 100, 1, 3))
        assertTrue(AchievementRules.meetsShare(1, 3, 1, 3))
        assertFalse(AchievementRules.meetsShare(0, 3, 1, 3))
        assertFalse(AchievementRules.meetsShare(0, 0, 1, 3))
        assertFalse(AchievementRules.meetsShare(1, 0, 1, 3))
        assertFalse(AchievementRules.meetsShare(-1, 100, 1, 3))

        // Границы всех долей проверены на полном переборе: округление только вверх.
        for (total in listOf(0, 1, 8, 111, 631) + (1..40)) {
            for ((numerator, denominator) in listOf(1 to 8, 1 to 5, 1 to 3, 3 to 3)) {
                val threshold = AchievementRules.shareThreshold(total, numerator, denominator)
                for (found in 0..total) {
                    assertEquals(threshold != null && found >= threshold,
                        AchievementRules.meetsShare(found, total, numerator, denominator),
                        "found=$found total=$total share=$numerator/$denominator")
                }
            }
        }
        // total == 0 не даёт долевых достижений ни при каком found.
        assertEquals(emptySet(), evaluate(found = emptyList(), total = 0))
    }

    @Test fun expertCollectorAndExplorerUseExactFractionBoundaries() {
        val all = words(100)
        assertFalse(LevelAchievement.EXPERT in evaluate(all.take(12), total = 100))
        assertTrue(LevelAchievement.EXPERT in evaluate(all.take(13), total = 100))
        assertFalse(LevelAchievement.COLLECTOR in evaluate(all.take(19), total = 100))
        assertTrue(LevelAchievement.COLLECTOR in evaluate(all.take(20), total = 100))
        assertFalse(LevelAchievement.EXPLORER in evaluate(all.take(33), total = 100))
        assertTrue(LevelAchievement.EXPLORER in evaluate(all.take(34), total = 100))
    }

    @Test fun sharesAndAvailabilityUseUniqueNormalizedWordsOfAtLeastThreeLetters() {
        val state = game(listOf("ЁЖ", "еж", "кот", "КОТ", "рот", "торт"), listOf("КОТ", "кот", "еж"))
        val availability = AchievementRules.levelAvailability(state)
        assertEquals(3, availability.admissibleWordCount)
        assertEquals(AchievementRules.available(state, 1, 1), availability.achievements)
        val earned = AchievementRules.evaluate(level(), state, CampaignLevelProgress())
        assertEquals(setOf(LevelAchievement.EXPERT, LevelAchievement.COLLECTOR,
            LevelAchievement.EXPLORER), earned)
        assertEquals(emptySet(), AchievementRules.available(game(listOf("я", "еж")), 1, 1))
        assertEquals(emptySet(), AchievementRules.evaluate(
            level(), game(listOf("я", "еж"), listOf("я", "еж")), CampaignLevelProgress()))
    }

    @Test fun levelShareThresholdsUseTheSameFractionsAsAwards() {
        assertEquals(14, AchievementRules.shareThreshold(LevelAchievement.EXPERT, 111))
        assertEquals(23, AchievementRules.shareThreshold(LevelAchievement.COLLECTOR, 111))
        assertEquals(37, AchievementRules.shareThreshold(LevelAchievement.EXPLORER, 111))
        assertNull(AchievementRules.shareThreshold(LevelAchievement.EXPERT, 0))
        assertNull(AchievementRules.shareThreshold(LevelAchievement.GIANT, 111))
    }

    @Test fun nextShareGoalFollowsAwardBoundariesAndWaitsForSavedAwards() {
        val all = words(100)
        var saved = emptySet<LevelAchievement>()
        for ((achievement, threshold) in listOf(
            LevelAchievement.EXPERT to 13,
            LevelAchievement.COLLECTOR to 20,
            LevelAchievement.EXPLORER to 34,
        )) {
            val before = game(all, all.take(threshold - 1))
            assertEquals(AchievementRules.ShareGoal(achievement, 1),
                AchievementRules.nextShareGoal(before, saved))
            val atThreshold = game(all, all.take(threshold))
            assertNull(AchievementRules.nextShareGoal(atThreshold, saved))
            assertNull(AchievementRules.nextShareGoal(game(all, all.take(threshold + 1)), saved))
            saved = AchievementRules.evaluate(level(), atThreshold, CampaignLevelProgress(achievements = saved))
            assertTrue(achievement in saved)
        }
        assertNull(AchievementRules.nextShareGoal(game(all, all.take(34)), saved))
    }

    @Test fun nextShareGoalSkipsSavedAwardsEvenBelowTheirCurrentThresholds() {
        val all = words(100)
        val state = game(all, all.take(1))
        val expert = LevelAchievement.EXPERT
        val collector = LevelAchievement.COLLECTOR
        val explorer = LevelAchievement.EXPLORER
        assertEquals(AchievementRules.ShareGoal(collector, 19),
            AchievementRules.nextShareGoal(state, setOf(expert)))
        assertEquals(AchievementRules.ShareGoal(explorer, 33),
            AchievementRules.nextShareGoal(state, setOf(expert, collector)))
        assertEquals(AchievementRules.ShareGoal(expert, 12),
            AchievementRules.nextShareGoal(state, setOf(collector)))
        assertNull(AchievementRules.nextShareGoal(state, setOf(expert, collector, explorer)))
    }

    @Test fun nextShareGoalUsesTheSameNormalizedWordCountsAsAwards() {
        assertNull(AchievementRules.nextShareGoal(game(emptyList()), emptySet()))
        assertNull(AchievementRules.nextShareGoal(game(listOf("я", "ёж")), emptySet()))
        val all = words(9)
        val state = game(all + listOf(all.first().uppercase(), "ёж"),
            listOf(all.first(), all.first().uppercase(), "ёж", "торт"))
        assertEquals(AchievementRules.ShareGoal(LevelAchievement.EXPERT, 1),
            AchievementRules.nextShareGoal(state, emptySet()))
        val atThreshold = state.copy(found = state.found + all[1])
        assertNull(AchievementRules.nextShareGoal(atThreshold, emptySet()))
        val saved = AchievementRules.evaluate(level(), atThreshold, CampaignLevelProgress())
        assertEquals(setOf(LevelAchievement.EXPERT, LevelAchievement.COLLECTOR), saved)
        assertEquals(AchievementRules.ShareGoal(LevelAchievement.EXPLORER, 1),
            AchievementRules.nextShareGoal(atThreshold, saved))
    }

    @Test fun lengthAchievementsUseSevenAndNineLettersWithSeparateAvailability() {
        val six = "абвгде"
        assertFalse(LevelAchievement.LONG_WORD in evaluatePool(listOf(six)))
        assertTrue(LevelAchievement.LONG_WORD in evaluatePool(sevenLetterWords.take(1)))

        // Мастер: получение за три найденных слова, но цель доступна только с шести кандидатов.
        assertFalse(LevelAchievement.LONG_WORD_MASTER in
            evaluatePool(sevenLetterWords.take(5), sevenLetterWords.take(3)))
        assertTrue(LevelAchievement.LONG_WORD_MASTER in
            evaluatePool(sevenLetterWords, sevenLetterWords.take(3)))

        // Гигант: получение за одно слово, но цель доступна только с двух кандидатов.
        assertFalse(LevelAchievement.GIANT in
            evaluatePool(nineLetterWords.take(1), nineLetterWords.take(1)))
        assertTrue(LevelAchievement.GIANT in
            evaluatePool(nineLetterWords, nineLetterWords.take(1)))
    }

    @Test fun foundNecessaryWordsWhileUnavailableDoNotGrantNewAchievement() {
        // 5/6 кандидатов мастера: три найденных слова есть, но цель не показывается и не выдаётся.
        assertEquals(emptySet(), evaluatePool(sevenLetterWords.take(5), sevenLetterWords.take(3))
            .intersect(setOf(LevelAchievement.LONG_WORD_MASTER)))
        // 1/2 кандидата гиганта: единственное девятибуквенное слово не делает цель доступной.
        assertEquals(emptySet(), evaluatePool(nineLetterWords.take(1), nineLetterWords.take(1))
            .intersect(setOf(LevelAchievement.GIANT)))
    }

    @Test fun previouslyEarnedActiveAchievementSurvivesUnavailability() {
        val earned = evaluatePool(
            all = nineLetterWords.take(1),
            found = nineLetterWords.take(1),
            alreadyEarned = setOf(LevelAchievement.GIANT, LevelAchievement.LONG_WORD_MASTER),
        )
        assertTrue(LevelAchievement.GIANT in earned)
        assertTrue(LevelAchievement.LONG_WORD_MASTER in earned)
        assertTrue(LevelAchievement.GIANT !in
            AchievementRules.available(game(nineLetterWords.take(1)), 1, 2))
    }

    @Test fun straightAIsNeverGrantedAvailableOrCountedEvenWhenAllStarsAreEarned() {
        val allTasks = setOf("t1", "t2")
        // R=M и синтетическое R<M не выдают устаревшее достижение ни при каких звёздах.
        for ((requiredStars, tasks) in listOf(
            1 to allTasks, 2 to allTasks, 1 to setOf("t1"), 2 to setOf("t1"),
        )) {
            val earned = evaluate(emptyList(), total = 1, requiredStars = requiredStars,
                taskCount = 2, completedTaskIds = tasks)
            assertFalse(LevelAchievement.STRAIGHT_A in earned)
            assertTrue(earned.none { !it.isActive })
        }
        // Даже при R < M устаревший вид не входит в доступные и не попадает в сохранённую проекцию.
        assertEquals(emptySet(), AchievementRules.available(game(emptyList()), 1, 2)
            .intersect(setOf(LevelAchievement.STRAIGHT_A)))
        assertEquals(setOf(LevelAchievement.EXPERT), AchievementRules.active(
            setOf(LevelAchievement.STRAIGHT_A, LevelAchievement.EXPERT)))
        assertEquals(7, LevelAchievement.active.size)
        assertFalse(LevelAchievement.STRAIGHT_A in LevelAchievement.active)
        assertEquals(emptySet(), AchievementRules.active(setOf(LevelAchievement.STRAIGHT_A)))

        // Историческая запись сохраняется для чтения, но не возвращается в активную выдачу.
        val persisted = AchievementRules.stored(
            previous = setOf(LevelAchievement.STRAIGHT_A),
            evaluated = setOf(LevelAchievement.EXPERT),
        )
        assertEquals(setOf(LevelAchievement.STRAIGHT_A, LevelAchievement.EXPERT), persisted)
        val again = AchievementRules.evaluate(level(), game(words(1)), CampaignLevelProgress(
            completedTaskIds = allTasks, achievements = persisted, paidHintsUsed = true))
        assertEquals(setOf(LevelAchievement.EXPERT), again)
        assertFalse(LevelAchievement.STRAIGHT_A in again)
    }

    @Test fun visibleProjectionMergesAvailableAndEarnedWithoutRetiredOrUnavailableUnearned() {
        val visible = AchievementRules.visible(
            availableAchievements = setOf(LevelAchievement.EXPERT),
            earnedAchievements = setOf(LevelAchievement.GIANT, LevelAchievement.STRAIGHT_A),
        )
        assertEquals(setOf(LevelAchievement.EXPERT, LevelAchievement.GIANT), visible)
        assertFalse(LevelAchievement.LONG_WORD in visible)
        assertFalse(LevelAchievement.STRAIGHT_A in visible)
        assertEquals(2, visible.size)
    }

    @Test fun noHintsRequiresPassedThresholdAndNoPaidHints() {
        val already = setOf("t1")
        assertFalse(LevelAchievement.NO_HINTS in evaluate(emptyList(), total = 1,
            completedTaskIds = emptySet(), paidHintsUsed = false))
        assertTrue(LevelAchievement.NO_HINTS in evaluate(emptyList(), total = 1,
            completedTaskIds = already, paidHintsUsed = false))
        assertFalse(LevelAchievement.NO_HINTS in evaluate(emptyList(), total = 1,
            completedTaskIds = already, paidHintsUsed = true))
        // Признак устойчив: старый снимок без поля всё равно трактуется как «подсказка была».
        assertEquals(emptySet(), AchievementRules.evaluate(
            level(), game(words(1)), CampaignLevelProgress(
                completedTaskIds = already, hints = HintState(paidUnits = 2))))
    }

    @Test fun freeFirstT4StepStillAllowsNoHintsOnPassing() {
        val target = "торт"
        val level = CampaignLevel(1, "трактор", 1, 1, listOf(CampaignTask.T4("riddle", listOf(target))))
        val campaign = Campaign(listOf(Stage(1, 1, 1)), listOf(level))
        val index = WordIndex(listOf(target))
        val initial = CampaignProgress()
        val current = assertNotNull(CampaignRules.openLevel(campaign, initial, 1, index))
        val result = HintRules.next(current)
        assertEquals(HintStatus.SHOWN, result.status)
        assertEquals(0, result.state.hints.paidUnits)
        assertEquals(HintRules.budget(current), HintRules.budget(result.state))
        assertEquals(HintStage.FIRST_LETTER, result.step?.stage)
        val withHint = CampaignRules.recordLevel(campaign, initial, result.state)
        assertTrue(withHint.levels.getValue(level.word).hintsUsed)
        val solved = TaskRules.submit(result.state, target, campaign.countMinLength, index).evaluation.state
        val passed = CampaignRules.recordLevel(campaign, withHint, solved)
        assertTrue(CampaignRules.isPassed(level, passed))
        val reconciled = CampaignProgressReconciler.reconcile(passed, campaign, index).state
        assertTrue(LevelAchievement.NO_HINTS in reconciled.levels.getValue(level.word).achievements)
    }

    @Test fun earnedAchievementsSurviveHintDictionaryAndThresholdChanges() {
        val earned = AchievementRules.evaluate(level(requiredStars = 1), game(words(10), words(10)),
            CampaignLevelProgress(completedTaskIds = setOf("t1", "t2"), paidHintsUsed = false))
        assertTrue(earned.containsAll(listOf(
            LevelAchievement.NO_HINTS, LevelAchievement.EXPERT, LevelAchievement.COLLECTOR,
            LevelAchievement.EXPLORER)))

        val after = AchievementRules.evaluate(level(requiredStars = 2), game(emptyList()),
            CampaignLevelProgress(hints = HintState(shownSteps = 7, paidUnits = 3),
                achievements = earned, paidHintsUsed = true))
        assertEquals(earned, after)
        assertEquals(emptyList(), (after - earned).toList())
    }

    @Test fun repeatedEvaluationNeverGrantsTheSameAchievementTwice() {
        val first = evaluate(words(10), total = 10, completedTaskIds = setOf("t1", "t2"), paidHintsUsed = false)
        val second = evaluate(words(10), total = 10, completedTaskIds = setOf("t1", "t2"),
            paidHintsUsed = false, alreadyEarned = first)
        assertEquals(first, second)
    }

    @Test fun severalAchievementsAreOrderedAndRepeatIndependentlyOnOtherLevels() {
        val all = (sevenLetterWords + nineLetterWords + words(10)).distinct()
        val passed = CampaignLevelProgress(completedTaskIds = setOf("t1", "t2"), paidHintsUsed = false)
        val first = AchievementRules.evaluate(level(), game(all, all), passed)
        assertEquals(
            listOf(LevelAchievement.NO_HINTS, LevelAchievement.EXPERT, LevelAchievement.COLLECTOR,
                LevelAchievement.EXPLORER, LevelAchievement.LONG_WORD, LevelAchievement.LONG_WORD_MASTER,
                LevelAchievement.GIANT),
            first.toList(),
        )
        val other = AchievementRules.evaluate(level(), game(all, all), passed)
        assertEquals(first, other)
        assertEquals(emptySet(), other - first)
    }

    @Test fun availabilityFollowsCurrentDictionaryWithoutRetiredAchievement() {
        fun available(words: List<String>, requiredStars: Int = 1, taskCount: Int = 2) =
            AchievementRules.available(game(words), requiredStars, taskCount)

        // Пустой словарь не даёт ни одного доступного вида, включая устаревший.
        assertEquals(emptySet(), available(emptyList()))
        assertEquals(emptySet(), available(emptyList(), requiredStars = 2, taskCount = 2))
        assertEquals(
            setOf(LevelAchievement.NO_HINTS, LevelAchievement.EXPERT, LevelAchievement.COLLECTOR,
                LevelAchievement.EXPLORER),
            available(words(3)),
        )
        assertFalse(LevelAchievement.STRAIGHT_A in available(words(3), requiredStars = 1, taskCount = 2))
        assertTrue(LevelAchievement.LONG_WORD in available(words(3) + sevenLetterWords.take(1)))
        assertFalse(LevelAchievement.LONG_WORD_MASTER in
            available(words(3) + sevenLetterWords.take(5)))
        assertTrue(LevelAchievement.LONG_WORD_MASTER in
            available(words(3) + sevenLetterWords))
        assertFalse(LevelAchievement.GIANT in available(words(3) + nineLetterWords.take(1)))
        assertTrue(LevelAchievement.GIANT in available(words(3) + nineLetterWords))
    }

    @Test fun productionAvailabilityUsesNamedConstantsOnCurrentCampaignData() {
        val campaign = assertNotNull(TestData.campaign)
        val index = TestData.index
        for (level in campaign.levels) {
            val game = GameState.start(level.word, index)
            val all = game.allWords.map(Alphabet::normalize)
                .filter { it.length >= Alphabet.MIN_WORD_LENGTH }.toSet()
            val longWords = all.count { it.length >= AchievementRules.LONG_WORD_LENGTH }
            val nineLetterWords = all.count { it.length >= AchievementRules.GIANT_LENGTH }
            val available = AchievementRules.available(game, level.requiredStars, level.maxStars)
            assertEquals(all.isNotEmpty(), LevelAchievement.EXPERT in available, "level ${level.number}")
            assertEquals(longWords >= AchievementRules.LONG_WORD_AVAILABLE_COUNT,
                LevelAchievement.LONG_WORD in available, "level ${level.number}")
            assertEquals(longWords >= AchievementRules.LONG_WORD_MASTER_AVAILABLE_COUNT,
                LevelAchievement.LONG_WORD_MASTER in available, "level ${level.number}")
            assertEquals(nineLetterWords >= AchievementRules.GIANT_AVAILABLE_COUNT,
                LevelAchievement.GIANT in available, "level ${level.number}")
            assertFalse(LevelAchievement.STRAIGHT_A in available)
            assertEquals(level.maxStars, level.requiredStars)
        }
    }

    @Test fun evaluationIsPureAndDoesNotTouchStarsFrontierOrHintBudget() {
        val campaign = Campaign(listOf(Stage(1, 1, 2)), listOf(
            CampaignLevel(1, "первый", 1, 1, listOf(CampaignTask.T1("a", 1))),
            CampaignLevel(2, "второй", 1, 2, listOf(CampaignTask.T1("b", 1), CampaignTask.T1("c", 1))),
        ))
        val progress = CampaignProgress(
            levels = mapOf("первый" to CampaignLevelProgress(
                found = listOf("пот"), completedTaskIds = setOf("a"),
                hints = HintState(shownSteps = 2, paidUnits = 1))),
            highestUnlockedLevel = 2,
        )
        val current = CurrentCampaignLevel(campaign.levels[0], game(listOf("пот"), listOf("пот")),
            setOf("a"), HintState(shownSteps = 2, paidUnits = 1))
        val beforeProgress = progress
        val beforeBudget = HintRules.budget(current)
        val beforeStars = CampaignRules.stars(campaign.levels[0], progress)

        val saved = progress.levels.getValue("первый")
        val earned = AchievementRules.evaluate(campaign.levels[0], current.game, saved)
        val again = AchievementRules.evaluate(campaign.levels[0], current.game, saved.copy(achievements = earned))

        assertEquals(beforeProgress, progress)
        assertEquals(beforeBudget, HintRules.budget(current))
        assertEquals(beforeStars, CampaignRules.stars(campaign.levels[0], progress))
        assertTrue(CampaignRules.isUnlocked(campaign, progress, 2))
        assertEquals(earned, again)
        assertEquals(emptySet(), again - earned)
    }
}
