package com.example.sostavslova.core

import kotlin.random.Random

data class HintBudget(val initial: Int, val earned: Int, val spent: Int) {
    val remaining: Int get() = (initial + earned - spent).coerceAtLeast(0)
}

enum class HintStatus { SHOWN, BUDGET_EXHAUSTED, NO_TARGET, LADDER_COMPLETE }

/** [state] сохраняется атомарно перед показом [step]; null означает, что нового показа нет. */
data class HintResult(val state: CurrentCampaignLevel, val step: HintStep?, val status: HintStatus)

/** Чистые правила v2 для валидированной кампании и составимых ответов из GameState.start. */
object HintRules {
    internal const val MIN_HINT_WORD_LENGTH = 3
    private val forbiddenTargets = setOf("прелюбодейка", "брудершафт", "праймериз")

    private fun isTargetAllowed(level: CampaignLevel, word: String): Boolean =
        word.length >= MIN_HINT_WORD_LENGTH && word !in forbiddenTargets && word !in level.excludedHintTargets

    internal fun canRestoreTarget(level: CampaignLevel, target: HintTarget, task: CampaignTask?): Boolean {
        if (!isTargetAllowed(level, target.word)) return false
        if (target.taskType == TaskType.T5 && task !is CampaignTask.T5) return false
        if (target.taskType == TaskType.T8 && task !is CampaignTask.T8) return false
        if ((target.taskType == TaskType.T9) != (task is CampaignTask.T9)) return false
        return when (task) {
            is CampaignTask.T3 -> task.accepts(target.word)
            is CampaignTask.T5 -> task.accepts(target.word)
            is CampaignTask.T8 -> task.accepts(target.word)
            else -> true
        }
    }

    // Покрытие закрывает продажу ступеней T9, сохраняя открытую часть лестницы.
    internal fun isT9TargetRetired(
        current: CurrentCampaignLevel,
        target: HintTarget?,
        coveredInitials: Set<Char> = if (target?.taskType == TaskType.T9)
            TaskRules.distinctInitials(normalizedFound(current)) else emptySet(),
    ): Boolean {
        if (target?.taskType != TaskType.T9) return false
        val task = current.level.tasks.singleOrNull { it.id == target.taskId } as? CampaignTask.T9 ?: return false
        return target.word.firstOrNull() in coveredInitials ||
            task.id in current.completedTaskIds || coveredInitials.size >= task.n
    }

    fun budget(current: CurrentCampaignLevel): HintBudget = HintBudget(
        initial = current.level.initialHintBudget,
        earned = current.game.countedFoundCount(HintEconomy.MIN_EARNING_WORD_LENGTH) / HintEconomy.earnEvery,
        spent = current.hints.paidUnits,
    )

    /** Восстановление допустимой лестницы без изменения бюджета, ответов и звёзд. */
    fun restore(current: CurrentCampaignLevel, words: Map<String, HintWordData> = emptyMap()): CurrentCampaignLevel {
        val ladder = current.hints.ladder
        val target = ladder.target ?: return current
        val task = current.level.tasks.firstOrNull { it.id == target.taskId }
        val requiresDictionary = task is CampaignTask.T5 || target.taskType == TaskType.T9
        val inDictionary = !requiresDictionary || target.word in current.game.allWords
        val restored = if (inDictionary && canRestoreTarget(current.level, target, task)) {
            ladder.lettersOnly(task, words[target.word]?.knownPositions.orEmpty())
        } else {
            HintLadder()
        }
        return current.copy(hints = current.hints.copy(ladder = restored))
    }

    /** Чтение при повороте/возврате: не выбирает цель и ничего не списывает. */
    fun currentStep(current: CurrentCampaignLevel): HintStep? =
        restore(current).hints.ladder.takeUnless { it.target?.word in normalizedFound(current) }?.shown?.lastOrNull()

