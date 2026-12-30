package com.example.sostavslova.core

/** Данные v2. JSON декодируется и проверяется на границе :app; v1 в Levels.kt независима. */
data class Campaign(
    val stages: List<Stage>,
    val levels: List<CampaignLevel>,
    val version: Int = 2,
    val countMinLength: Int = 4,
    /**
     * SHA-256 байтов установленного campaign.json: контрольная сумма файла.
     * Идентификатор сохранений — [CampaignIdentity] по словам уровней, не это поле.
     */
    val contentSha256: String? = null,
) {
    val maxStars: Int get() = levels.sumOf { it.maxStars }
}

/**
 * Визуальный раздел карты. [number] — ID группы, границы включительны.
 * Декодер заполняет [titleKey]; старые фикстуры ядра могут его опустить.
 */
data class Stage(val number: Int, val firstLevel: Int, val lastLevel: Int, val titleKey: String? = null) {
    operator fun contains(levelNumber: Int): Boolean = levelNumber in firstLevel..lastLevel
}

/** [word] — стабильный ключ сохранений; порядок [tasks] определяет порядок показа. */
data class CampaignLevel(
    val number: Int,
    val word: String,
    val stage: Int?,
    val requiredStars: Int,
    val tasks: List<CampaignTask>,
    /** Локальный запрет фиксированных целей и подсказок. Обычный ввод и зачёт заданий независимы. */
    val excludedHintTargets: List<String> = emptyList(),
    /** Значение по умолчанию сохраняет поведение старых фикстур. Новые пакеты задают его явно. */
    val initialHintBudget: Int = HintEconomy.legacyInitialBudget(stage),
) {
    /** M выводится из заданий и не может разойтись с их числом. */
    val maxStars: Int get() = tasks.size
}

enum class TaskType { T1, T2, T3, T4, T5, T6, T7, T8, T9 }

/** Тип выводится из класса параметров: несоответствие типа и параметров невозможно. */
sealed interface CampaignTask {
    val id: String
    val type: TaskType

    data class T1(override val id: String, val n: Int) : CampaignTask {
        override val type: TaskType get() = TaskType.T1
    }
    data class T2(override val id: String, val letter: Char, val n: Int) : CampaignTask {
        override val type: TaskType get() = TaskType.T2
    }
    /** Канонический ответ minLength+ вне [excludedWords]; [hintTarget] — служебная цель. */
    data class T3(
        override val id: String,
        val minLength: Int,
        val hintTarget: String,
        val excludedWords: List<String> = emptyList(),
    ) : CampaignTask {
        override val type: TaskType get() = TaskType.T3

        fun accepts(word: String): Boolean = word.length >= minLength && word !in excludedWords
    }
    /** Все фиксированные цели вместе составляют одно задание и одну звезду. */
    data class T4(override val id: String, val targets: List<String>) : CampaignTask {
        override val type: TaskType get() = TaskType.T4
    }
    data class T5(
        override val id: String,
        val ending: String,
        val minLength: Int,
        val n: Int = DEFAULT_COUNT,
        val excludedWords: List<String> = emptyList(),
    ) : CampaignTask {
        override val type: TaskType get() = TaskType.T5

        internal fun accepts(word: String): Boolean =
            word.length >= minLength && word.endsWith(ending) && word !in excludedWords

        companion object {
            const val DEFAULT_COUNT = 1
        }
    }
    /** category — ключ, а не подпись; words — полный локальный набор без зависимости от БД. */
    data class T6(override val id: String, val category: String, val n: Int, val words: List<String>) : CampaignTask {
        override val type: TaskType get() = TaskType.T6
    }
    data class T7(override val id: String, val letter: Char, val n: Int) : CampaignTask {
        override val type: TaskType get() = TaskType.T7
    }

    /** Количество уникальных слов длиной от [minLength]. */
    data class T8(override val id: String, val n: Int, val minLength: Int = DEFAULT_MIN_LENGTH) : CampaignTask {
        override val type: TaskType get() = TaskType.T8

        fun accepts(word: String): Boolean = word.length >= minLength

        companion object {
            const val DEFAULT_MIN_LENGTH = 5
            const val MAX_MIN_LENGTH = 6
        }
    }

    /** Количество разных первых букв в найденных словах от трёх букв. */
    data class T9(override val id: String, val n: Int) : CampaignTask {
        override val type: TaskType get() = TaskType.T9

        companion object {
            const val MIN_LENGTH = 3
        }
    }
}

/** Данные открытого уровня; без вычисления звёзд, доступа или политики подсказок. */
data class CurrentCampaignLevel(
    val level: CampaignLevel,
    val game: GameState,
    val completedTaskIds: Set<String> = emptySet(),
    val hints: HintState = HintState(),
)
