package com.example.sostavslova.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.sostavslova.BuildConfig
import com.example.sostavslova.R
import com.example.sostavslova.di.appContainer
import com.example.sostavslova.core.AchievementRules
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.HintEconomy
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.core.RussianPlural
import com.example.sostavslova.data.LoadState
import com.example.sostavslova.data.CampaignDescriptor
import com.example.sostavslova.ui.components.Well
import com.example.sostavslova.ui.components.AchievementIcon
import com.example.sostavslova.ui.components.achievementName
import com.example.sostavslova.ui.components.achievementCondition
import com.example.sostavslova.ui.components.titleResource
import com.example.sostavslova.ui.theme.WordsCardShape
import com.example.sostavslova.ui.theme.LocalWordsPalette
import java.util.Locale

@Composable
fun RulesScreen(campaigns: List<CampaignDescriptor> = emptyList()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("rules_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.rules_title),
                style = MaterialTheme.typography.titleLarge,
            )

            if (campaigns.isNotEmpty()) {
                Well(Modifier.testTag("rules_campaigns")) {
                    Text(stringResource(R.string.campaigns_title), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium)
                    RulesCampaignTable(campaigns)
                    if (campaigns.size > 1) {
                        Text(stringResource(R.string.rules_campaigns_length), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }

            Well {
                Text(
                    stringResource(R.string.rules_intro),
                    style = MaterialTheme.typography.bodyLarge,
                )

                Text(
                    stringResource(R.string.rules_description_heading),
                    style = MaterialTheme.typography.titleMedium.copy(fontStyle = FontStyle.Italic),
                )

                val items = listOf(
                    stringResource(R.string.rules_item_1),
                    stringResource(R.string.rules_item_2, CampaignTask.T8.DEFAULT_MIN_LENGTH,
                        CampaignTask.T8.MAX_MIN_LENGTH, CampaignTask.T9.MIN_LENGTH),
                    stringResource(R.string.rules_item_3),
                    stringResource(R.string.rules_item_4),
                    stringResource(R.string.rules_item_5),
                    stringResource(R.string.rules_item_6),
                    stringResource(R.string.rules_item_7, HintEconomy.earnEvery,
                        RussianPlural.words(HintEconomy.earnEvery)),
                    stringResource(R.string.rules_item_8),
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("rules_items")) {
                    for ((index, itemText) in items.withIndex()) {
                        Text(
                            itemText,
                            modifier = Modifier.testTag("rules_item_${index + 1}"),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().testTag("rules_achievements"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.rules_achievements_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.rules_achievements_intro),
                    Modifier.testTag("rules_achievements_intro"), style = MaterialTheme.typography.bodyLarge)
                LevelAchievement.active.forEach { achievement ->
                    val tag = "rules_achievement_${achievement.name.lowercase(Locale.ROOT)}"
                    Row(Modifier.fillMaxWidth().testTag(tag), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AchievementIcon(achievement, earned = true, size = 28.dp,
                            interactive = false, testTag = "${tag}_icon")
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(achievementName(achievement), Modifier.testTag("${tag}_name"),
                                style = MaterialTheme.typography.titleSmall)
                            Text(achievementCondition(achievement), Modifier.testTag("${tag}_condition"),
                                style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                Text(
                    stringResource(
                        R.string.rules_achievements_note,
                        AchievementRules.GIANT_AVAILABLE_COUNT,
                        RussianPlural.words(AchievementRules.GIANT_AVAILABLE_COUNT),
                        AchievementRules.GIANT_LENGTH,
                    ),
                    Modifier.testTag("rules_achievements_note"),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.rules_colors_title), style = MaterialTheme.typography.titleMedium)
                val palette = LocalWordsPalette.current
                val dark = isSystemInDarkTheme()
                val colors = listOf(
                    Triple("rules_level_color_locked", palette.levelLockedBackground,
                        if (dark) R.string.rules_color_locked_dark else R.string.rules_color_locked),
                    Triple("rules_level_color_available", palette.levelAvailableBackground,
                        if (dark) R.string.rules_color_available_dark else R.string.rules_color_available),
                    Triple("rules_level_color_all_stars", palette.levelAllStarsBackground, R.string.rules_color_all_stars),
                )
                for ((tag, color, label) in colors) {
                    Surface(Modifier.fillMaxWidth(), color = color, contentColor = palette.text, shape = WordsCardShape,
                        border = BorderStroke(1.dp, palette.defaultButtonBorder)) {
                        Text(stringResource(label), Modifier.padding(12.dp).testTag(tag),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun RulesCampaignTable(campaigns: List<CampaignDescriptor>) {
    val palette = LocalWordsPalette.current
    Column(Modifier.fillMaxWidth().testTag("rules_campaign_table")) {
        RulesCampaignRow(
            name = stringResource(R.string.rules_campaign_name),
            levels = stringResource(R.string.rules_campaign_levels),
            tasks = stringResource(R.string.rules_campaign_tasks),
            modifier = Modifier.testTag("rules_campaign_header").background(palette.tableHead),
            header = true,
        )
        for (campaign in campaigns) {
            HorizontalDivider(color = palette.wellBorder)
            RulesCampaignRow(
                name = stringResource(campaign.titleResource()),
                levels = stringResource(R.string.stats_number, campaign.levelCount),
                tasks = stringResource(R.string.stats_number, campaign.maxStars),
                modifier = Modifier.testTag("rules_campaign_${campaign.key}"),
            )
        }
    }
}

@Composable
private fun RulesCampaignRow(
    name: String,
    levels: String,
    tasks: String,
    modifier: Modifier,
    header: Boolean = false,
) {
    val style = MaterialTheme.typography.bodySmall.copy(
        fontWeight = if (header) FontWeight.Bold else FontWeight.Normal,
        localeList = LocaleList("ru"),
        lineBreak = LineBreak.Paragraph,
        hyphens = Hyphens.Auto,
    )
    val cell = if (header) Modifier.semantics { heading() } else Modifier
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, cell.weight(0.4f).padding(horizontal = 4.dp), style = style)
        Text(levels, cell.weight(0.29f).padding(horizontal = 2.dp), style = style, textAlign = TextAlign.End)
        Text(tasks, cell.weight(0.31f).padding(horizontal = 2.dp), style = style, textAlign = TextAlign.End)
    }
}

@Composable
fun AboutScreen(campaigns: List<CampaignDescriptor> = emptyList()) {
    val container = appContainer()
    val wordRepo = container.wordRepository
    var wordCount by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(wordRepo) {
        wordRepo.ensureLoaded()
        wordRepo.state.collect { state ->
            if (state is LoadState.Ready) {
                wordCount = state.wordCount
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("about_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.nav_about),
                style = MaterialTheme.typography.titleLarge,
            )

            val description = stringResource(R.string.about_description)
            val summary = if (campaigns.isNotEmpty()) {
                stringResource(
                    R.string.about_campaigns_summary,
                    campaigns.size,
                    campaigns.sumOf { it.levelCount },
                    campaigns.sumOf { it.maxStars },
                )
            } else {
                null
            }
            Text(
                listOfNotNull(description, summary).joinToString(" "),
                style = MaterialTheme.typography.bodyLarge,
            )

            val count = wordCount
            val countText = if (count != null) {
                stringResource(R.string.about_words_count, count, RussianPlural.words(count))
            } else {
                stringResource(R.string.about_words_loading)
            }

            Text(
                countText,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag("about_word_count"),
            )

            Text(
                stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalWordsPalette.current.text,
                modifier = Modifier.testTag("about_version"),
            )

            Text(
                stringResource(R.string.about_definitions_heading),
                style = MaterialTheme.typography.titleMedium,
            )

            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(R.string.about_definitions_authors),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.about_definitions_extraction),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.about_definitions_license),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.about_definitions_changes),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.about_definitions_history),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            Text(
                stringResource(R.string.about_code_heading),
                style = MaterialTheme.typography.titleMedium,
            )

            Text(
                stringResource(R.string.about_code_sources),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("about_code_license"),
            )

            Text(
                stringResource(R.string.about_graphics_heading),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.about_graphics_sources),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("about_graphics_license"),
            )

        }
    }
}
