package com.example.sostavslova.core

/** Фиксированный порядок показа активных достижений уровня. */
enum class LevelAchievement {
    NO_HINTS,
    EXPERT,
    COLLECTOR,
    EXPLORER,
    LONG_WORD,
    LONG_WORD_MASTER,
    GIANT,

    /**
     * Устаревший идентификатор «Отличника». Оставлен только для безопасного чтения
     * старых сохранений и стабильного порядка сериализации: не выдаётся, не
     * отображается и не входит в активные счётчики.
     */
    STRAIGHT_A;

    val isActive: Boolean get() = this != STRAIGHT_A

    companion object {
        /** Активные виды в порядке показа; исторические записи сюда не попадают. */
        val active: List<LevelAchievement> = entries.filter { it.isActive }
    }
}

/**
 * Достижения уровня: только чтение ответов, звёзд и подсказок. Все пороги вынесены
 * сюда, чтобы их можно было изменить после плейтеста без правки правил.
 */
object AchievementRules {
    private const val MIN_SHARE_WORD_LENGTH = 3
    const val EXPERT_NUMERATOR = 1
    const val EXPERT_DENOMINATOR = 8
    const val COLLECTOR_NUMERATOR = 1
    const val COLLECTOR_DENOMINATOR = 5
    const val EXPLORER_NUMERATOR = 1
    const val EXPLORER_DENOMINATOR = 3

    private val shares = mapOf(
        LevelAchievement.EXPERT to (EXPERT_NUMERATOR to EXPERT_DENOMINATOR),
        LevelAchievement.COLLECTOR to (COLLECTOR_NUMERATOR to COLLECTOR_DENOMINATOR),
        LevelAchievement.EXPLORER to (EXPLORER_NUMERATOR to EXPLORER_DENOMINATOR),
    )

    const val LONG_WORD_LENGTH = 7

    /** Получение «Длинного слова»: достаточно одного слова от [LONG_WORD_LENGTH]. */
    const val LONG_WORD_COUNT = 1

    /** Доступность «Длинного слова» на уровне. */
    const val LONG_WORD_AVAILABLE_COUNT = 1

    /** Получение «Мастера длинных слов»: нужно найти три слова от [LONG_WORD_LENGTH]. */
    const val LONG_WORD_MASTER_COUNT = 3

    /** Доступность «Мастера длинных слов»: на уровне должно быть не меньше шести кандидатов. */
    const val LONG_WORD_MASTER_AVAILABLE_COUNT = 6

    const val GIANT_LENGTH = 9

    /** Получение «Гиганта мысли»: достаточно одного слова от [GIANT_LENGTH]. */
    const val GIANT_COUNT = 1

    /** Доступность «Гиганта мысли»: на уровне должно быть не меньше двух кандидатов. */
    const val GIANT_AVAILABLE_COUNT = 2

    /**
     * Целочисленный порог доли: `ceil(total * numerator / denominator)`.
     * Промежуточное произведение считается через [Long]. Пустой набор не имеет цели,
     * поэтому при `total == 0` возвращается `null`.
     *
     * Неверные аргументы — отрицательный `total`/`numerator`, нулевой или
     * отрицательный `denominator`, `numerator > denominator` — дают
     * [IllegalArgumentException], а не тихое искажение правила.
     */
    fun shareThreshold(total: Int, numerator: Int, denominator: Int): Int? {
        require(total >= 0) { "total must be non-negative" }
        require(numerator >= 0) { "numerator must be non-negative" }
        require(denominator > 0) { "denominator must be positive" }
        require(numerator <= denominator) { "numerator must not exceed denominator" }
        if (total == 0) return null
        val threshold = (total.toLong() * numerator + denominator - 1) / denominator
        return threshold.toInt()
    }

    /** Порог долевого достижения; для остальных видов числовой доли нет. */
    fun shareThreshold(achievement: LevelAchievement, admissibleWordCount: Int): Int? =
        shares[achievement]?.let { (numerator, denominator) ->
            shareThreshold(admissibleWordCount, numerator, denominator)
        }

    data class ShareGoal(val achievement: LevelAchievement, val remainingWords: Int)

    /** Ближайшая доступная ступень, для которой ещё нужно найти слова. */
    fun nextShareGoal(game: GameState, earned: Set<LevelAchievement>): ShareGoal? {
        val achievement = shares.keys.firstOrNull { it !in earned } ?: return null
        val all = admissibleWords(game)
        val threshold = shareThreshold(achievement, all.size) ?: return null
        val remaining = (threshold - admissibleFound(game, all).size).coerceAtLeast(0)
        // Если порог уже достигнут, ждём сохранения награды перед переходом к следующей ступени.
        return if (remaining > 0) ShareGoal(achievement, remaining) else null
    }

