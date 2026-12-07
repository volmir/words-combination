package com.example.sostavslova.core

data class LevelStatsRow(
    val number: Int,
    val word: String,
    val stars: Int,
    val maxStars: Int,
    val requiredStars: Int,
    val found: Int,
    val total: Int,
    val hintsShown: Int,
    val byLength: List<LengthStat>,
    /** Проекция интерфейса: доступные на текущем словаре и ранее полученные активные награды. */
    val achievements: Set<LevelAchievement> = emptySet(),
    val achievementsAvailable: Set<LevelAchievement> = emptySet(),
    val admissibleWordCount: Int? = null,
    val history: HistoricalLevelResult? = null,
) {
    val passed: Boolean get() = stars >= requiredStars

    /** Тот же процент, что в остальных таблицах :core, без отдельной формулы округления. */
    val percent: Int get() = Statistics(byLength).totalPercent
}

data class StageStatsRows(
    val stage: Stage,
    val levels: List<LevelStatsRow>,
)

data class CampaignStatistics(
    val stars: Int,
    val maxStars: Int,
    val passedLevels: Int,
    val totalLevels: Int,
    /** Сумма найденных слов по уровням. Одно слово может входить в итог на нескольких уровнях. */
    val foundWords: Int,
    val totalWords: Int,
    val hintsShown: Int,
    val stages: List<StageStatsRows>,
    val levels: List<LevelStatsRow>,
    val achievementsEarned: Int = 0,
    val achievementsTotal: Int = 0,
    val history: CampaignHistory? = null,
)

/** Слова уровня, найденные один раз при открытии экрана: поиск по словарю не повторяется. */
class CampaignStatisticsBasis internal constructor(
    internal val levels: Map<Int, LevelWords>,
) {
    internal data class LevelWords(
        val number: Int,
        val word: String,
        val allWords: List<String>,
        val achievementAvailability: AchievementRules.LevelAvailability,
    )
}

/**
 * Чистая сборка статистики. [prepare] один раз перебирает словарь для каждого уровня,
 * [assemble] только восстанавливает найденные слова из сохранения через GameState.
 * Ничего не читает с диска/часов и ничего не записывает.
 */
object CampaignStatisticsAssembler {
    fun prepare(campaign: Campaign, index: WordIndex): CampaignStatisticsBasis {
        validate(campaign)
        val levels = campaign.levels.associate { level ->
            val game = GameState.start(level.word, index)
            level.number to CampaignStatisticsBasis.LevelWords(
                level.number, level.word, game.allWords, AchievementRules.levelAvailability(game),
            )
        }
        return CampaignStatisticsBasis(levels)
    }

    fun assemble(
        campaign: Campaign,
        progress: CampaignProgress,
        index: WordIndex,
    ): CampaignStatistics = assemble(campaign, progress, prepare(campaign, index))

    fun assemble(
        campaign: Campaign,
        progress: CampaignProgress,
        basis: CampaignStatisticsBasis,
        history: CampaignHistory? = null,
    ): CampaignStatistics {
        validate(campaign)
        val numbers = campaign.levels.map { it.number }
        require(basis.levels.keys == numbers.toSet()) { "Statistics basis does not match campaign levels" }
        val rows = campaign.levels.map { level ->
            val saved = progress.levels[level.word] ?: CampaignLevelProgress()
            val words = requireNotNull(basis.levels[level.number])
            require(words.word == level.word) { "Statistics basis belongs to another source word" }
            // GameState сам отбрасывает несоставимые/повторные слова и считает длины.
            val game = GameState(level.word, words.allWords).restoreFound(saved.found.map(Alphabet::normalize))
            val statistics = game.statistics()
            LevelStatsRow(
                number = level.number,
                word = level.word,
                stars = CampaignRules.stars(level, progress),
                maxStars = level.maxStars,
                requiredStars = level.requiredStars,
                found = statistics.totalFound,
                total = statistics.totalWords,
                hintsShown = saved.hints.shownSteps,
                byLength = statistics.rows,
                achievements = AchievementRules.active(saved.achievements),
                achievementsAvailable = AchievementRules.visible(
                    words.achievementAvailability.achievements,
                    saved.achievements,
                ),
                admissibleWordCount = words.achievementAvailability.admissibleWordCount,
                history = history?.levels?.get(level.word),
            )
        }
        val summary = CampaignRules.summary(campaign, progress)
        val stages = campaign.stages.map { stage ->
            StageStatsRows(stage, rows.filter { it.number in stage })
        }
        return CampaignStatistics(
            stars = summary.stars,
            maxStars = campaign.maxStars,
            passedLevels = summary.passedLevels,
            totalLevels = campaign.levels.size,
            foundWords = rows.sumOf { it.found },
            totalWords = rows.sumOf { it.total },
            hintsShown = summary.shownHintSteps,
            stages = stages,
            levels = rows,
            achievementsEarned = rows.sumOf { it.achievements.size },
            achievementsTotal = rows.sumOf { it.achievementsAvailable.size },
            history = history,
        )
    }

    private fun validate(campaign: Campaign) {
        require(campaign.levels.isNotEmpty()) { "Campaign must contain levels" }
        require(campaign.levels.map { it.number }.distinct().size == campaign.levels.size) {
            "Duplicate campaign level number"
        }
        require(campaign.stages.map { it.number }.distinct().size == campaign.stages.size) {
            "Duplicate campaign stage number"
        }
        campaign.levels.forEach { level ->
            require(level.maxStars >= level.requiredStars && level.requiredStars > 0) { "Invalid star thresholds" }
            require(campaign.stages.isEmpty() || campaign.stages.count { level.number in it } == 1) {
                "Level ${level.number} must belong to exactly one stage"
            }
        }
    }
}
