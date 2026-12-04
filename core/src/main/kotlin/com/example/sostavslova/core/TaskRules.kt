package com.example.sostavslova.core

/** Числитель ограничен [target]; [completed] учитывает и ранее полученную звезду. */
data class TaskProgress(val id: String, val current: Int, val target: Int, val completed: Boolean)

/** [state] нужно сохранить и передать следующему вычислению для однократной выдачи звёзд. */
data class TaskEvaluation(
    val state: CurrentCampaignLevel,
    val progress: List<TaskProgress>,
    val newlyCompletedTaskIds: Set<String>,
) {
    val stars: Int get() = state.completedTaskIds.size
}

data class TaskSubmission(
    val result: AnswerResult,
    val evaluation: TaskEvaluation,
    val missingLetter: MissingLetter? = null,
    val probabilistic: Boolean = false,
)

/**
 * Правила заданий для проверенных данных кампании. Игра и сохранённые ID относятся
 * только к текущему уровню; found содержит принятые GameState ответы, а не сырой ввод.
 * Параметры заданий канонические (CampaignValidator), countMinLength — из Campaign.
 */
object TaskRules {
    internal const val MIN_TASK_WORD_LENGTH = 3

    /** Нижняя граница для всех заданий, до проверки условий конкретного задания. */
    fun acceptsWordLength(length: Int): Boolean = length >= MIN_TASK_WORD_LENGTH

    /** Условия зачёта для канонических слов. Фильтры подсказок применяются отдельно. */
    internal fun wordPredicate(task: CampaignTask, countMinLength: Int): (String) -> Boolean = when (task) {
        is CampaignTask.T1 -> { word -> word.length >= countMinLength }
        is CampaignTask.T2 -> { word -> word.length >= countMinLength && word.firstOrNull() == task.letter }
        is CampaignTask.T3 -> task::accepts
        is CampaignTask.T4 -> task.targets.toHashSet()::contains
        is CampaignTask.T5 -> { word -> word.length >= task.minLength && word.endsWith(task.ending) }
        is CampaignTask.T6 -> task.words.toHashSet()::contains
        is CampaignTask.T7 -> { word -> task.letter in word }
        is CampaignTask.T8 -> task::accepts
        is CampaignTask.T9 -> { word -> word.length >= CampaignTask.T9.MIN_LENGTH }
    }

    internal fun distinctInitials(words: Iterable<String>): Set<Char> =
        words.asSequence().filter { it.length >= CampaignTask.T9.MIN_LENGTH }.map { it.first() }.toSet()

    /** Проверка ответа остаётся в GameState; задания используют его итоговое состояние. */
    fun submit(
        current: CurrentCampaignLevel,
        raw: String,
        countMinLength: Int,
        index: WordIndex? = null,
        knownWords: KnownWords? = null,
    ): TaskSubmission {
        val submission = current.game.submit(raw, index, knownWords)
        val evaluation = evaluate(current.copy(game = submission.state), countMinLength)
        return TaskSubmission(
            submission.result,
            if (submission.result == AnswerResult.CORRECT) evaluation
            else evaluation.copy(state = current, newlyCompletedTaskIds = emptySet()),
            submission.missingLetter,
            submission.probabilistic,
        )
    }

    /**
     * Пересчёт по уникальным нормализованным ответам данного уровня, в том числе после
     * восстановления. Ранее выполненные задания сохраняются независимо от found.
     * Звёзды, восстановленные по found при отсутствии сохранённого ID, выдаются один раз.
     */
    fun evaluate(current: CurrentCampaignLevel, countMinLength: Int): TaskEvaluation {
        val found = current.game.found.map(Alphabet::normalize)
            .filter { acceptsWordLength(it.length) }.toSet()
        val progress = current.level.tasks.map { task ->
            val count = if (task is CampaignTask.T9) distinctInitials(found).size
                else found.count(wordPredicate(task, countMinLength))
            val target = when (task) {
                is CampaignTask.T1 -> task.n
                is CampaignTask.T2 -> task.n
                is CampaignTask.T3 -> 1
                is CampaignTask.T4 -> task.targets.size
                is CampaignTask.T5 -> 1
                is CampaignTask.T6 -> task.n
                is CampaignTask.T7 -> task.n
                is CampaignTask.T8 -> task.n
                is CampaignTask.T9 -> task.n
            }
            TaskProgress(
                id = task.id,
                current = count.coerceAtMost(target),
                target = target,
                completed = count >= target || task.id in current.completedTaskIds,
            )
        }
        val completed = current.completedTaskIds + progress.filter { it.completed }.map { it.id }
        return TaskEvaluation(
            state = current.copy(completedTaskIds = completed),
            progress = progress,
            newlyCompletedTaskIds = completed - current.completedTaskIds,
        )
    }
}