    /**
     * Множество активных достижений, которые уровень имеет после ответа. Ранее полученные
     * активные награды из [progress] сохраняются независимо от текущих условий; новые
     * выдаются только если вид доступен на уровне и выполнено условие. Устаревшая запись
     * STRAIGHT_A не выдаётся и в результат не входит.
     */
    fun evaluate(
        level: CampaignLevel,
        game: GameState,
        progress: CampaignLevelProgress,
    ): Set<LevelAchievement> {
        val all = admissibleWords(game)
        val found = admissibleFound(game, all)
        val total = all.size
        val available = availability(all)
        val stars = level.tasks.count { it.id in progress.completedTaskIds }
        val earned = mutableSetOf<LevelAchievement>()
        if (LevelAchievement.NO_HINTS in available &&
            stars >= level.requiredStars && !progress.hasPaidHints) earned += LevelAchievement.NO_HINTS
        for ((achievement, share) in shares) {
            if (achievement in available && meetsShare(found.size, total, share.first, share.second)) {
                earned += achievement
            }
        }
        val longWords = found.count { it.length >= LONG_WORD_LENGTH }
        if (LevelAchievement.LONG_WORD in available && longWords >= LONG_WORD_COUNT) earned += LevelAchievement.LONG_WORD
        if (LevelAchievement.LONG_WORD_MASTER in available &&
            longWords >= LONG_WORD_MASTER_COUNT) earned += LevelAchievement.LONG_WORD_MASTER
        if (LevelAchievement.GIANT in available &&
            found.count { it.length >= GIANT_LENGTH } >= GIANT_COUNT) earned += LevelAchievement.GIANT
        return LevelAchievement.active.filterTo(LinkedHashSet()) { it in earned || it in progress.achievements }
    }

    /** Достижения, достижимые на уровне по текущему словарю; устаревшие виды недоступны. */
    fun available(game: GameState, requiredStars: Int, maxStars: Int): Set<LevelAchievement> =
        levelAvailability(game).achievements

    data class LevelAvailability(val admissibleWordCount: Int, val achievements: Set<LevelAchievement>)

    fun levelAvailability(game: GameState): LevelAvailability {
        val all = admissibleWords(game)
        return LevelAvailability(all.size, availability(all))
    }

    private fun availability(all: Set<String>): Set<LevelAchievement> {
        val result = mutableSetOf<LevelAchievement>()
        if (all.isNotEmpty()) {
            result += LevelAchievement.NO_HINTS
            result += shares.keys
        }
        val longWords = all.count { it.length >= LONG_WORD_LENGTH }
        if (longWords >= LONG_WORD_AVAILABLE_COUNT) result += LevelAchievement.LONG_WORD
        if (longWords >= LONG_WORD_MASTER_AVAILABLE_COUNT) result += LevelAchievement.LONG_WORD_MASTER
        if (all.count { it.length >= GIANT_LENGTH } >= GIANT_AVAILABLE_COUNT) result += LevelAchievement.GIANT
        return LevelAchievement.active.filterTo(LinkedHashSet()) { it in result }
    }

    /**
     * Единое правило активной проекции для сохранённых и вычисленных наград:
     * устаревшие записи не отображаются и не участвуют в счётчиках.
     */
    fun active(achievements: Iterable<LevelAchievement>): Set<LevelAchievement> {
        val values = achievements.toSet()
        return LevelAchievement.active.filterTo(LinkedHashSet()) { it in values }
    }

    /**
     * Общая проекция интерфейса: доступные на уровне и фактически полученные активные
     * награды. Недоступные неполученные виды не показываются; исторический STRAIGHT_A
     * исключается даже при наличии сохранённой записи.
     */
    fun visible(
        availableAchievements: Iterable<LevelAchievement>,
        earnedAchievements: Iterable<LevelAchievement>,
    ): Set<LevelAchievement> {
        val visible = availableAchievements.toSet() + earnedAchievements.toSet()
        return LevelAchievement.active.filterTo(LinkedHashSet()) { it in visible }
    }

    /**
     * Слияние для записи: новые активные награды плюс прежние устаревшие записи.
     * Исторический STRAIGHT_A сохраняется для совместимости, но повторно не выдаётся.
     */
    fun stored(previous: Set<LevelAchievement>, evaluated: Set<LevelAchievement>): Set<LevelAchievement> =
        LevelAchievement.entries.filterTo(LinkedHashSet()) {
            it in evaluated || (!it.isActive && it in previous)
        }

    /** found >= ceil(total * numerator / denominator); пустой набор целей не даёт. */
    internal fun meetsShare(found: Int, total: Int, numerator: Int, denominator: Int): Boolean {
        if (found < 0) return false
        val threshold = shareThreshold(total, numerator, denominator) ?: return false
        return found >= threshold
    }

    private fun admissibleWords(game: GameState): Set<String> = game.allWords
        .map(Alphabet::normalize).filter { it.length >= MIN_SHARE_WORD_LENGTH }.toSet()

    private fun admissibleFound(game: GameState, all: Set<String>): Set<String> =
        game.found.map(Alphabet::normalize).toSet().intersect(all)
}
