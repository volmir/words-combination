package com.example.sostavslova.core

data class HistoricalLevelResult(
    val taskIds: Set<String>,
    val maxStars: Int?,
    val passed: Boolean,
)

data class CampaignHistory(
    val sourceSha256: String?,
    val levels: Map<String, HistoricalLevelResult>,
    val isMaster: Boolean,
    val finaleReached: Boolean,
) {
    val stars: Int get() = levels.values.sumOf { it.taskIds.size }
    val maxStars: Int? get() = if (levels.values.all { it.maxStars != null }) {
        levels.values.sumOf { requireNotNull(it.maxStars) }
    } else null
    val passedLevels: Int get() = levels.values.count { it.passed }
}

data class CampaignRevision(
    val sha256: String,
    val history: CampaignHistory? = null,
    val finalePendingAtMigration: Boolean = false,
) {
    fun finaleSummary(campaign: Campaign, progress: CampaignProgress): CampaignSummary? {
        if (!finalePendingAtMigration || !progress.finaleReached || progress.finaleShown) return null
        val summary = CampaignRules.summary(campaign, progress)
        val historical = history?.takeIf { it.finaleReached } ?: return summary
        return summary.copy(stars = historical.stars, maxStars = historical.maxStars ?: 0,
            passedLevels = historical.passedLevels, totalLevels = historical.levels.size)
    }
}

data class CampaignRevisionResult(val reconciliation: CampaignReconciliationResult, val revision: CampaignRevision)

/** Источники подбираются по слоту и проверяются до записи хранилищем. */
class CampaignRevisionMigration(private val sources: List<Campaign>) {
    init {
        require(sources.isNotEmpty() && sources.all { it.contentSha256 != null })
    }

    fun reconcile(
        saved: CampaignProgress,
        target: Campaign,
        index: WordIndex,
        previousRevision: CampaignRevision? = null,
    ): CampaignRevisionResult {
        val targetSha = requireNotNull(target.contentSha256)
        val knownRevision = previousRevision?.takeIf { revision -> sources.any { it.contentSha256 == revision.sha256 } }
        val previous = possibleSources(saved, knownRevision)
        val history = historicalResult(saved, previous).withEarlier(knownRevision?.history)
        val filtered = saved.levels.mapValues { (word, progress) ->
            val level = target.levels.firstOrNull { it.word == word } ?: return@mapValues progress
            val stableIds = level.tasks.filter { task ->
                previous.all { source ->
                    val old = source.task(word, task.id)
                    old != null && sameSemantics(old, task, source, target)
                }
            }.map { it.id }.toSet()
            val hints = progress.hints
            val hintTarget = hints.ladder.target
            val hintTask = level.tasks.firstOrNull { it.id == hintTarget?.taskId }
            val staleTarget = hintTask != null && hintTarget != null &&
                (hintTarget.taskType?.let { it != hintTask.type } == true ||
                    !TaskRules.wordPredicate(hintTask, target.countMinLength)(hintTarget.word))
            progress.copy(
                completedTaskIds = progress.completedTaskIds.intersect(stableIds),
                // Снятые ID проверяет обычное согласование. Если ID сохранился,
                // купленные позиции годятся, пока цель удовлетворяет его условию.
                hints = if (staleTarget) hints.copy(ladder = HintLadder()) else hints,
            )
        }
        val reconciled = CampaignProgressReconciler.reconcile(saved.copy(levels = filtered), target, index)
        if (!reconciled.isCompatible) return CampaignRevisionResult(reconciled, CampaignRevision(targetSha))
        val state = reconciled.state
        val newFinale = target.levels.all { it.requiredStars == it.maxStars } &&
            CampaignRules.summary(target, state).isMaster
        val reached = state.finaleReached || newFinale
        return CampaignRevisionResult(
            reconciled.copy(state = state.copy(finaleReached = reached)),
            CampaignRevision(targetSha, history.takeIf { it.stars > 0 || it.finaleReached }, reached && !state.finaleShown),
        )
    }

    private fun possibleSources(saved: CampaignProgress, revision: CampaignRevision?): List<Campaign> {
        val knownSha = revision?.sha256 ?: saved.campaignId
        sources.firstOrNull { it.contentSha256 == knownSha }?.let { return listOf(it) }
        // Старые снимки записывали идентичность слов. Уникальные сохранённые ID
        // позволяют узнать редакцию, только если все остальные ID с ней совместимы.
        return sources.filter { source ->
            saved.levels.all { (word, progress) ->
                progress.completedTaskIds.all { id -> source.task(word, id) != null }
            }
        }.ifEmpty { sources }
    }

    private fun CampaignHistory.withEarlier(earlier: CampaignHistory?): CampaignHistory {
        if (earlier == null) return this
        val merged = levels.mapValues { (word, current) ->
            val old = earlier.levels[word] ?: return@mapValues current
            val taskIds = old.taskIds + current.taskIds
            HistoricalLevelResult(taskIds, current.maxStars?.takeIf { it == old.maxStars && it >= taskIds.size },
                current.passed || old.passed)
        }
        return copy(sourceSha256 = sourceSha256.takeIf { it == earlier.sourceSha256 },
            levels = earlier.levels + merged, isMaster = isMaster || earlier.isMaster,
            finaleReached = finaleReached || earlier.finaleReached)
    }

    private fun historicalResult(saved: CampaignProgress, sources: List<Campaign>): CampaignHistory {
        val words = sources.flatMap { source -> source.levels.map { it.word } }.distinct()
        val levels = words.associateWith { word ->
            val savedIds = saved.levels[word]?.completedTaskIds.orEmpty()
            val candidates = sources.mapNotNull { source -> source.levels.firstOrNull { it.word == word } }
            // Снимок подтверждает, что эта звезда уже заработана. При общей
            // идентичности её условие могло отличаться в разных редакциях.
            val commonIds = savedIds.filter { id -> sources.all { it.task(word, id) != null } }.toSet()
            HistoricalLevelResult(
                taskIds = commonIds,
                maxStars = candidates.map { it.maxStars }.distinct().singleOrNull(),
                passed = candidates.size == sources.size && candidates.all { commonIds.size >= it.requiredStars },
            )
        }
        return CampaignHistory(
            sourceSha256 = sources.singleOrNull()?.contentSha256,
            levels = levels,
            isMaster = levels.values.isNotEmpty() && levels.values.all { it.maxStars == it.taskIds.size },
            finaleReached = saved.finaleReached,
        )
    }

    private fun Campaign.task(word: String, id: String): CampaignTask? =
        levels.firstOrNull { it.word == word }?.tasks?.firstOrNull { it.id == id }

    private fun sameSemantics(old: CampaignTask, new: CampaignTask, source: Campaign, target: Campaign): Boolean =
        CampaignProgressReconciler.sameSemantics(old, new) &&
            ((old.type != TaskType.T1 && old.type != TaskType.T2) || source.countMinLength == target.countMinLength)
}
