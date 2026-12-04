package com.example.sostavslova.core

/** Сохранение одного уровня; ключ в [CampaignProgress.levels] — CampaignLevel.word. */
data class CampaignLevelProgress(
    val found: List<String> = emptyList(),
    val completedTaskIds: Set<String> = emptySet(),
    val hints: HintState = HintState(),
    val solvedRiddleTargets: Set<String> = emptySet(),
    /** Достижения уровня не отнимаются; новые поля совместимы со старыми сохранениями. */
    val achievements: Set<LevelAchievement> = emptySet(),
    /** Устойчивый признак: хотя бы одна ступень подсказки уже была показана. */
    val hintsUsed: Boolean = false,
    /** Номер для переноса только достижений при замене слова; ответы адресуются словом. */
    val achievementLevelNumber: Int? = null,
    /** Устойчивая история покупок. null — снимок до появления этого поля. */
    val paidHintsUsed: Boolean? = null,
) {
    /** В старом снимке любой след подсказки мог остаться после сброса её счётчика. */
    val hasPaidHints: Boolean
        get() = hints.paidUnits > 0 || (paidHintsUsed ?: (hintsUsed || hints.shownSteps > 0))
}

/**
 * Сохраняемый снимок v2. Граница доступа и оба признака финала не выводятся заново
 * из звёзд. Клиент атомарно сохраняет возвращённый снимок и использует его дальше.
 */
data class CampaignProgress(
    val levels: Map<String, CampaignLevelProgress> = emptyMap(),
    val highestUnlockedLevel: Int = 1,
    val finaleReached: Boolean = false,
    val finaleShown: Boolean = false,
    val lastVisitedLevel: Int? = null,
    val seenExplanations: Set<TaskType> = emptySet(),
    /** Идентичность набора слов ([CampaignIdentity]); null — сохранение до появления ID. */
    val campaignId: String? = null,
    /** Диагностическая метка явного сброса при несовместимой кампании; UI её не показывает. */
    val resetReason: String? = null,
    /** Нормализованные цели, для которых уже показана хотя бы одна ступень. */
    val hintedWords: Set<String> = emptySet(),
)

data class CampaignSummary(
    val stars: Int,
    val maxStars: Int,
    val passedLevels: Int,
    val totalLevels: Int,
    val foundWords: Int,
    val shownHintSteps: Int = 0,
    val paidHintUnits: Int = 0,
) {
    /** Статус за полный комплект звёзд. При R=M он достигается вместе с первым финалом. */
    val isMaster: Boolean get() = maxStars > 0 && stars == maxStars
}

data class FinalePresentation(val state: CampaignProgress, val showDialog: Boolean)

enum class LevelThresholdKind {
    ALL_FOR_NEXT,
    PARTIAL_FOR_NEXT,
    ALL_FOR_FINAL,
    PARTIAL_FOR_FINAL,
}

/**
 * Правила для валидированной непустой кампании с номерами 1..N и её сохранений.
 * Номера в API начинаются с 1. Словарь нужен только при открытии конкретной игры;
 * доступ, выбор «Продолжить» и итоги не перебирают словарь.
 */
object CampaignRules {
    fun stars(level: CampaignLevel, progress: CampaignProgress): Int {
        val completed = progress.levels[level.word]?.completedTaskIds.orEmpty()
        return level.tasks.count { it.id in completed }
    }

    /** Прохождение по любым R заданиям отдельно от полного набора M и доступа. */
    fun isPassed(level: CampaignLevel, progress: CampaignProgress): Boolean =
        stars(level, progress) >= level.requiredStars

    fun isUnlocked(campaign: Campaign, progress: CampaignProgress, levelNumber: Int): Boolean =
        levelNumber in 1..campaign.levels.size && levelNumber <= progress.highestUnlockedLevel

