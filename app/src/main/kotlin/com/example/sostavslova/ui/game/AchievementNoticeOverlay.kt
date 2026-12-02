package com.example.sostavslova.ui.game

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.sostavslova.R
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.ui.components.AchievementIcon
import com.example.sostavslova.ui.components.achievementCondition
import com.example.sostavslova.ui.components.achievementName
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** Оверлей целиком остаётся в видимой части списка заданий. */
@Composable
internal fun AchievementNoticeOverlay(
    notice: AchievementNotice,
    modifier: Modifier,
    onVisible: suspend (Long) -> Unit,
    onDismiss: (Long) -> Unit,
    onStatistics: () -> Unit,
) {
    var visibleRows by remember { mutableStateOf(IntRange.EMPTY) }
    var cardHeight by remember { mutableStateOf(0) }
    val fits = cardHeight > 0 && cardHeight <= visibleRows.last - visibleRows.first
    val currentOnVisible by rememberUpdatedState(onVisible)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (fits) {
        LaunchedEffect(lifecycle, notice.id) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { currentOnVisible(notice.id) }
        }
    }

    Layout(
        modifier = modifier.onGloballyPositioned { coordinates ->
            val bounds = coordinates.boundsInRoot()
            val top = coordinates.positionInRoot().y
            visibleRows = if (bounds.isEmpty) IntRange.EMPTY else
                ceil(bounds.top - top).toInt()..floor(bounds.bottom - top).toInt()
        },
        content = {
            AchievementNoticeCard(notice, Modifier.onSizeChanged { cardHeight = it.height }
                .then(if (fits) Modifier.rewardReveal(true, durationMillis = 240) else Modifier), { onDismiss(notice.id) }, onStatistics)
        },
    ) { measurables, constraints ->
        val card = measurables.single().measure(Constraints(
            minWidth = constraints.maxWidth, maxWidth = constraints.maxWidth,
        ))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val top = visibleRows.first.coerceAtLeast(0)
            val bottom = visibleRows.last.coerceAtMost(constraints.maxHeight)
            if (fits && card.height <= bottom - top) card.placeRelative(0, top)
        }
    }
}

@Composable
private fun AchievementNoticeCard(
    notice: AchievementNotice,
    modifier: Modifier,
    onDismiss: () -> Unit,
    onStatistics: () -> Unit,
) {
    val dismiss by rememberUpdatedState(onDismiss)
    val shape = MaterialTheme.shapes.medium
    Surface(
        modifier.testTag("game_achievement_card")
            .semantics { liveRegion = LiveRegionMode.Polite }
            .pointerInput(Unit) {
                val threshold = 48.dp.toPx()
                var distance = 0f
                detectHorizontalDragGestures(
                    onDragStart = { distance = 0f },
                    onDragEnd = { if (abs(distance) >= threshold) dismiss() },
                    onHorizontalDrag = { _, amount -> distance += amount },
                )
            },
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f)
                    .clickable(onClickLabel = stringResource(R.string.game_achievement_open_stats),
                        role = Role.Button, onClick = onStatistics)
                    .testTag("game_achievement_statistics")
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val single = notice.achievements.singleOrNull()
                if (single != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        AchievementIcon(single, earned = true, interactive = false)
                        Text(achievementName(single), style = MaterialTheme.typography.titleSmall)
                    }
                    Text(achievementCondition(single, notice.admissibleWordCount),
                        style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(stringResource(R.string.game_achievement_batch, notice.achievements.size),
                        style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        LevelAchievement.active.filter { it in notice.achievements }.forEach { achievement ->
                            val name = achievementName(achievement)
                            AchievementIcon(achievement, earned = true, interactive = false,
                                modifier = Modifier.semantics { contentDescription = name })
                        }
                    }
                }
            }
            IconButton(onDismiss, Modifier.testTag("game_achievement_close")) {
                Icon(painterResource(R.drawable.ic_close),
                    stringResource(R.string.game_achievement_close), Modifier.size(24.dp))
            }
        }
    }
}
