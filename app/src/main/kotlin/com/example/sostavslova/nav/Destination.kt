package com.example.sostavslova.nav

import androidx.annotation.StringRes
import com.example.sostavslova.R

enum class Destination(val route: String, @param:StringRes val label: Int) {
    Game("level/{campaignKey}/{index}", R.string.nav_game),
    Levels("levels", R.string.nav_levels),
    /** route "time" сохранён, чтобы обновление не ломало восстановленную навигацию. */
    Stats("time", R.string.nav_stats),
    Rules("rules", R.string.nav_rules),
    About("about", R.string.nav_about);

    companion object {
        fun level(campaignKey: String, index: Int): String = "level/$campaignKey/$index"
    }
}
