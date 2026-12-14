package com.example.sostavslova.ui.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.sostavslova.R
import com.example.sostavslova.core.CampaignStatistics
import com.example.sostavslova.ui.components.CampaignHistoryText
import com.example.sostavslova.ui.components.LevelHistoryText
import com.example.sostavslova.core.LevelStatsRow
import com.example.sostavslova.core.Statistics
import com.example.sostavslova.data.StageNames
import com.example.sostavslova.ui.CampaignScreenContext
import com.example.sostavslova.ui.components.AlertBanner
import com.example.sostavslova.ui.components.AlertType
import com.example.sostavslova.ui.components.AchievementStrip
import com.example.sostavslova.ui.components.StatsTable
import com.example.sostavslova.ui.components.WordsDialog
import com.example.sostavslova.ui.components.starsStateDescription
import com.example.sostavslova.ui.theme.LocalWordsPalette
import com.example.sostavslova.ui.theme.WordsControlShape
import java.util.Locale

/** Разряды через пробел: «1 204». */
internal fun groupedNumber(value: Int): String =
    value.toString().reversed().chunked(3).joinToString(" ").reversed()

@Composable
internal fun StatsRoute(context: CampaignScreenContext, enabled: Boolean, onReturnToLevels: () -> Unit) {
    val factory = remember(context) { viewModelFactory { initializer {
        StatsViewModel(context)
    } } }
    val model: StatsViewModel = viewModel(factory = factory)
    val state by model.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(enabled, state.resetCompleted) {
        if (enabled && state.resetCompleted) onReturnToLevels()
    }
    StatsScreen(
        state = state,
        onRequestReset = model::onRequestReset,
        onConfirmReset = model::onConfirmReset,
        onDismissReset = model::onDismissReset,
        campaignTitle = context.titleResource,
    )
}