    /** Одна проверка для карточки и прямого маршрута; закрытая/неизвестная игра не создаётся. */
    fun openLevel(
        campaign: Campaign,
        progress: CampaignProgress,
        levelNumber: Int,
        index: WordIndex,
    ): CurrentCampaignLevel? {
        if (!isUnlocked(campaign, progress, levelNumber)) return null
        val level = campaign.levels[levelNumber - 1]
        val saved = progress.levels[level.word] ?: CampaignLevelProgress()
        val game = GameState.start(level.word, index, normalizedFound(saved.found))
        return HintRules.restore(CurrentCampaignLevel(level, game, saved.completedTaskIds.intersect(taskIds(level)), saved.hints))
    }

    /**
     * После TaskRules.submit/evaluate (и восстановления игры) объединяет ответы и
     * звёзды с сохранением. Повторное или неполное состояние не отнимает прогресс.
     * Закрытый маршрут и состояние чужого слова отвергаются также на записи.
     */
    fun recordLevel(
        campaign: Campaign,
        progress: CampaignProgress,
        current: CurrentCampaignLevel,
    ): CampaignProgress {
        val level = current.level
        require(isUnlocked(campaign, progress, level.number)) { "Level is locked or unknown" }
        val expected = campaign.levels[level.number - 1]
        require(level.copy(stage = expected.stage) == expected) { "Level does not belong to campaign" }
        require(current.game.word == level.word) { "Game belongs to another source word" }
        val saved = progress.levels[level.word] ?: CampaignLevelProgress()
        val merged = current.copy(
            game = current.game.copy(found = normalizedFound(saved.found + current.game.found)),
            completedTaskIds = (saved.completedTaskIds + current.completedTaskIds).intersect(taskIds(level)),
        )
        val evaluated = TaskRules.evaluate(merged, campaign.countMinLength).state
        val passed = evaluated.completedTaskIds.size >= level.requiredStars
        val last = level.number == campaign.levels.size
        // Только прохождение текущей границы открывает ровно один следующий уровень.
        val frontier = if (passed && !last && level.number == progress.highestUnlockedLevel) {
            level.number + 1
        } else {
            progress.highestUnlockedLevel
        }
        // Неполный/старый снимок игры не возвращает уже потраченный бюджет.
        val hints = if (evaluated.hints.shownSteps > saved.hints.shownSteps ||
            (evaluated.hints.shownSteps == saved.hints.shownSteps &&
                (evaluated.hints.ladder.target != null || saved.hints.ladder.target?.word in evaluated.game.found ||
                    evaluated.hints.preferredTaskId != saved.hints.preferredTaskId ||
                    evaluated.hints.ladder.paidSteps != saved.hints.ladder.paidSteps))
        ) evaluated.hints else saved.hints
        val recorded = progress.copy(
            levels = progress.levels + (level.word to CampaignLevelProgress(
                found = evaluated.game.found,
                completedTaskIds = evaluated.completedTaskIds,
                solvedRiddleTargets = level.tasks.filterIsInstance<CampaignTask.T4>()
                    .flatMap { it.targets }.filter { it in evaluated.game.found }.toSet(),
                hints = hints,
                // Признак выставляется в той же записи, что и первый показанный шаг,
                // и не сбрасывается при смене лестницы, находке цели или пополнении запаса.
                hintsUsed = saved.hintsUsed || saved.hints.shownSteps > 0 || saved.hints.paidUnits > 0 ||
                    evaluated.hints.shownSteps > 0 || evaluated.hints.paidUnits > 0,
                // Только покупка увеличивает paidUnits. Сохраняем её вместе с бюджетом.
                paidHintsUsed = saved.hasPaidHints || hints.paidUnits > saved.hints.paidUnits,
                achievements = saved.achievements,
                achievementLevelNumber = level.number.takeIf { saved.achievements.isNotEmpty() },
            )),
            hintedWords = progress.hintedWords + listOfNotNull(
                evaluated.hints.ladder.target?.word
                    ?.takeIf { evaluated.hints.ladder.nextStepIndex > 0 }
                    ?.let(Alphabet::normalize),
            ),
            highestUnlockedLevel = frontier,
        )
        if (recorded.finaleReached || !passed) return recorded
        // Сохранённая граница доступа может опережать выполнение заданий.
        // В кампании R=M последнюю недостающую звезду можно добрать и раньше последнего уровня.
        val reachedFinale = if (campaign.levels.all { it.requiredStars == it.maxStars }) {
            campaign.levels.all { isPassed(it, recorded) }
        } else {
            last
        }
        return if (reachedFinale) recorded.copy(finaleReached = true) else recorded
    }

