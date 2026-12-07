package com.example.sostavslova.ui.levels

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.sostavslova.core.AchievementRules
import com.example.sostavslova.core.CampaignRules
import com.example.sostavslova.core.LevelThresholdKind
import com.example.sostavslova.R
import com.example.sostavslova.data.StageNames
import com.example.sostavslova.ui.CampaignScreenContext
import com.example.sostavslova.ui.components.AlertBanner
import com.example.sostavslova.ui.components.AlertType
import com.example.sostavslova.ui.components.AchievementDetails
import com.example.sostavslova.ui.components.AchievementIcon
import com.example.sostavslova.ui.components.CampaignFinaleStatistics
import com.example.sostavslova.ui.components.CampaignHistoryText
import com.example.sostavslova.ui.components.LevelHistoryText
import com.example.sostavslova.ui.components.achievementName
import com.example.sostavslova.ui.components.StarsRow
import com.example.sostavslova.ui.components.Well
import com.example.sostavslova.ui.components.WordsDialog
import com.example.sostavslova.ui.components.starsStateDescription
import com.example.sostavslova.ui.theme.WordsCardShape
import com.example.sostavslova.ui.theme.LocalWordsPalette
import com.example.sostavslova.ui.theme.WordsPalette
import java.util.Locale
import androidx.core.view.doOnPreDraw

/** Фон карточки уровня: закрытый, все звёзды, порог пройден, доступный. */
internal fun levelCardBackground(
    palette: WordsPalette,
    unlocked: Boolean,
    stars: Int,
    maxStars: Int,
    requiredStars: Int,
): Color = when {
    !unlocked -> palette.levelLockedBackground
    stars == maxStars -> palette.levelAllStarsBackground
    stars >= requiredStars -> palette.levelPassedBackground
    else -> palette.levelAvailableBackground
}

@Composable
internal fun LevelsRoute(context: CampaignScreenContext, enabled: Boolean, notice: Int, onOpenGame: (Int) -> Unit) {
    val factory = remember(context) {
        viewModelFactory { initializer {
            LevelsViewModel(context)
        } }
    }
    val model: LevelsViewModel = viewModel(factory = factory)
    val state by model.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(enabled) { if (enabled && state.loading) model.load() }
    LaunchedEffect(enabled, state.openLevel) {
        state.openLevel?.takeIf { enabled }?.let { index ->
            model.onGameOpened()
            onOpenGame(index)
        }
    }
    LevelsScreen(state.copy(message = if (notice != 0) notice else state.message,
        showWelcome = enabled && state.showWelcome, migrationFinale = state.migrationFinale.takeIf { enabled }),
        model::onSelectLevel, model::load, model::dismissLockedRequirement, model::onWelcomeShown,
        model::dismissWelcome, context.titleResource, model::closeMigrationFinale)
}