@Composable
fun StatsScreen(
    state: StatsUiState,
    modifier: Modifier = Modifier,
    onRequestReset: () -> Unit = {},
    onConfirmReset: () -> Unit = {},
    onDismissReset: () -> Unit = {},
    @androidx.annotation.StringRes campaignTitle: Int = R.string.campaign_normal15,
) {
    val campaignName = stringResource(campaignTitle)
    val statisticsScroll = rememberLazyListState()
    val placeholderScroll = rememberLazyListState()
    LazyColumn(modifier.fillMaxSize().testTag("stats_screen"),
        // Пока загружается прогресс, короткий список не сдвигает восстановленную позицию.
        state = if (state.statistics != null) statisticsScroll else placeholderScroll,
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { StatsHeading(stringResource(R.string.stats_title), "stats_title") }
        when {
            state.loading -> item { StatsText(stringResource(R.string.stats_loading), "stats_loading") }
            state.error -> item { StatsText(stringResource(R.string.stats_error), "stats_error") }
            state.statistics == null -> item {
                StatsText(stringResource(R.string.stats_unavailable), "stats_unavailable")
            }
            else -> {
                val statistics = state.statistics
                item { StatsSummary(statistics) }
                if (statistics.stages.isEmpty()) {
                    items(statistics.levels, key = { "stats_level_${it.number}" }) { row -> StatsLevelRow(row) }
                } else {
                    statistics.stages.forEach { (stage, rows) ->
                        val titleResource = stage.titleKey?.let(StageNames::resource)
                        if (titleResource != null) item(key = "stats_stage_${stage.number}") {
                            val title = stringResource(titleResource)
                            Text(stringResource(R.string.levels_stage, title, stage.firstLevel, stage.lastLevel),
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                                    .testTag("stats_stage_${stage.number}").semantics { heading() },
                                style = MaterialTheme.typography.titleMedium)
                        }
                        items(rows, key = { "stats_level_${it.number}" }) { row -> StatsLevelRow(row) }
                    }
                }
                item(key = "stats_data_section") {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("stats_data_section"),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HorizontalDivider()
                        Text(
                            stringResource(R.string.stats_data_heading),
                            Modifier.semantics { heading() }.testTag("stats_data_heading"),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        OutlinedButton(
                            onClick = onRequestReset,
                            enabled = !state.resetting,
                            shape = WordsControlShape,
                            border = BorderStroke(1.dp, LocalWordsPalette.current.dangerButton),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("stats_reset_button"),
                        ) {
                            Text(stringResource(R.string.stats_reset_button, campaignName))
                        }
                    }
                }
            }
        }
    }
    if (state.resetConfirmVisible) {
        WordsDialog(
            title = stringResource(R.string.stats_reset_dialog_title, campaignName),
            onDismiss = { if (!state.resetting) onDismissReset() },
            modifier = Modifier.testTag("stats_reset_dialog"),
        ) {
            Text(
                stringResource(R.string.stats_reset_dialog_message, campaignName),
                Modifier.testTag("stats_reset_dialog_message"),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (state.resetError) {
                AlertBanner(
                    AlertType.Danger,
                    stringResource(R.string.stats_reset_error),
                    Modifier.testTag("stats_reset_error"),
                )
            }
            FlowRow(
                Modifier.fillMaxWidth().semantics { isTraversalGroup = true },
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onDismissReset,
                    enabled = !state.resetting,
                    shape = WordsControlShape,
                    border = BorderStroke(1.dp, LocalWordsPalette.current.defaultButtonBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = LocalWordsPalette.current.defaultButton,
                        contentColor = LocalWordsPalette.current.defaultButtonText,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("stats_reset_cancel"),
                ) {
                    Text(stringResource(R.string.stats_reset_cancel))
                }
                Button(
                    onClick = onConfirmReset,
                    enabled = !state.resetting,
                    shape = WordsControlShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("stats_reset_confirm"),
                ) {
                    Text(stringResource(R.string.stats_reset_confirm))
                }
            }
        }
    }
}

@Composable
private fun StatsSummary(statistics: CampaignStatistics) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("stats_summary"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(R.string.stats_summary_title),
            Modifier.testTag("stats_summary_title").semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        StatsSummaryRow(
            stringResource(R.string.stats_passed_levels_label),
            stringResource(R.string.stats_count_of_total, statistics.passedLevels, statistics.totalLevels),
            "stats_passed_levels",
        )
        StatsSummaryRow(
            stringResource(R.string.stats_collected_stars_label),
            stringResource(R.string.stats_count_of_total, statistics.stars, statistics.maxStars),
            "stats_collected_stars",
        )
        StatsSummaryRow(
            stringResource(R.string.stats_metric_words_label), groupedNumber(statistics.foundWords), "stats_found_words",
        )
        StatsSummaryRow(
            stringResource(R.string.stats_hints_total_label), groupedNumber(statistics.hintsShown), "stats_hints_total",
        )
        StatsSummaryRow(
            stringResource(R.string.stats_achievements_total_label),
            stringResource(R.string.stats_count_of_total, statistics.achievementsEarned, statistics.achievementsTotal),
            "stats_achievements_total",
        )
        StatsCountingDetails()
        statistics.history?.let { CampaignHistoryText(it, Modifier.testTag("stats_history")) }
    }
}