    /**
     * Граница по новому порядку кампании: только непрерывно пройденные уровни.
     * Используется миграцией, чтобы старые флаги/номера не открывали чужие уровни.
     */
    fun frontier(campaign: Campaign, progress: CampaignProgress): Int {
        var frontier = 1
        while (frontier < campaign.levels.size && isPassed(campaign.levels[frontier - 1], progress)) {
            frontier++
        }
        return frontier
    }

    /** До финала пропускает пройденные по R, после финала ищет недобор до M. */
    fun continueLevel(campaign: Campaign, progress: CampaignProgress): CampaignLevel {
        val open = campaign.levels.filter { isUnlocked(campaign, progress, it.number) }
        return open.firstOrNull { level ->
            val target = if (progress.finaleReached) level.maxStars else level.requiredStars
            stars(level, progress) < target
        } ?: open.last()
    }

    /**
     * Сохранить state при получении showDialog=true, затем показать диалог.
     * Повторное открытие, добор и пересчёт сами по себе не потребляют показ.
     */
    fun consumeFinaleDialog(progress: CampaignProgress): FinalePresentation {
        val show = progress.finaleReached && !progress.finaleShown
        return FinalePresentation(if (show) progress.copy(finaleShown = true) else progress, show)
    }

    /** Только текущие слова уровней и их ID; одинаковый ответ на двух уровнях считается дважды. */
    fun summary(campaign: Campaign, progress: CampaignProgress): CampaignSummary = CampaignSummary(
        stars = campaign.levels.sumOf { stars(it, progress) },
        maxStars = campaign.maxStars,
        passedLevels = campaign.levels.count { isPassed(it, progress) },
        totalLevels = campaign.levels.size,
        foundWords = campaign.levels.sumOf { normalizedFound(progress.levels[it.word]?.found.orEmpty()).size },
        shownHintSteps = campaign.levels.sumOf { progress.levels[it.word]?.hints?.shownSteps ?: 0 },
        paidHintUnits = campaign.levels.sumOf { progress.levels[it.word]?.hints?.paidUnits ?: 0 },
    )

    /** Первый уровень, на котором часть заданий можно пропустить (R < M), или null. */
    fun firstOptionalTaskLevel(campaign: Campaign): Int? =
        campaign.levels.firstOrNull { it.requiredStars < it.maxStars }?.number

    /** Выбор формулировки порога открытия следующего уровня или финала игры. */
    fun thresholdKind(requiredStars: Int, maxStars: Int, isFinal: Boolean): LevelThresholdKind = when {
        isFinal && requiredStars >= maxStars -> LevelThresholdKind.ALL_FOR_FINAL
        isFinal -> LevelThresholdKind.PARTIAL_FOR_FINAL
        requiredStars >= maxStars -> LevelThresholdKind.ALL_FOR_NEXT
        else -> LevelThresholdKind.PARTIAL_FOR_NEXT
    }

    fun thresholdKind(level: CampaignLevel, totalLevels: Int): LevelThresholdKind =
        thresholdKind(level.requiredStars, level.maxStars, level.number == totalLevels)

    /** Вызывать только по явному пользовательскому сбросу, заменяя всё сохранение кампании. */
    fun reset(): CampaignProgress = CampaignProgress()

    private fun taskIds(level: CampaignLevel): Set<String> = level.tasks.map { it.id }.toSet()

    private fun normalizedFound(found: List<String>): List<String> = found.map(Alphabet::normalize).distinct()
}
