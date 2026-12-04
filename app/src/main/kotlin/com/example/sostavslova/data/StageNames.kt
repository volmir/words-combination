package com.example.sostavslova.data

import androidx.annotation.StringRes
import com.example.sostavslova.R

internal object StageNames {
    @StringRes
    fun resource(key: String): Int? = when (key) {
        "stage_warmup" -> R.string.stage_warmup
        "stage_initial" -> R.string.stage_initial
        "stage_long" -> R.string.stage_long
        "stage_riddles" -> R.string.stage_riddles
        "stage_endings" -> R.string.stage_endings
        "stage_master" -> R.string.stage_master
        else -> null
    }
}