@Composable
private fun StatsSummaryRow(label: String, value: String, tag: String) {
    Row(
        Modifier.fillMaxWidth().testTag(tag).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun StatsCountingDetails() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val expansionState = stringResource(if (expanded) R.string.stats_expanded else R.string.stats_collapsed)
    TextButton(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("stats_counting_toggle")
            .semantics { stateDescription = expansionState },
        contentPadding = PaddingValues(0.dp),
    ) {
        Text(stringResource(R.string.stats_counting_title), Modifier.weight(1f).padding(end = 12.dp))
        Text(
            stringResource(if (expanded) R.string.stats_counting_arrow_up else R.string.stats_counting_arrow_down),
            Modifier.clearAndSetSemantics {},
        )
    }
    if (expanded) {
        Text(
            stringResource(R.string.stats_found_words_note),
            Modifier.testTag("stats_found_words_note"), style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            stringResource(R.string.stats_hints_note),
            Modifier.testTag("stats_hints_note"), style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun StatsLevelRow(row: LevelStatsRow) {
    var expanded by rememberSaveable(row.number) { mutableStateOf(false) }
    val expansionState = stringResource(if (expanded) R.string.stats_expanded else R.string.stats_collapsed)
    val toggleLabel = stringResource(if (expanded) R.string.stats_collapse else R.string.stats_details)
    Column(Modifier.fillMaxWidth()
        .testTag("stats_row_${row.number}")
        .clickable(role = Role.Button, onClickLabel = toggleLabel) { expanded = !expanded }
        .semantics(mergeDescendants = true) { stateDescription = expansionState }
        .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.stats_level_header, row.number, row.word.uppercase(Locale.ROOT)),
            Modifier.testTag("stats_level_${row.number}"), style = MaterialTheme.typography.titleMedium)
        val wordsLabel = stringResource(R.string.stats_metric_words_label)
        val wordsValue = stringResource(R.string.stats_pair, row.found, row.total)
        val starsLabel = stringResource(R.string.stats_metric_stars_label)
        val starsValue = stringResource(R.string.stats_pair, row.stars, row.maxStars)
        val starsDescription = starsStateDescription(row.stars, row.maxStars)
        val starsSemantics = Modifier.clearAndSetSemantics { text = AnnotatedString(starsDescription) }
        val toggleLabels = listOf(stringResource(R.string.stats_details), stringResource(R.string.stats_collapse))
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val typography = MaterialTheme.typography
        val buttonPadding = ButtonDefaults.TextButtonContentPadding
        val toggle: @Composable () -> Unit = {
            TextButton({ expanded = !expanded }, Modifier.heightIn(min = 48.dp)
                .testTag("stats_toggle_${row.number}"), contentPadding = buttonPadding) {
                Text(toggleLabel)
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            fun textWidth(text: String, style: androidx.compose.ui.text.TextStyle) =
                with(density) { measurer.measure(text, style, softWrap = false).size.width.toDp() }
            val wordsWidth = maxOf(textWidth(wordsLabel, typography.bodyMedium), textWidth(wordsValue, typography.bodyLarge))
            val starsWidth = maxOf(textWidth(starsLabel, typography.bodyMedium), textWidth(starsValue, typography.bodyLarge))
            val buttonWidth = maxOf(ButtonDefaults.MinWidth,
                toggleLabels.maxOf { textWidth(it, typography.labelLarge) } +
                    buttonPadding.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr) +
                    buttonPadding.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr))
            if (wordsWidth + starsWidth + buttonWidth + 16.dp <= maxWidth) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    StatsMetric(wordsLabel, wordsValue, "stats_metric_words_${row.number}")
                    StatsMetric(starsLabel, starsValue, "stats_metric_stars_${row.number}", starsSemantics)
                    toggle()
                }
            } else {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        StatsMetric(wordsLabel, wordsValue, "stats_metric_words_${row.number}", Modifier.weight(1f))
                        StatsMetric(starsLabel, starsValue, "stats_metric_stars_${row.number}", starsSemantics.weight(1f))
                    }
                    Row(Modifier.align(Alignment.End)) { toggle() }
                }
            }
        }
        LevelHistoryText(row.history, Modifier.testTag("stats_history_${row.number}"))
        Column(Modifier.fillMaxWidth().testTag("stats_achievements_${row.number}")) {
            Text(stringResource(R.string.stats_achievements_label), style = MaterialTheme.typography.bodyMedium)
            AchievementStrip(row.achievements, row.achievementsAvailable, Modifier.fillMaxWidth(),
                iconTagPrefix = "stats_achievement_${row.number}", compact = true,
                admissibleWordCount = row.admissibleWordCount)
        }
        if (expanded) {
            Text(stringResource(R.string.stats_percent_value, row.percent),
                Modifier.testTag("stats_percent_${row.number}"), style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(progress = { if (row.total == 0) 0f else row.found.toFloat() / row.total },
                Modifier.fillMaxWidth().height(8.dp).testTag("stats_progress_${row.number}"),
                color = LocalWordsPalette.current.primary, trackColor = LocalWordsPalette.current.wellBorder)
            Text(stringResource(R.string.stats_hints_value, row.hintsShown),
                Modifier.testTag("stats_hints_${row.number}"), style = MaterialTheme.typography.bodyMedium)
            StatsTable(Statistics(row.byLength), Modifier.testTag("stats_table_${row.number}"), showRemaining = true)
            if (!row.passed) {
                Text(stringResource(R.string.stats_not_passed),
                    Modifier.testTag("stats_not_passed_${row.number}"), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    HorizontalDivider()
}

@Composable
private fun StatsMetric(label: String, value: String, tag: String, modifier: Modifier = Modifier) {
    Column(Modifier.testTag(tag).then(modifier),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun StatsHeading(text: String, tag: String) {
    Text(text, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        .testTag(tag).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun StatsText(text: String, tag: String) {
    Text(text, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag(tag))
}
