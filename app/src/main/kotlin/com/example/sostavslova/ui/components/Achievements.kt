package com.example.sostavslova.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.sostavslova.R
import com.example.sostavslova.core.AchievementRules
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.core.RussianPlural
import com.example.sostavslova.ui.theme.LocalWordsPalette
import com.example.sostavslova.ui.theme.WordsPalette
import java.util.Locale

@Composable
internal fun achievementName(achievement: LevelAchievement): String = stringResource(achievementNameRes(achievement))

@androidx.annotation.StringRes
internal fun achievementNameRes(achievement: LevelAchievement): Int = when (achievement) {
    LevelAchievement.NO_HINTS -> R.string.achievement_no_hints
    LevelAchievement.EXPERT -> R.string.achievement_expert
    LevelAchievement.COLLECTOR -> R.string.achievement_collector
    LevelAchievement.EXPLORER -> R.string.achievement_explorer
    LevelAchievement.LONG_WORD -> R.string.achievement_long_word
    LevelAchievement.LONG_WORD_MASTER -> R.string.achievement_long_word_master
    LevelAchievement.GIANT -> R.string.achievement_giant
    LevelAchievement.STRAIGHT_A -> error("Устаревшее достижение не отображается")
}

@Composable
internal fun achievementCondition(achievement: LevelAchievement, admissibleWordCount: Int? = null): String {
    val threshold = admissibleWordCount?.let { AchievementRules.shareThreshold(achievement, it) }
    if (threshold != null) {
        return stringResource(R.string.achievement_share_condition,
            threshold, RussianPlural.words(threshold), admissibleWordCount)
    }
    return when (achievement) {
        LevelAchievement.NO_HINTS -> stringResource(R.string.achievement_no_hints_condition)
        LevelAchievement.EXPERT -> stringResource(R.string.achievement_expert_condition)
        LevelAchievement.COLLECTOR -> stringResource(R.string.achievement_collector_condition)
        LevelAchievement.EXPLORER -> stringResource(R.string.achievement_explorer_condition)
        LevelAchievement.LONG_WORD -> stringResource(R.string.achievement_long_word_condition, AchievementRules.LONG_WORD_LENGTH)
        LevelAchievement.LONG_WORD_MASTER -> stringResource(R.string.achievement_long_word_master_condition,
            AchievementRules.LONG_WORD_MASTER_COUNT, AchievementRules.LONG_WORD_LENGTH)
        LevelAchievement.GIANT -> stringResource(R.string.achievement_giant_condition, AchievementRules.GIANT_LENGTH)
        LevelAchievement.STRAIGHT_A -> error("Устаревшее достижение не отображается")
    }
}

@Composable
private fun achievementDisplayedCondition(
    achievement: LevelAchievement,
    earned: Boolean,
    admissibleWordCount: Int?,
): String {
    val condition = achievementCondition(achievement, admissibleWordCount)
    return if (earned) stringResource(R.string.achievement_current_condition, condition) else condition
}

/** Рисунок занимает 28–40 dp (24–40 dp в компактном интерактивном варианте); в интерактивном режиме цель нажатия — минимум 48 dp. */
@Composable
fun AchievementIcon(
    achievement: LevelAchievement,
    earned: Boolean,
    size: Dp = 32.dp,
    modifier: Modifier = Modifier,
    testTag: String = "achievement_icon_${achievement.name.lowercase(Locale.ROOT)}",
    interactive: Boolean = true,
    compact: Boolean = false,
    admissibleWordCount: Int? = null,
) {
    if (!achievement.isActive) return
    if (!interactive) {
        Box(modifier.testTag(testTag), contentAlignment = Alignment.Center) {
            AchievementGlyph(achievement, earned, size.coerceIn(28.dp, 40.dp))
        }
        return
    }
    var expanded by rememberSaveable(achievement) { mutableStateOf(false) }
    val name = achievementName(achievement)
    val condition = achievementDisplayedCondition(achievement, earned, admissibleWordCount)
    val description = if (earned) stringResource(R.string.achievement_earned_description, name, condition)
        else stringResource(R.string.achievement_not_earned_description, name, condition)
    Box(modifier
        .testTag(testTag)
        .minimumInteractiveComponentSize()
        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .clickable(role = Role.Button) { expanded = true }
        .semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        AchievementGlyph(achievement, earned, size.coerceIn(if (compact) 24.dp else 28.dp, 40.dp))
    }
    if (expanded) AchievementDialog(achievement, earned, admissibleWordCount) { expanded = false }
}