    /**
     * Ровно один явный запрос нового шага. Повторный вызов с возвращённым state —
     * следующий запрос, а не перерисовка. Random используется только для новой цели
     * и её лестницы. Не перебирает общий словарь и не обращается к БД.
     */
    fun next(
        current: CurrentCampaignLevel,
        words: Map<String, HintWordData> = emptyMap(),
        countMinLength: Int = 4,
        random: Random = Random.Default,
        hintedWords: Set<String> = emptySet(),
    ): HintResult {
        val found = normalizedFound(current)
        val restored = restore(current, words)
        var hints = restored.hints
        val coveredInitials = coveredInitials(current, found)
        val oldTarget = hints.ladder.target
        val retired = isT9TargetRetired(current, oldTarget, coveredInitials)
        // Предпочтение игрока проверяется по текущей кампании; недопустимое значение
        // сбрасывается, чтобы следующий выбор был автоматическим.
        val candidates = candidates(current, found, oldTarget?.word?.takeIf { retired })
        val completed = TaskRules.evaluate(current, countMinLength).state.completedTaskIds
        val preferred = hints.preferredTaskId
        if (preferred != null) {
            val task = current.level.tasks.firstOrNull { it.id == preferred }
            val eligible = if (task == null || task.id in completed) emptyList()
            else eligibleWords(task, candidates, countMinLength, coveredInitials)
            if (task == null || task.id in completed || eligible.isEmpty()) {
                hints = hints.copy(preferredTaskId = null)
            }
        }
        if (oldTarget == null || oldTarget.word in found || retired) {
            val target = selectTarget(current.copy(hints = hints), candidates.sorted(), completed, coveredInitials,
                words, countMinLength, random, hintedWords)
            val ladder = if (target == null) HintLadder() else HintLadder.build(
                target,
                current.level.tasks.firstOrNull { it.id == target.taskId },
                words[target.word] ?: HintWordData(),
                random,
            )
            hints = hints.copy(ladder = ladder)
        }
        val state = current.copy(hints = hints)
        val unchangedOnFailure = if (retired) restored else state
        val target = hints.ladder.target ?: return HintResult(unchangedOnFailure, null, HintStatus.NO_TARGET)
        val step = hints.ladder.steps.getOrNull(hints.ladder.nextStepIndex)
            ?: return HintResult(unchangedOnFailure, null, HintStatus.LADDER_COMPLETE)
        val free = HintEconomy.t4FirstStepFree &&
            target.taskType == TaskType.T4 &&
            hints.ladder.nextStepIndex == 0 &&
            step.stage != HintStage.ANSWER
        val cost = if (free) 0 else HintEconomy.stepCost
        if (budget(state).remaining < cost) return HintResult(unchangedOnFailure, null, HintStatus.BUDGET_EXHAUSTED)
        val next = hints.copy(
            ladder = hints.ladder.copy(
                nextStepIndex = hints.ladder.nextStepIndex + 1,
                revealedPositions = hints.ladder.revealedPositions + step.revealedPositions,
                paidSteps = hints.ladder.paidSteps + cost,
            ),
            shownSteps = hints.shownSteps + 1,
            paidUnits = hints.paidUnits + cost,
        )
        return HintResult(current.copy(hints = next), step, HintStatus.SHOWN)
    }

    /** Предварительная цена без записи, расхода и изменения сохранённой лестницы. */
    fun nextCost(current: CurrentCampaignLevel, countMinLength: Int = 4): Int? {
        val preview = next(current, countMinLength = countMinLength, random = Random(0))
        return when (preview.status) {
            HintStatus.SHOWN -> preview.state.hints.paidUnits - current.hints.paidUnits
            HintStatus.BUDGET_EXHAUSTED -> HintEconomy.stepCost
            HintStatus.NO_TARGET, HintStatus.LADDER_COMPLETE -> null
        }
    }

    /**
     * Незавершённые задания, для которых ещё есть ненайденные подходящие слова.
     * Только чтение: порядок уровня сохраняется, цель и счётчики не меняются.
     */
    fun taskOptions(current: CurrentCampaignLevel, countMinLength: Int = 4): List<CampaignTask> {
        val found = normalizedFound(current)
        val coveredInitials = coveredInitials(current, found)
        val target = current.hints.ladder.target
        val retiredWord = target?.word?.takeIf { isT9TargetRetired(current, target, coveredInitials) }
        val candidates = candidates(current, found, retiredWord)
        val completed = TaskRules.evaluate(current, countMinLength).state.completedTaskIds
        return current.level.tasks.filter { task ->
            task.id !in completed && eligibleWords(task, candidates, countMinLength, coveredInitials).isNotEmpty()
        }
    }

    /** Выбор задания для подсказки. Возвращает состояние с обновлённым предпочтением. */
    fun selectTask(
        current: CurrentCampaignLevel,
        taskId: String? = null,
        countMinLength: Int = 4,
    ): CurrentCampaignLevel {
        val hints = restore(current).hints
        val target = hints.ladder.target
        val retired = isT9TargetRetired(current, target)
        val targetFound = target?.word in normalizedFound(current)
        if (hints.ladder.paidSteps > 0 && target != null && !targetFound && !retired) return current
        val valid = taskId == null || taskOptions(current, countMinLength).any { it.id == taskId }
        val newPreferred = if (valid) taskId else null
        val changed = newPreferred != hints.preferredTaskId
        // Для закрытой цели T9 сохраняем показанный шаблон до успешной покупки.
        val newLadder = if (changed && !retired) HintLadder() else hints.ladder
        return current.copy(hints = hints.copy(preferredTaskId = newPreferred, ladder = newLadder))
    }

