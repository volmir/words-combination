package com.example.sostavslova.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.BuildConfig
import com.example.sostavslova.R
import com.example.sostavslova.core.LengthStat
import com.example.sostavslova.core.Statistics
import com.example.sostavslova.di.AppContainer
import com.example.sostavslova.nav.Destination
import com.example.sostavslova.ui.theme.WordsTheme
import com.example.sostavslova.ui.screens.AboutScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComponentInteractionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun drawerKeepsSupportedDestinationsAndInvokesNavigation() {
        var selected: Destination? = null
        compose.setContent { WordsTheme { WordsDrawer(Destination.Levels.route) { selected = it } } }
        compose.onNodeWithText("Каталог компонентов").assertDoesNotExist()
        compose.onNodeWithText("Сервисы").assertDoesNotExist()
        compose.onNodeWithText("Карта уровней").assertIsDisplayed()
        compose.onNodeWithText("Правила").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(Destination.Rules, selected) }
        compose.onNode(hasText("Об игре") and hasClickAction()).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(Destination.About, selected) }
        compose.onNodeWithText("Статистика").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(Destination.Stats, selected) }
        compose.onNodeWithText("Значение слова").assertDoesNotExist()
        compose.onNodeWithText("Поиск слов").assertDoesNotExist()
        compose.onNodeWithText("Словарь").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(
                setOf("levels", "level/{campaignKey}/{index}", "time", "rules", "about"),
                Destination.entries.map { it.route }.toSet(),
            )
        }
    }

    @Test
    fun inputLimitsLengthAndSubmitsByImeAndButtonWithoutLosingFocus() {
        var submissions = 0
        compose.setContent {
            var value by remember { mutableStateOf("") }
            WordsTheme {
                WordInputRow(
                    stringResource(R.string.your_answer), value, { value = it },
                    stringResource(R.string.check_answer), { submissions++ },
                )
            }
        }
        val input = compose.onNode(hasSetTextAction())
        input.performTextInput("а".repeat(31))
        input.assertTextEquals("а".repeat(30))
        input.performImeAction()
        input.assertIsFocused()
        compose.runOnIdle { assertEquals(1, submissions) }
        compose.onNodeWithText("Проверить").performClick()
        compose.runOnIdle { assertEquals(2, submissions) }
    }

    @Test
    fun statisticsShowsTotalsAndPercentFromCore() {
        compose.setContent { WordsTheme { StatsTable(Statistics(listOf(LengthStat(3, 2, 10), LengthStat(4, 1, 12), LengthStat(5, 0, 6)))) } }
        compose.onNodeWithText("3 / 28").assertIsDisplayed()
        // FIX-10: 3/28 округляется вниз до 10, а не вверх до 11.
        compose.onNodeWithText("10").assertIsDisplayed()
        compose.onNodeWithText("Процент, %").assertIsDisplayed()
    }

    @Test
    fun sourceWordIsAnnouncedAsOnePhraseInsteadOfSeparateLetters() {
        compose.setContent { WordsTheme { LetterTiles("портал") } }
        compose.onNodeWithContentDescription("Исходное слово: портал").assertExists()
    }

    @Test
    fun foundWordsAreDisplayedWithoutClickActions() {
        compose.setContent { WordsTheme { FoundWords(listOf("пар", "порт")) } }
        compose.onNodeWithText("пар").assertIsDisplayed().assertHasNoClickAction()
        compose.onNodeWithText("порт").assertIsDisplayed().assertHasNoClickAction()
    }

    @Test
    fun aboutShowsAttributionLicenseAndChangesAtNativeFont() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val descriptors = runBlocking { AppContainer(context).campaignRegistry.catalog().descriptors }
        compose.setContent {
            WordsTheme { AboutScreen(descriptors) }
        }
        compose.onNodeWithText("Кампаний — 5, уровней — 64, заданий — 157.", substring = true)
            .assertIsDisplayed()
        compose.onNodeWithText("с русским интерфейсом и словарём", substring = true).assertIsDisplayed()
        val wordCount = hasTestTag("about_word_count") and hasText("Всего в базе игры: 19856 слов")
        compose.waitUntil(5_000) { compose.onAllNodes(wordCount).fetchSemanticsNodes().size == 1 }
        compose.onNode(wordCount).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("about_version").performScrollTo()
            .assertTextEquals(context.getString(R.string.about_version, BuildConfig.VERSION_NAME))
        compose.onNodeWithText("Авторы — участники русского Викисловаря", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Kaikki.org / Wiktextract", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("офлайн-игра", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Прогресс в каждой кампании сохраняется отдельно", substring = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("CC BY-SA 4.0", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Собственные загадки кампаний распространяются по CC0-1.0", substring = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Словарные толкования и литературные примеры исключены", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Программный код").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("лицензии MIT", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("github.com", substring = true).assertDoesNotExist()
    }
}
