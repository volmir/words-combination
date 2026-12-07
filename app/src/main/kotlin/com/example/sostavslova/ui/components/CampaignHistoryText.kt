package com.example.sostavslova.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.example.sostavslova.R
import com.example.sostavslova.core.CampaignHistory
import com.example.sostavslova.core.CampaignSummary
import com.example.sostavslova.core.HistoricalLevelResult
import com.example.sostavslova.core.RussianPlural

@Composable
internal fun CampaignHistoryText(history: CampaignHistory, modifier: Modifier = Modifier) {
    Text(historicalStars(history.stars, history.maxStars), modifier, style = MaterialTheme.typography.bodyMedium)
    Text(stringResource(R.string.campaign_history_levels, history.passedLevels, history.levels.size),
        style = MaterialTheme.typography.bodyMedium)
    if (history.isMaster) Text(stringResource(R.string.campaign_history_master), style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun LevelHistoryText(history: HistoricalLevelResult?, modifier: Modifier = Modifier) {
    if (history == null || history.taskIds.isEmpty()) return
    val stars = historicalStars(history.taskIds.size, history.maxStars)
    Text(if (history.passed) stringResource(R.string.campaign_history_level_passed, stars) else stars,
        modifier, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun historicalStars(stars: Int, maxStars: Int?): String = if (maxStars == null) {
    stringResource(R.string.campaign_history_stars_count, stars)
} else stringResource(R.string.campaign_history_stars, stars, maxStars)

@Composable
internal fun CampaignFinaleStatistics(summary: CampaignSummary, earnedAchievements: Int) {
    if (summary.maxStars > 0) {
        Text(stringResource(R.string.game_finale_stars, summary.stars, summary.maxStars), style = MaterialTheme.typography.bodyLarge)
    }
    Text(stringResource(R.string.game_finale_words, summary.foundWords, RussianPlural.words(summary.foundWords)),
        style = MaterialTheme.typography.bodyLarge)
    Text(stringResource(R.string.game_finale_hints, summary.shownHintSteps), style = MaterialTheme.typography.bodyLarge)
    Text(stringResource(R.string.game_finale_achievements, earnedAchievements), style = MaterialTheme.typography.bodyLarge)
}