/** [availableAchievements] и ранее полученные награды объединяются; исторические виды не рисуются. */
@Composable
fun AchievementStrip(
    achievements: Set<LevelAchievement>,
    availableAchievements: Set<LevelAchievement>,
    modifier: Modifier = Modifier,
    iconTagPrefix: String = "achievement_icon",
    highlightedAchievements: Set<LevelAchievement> = emptySet(),
    compact: Boolean = false,
    admissibleWordCount: Int? = null,
) {
    val visible = AchievementRules.visible(availableAchievements, achievements)
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 8.dp)) {
        visible.forEach { achievement ->
            val fresh = achievement in highlightedAchievements
            val freshDescription = stringResource(R.string.achievement_new)
            AchievementIcon(achievement, achievement in achievements,
                size = if (compact) 24.dp else 32.dp, compact = compact,
                admissibleWordCount = admissibleWordCount,
                modifier = if (fresh) Modifier.border(2.dp, LocalWordsPalette.current.primary, RoundedCornerShape(8.dp))
                    .semantics { stateDescription = freshDescription } else Modifier,
                testTag = "${iconTagPrefix}_${achievement.name.lowercase(Locale.ROOT)}")
        }
    }
}

@Composable
fun AchievementDialog(
    achievement: LevelAchievement,
    earned: Boolean,
    admissibleWordCount: Int? = null,
    onDismiss: () -> Unit,
) {
    if (!achievement.isActive) return
    WordsDialog(achievementName(achievement), onDismiss, Modifier.testTag("achievement_dialog")) {
        AchievementGlyph(achievement, earned, 40.dp)
        AchievementDetails(achievement, earned, admissibleWordCount)
        TextButton(onDismiss, Modifier.align(Alignment.End).minimumInteractiveComponentSize()) {
            Text(stringResource(R.string.close_dialog))
        }
    }
}

/**
 * Полный список достижений уровня: объединение доступных и ранее полученных активных
 * наград в порядке [AchievementRules.visible]. Используется игровым экраном.
 */
@Composable
fun LevelAchievementsDialog(
    levelNumber: Int,
    earnedAchievements: Set<LevelAchievement>,
    visibleAchievements: Set<LevelAchievement>,
    admissibleWordCount: Int?,
    onDismiss: () -> Unit,
) {
    WordsDialog(stringResource(R.string.level_achievements_dialog_title, levelNumber), onDismiss,
        Modifier.testTag("level_achievements_dialog")) {
        visibleAchievements.forEach { achievement ->
            val earned = achievement in earnedAchievements
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AchievementIcon(achievement, earned, size = 28.dp, interactive = false,
                    testTag = "level_achievement_${levelNumber}_${achievement.name.lowercase(Locale.ROOT)}")
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(achievementName(achievement), style = MaterialTheme.typography.titleSmall)
                    AchievementDetails(achievement, earned, admissibleWordCount)
                }
            }
        }
        TextButton(onDismiss, Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.close_dialog))
        }
    }
}

/**
 * Компактная строка достижений игрового экрана. Вся строка — одна кнопка;
 * при нехватке ширины полоса переносится на вторую строку без обрезки счётчика.
 */