@Composable
fun LevelsScreen(
    state: LevelsUiState,
    onSelectLevel: (String) -> Unit,
    onRetry: () -> Unit,
    onDismissLocked: () -> Unit = {},
    onWelcomeShown: () -> Unit = {},
    onWelcomeDismiss: () -> Unit = {},
    campaignTitle: Int = R.string.campaign_normal15,
    onCloseMigrationFinale: () -> Unit = {},
) {
    val scroll = rememberLazyGridState()
    var positioned by rememberSaveable { mutableStateOf(false) }
    val view = LocalView.current
    var viewportReady by remember(view) { mutableStateOf(false) }
    DisposableEffect(view) {
        // The first host layout applies system insets. Measuring a restored grid before
        // that pass clamps its saved bottom position to the temporarily taller viewport.
        val listener = view.doOnPreDraw { viewportReady = true }
        onDispose { listener.removeListener() }
    }
    // Only the first loaded snapshot positions the map. Progress emissions keep the user's scroll.
    LaunchedEffect(state.loading) {
        if (!state.loading && !state.loadError && state.levels.isNotEmpty() && !positioned) {
            val target = state.levels.firstOrNull { it.index == state.recommendedLevel }
            if (target != null && target.index != state.levels.first().index) {
                val position = 1 + state.levels.indexOf(target) + state.stages.count { it.firstLevel <= target.index }
                scroll.scrollToItem(position)
            }
            positioned = true
        }
    }
    state.lockedRequirement?.let { (previous, required) ->
        val maxStars = state.levels.firstOrNull { it.index == previous }?.maxStars ?: required
        val requirementText = when (CampaignRules.thresholdKind(required, maxStars, isFinal = false)) {
            LevelThresholdKind.ALL_FOR_NEXT, LevelThresholdKind.ALL_FOR_FINAL ->
                stringResource(R.string.level_unlock_requirement_all, previous)
            LevelThresholdKind.PARTIAL_FOR_NEXT, LevelThresholdKind.PARTIAL_FOR_FINAL ->
                stringResource(R.string.level_unlock_requirement, previous, required, maxStars)
        }
        AlertDialog(onDismissRequest = onDismissLocked,
            title = { Text(stringResource(R.string.level_locked)) },
            text = { Text(requirementText) },
            confirmButton = { TextButton(onDismissLocked) { Text(stringResource(R.string.close_dialog)) } })
    }
    val mapReady = !state.loading && !state.loadError && state.levels.isNotEmpty() && state.migrationFinale == null
    // DONE фиксируется сразу после композиции диалога, а не после нажатия «Понятно».
    LaunchedEffect(state.showWelcome, mapReady) {
        if (state.showWelcome && mapReady) onWelcomeShown()
    }
    if (state.showWelcome && mapReady) {
        AlertDialog(
            onDismissRequest = onWelcomeDismiss,
            modifier = Modifier.testTag("levels_welcome"),
            text = {
                Text(stringResource(R.string.welcome_message),
                    Modifier.verticalScroll(rememberScrollState()).testTag("levels_welcome_text"))
            },
            confirmButton = {
                TextButton(onClick = onWelcomeDismiss,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("levels_welcome_confirm")) {
                    Text(stringResource(R.string.welcome_confirm))
                }
            },
        )
    }
    state.migrationFinale?.let { finale ->
        WordsDialog(stringResource(R.string.game_finale_title, stringResource(campaignTitle)), onCloseMigrationFinale,
            Modifier.testTag("levels_migration_finale")) {
            CampaignFinaleStatistics(finale.summary, finale.earnedAchievements)
            if (state.finaleSaveFailed) AlertBanner(AlertType.Danger, stringResource(R.string.game_save_error))
            TextButton(onCloseMigrationFinale) { Text(stringResource(R.string.close_dialog)) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("levels_screen"), contentAlignment = Alignment.TopCenter) {
        // До загрузки данных показываем нейтральный фон без ложных карточек и измерения пустой сетки:
        // она сбросила бы восстановленную позицию прокрутки. Приветствие тоже ждёт настоящей карты.
        if (!viewportReady || (state.loading && state.levels.isEmpty())) return@BoxWithConstraints
        val columns = if (maxWidth < 600.dp) GridCells.Fixed(1) else GridCells.Adaptive(220.dp)
        LazyVerticalGrid(columns, Modifier.widthIn(max = 600.dp).fillMaxSize().testTag("levels_grid"),
            state = scroll, contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "levels.header", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.levels_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    state.summary?.let { summary ->
                        Text(stringResource(R.string.levels_campaign_progress, summary.stars, summary.maxStars,
                            summary.passedLevels, summary.totalLevels), Modifier.testTag("levels_progress"),
                            style = MaterialTheme.typography.bodyMedium)
                        state.history?.let { CampaignHistoryText(it, Modifier.testTag("levels_history")) }
                        OutlinedButton(onClick = {
                            state.levels.firstOrNull { it.index == state.recommendedLevel }?.let { onSelectLevel(it.word) }
                        }, enabled = state.canSelect, modifier = Modifier.testTag("levels_continue").heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.levels_continue))
                        }
                    }
                    if (state.finaleReached) {
                        Well {
                            Text(stringResource(if (state.summary?.isMaster == true) R.string.levels_master else R.string.levels_finale),
                                Modifier.testTag("levels_finale_banner").semantics { heading() },
                                style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    if (state.loadError) {
                        AlertBanner(AlertType.Danger, stringResource(R.string.levels_load_error))
                        OutlinedButton(onRetry, Modifier.heightIn(min = 48.dp).testTag("levels_retry")) { Text(stringResource(R.string.retry)) }
                    }
                    if (state.message != 0) AlertBanner(AlertType.Warning, stringResource(state.message))
                }
            }
            val stageStarts = state.stages.associateBy { it.firstLevel }
            state.levels.forEach { level ->
                val stage = stageStarts[level.index]
                if (stage != null) {
                    item(key = "stage_${stage.number}", span = { GridItemSpan(maxLineSpan) }) {
                        val title = stringResource(requireNotNull(stage.titleKey?.let(StageNames::resource)))
                        Text(stringResource(R.string.levels_stage, title, stage.firstLevel, stage.lastLevel),
                            Modifier.testTag("levels_stage_${stage.number}").semantics { heading() },
                            style = MaterialTheme.typography.titleMedium)
                    }
                }
                item(key = level.word) {
                    LevelButton(level, state.canSelect) { onSelectLevel(level.word) }
                }
            }
        }
    }
}

@Composable
private fun LevelButton(item: LevelUiState, enabled: Boolean, onClick: () -> Unit) {
    var showAchievements by rememberSaveable(item.index) { mutableStateOf(false) }
    val stars = starsStateDescription(item.stars, item.maxStars)
    val visibleAchievements = AchievementRules.visible(item.achievementsAvailable, item.achievements)
    val achievements = if (item.unlocked && visibleAchievements.isNotEmpty()) {
        stringResource(R.string.level_achievements,
            item.achievements.count { it in visibleAchievements }, visibleAchievements.size)
    } else null
    val status = when {
        !item.unlocked -> null
        item.stars >= item.requiredStars -> stringResource(R.string.level_passed)
        else -> stringResource(R.string.stats_not_passed)
    }
    val description = listOfNotNull(stars, status, achievements).joinToString(". ")
    val palette = LocalWordsPalette.current
    val background = levelCardBackground(palette, item.unlocked, item.stars, item.maxStars, item.requiredStars)
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("level_card_${item.index}")
        .semantics { stateDescription = description },
        enabled = enabled, shape = WordsCardShape,
        border = BorderStroke(if (item.recommended) 3.dp else 1.dp, palette.defaultButtonBorder),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = background,
            disabledContainerColor = background, contentColor = palette.text,
            disabledContentColor = palette.text),
        contentPadding = PaddingValues(12.dp)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.level_button, item.index, item.word.uppercase(Locale.ROOT)),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                if (!item.unlocked) LockIcon()
                if (item.crowned) Icon(painterResource(R.drawable.ic_crown), stringResource(R.string.level_crown), Modifier.size(24.dp))
            }
            val starsRow: @Composable () -> Unit = {
                StarsRow(item.stars, item.maxStars, Modifier.testTag("level_stars_${item.index}"),
                    announceProgress = false)
            }
            if (achievements != null) {
                val countModifier = Modifier.testTag("level_achievements_${item.index}")
                    .clickable(enabled = enabled, role = Role.Button) { showAchievements = true }
                    .heightIn(min = 48.dp)
                    .wrapContentHeight()
                val compactAchievements = stringResource(R.string.level_achievements_compact,
                    item.achievements.count { achievement -> achievement in visibleAchievements },
                    visibleAchievements.size)
                val textMeasurer = rememberTextMeasurer()
                val density = LocalDensity.current
                val textWidth = with(density) {
                    textMeasurer.measure(
                        AnnotatedString(compactAchievements),
                        style = MaterialTheme.typography.bodyMedium,
                        softWrap = false,
                    ).size.width.toDp()
                }
                val starsWidth = if (item.maxStars == 0) 0.dp else
                    24.dp * item.maxStars + 4.dp * (item.maxStars - 1)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (starsWidth + textWidth + 8.dp <= maxWidth) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            starsRow()
                            Text(compactAchievements, countModifier,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            starsRow()
                            Text(compactAchievements, Modifier.fillMaxWidth().then(countModifier),
                                textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            } else {
                starsRow()
            }
            LevelHistoryText(item.history, Modifier.testTag("levels_history_${item.index}"))
        }
    }
    if (showAchievements && achievements != null) {
        val dismiss = { showAchievements = false }
        WordsDialog(stringResource(R.string.level_achievements_dialog_title, item.index), dismiss,
            Modifier.testTag("level_achievements_dialog")) {
            visibleAchievements.forEach { achievement ->
                val earned = achievement in item.achievements
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AchievementIcon(achievement, earned, size = 28.dp, interactive = false,
                        testTag = "level_achievement_${item.index}_${achievement.name.lowercase(Locale.ROOT)}")
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(achievementName(achievement), style = MaterialTheme.typography.titleSmall)
                        AchievementDetails(achievement, earned, item.admissibleWordCount)
                    }
                }
            }
            TextButton(dismiss, Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.close_dialog))
            }
        }
    }
}

@Composable
private fun LockIcon() {
    Icon(painterResource(R.drawable.ic_lock), stringResource(R.string.level_locked), Modifier.size(24.dp))
}