    private fun selectTarget(
        current: CurrentCampaignLevel,
        candidates: List<String>,
        completed: Set<String>,
        coveredInitials: Set<Char>,
        words: Map<String, HintWordData>,
        countMinLength: Int,
        random: Random,
        hintedWords: Set<String>,
    ): HintTarget? {
        if (candidates.isEmpty()) return null
        val unfinished = current.level.tasks.filter { it.id !in completed }
        // Предпочтение игрока имеет приоритет над автоматическим порядком.
        val preferredId = current.hints.preferredTaskId
        if (preferredId != null) {
            val task = unfinished.firstOrNull { it.id == preferredId }
            if (task != null) {
                val eligible = eligibleWords(task, candidates, countMinLength, coveredInitials)
                val word = selectWord(task, eligible, words, random, hintedWords)
                if (word != null) {
                    val letter = when (task) {
                        is CampaignTask.T2 -> task.letter
                        is CampaignTask.T7 -> task.letter
                        else -> null
                    }
                    return HintTarget(word, task.id, task.type, letter)
                }
            }
        }
        val t4s = unfinished.filterIsInstance<CampaignTask.T4>()
        val others = unfinished.filterNot { it is CampaignTask.T4 }
        val sortedOthers = others.sortedWith(
            compareBy<CampaignTask>(
                { eligibleWords(it, candidates, countMinLength, coveredInitials).size },
                { current.level.tasks.indexOf(it) },
            )
        )
        val ordered = t4s + sortedOthers
        for (task in ordered) {
            val eligible = eligibleWords(task, candidates, countMinLength, coveredInitials)
            val word = selectWord(task, eligible, words, random, hintedWords) ?: continue
            val letter = when (task) {
                is CampaignTask.T2 -> task.letter
                is CampaignTask.T7 -> task.letter
                else -> null
            }
            return HintTarget(word, task.id, task.type, letter)
        }
        val fallback = if (unfinished.any { it is CampaignTask.T9 }) {
            candidates.filter { it.first() !in coveredInitials }
        } else candidates
        return choose(fallback, words, random, hintedWords)?.let { HintTarget(it) }
    }

    private fun eligibleWords(
        task: CampaignTask,
        candidates: List<String>,
        countMinLength: Int,
        coveredInitials: Set<Char>,
    ): List<String> {
        val accepts = TaskRules.wordPredicate(task, countMinLength)
        return candidates.filter { accepts(it) && (task !is CampaignTask.T9 || it.first() !in coveredInitials) }
    }

    private fun coveredInitials(current: CurrentCampaignLevel, found: Set<String>): Set<Char> =
        if (current.level.tasks.any { it is CampaignTask.T9 }) TaskRules.distinctInitials(found) else emptySet()

    private fun selectWord(
        task: CampaignTask,
        eligible: List<String>,
        words: Map<String, HintWordData>,
        random: Random,
        hintedWords: Set<String>,
    ): String? {
        if (task is CampaignTask.T4) return eligible.randomOrNull(random)
        val preferredMinLength = if (task is CampaignTask.T6 && task.category == "animals") 4 else 0
        return choose(eligible, words, random, hintedWords, preferredMinLength)
    }

    private fun choose(
        candidates: List<String>,
        words: Map<String, HintWordData>,
        random: Random,
        hintedWords: Set<String>,
        preferredMinLength: Int = 0,
    ): String? {
        if (candidates.isEmpty()) return null
        val quality = compareBy<String>(
            { if (it in hintedWords) 1 else 0 },
            { if (it.length < preferredMinLength) 1 else 0 },
            { if (words[it]?.familiar != false) 0 else 1 },
            { word ->
                val nearest = word.length.coerceIn(HintEconomy.TARGET_MIN_LENGTH, HintEconomy.TARGET_MAX_LENGTH)
                kotlin.math.abs(word.length - nearest)
            },
        )
        val best = candidates.minWith(quality)
        val equal = candidates.filter { quality.compare(it, best) == 0 }
        return equal.random(random)
    }

    private fun normalizedFound(current: CurrentCampaignLevel): Set<String> =
        current.game.found.map(Alphabet::normalize).toSet()

    // allWords уже проверены WordIndex при открытии уровня.
    private fun candidates(current: CurrentCampaignLevel, found: Set<String>, retiredWord: String?): List<String> =
        current.game.allWords.filter { it !in found && it != retiredWord && isTargetAllowed(current.level, it) }.distinct()
}