@Composable
fun GameAchievementsRow(
    earnedAchievements: Set<LevelAchievement>,
    visibleAchievements: Set<LevelAchievement>,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (visibleAchievements.isEmpty()) return
    val earned = earnedAchievements.count { it in visibleAchievements }
    val total = visibleAchievements.size
    val fraction = earned.toFloat() / total
    val label = stringResource(R.string.level_achievements_compact, earned, total)
    val description = stringResource(R.string.level_achievements, earned, total)
    val palette = LocalWordsPalette.current
    val textStyle = MaterialTheme.typography.bodyMedium
    BoxWithConstraints(modifier.fillMaxWidth().heightIn(min = 48.dp)
        .testTag("game_achievements")
        .clickable(role = Role.Button, onClick = onOpen)
        .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.CenterStart) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val textWidth = with(density) {
            measurer.measure(AnnotatedString(label), style = textStyle, softWrap = false).size.width.toDp()
        }
        val inline = maxWidth >= textWidth + 20.dp + 16.dp + 72.dp + 28.dp
        if (inline) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                GameAchievementTrophy(Modifier.size(20.dp), palette.primary)
                Spacer(Modifier.width(8.dp))
                Text(label, Modifier.testTag("game_achievements_compact"), style = textStyle, maxLines = 1)
                Spacer(Modifier.width(12.dp))
                GameAchievementsProgress(fraction, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                GameAchievementChevron(Modifier.size(16.dp), palette.primary)
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GameAchievementTrophy(Modifier.size(20.dp), palette.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(label, Modifier.weight(1f).testTag("game_achievements_compact"),
                        style = textStyle)
                    Spacer(Modifier.width(8.dp))
                    GameAchievementChevron(Modifier.size(16.dp), palette.primary)
                }
                GameAchievementsProgress(fraction, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun GameAchievementsProgress(fraction: Float, modifier: Modifier = Modifier) {
    val palette = LocalWordsPalette.current
    Canvas(modifier.height(6.dp).testTag("game_achievements_progress").semantics {
        progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
    }) {
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(palette.wellBorder, cornerRadius = radius)
        if (fraction > 0f) {
            drawRoundRect(palette.primary, size = Size(size.width * fraction, size.height), cornerRadius = radius)
        }
    }
}

@Composable
private fun GameAchievementTrophy(modifier: Modifier, tint: Color) {
    Canvas(modifier.clearAndSetSemantics {}) {
        withTransform({ scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) }) {
            val stroke = Stroke(2f, cap = StrokeCap.Round)
            val cup = Path().apply {
                moveTo(7f, 5f)
                lineTo(17f, 5f)
                lineTo(16f, 10f)
                cubicTo(16f, 13f, 13.5f, 15f, 12f, 15f)
                cubicTo(10.5f, 15f, 8f, 13f, 8f, 10f)
                close()
            }
            drawPath(cup, tint, style = stroke)
            drawCircle(tint, radius = 2.5f, center = Offset(5f, 8f), style = stroke)
            drawCircle(tint, radius = 2.5f, center = Offset(19f, 8f), style = stroke)
            drawLine(tint, Offset(12f, 15f), Offset(12f, 19f), 2f, StrokeCap.Round)
            drawLine(tint, Offset(8f, 20f), Offset(16f, 20f), 2f, StrokeCap.Round)
        }
    }
}

@Composable
private fun GameAchievementChevron(modifier: Modifier, tint: Color) {
    Canvas(modifier.clearAndSetSemantics {}) {
        withTransform({ scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) }) {
            drawLine(tint, Offset(9f, 5f), Offset(15f, 12f), 2f, StrokeCap.Round)
            drawLine(tint, Offset(15f, 12f), Offset(9f, 19f), 2f, StrokeCap.Round)
        }
    }
}

@Composable
internal fun AchievementDetails(achievement: LevelAchievement, earned: Boolean, admissibleWordCount: Int?) {
    Text(stringResource(if (earned) R.string.achievement_earned else R.string.achievement_not_earned),
        style = MaterialTheme.typography.bodyLarge)
    Text(achievementDisplayedCondition(achievement, earned, admissibleWordCount),
        style = MaterialTheme.typography.bodyLarge)
}

/** Без прозрачности: значимая форма сохраняет контраст и в неполученном состоянии. */
internal fun achievementShapeColor(palette: WordsPalette, achievement: LevelAchievement, earned: Boolean): Color =
    if (!earned) palette.starEmpty else palette.primary

@Composable
private fun AchievementGlyph(achievement: LevelAchievement, earned: Boolean, iconSize: Dp) {
    val palette = LocalWordsPalette.current
    val color = achievementShapeColor(palette, achievement, earned)
    val tileText = when (achievement) {
        LevelAchievement.LONG_WORD -> stringResource(R.string.achievement_length_tile, AchievementRules.LONG_WORD_LENGTH)
        LevelAchievement.LONG_WORD_MASTER -> stringResource(R.string.achievement_count_length_tile,
            AchievementRules.LONG_WORD_MASTER_COUNT, AchievementRules.LONG_WORD_LENGTH)
        LevelAchievement.GIANT -> stringResource(R.string.achievement_length_tile, AchievementRules.GIANT_LENGTH)
        else -> null
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    Canvas(Modifier.size(iconSize)) {
        // Координаты собственной геометрии нормированы на квадрат 100×100.
        withTransform({ scale(size.width / 100f, size.height / 100f, pivot = Offset.Zero) }) {
            val outline = Stroke(5f, cap = StrokeCap.Round)
            when (achievement) {
                LevelAchievement.NO_HINTS -> {
                    val bulb = Path().apply {
                        moveTo(36f, 64f)
                        cubicTo(36f, 54f, 23f, 47f, 23f, 34f)
                        cubicTo(23f, 0f, 77f, 0f, 77f, 34f)
                        cubicTo(77f, 47f, 64f, 54f, 64f, 64f)
                        close()
                    }
                    drawPath(bulb, color, style = if (earned) Fill else outline)
                    drawLine(color, Offset(37f, 75f), Offset(63f, 75f), 5f, StrokeCap.Round)
                    drawLine(color, Offset(42f, 85f), Offset(58f, 85f), 5f, StrokeCap.Round)
                    // Просвет вокруг диагонали сохраняет перечёркивание и на заполненной лампочке.
                    drawLine(palette.background, Offset(12f, 12f), Offset(88f, 90f), 12f, StrokeCap.Round)
                    drawLine(color, Offset(12f, 12f), Offset(88f, 90f), 5f, StrokeCap.Round)
                }
                LevelAchievement.EXPERT, LevelAchievement.COLLECTOR, LevelAchievement.EXPLORER -> {
                    val fraction = when (achievement) {
                        LevelAchievement.EXPERT -> AchievementRules.EXPERT_NUMERATOR.toFloat() / AchievementRules.EXPERT_DENOMINATOR
                        LevelAchievement.COLLECTOR -> AchievementRules.COLLECTOR_NUMERATOR.toFloat() / AchievementRules.COLLECTOR_DENOMINATOR
                        else -> AchievementRules.EXPLORER_NUMERATOR.toFloat() / AchievementRules.EXPLORER_DENOMINATOR
                    }
                    drawArc(color, -90f, 360f * fraction, useCenter = true,
                        topLeft = Offset(12f, 12f), size = Size(76f, 76f), style = if (earned) Fill else outline)
                    drawCircle(color, radius = 38f, center = Offset(50f, 50f), style = outline)
                }
                LevelAchievement.LONG_WORD, LevelAchievement.LONG_WORD_MASTER, LevelAchievement.GIANT ->
                    drawRoundRect(color, topLeft = Offset(5f, 12f), size = Size(90f, 76f),
                        cornerRadius = CornerRadius(12f), style = if (earned) Fill else outline)
                LevelAchievement.STRAIGHT_A -> error("Устаревшее достижение не отображается")
            }
        }
        if (tileText != null) {
            // Текст — часть пиктограммы: масштабируем вместе с ней независимо от размера шрифта UI.
            val fontSize = with(density) { (size.width * if (achievement == LevelAchievement.LONG_WORD_MASTER) 0.25f else 0.4f).toSp() }
            val text = measurer.measure(tileText, TextStyle(fontSize = fontSize, fontWeight = FontWeight.Bold,
                color = if (earned) palette.background else color))
            drawText(text, topLeft = Offset((size.width - text.size.width) / 2, (size.height - text.size.height) / 2))
        }
    }
}
