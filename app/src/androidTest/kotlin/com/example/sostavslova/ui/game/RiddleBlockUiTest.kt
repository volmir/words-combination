package com.example.sostavslova.ui.game

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.sostavslova.core.CampaignLevel
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.CurrentCampaignLevel
import com.example.sostavslova.core.GameState
import com.example.sostavslova.core.TaskRules
import com.example.sostavslova.ui.assertTextLayoutFits
import com.example.sostavslova.ui.captureToImageCompat
import com.example.sostavslova.ui.theme.DarkWordsPalette
import com.example.sostavslova.ui.theme.LightWordsPalette
import com.example.sostavslova.ui.theme.LocalWordsPalette
import com.example.sostavslova.ui.theme.WordsTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RiddleBlockUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun singleRiddleInLightTheme() = checkBlock(1, dark = false, fontScale = 1f)
    @Test fun singleRiddleInDarkTheme() = checkBlock(1, dark = true, fontScale = 1f)
    @Test fun fourRiddlesWithLargeTextInLightTheme() = checkBlock(4, dark = false, fontScale = 2f)
    @Test fun fourRiddlesWithLargeTextInDarkTheme() = checkBlock(4, dark = true, fontScale = 2f)

    private fun checkBlock(count: Int, dark: Boolean, fontScale: Float) {
        val answers = listOf("кот", "крот", "торт", "карта").take(count)
        val task = CampaignTask.T4("riddles", answers)
        val level = CampaignLevel(1, "картотека", null, 1, listOf(task))
        val current = CurrentCampaignLevel(level, GameState(level.word, answers))
        val texts = listOf(
            "На вымышленном празднике герой выходит на площадь и видит длинную колонну. " +
                "Она поворачивает к сцене и становится в круг вокруг фонтана. Что увидел герой?",
            "Вторая тестовая загадка.",
            "Третья тестовая загадка.",
            "Четвёртая тестовая загадка.",
        ).take(count)
        val evaluation = mutableStateOf(TaskRules.evaluate(current, 3))
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            CompositionLocalProvider(
                LocalConfiguration provides configuration,
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
            ) {
                WordsTheme {
                    val result = evaluation.value
                    val riddles = texts.zip(answers) { text, answer ->
                        RiddleUiState(text, answer in result.state.game.found)
                    }
                    Box(Modifier.width(320.dp).background(LocalWordsPalette.current.background)
                        .verticalScroll(rememberScrollState())) {
                        CampaignTasks(GameUiState(campaignLevel = result.state, taskProgress = result.progress,
                            riddles = mapOf(task.id to riddles)))
                    }
                }
            }
        }

        assertBlock(texts, solved = 0)
        val palette = if (dark) DarkWordsPalette else LightWordsPalette
        assertIconPixels(palette.text, palette.background, solved = false)
        compose.runOnIdle {
            evaluation.value = TaskRules.submit(evaluation.value.state, answers.first(), 3).evaluation
        }
        assertBlock(texts, solved = 1)
        assertIconPixels(palette.alertSuccessText, palette.background, solved = true)
    }

    private fun assertBlock(texts: List<String>, solved: Int) {
        val inBlock = hasAnyAncestor(hasTestTag("level_task_t4"))
        compose.onAllNodes(inBlock and hasText("$solved/${texts.size}")).assertCountEquals(1)
        val counter = compose.onNodeWithTag("game_task_progress_riddles")
        counter.assertTextEquals("$solved/${texts.size}")
        assertTrue(counter.getUnclippedBoundsInRoot().bottom <=
            compose.onNodeWithTag("level_riddle_1").getUnclippedBoundsInRoot().top)
        compose.onNodeWithTag("game_riddle_divider_1").assertDoesNotExist()
        var previousBottom = 0.dp
        texts.forEachIndexed { index, text ->
            val number = index + 1
            val status = if (index < solved) "Разгадана" else "Ещё не разгадана"
            val row = compose.onNodeWithTag("level_riddle_$number").getUnclippedBoundsInRoot()
            val inRow = hasAnyAncestor(hasTestTag("level_riddle_$number"))
            if (index > 0) {
                val divider = compose.onNodeWithTag("game_riddle_divider_$number").getUnclippedBoundsInRoot()
                assertTrue(previousBottom < divider.top && divider.bottom < row.top)
                assertTrue(divider.bottom - divider.top in 0.5.dp..1.5.dp)
            }
            val label = compose.onNodeWithTag("game_riddle_label_$number")
            label.assertContentDescriptionEquals("Загадка $number. $status").assert(inRow)
            val numberText = compose.onNodeWithText("Загадка $number", useUnmergedTree = true)
            val body = compose.onNode(inRow and hasText(text))
            val layouts = mutableListOf<TextLayoutResult>()
            numberText.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            body.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals(2, layouts.size)
            assertTrue(row.top <= label.getUnclippedBoundsInRoot().top &&
                label.getUnclippedBoundsInRoot().bottom <= body.getUnclippedBoundsInRoot().top)
            layouts.forEach { assertTextLayoutFits(it) }
            if (index == 0) assertTrue(layouts.last().lineCount > 1)
            previousBottom = row.bottom
        }
        compose.onNodeWithTag("game_riddle_divider_${texts.size + 1}").assertDoesNotExist()
        compose.onNodeWithText("Разгадана", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Ещё не разгадана", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun assertIconPixels(tint: Color, background: Color, solved: Boolean) {
        compose.onNodeWithTag("game_riddle_label_1").performScrollTo().assertIsDisplayed()
        val pixels = compose.onNodeWithTag("game_riddle_icon_1", useUnmergedTree = true)
            .captureToImageCompat().toPixelMap()
        val center = pixels.width / 2
        assertEquals(background, pixels[0, 0])
        assertTrue((0 until pixels.height / 4).any { pixels[center, it] == tint })
        val innerPixels = (pixels.width / 3 until pixels.width * 2 / 3).flatMap { x ->
            (pixels.height / 3 until pixels.height * 2 / 3).map { y -> pixels[x, y] }
        }
        assertTrue(if (solved) tint in innerPixels else innerPixels.all { it == background })
    }
}
