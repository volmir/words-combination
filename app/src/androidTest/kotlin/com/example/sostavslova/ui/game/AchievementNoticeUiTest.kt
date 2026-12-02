package com.example.sostavslova.ui.game

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.ui.theme.WordsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AchievementNoticeUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun narrowDarkCardWaitsForRoomThenOpensStatisticsOrDismisses() {
        val single = AchievementNotice(1, setOf(LevelAchievement.EXPERT), 32)
        val batch = AchievementNotice(2, setOf(LevelAchievement.GIANT, LevelAchievement.EXPERT), 32)
        val event = mutableStateOf<AchievementNotice?>(single)
        val space = mutableStateOf(40.dp)
        val visible = mutableListOf<Long>()
        val dismissed = mutableListOf<Long>()
        var statistics = 0
        compose.setContent {
            val density = LocalDensity.current
            val config = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
            }
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, 2f),
                LocalConfiguration provides config,
            ) {
                WordsTheme {
                    Box(Modifier.width(320.dp).height(space.value)) {
                        event.value?.let { notice ->
                            key(notice.id) {
                                AchievementNoticeOverlay(notice, Modifier.matchParentSize(),
                                    onVisible = { visible += it },
                                    onDismiss = { dismissed += it; event.value = null },
                                    onStatistics = { statistics++ })
                            }
                        }
                    }
                }
            }
        }
        val card = compose.onNodeWithTag("game_achievement_card")
        card.assertIsNotDisplayed()
        compose.runOnIdle {
            assertTrue(visible.isEmpty())
            space.value = 230.dp
        }
        compose.onNodeWithText("Найти 4 слова из 32", useUnmergedTree = true).assertIsDisplayed()
        card.assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNodeWithTag("game_achievement_statistics").performClick()
        compose.onNodeWithTag("game_achievement_close")
            .assertContentDescriptionEquals("Закрыть уведомление о достижениях").performClick()
        card.assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, statistics)
            assertEquals(listOf(single.id), visible)
            assertEquals(listOf(single.id), dismissed)
            event.value = batch
        }

        compose.onNodeWithText("Новые достижения · 2", useUnmergedTree = true).assertIsDisplayed()
        val expert = compose.onNodeWithTag("achievement_icon_expert", useUnmergedTree = true).fetchSemanticsNode()
        val giant = compose.onNodeWithTag("achievement_icon_giant", useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(expert.boundsInRoot.left < giant.boundsInRoot.left)
        card.performTouchInput { swipeLeft() }
        card.assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf(single.id, batch.id), visible)
            assertEquals(listOf(single.id, batch.id), dismissed)
            assertEquals(1, statistics)
        }
    }
}
