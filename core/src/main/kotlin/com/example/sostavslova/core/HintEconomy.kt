package com.example.sostavslova.core

/** Единые параметры экономики подсказок v2. */
object HintEconomy {
    const val TARGET_MIN_LENGTH: Int = 6
    const val TARGET_MAX_LENGTH: Int = 8
    internal const val MIN_EARNING_WORD_LENGTH = 3
    const val earnEvery: Int = 4
    const val stepCost: Int = 1
    const val t4FirstStepFree: Boolean = true

    /** Только для чтения старых пакетов и создания исторических фикстур. */
    fun legacyInitialBudget(stage: Int?): Int = when (stage) {
        1, 2 -> 5
        3, 4 -> 4
        5, 6 -> 3
        else -> 3
    }
}
