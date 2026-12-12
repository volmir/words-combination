package com.example.sostavslova.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.sostavslova.R
import com.example.sostavslova.ui.theme.WordsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Верхняя панель: одна строка прежней высоты, кампания справа от названия приложения. */
@RunWith(AndroidJUnit4::class)
class WordsTopBarLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun titleAndCampaignShareOneCenteredRowWithCampaignOnTheRight() {
        render(R.string.campaign_normal15)
        val title = bounds("app_title")
        val campaign = bounds("app_campaign_title")
        assertTrue("Кампания должна быть справа от названия", campaign.left >= title.right)
        assertEquals("Элементы выровнены по центру", title.center.y, campaign.center.y, 2f)
        assertTrue("Кампания набрана меньшим кеглем", campaign.height < title.height)
    }

    @Test
    fun longCampaignTitleEllipsizesWithoutShrinkingAppTitle() {
        // Длинная строка-заглушка вместо названия кампании.
        render(R.string.campaign_selection_load_error, width = 280)
        val title = textLayout("app_title")
        val campaign = textLayout("app_campaign_title")
        assertEquals("Название приложения остаётся одной строкой", 1, title.lineCount)
        assertFalse("Название приложения имеет приоритет", title.isLineEllipsized(0))
        assertEquals("Кампания не переносится на вторую строку", 1, campaign.lineCount)
        assertTrue("Длинное название кампании сокращается", campaign.isLineEllipsized(0))
    }

    @Test
    fun barKeepsOriginalSingleLineHeight() {
        compose.setContent {
            WordsTheme {
                Box(Modifier.width(360.dp).consumeWindowInsets(WindowInsets.statusBars)
                    .testTag("top_bar_container")) {
                    WordsTopBar(campaignTitle = R.string.campaign_normal15, onOpenMenu = {})
                }
            }
        }
        compose.waitForIdle()
        val height = compose.onNodeWithTag("top_bar_container").fetchSemanticsNode().size.height
        val expected = with(compose.density) { 64.dp.roundToPx() }
        assertEquals("Высота однострочной панели без системного отступа", expected, height)
    }

    private fun render(@androidx.annotation.StringRes campaignTitle: Int, width: Int = 360) {
        compose.setContent {
            WordsTheme {
                Box(Modifier.width(width.dp)) {
                    WordsTopBar(campaignTitle = campaignTitle, onOpenMenu = {})
                }
            }
        }
        compose.waitForIdle()
    }

    private fun bounds(tag: String): Rect =
        compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun textLayout(tag: String): TextLayoutResult {
        val node = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.single()
    }
}
