package com.example.sostavslova.ui.stats

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.core.okio.OkioStorage
import com.example.sostavslova.core.*
import com.example.sostavslova.data.CampaignJson
import com.example.sostavslova.data.LevelsRepository
import com.example.sostavslova.data.ProgressRepository
import com.example.sostavslova.data.WordRepository
import com.example.sostavslova.data.jsonstore.PreferenceDataStoreFactory
import com.example.sostavslova.data.jsonstore.PreferencesSerializer
import com.example.sostavslova.ui.assertTextLayoutFits
import com.example.sostavslova.ui.theme.WordsTheme
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StatsScreenTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temporary = TemporaryFolder()
    private val stageNames = listOf("Разминка", "Первая буква", "Длинные слова", "Загадки", "Окончания", "Эксперт")
    private val stageTitleKeys = listOf(
        "stage_warmup", "stage_initial", "stage_long", "stage_riddles", "stage_endings", "stage_master",
    )
    private val stageBounds = listOf(1 to 3, 4 to 5, 6 to 8, 9 to 10, 11 to 13, 14 to 15)

    private fun row(
        number: Int,
        word: String,
        stars: Int = 0,
        maxStars: Int = 3,
        requiredStars: Int = 2,
        found: Int = 0,
        total: Int = 325,
        hints: Int = 0,
        byLength: List<LengthStat> = listOf(LengthStat(3, 0, 100), LengthStat(4, 0, 100),
            LengthStat(5, 0, total - 200)),
        admissible: Int? = null,
    ) = LevelStatsRow(number, word, stars, maxStars, requiredStars,
        found, total, hints, byLength,
        achievements = setOf(LevelAchievement.EXPERT),
        achievementsAvailable = setOf(LevelAchievement.NO_HINTS, LevelAchievement.EXPERT),
        admissibleWordCount = admissible)

    private val rows = listOf(
        row(1, "чемпионство", maxStars = 1, requiredStars = 1),
        row(2, "вегетарианец", stars = 1, maxStars = 1, requiredStars = 1, found = 80),
        row(3, "аккумулятор", stars = 2, maxStars = 2, requiredStars = 1, found = 90),
        row(4, "благословение", stars = 3, maxStars = 3, requiredStars = 2, found = 95),
        row(5, "благоразумие", stars = 1, maxStars = 3, requiredStars = 2, found = 70),
        row(6, "безрассудство", stars = 3, maxStars = 3, requiredStars = 3, found = 100),
        row(7, "журналистика", stars = 2, maxStars = 3, requiredStars = 3, found = 142,
            hints = 4, byLength = listOf(LengthStat(3, 20, 100), LengthStat(5, 122, 225)),
            admissible = 111),
        row(8, "поздравление", stars = 3, maxStars = 3, requiredStars = 3, found = 110),
        row(9, "благодарность", stars = 4, maxStars = 4, requiredStars = 3, found = 120),
        row(10, "пуэрториканец", stars = 3, maxStars = 4, requiredStars = 3, found = 111),
        row(11, "подстрекатель", stars = 5, maxStars = 5, requiredStars = 4, found = 130),
        row(12, "проблематика", stars = 4, maxStars = 5, requiredStars = 4, found = 121),
        row(13, "складирование", stars = 5, maxStars = 5, requiredStars = 4, found = 131),
        row(14, "контрабандист", stars = 5, maxStars = 5, requiredStars = 4, found = 140),
        row(15, "документалист", stars = 4, maxStars = 5, requiredStars = 4, found = 141, hints = 19),
    )

    private fun statistics(rows: List<LevelStatsRow> = this.rows, foundWords: Int = 1_204): CampaignStatistics {
        val stages = stageBounds.mapIndexed { index, (first, last) ->
            StageStatsRows(Stage(index + 1, first, last, stageTitleKeys[index]), rows.filter { it.number in first..last })
        }
        return CampaignStatistics(stars = 18, maxStars = 49, passedLevels = 6, totalLevels = 15,
            foundWords = foundWords, totalWords = rows.sumOf { it.total }, hintsShown = 23,
            stages = stages, levels = rows, achievementsEarned = 17, achievementsTotal = 99)
    }

    private fun show(rows: List<LevelStatsRow> = this.rows, foundWords: Int = 1_204) {
        val state = mutableStateOf(StatsUiState(loading = false, statistics = statistics(rows, foundWords)))
        compose.setContent { WordsTheme { StatsScreen(state.value) } }
    }

    @Test fun summaryRowsAndExpansionUseOneSetOfCoreNumbers() {
        show()
        compose.onNodeWithTag("stats_title").assertTextEquals("Статистика")
        compose.onNodeWithTag("stats_summary_title").assertTextEquals("Прогресс кампании")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNodeWithTag("stats_passed_levels").assertTextEquals("Пройдено уровней", "6 из 15")
        compose.onNodeWithTag("stats_collected_stars").assertTextEquals("Собрано звёзд", "18 из 49")
        compose.onNodeWithTag("stats_found_words").assertTextEquals("Найдено слов", "1 204")
        // Эти числа намеренно отличаются от суммы тестовых строк: UI читает итоги :core.
        compose.onNodeWithTag("stats_hints_total").assertTextEquals("Использовано подсказок", "23")
        compose.onNodeWithTag("stats_achievements_total").assertTextEquals("Получено достижений", "17 из 99")
        compose.onNodeWithTag("stats_screen").performScrollToKey("stats_level_7")
        compose.onNodeWithTag("stats_row_7")
            .assertTextContains("Уровень 7 · ЖУРНАЛИСТИКА")
        assertMetrics(7, "142 / 325", "Получено 2 из 3 звёзд")
        for (field in listOf("percent", "progress", "hints", "table", "required")) {
            compose.onNodeWithTag("stats_${field}_7", useUnmergedTree = true).assertDoesNotExist()
        }
        compose.onNodeWithTag("stats_toggle_7").performScrollTo().assertTextEquals("Подробнее ▾").performClick()
        assertMetrics(7, "142 / 325", "Получено 2 из 3 звёзд")
        compose.onNodeWithTag("stats_percent_7", useUnmergedTree = true).assertTextEquals("43%")
        compose.onNodeWithTag("stats_hints_7", useUnmergedTree = true).assertTextEquals("Подсказок использовано: 4")
        compose.onNodeWithTag("stats_required_7", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("stats_progress_7", useUnmergedTree = true).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
                androidx.compose.ui.semantics.ProgressBarRangeInfo(142f / 325, 0f..1f)))
        compose.onNodeWithTag("stats_table_7", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Осталось", useUnmergedTree = true).assertExists()
        // Таблица хранит прежние длины и остатки, включая общую сумму.
        for (value in listOf("20 / 100", "122 / 225", "142 / 325", "80", "103", "183")) {
            compose.onNode(hasText(value) and hasAnyAncestor(hasTestTag("stats_table_7")),
                useUnmergedTree = true).assertExists()
        }
        compose.onNodeWithTag("stats_not_passed_7", useUnmergedTree = true)
            .assertTextEquals("Уровень ещё не пройден")
        compose.onNodeWithTag("stats_passed_7").assertDoesNotExist()

        compose.onNodeWithTag("stats_screen").performScrollToKey("stats_level_5")
        compose.onNodeWithTag("stats_toggle_5").performScrollTo().performClick()
        compose.onNodeWithTag("stats_all_stars_5").assertDoesNotExist()

        compose.onNodeWithTag("stats_screen").performScrollToKey("stats_level_1")
        assertMetrics(1, "0 / 325", "Получено 0 из 1 звезды")
        compose.onNodeWithTag("stats_toggle_1").performScrollTo().performClick()
        compose.onNodeWithTag("stats_hints_1", useUnmergedTree = true)
            .assertTextEquals("Подсказок использовано: 0")
        compose.onNodeWithTag("stats_not_passed_1", useUnmergedTree = true)
            .assertTextEquals("Уровень ещё не пройден")
        compose.onNodeWithTag("stats_passed_1").assertDoesNotExist()
    }

    private fun assertMetrics(level: Int, words: String, starsDescription: String) {
        val wordsMetric = hasAnyAncestor(hasTestTag("stats_metric_words_$level"))
        compose.onNode(wordsMetric and hasText("Найдено слов"), useUnmergedTree = true).assertExists()
        compose.onNode(wordsMetric and hasText(words), useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("stats_metric_stars_$level", useUnmergedTree = true)
            .assertTextEquals(starsDescription)
    }

    @Test fun countingDetailsStartCollapsedAndRememberExpansion() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { WordsTheme { StatsScreen(StatsUiState(loading = false, statistics = statistics())) } }
        val toggle = compose.onNodeWithTag("stats_counting_toggle")
        val wordsNote = compose.onNodeWithTag("stats_found_words_note")
        val hintsNote = compose.onNodeWithTag("stats_hints_note")

        toggle.performScrollTo().assertHeightIsAtLeast(48.dp)
            .assertTextEquals("Как считаются слова и подсказки")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "свёрнуто"))
        wordsNote.assertDoesNotExist()
        hintsNote.assertDoesNotExist()
        toggle.performClick()
        restoration.emulateSavedInstanceStateRestore()

        toggle.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "развёрнуто"))
        wordsNote.performScrollTo().assertIsDisplayed().assertTextEquals(
            "Слова из двух букв тоже считаются. Нашли одно и то же слово на двух уровнях? Оно попадёт в счёт дважды.",
        )
        hintsNote.performScrollTo().assertIsDisplayed().assertTextEquals("Бесплатные подсказки тоже считаются.")
        toggle.performScrollTo().performClick()
        toggle.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "свёрнуто"))
        wordsNote.assertDoesNotExist()
        hintsNote.assertDoesNotExist()
    }

    @Test fun zeroSummaryAndStarDescriptionsUseSeparateCounts() {
        val cases = listOf(1 to "звезды", 2 to "звёзд", 4 to "звёзд", 5 to "звёзд", 11 to "звёзд", 21 to "звезды")
        val emptyRows = cases.mapIndexed { index, (maxStars, _) ->
            rows[index].copy(stars = 0, maxStars = maxStars, requiredStars = maxStars, found = 0,
                achievements = emptySet())
        }
        val statistics = statistics(emptyRows, foundWords = 0).copy(
            stars = 0, maxStars = emptyRows.sumOf { it.maxStars }, passedLevels = 0, totalLevels = emptyRows.size,
            hintsShown = 0, achievementsEarned = 0, achievementsTotal = emptyRows.sumOf { it.achievementsAvailable.size },
        )
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply {
                setLocale(Locale.forLanguageTag("ru"))
            }
            val context = LocalContext.current.createConfigurationContext(configuration)
            CompositionLocalProvider(LocalConfiguration provides configuration, LocalContext provides context) {
                WordsTheme { StatsScreen(StatsUiState(loading = false, statistics = statistics)) }
            }
        }

        compose.onNodeWithTag("stats_passed_levels").assertTextEquals("Пройдено уровней", "0 из 6")
        compose.onNodeWithTag("stats_collected_stars").assertTextEquals("Собрано звёзд", "0 из 44")
        compose.onNodeWithTag("stats_found_words").assertTextEquals("Найдено слов", "0")
        compose.onNodeWithTag("stats_hints_total").assertTextEquals("Использовано подсказок", "0")
        compose.onNodeWithTag("stats_achievements_total").assertTextEquals("Получено достижений", "0 из 12")
        cases.forEachIndexed { index, (maxStars, form) ->
            val level = index + 1
            compose.onNodeWithTag("stats_screen").performScrollToKey("stats_level_$level")
            val card = compose.onNodeWithTag("stats_row_$level")
            val text = card.fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
            assertEquals("Уровень $level: $text", 1, text.count { it == "Получено 0 из $maxStars $form" })
            assertFalse("Звёзды" in text)
            assertFalse("0 / $maxStars" in text)
            assertMetrics(level, "0 / 325", "Получено 0 из $maxStars $form")
        }
    }

    @Test fun cardAndMetricLinkToggleButAchievementTouchOnlyOpensDialog() {
        show()
        compose.onNodeWithTag("stats_screen").performScrollToKey("stats_level_7")
        for (expanded in listOf(false, true)) {
            val description = if (expanded) "развёрнуто" else "свёрнуто"
            for (unmerged in listOf(false, true)) {
                compose.onNodeWithTag("stats_row_7", useUnmergedTree = unmerged)
                    .assertHasClickAction()
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, description))
            }
            compose.onNodeWithTag("stats_row_7").assertTextContains("Уровень 7 · ЖУРНАЛИСТИКА")
                .assertTextContains("Найдено слов").assertTextContains("142 / 325")
                .assertTextContains("Получено 2 из 3 звёзд").assertTextContains("Достижения")
            for ((name, title, earned) in listOf(
                Triple("expert", "Знаток", true), Triple("no_hints", "Без подсказок", false),
            )) {
                val icon = compose.onNodeWithTag("stats_achievement_7_$name")
                val condition = if (name == "expert") "Текущее условие: Найти 14 слов из 111"
                    else "Пройти уровень без платных подсказок"
                if (earned) icon.assertContentDescriptionEquals("Достижение «$title»: получено. $condition")
                else icon.assertContentDescriptionEquals(
                    "Достижение «$title»: не получено. Условие: $condition")
                // Проверяем настоящий touch: семантический performClick не проверяет поглощение жеста ребёнком.
                icon.performScrollTo().performTouchInput { click() }
                compose.onNodeWithTag("achievement_dialog").assertIsDisplayed()
                compose.onNodeWithText(title).assertIsDisplayed()
                compose.onNodeWithText(if (earned) "Получено" else "Не получено").assertIsDisplayed()
                compose.onNodeWithText(condition).assertIsDisplayed()
                compose.onNodeWithText("Закрыть").performClick()
                compose.onNodeWithTag("stats_row_7").assert(
                    SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, description))
            }
            compose.onNodeWithTag("stats_achievement_7_giant").assertDoesNotExist()
            if (!expanded) {
                // Нажатие на обычный текст обрабатывает вся карточка.
                compose.onNodeWithTag("stats_level_7", useUnmergedTree = true)
                    .performScrollTo().performTouchInput { click() }
            }
        }
        compose.onNodeWithTag("stats_toggle_7").performScrollTo()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            .assertTextEquals("Свернуть ▴").performTouchInput { click() }
        compose.onNodeWithTag("stats_row_7").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "свёрнуто"))
        compose.onNodeWithTag("stats_table_7", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("stats_toggle_7").performScrollTo().performTouchInput { click() }
        compose.onNodeWithTag("stats_row_7").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "развёрнуто"))
        compose.onNodeWithTag("stats_table_7", useUnmergedTree = true).assertExists()
    }

    @Test fun unknownOrEmptyAdmissibleTotalKeepsShareWording() {
        val unknown = row(1, "чемпионство", found = 5).copy(
            achievements = emptySet(), admissibleWordCount = null)
        val empty = row(2, "вегетарианец", found = 0).copy(
            achievements = emptySet(), admissibleWordCount = 0)
        show(listOf(unknown, empty))
        compose.onNodeWithTag("stats_screen").performScrollToKey("stats_level_1")
        val fallback = "Достижение «Знаток»: не получено. Условие: Найти восьмую часть слов уровня"
        compose.onNodeWithTag("stats_achievement_1_expert").assertContentDescriptionEquals(fallback)
        compose.onNodeWithTag("stats_screen").performScrollToKey("stats_level_2")
        compose.onNodeWithTag("stats_achievement_2_expert").assertContentDescriptionEquals(fallback)
        compose.onAllNodes(hasText("0 из 0", substring = true)).assertCountEquals(0)
    }

    @Test fun togglingOneCardKeepsNeighborExpansionAcrossScrolling() {
        show()
        fun scroll(level: Int) {
            compose.onNodeWithTag("stats_screen").performScrollToKey("stats_level_$level")
        }
        fun assertState(level: Int, description: String) {
            scroll(level)
            compose.onNodeWithTag("stats_row_$level").assert(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, description))
            compose.onAllNodesWithTag("stats_toggle_$level").assertCountEquals(1)
        }
        scroll(1)
        compose.onNodeWithTag("stats_toggle_1").performScrollTo().performTouchInput { click() }
        assertState(2, "свёрнуто")
        compose.onNodeWithTag("stats_toggle_2").performScrollTo().performTouchInput { click() }
        assertState(1, "развёрнуто")
        compose.onNodeWithTag("stats_toggle_1").performScrollTo().performTouchInput { click() }
        assertState(2, "развёрнуто")
        assertState(1, "свёрнуто")
    }

    @Test fun snapshotUpdatesWithoutRefresh() {
        val state = mutableStateOf(StatsUiState(loading = false, statistics = statistics()))
        compose.setContent { WordsTheme { StatsScreen(state.value) } }
        compose.onNodeWithTag("stats_screen").performScrollToKey("stats_level_7")
        compose.onNodeWithTag("stats_toggle_7").performScrollTo().performClick()
        compose.onNodeWithTag("stats_hints_7", useUnmergedTree = true).assertTextEquals("Подсказок использовано: 4")
        compose.runOnIdle {
            val changed = rows.map { if (it.number == 7) it.copy(hintsShown = 5) else it }
            state.value = StatsUiState(loading = false, statistics = statistics(changed))
        }
        compose.onNodeWithTag("stats_hints_7", useUnmergedTree = true).assertTextEquals("Подсказок использовано: 5")
        // Шапка могла уехать за пределы окна при прокрутке к уровню 7.
        compose.onNodeWithTag("stats_screen").performScrollToIndex(1)
        compose.onNodeWithTag("stats_passed_levels").assertTextEquals("Пройдено уровней", "6 из 15")
        compose.onNodeWithTag("stats_collected_stars").assertTextEquals("Собрано звёзд", "18 из 49")
        compose.onNodeWithTag("stats_found_words").assertTextEquals("Найдено слов", "1 204")
    }

    @Test fun timeMilestonesAreAbsentWhenRequiredThresholdIsTheMaximum() {
        val single = listOf(row(1, "чемпионство", stars = 1, maxStars = 1, requiredStars = 1, found = 3))
        val stages = listOf(StageStatsRows(Stage(1, 1, 1, "stage_warmup"), single))
        val stats = CampaignStatistics(stars = 1, maxStars = 1, passedLevels = 1, totalLevels = 1,
            foundWords = 3, totalWords = 325, hintsShown = 0, stages = stages, levels = single)
        compose.setContent { WordsTheme { StatsScreen(StatsUiState(loading = false, statistics = stats)) } }
        compose.onNodeWithTag("stats_toggle_1").performClick()
        compose.onNodeWithTag("stats_table_1", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("stats_passed_1").assertDoesNotExist()
        compose.onNodeWithTag("stats_all_stars_1").assertDoesNotExist()
    }

    @Test fun internalNotationAndRemovedAggregatesAreAbsent() {
        show()
        for (text in listOf("R", "M", "Этап", "Среднее", "Медиана", "Самый быстрый", "Самый долгий",
            "Активное время", "Пройден за:", "Все звёзды за:", "Время", "бездействия")) {
            compose.onAllNodesWithText(text, substring = true).assertCountEquals(0)
        }
        compose.onNodeWithTag("stats_title").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test fun fifteenLevelsKeepStageNamesAndLayoutAt320DpWithDoubleFont() {
        val state = mutableStateOf(StatsUiState(loading = false, statistics = statistics()))
        compose.setContent {
            WordsTheme {
                val base = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(base, 2f)) {
                    Box(Modifier.width(320.dp)) { StatsScreen(state.value) }
                }
            }
        }
        compose.onNodeWithTag("stats_title").assertExists()
        for (stage in 1..6) {
            compose.onNodeWithTag("stats_screen").performScrollToKey("stats_stage_$stage")
            compose.onNodeWithTag("stats_stage_$stage")
                .assertTextContains(stageNames[stage - 1], substring = true)
        }
        for (level in 1..15) {
            compose.onNodeWithTag("stats_screen").performScrollToKey("stats_level_$level")
            compose.onNodeWithTag("stats_row_$level").assertExists()
                .assertTextContains("Уровень $level · ${rows[level - 1].word.uppercase()}")
            assertLevelTextFits(level)
        }
        compose.onNodeWithTag("stats_screen").performScrollToKey("stats_data_section")
        compose.onNodeWithTag("stats_data_heading").assertTextEquals("Сброс прогресса")
        compose.onNodeWithTag("stats_reset_button").assertTextEquals("Начать кампанию «Обычная» заново")
    }

    @Test fun ungroupedStatisticsShowsAllRowsAndKeepsExpansion() {
        val stats = statistics().copy(stages = emptyList())
        compose.setContent { WordsTheme { StatsScreen(StatsUiState(loading = false, statistics = stats)) } }
        compose.onNodeWithTag("stats_stage_1").assertDoesNotExist()
        for (row in stats.levels) {
            compose.onNodeWithTag("stats_screen").performScrollToKey("stats_level_${row.number}")
            compose.onNodeWithTag("stats_row_${row.number}").assertExists()
        }
        compose.onNodeWithTag("stats_toggle_15").performScrollTo().performClick()
        compose.onNodeWithTag("stats_hints_15", useUnmergedTree = true)
            .assertTextEquals("Подсказок использовано: 19")
    }

    @Test fun untitledGroupsKeepAllLevelRows() {
        val grouped = statistics()
        val untitled = grouped.copy(stages = grouped.stages.map { it.copy(stage = it.stage.copy(titleKey = null)) })
        compose.setContent { WordsTheme { StatsScreen(StatsUiState(loading = false, statistics = untitled)) } }

        compose.onNodeWithTag("stats_stage_1").assertDoesNotExist()
        for (row in untitled.levels) {
            compose.onNodeWithTag("stats_screen").performScrollToKey("stats_level_${row.number}")
            compose.onNodeWithTag("stats_row_${row.number}").assertExists()
        }
    }

    @Test fun loadingReadErrorAndUnavailableCampaignDoNotPretendToBeZero() {
        val state = mutableStateOf(StatsUiState())
        compose.setContent { WordsTheme { StatsScreen(state.value) } }
        compose.onNodeWithTag("stats_loading").assertTextEquals("Загрузка статистики…")
        compose.runOnIdle { state.value = StatsUiState(loading = false, error = true) }
        compose.onNodeWithTag("stats_error").assertTextEquals("Не удалось прочитать статистику.")
        compose.onNodeWithTag("stats_summary").assertDoesNotExist()
        compose.runOnIdle { state.value = StatsUiState(loading = false) }
        compose.onNodeWithTag("stats_unavailable").assertTextEquals("Статистика доступна для кампании.")
        compose.onNodeWithTag("stats_summary").assertDoesNotExist()
    }

    private fun assertLevelTextFits(level: Int) {
        val textNodes = compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and
                hasAnyAncestor(hasTestTag("stats_row_$level")), useUnmergedTree = true,
        ).fetchSemanticsNodes()
        assertTrue("Every summary field must expose readable text", textNodes.size >= 4)
        textNodes.forEach { node ->
            val action = requireNotNull(node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action)
            val layouts = mutableListOf<TextLayoutResult>()
            assertTrue("Text layout must be available", action(layouts))
            assertTrue("Text layout must not be empty", layouts.isNotEmpty())
            layouts.forEach { assertTextLayoutFits(it, "level=$level") }
        }
    }

    @Test fun resetDialogRequiresConfirmationIsReadableByTalkBackAndCancelIsFirstInFocusOrder() {
        val state = mutableStateOf(StatsUiState(loading = false, statistics = statistics()))
        var confirms = 0
        var cancels = 0
        compose.setContent {
            WordsTheme {
                StatsScreen(
                    state = state.value,
                    onRequestReset = { state.value = state.value.copy(resetConfirmVisible = true) },
                    onConfirmReset = { confirms++ },
                    onDismissReset = { cancels++; state.value = state.value.copy(resetConfirmVisible = false) },
                )
            }
        }
        compose.onNodeWithTag("stats_reset_dialog").assertDoesNotExist()
        compose.onNodeWithTag("stats_screen").performScrollToKey("stats_data_section")
        compose.onNodeWithTag("stats_data_heading").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNodeWithTag("stats_reset_button").performClick()

        compose.onNodeWithTag("stats_reset_dialog")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Начать кампанию «Обычная» заново?"))
        compose.onNodeWithTag("stats_reset_dialog_message")
            .assertIsDisplayed()
            .assertTextEquals("Прогресс кампании «Обычная» и найденные в ней слова будут удалены. Это нельзя отменить.")
        compose.onNodeWithTag("stats_reset_cancel").assertIsDisplayed()
        compose.onNodeWithTag("stats_reset_confirm").assertIsDisplayed()

        // Кнопка отмены стоит первой визуально и первая в порядке обхода/фокуса.
        // В Compose фокус движется в порядке фокусируемых узлов дерева семантики;
        // BasicAlertDialog живёт в отдельном окне, поэтому надёжнее проверять сам
        // порядок узлов и их фокусируемость, а не moveFocus менеджера основной композиции.
        val cancelBounds = compose.onNodeWithTag("stats_reset_cancel").fetchSemanticsNode().boundsInRoot
        val confirmBounds = compose.onNodeWithTag("stats_reset_confirm").fetchSemanticsNode().boundsInRoot
        assertTrue(cancelBounds.left <= confirmBounds.left)
        for (tag in listOf("stats_reset_cancel", "stats_reset_confirm")) {
            assertNotNull(compose.onNodeWithTag(tag).fetchSemanticsNode()
                .config.getOrNull(SemanticsActions.RequestFocus))
        }
        val traversalOrder = LinkedHashMap<String, Int>()
        fun SemanticsNode.collectFocusableOrder() {
            val tag = config.getOrNull(SemanticsProperties.TestTag)
            if (tag != null && tag in listOf("stats_reset_cancel", "stats_reset_confirm") &&
                config.getOrNull(SemanticsActions.RequestFocus) != null && tag !in traversalOrder
            ) {
                traversalOrder[tag] = traversalOrder.size
            }
            children.forEach { it.collectFocusableOrder() }
        }
        compose.onNodeWithTag("stats_reset_dialog", useUnmergedTree = true)
            .fetchSemanticsNode().collectFocusableOrder()
        assertEquals(0, traversalOrder.getValue("stats_reset_cancel"))
        assertEquals(1, traversalOrder.getValue("stats_reset_confirm"))

        compose.onNodeWithTag("stats_reset_cancel").performClick()
        compose.onNodeWithTag("stats_reset_dialog").assertDoesNotExist()
        assertEquals(0, confirms)
        assertEquals(1, cancels)

        compose.onNodeWithTag("stats_reset_button").performClick()
        compose.onNodeWithTag("stats_reset_confirm").performClick()
        assertEquals(1, confirms)
    }

    @Test fun resetThroughViewModelRequiresConfirmationAndClearsProgressKeepsWelcome() = runTest {
        val dir = temporary.newFolder("stats-reset")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            fun store(name: String) = PreferenceDataStoreFactory.create(
                storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) {
                    File(dir, name).absolutePath.toPath()
                },
                scope = scope,
            )
            val progressStore = store("progress.json")
            val campaignJson = """{"version":2,"countMinLength":4,
                "stages":[{"number":1,"firstLevel":1,"lastLevel":2}],
                "levels":[
                    {"number":1,"word":"картотека","stage":1,"requiredStars":1,"tasks":[{"id":"c1","type":"T1","n":1}]},
                    {"number":2,"word":"трактор","stage":1,"requiredStars":1,"tasks":[{"id":"c2","type":"T1","n":1}]}
                ]}"""
            val campaign = CampaignJson.decode(campaignJson)
            val index = WordIndex(listOf("крот", "кора"))
            val progressRepo = ProgressRepository(
                dataStore = progressStore,
                installEvidence = { InstallEvidence.FRESH_INSTALL },
                hadLocalStateAtStartup = false,
            )
            assertEquals(WelcomeState.SHOW, progressRepo.resolveWelcomeState())
            assertTrue(progressRepo.markWelcomeDone())
            progressRepo.migrateCampaign(campaign, index)
            progressRepo.submitCampaignAnswer(campaign, 1, "крот", index)

            val vm = StatsViewModel(
                levels = LevelsRepository(readCampaign = { campaignJson }),
                progress = progressRepo,
                words = WordRepository(readWords = { "картотека\nтрактор\nкрот\nкора" }),
            )
            val returned = mutableStateOf(0)
            compose.setContent {
                val state = vm.uiState.collectAsState().value
                androidx.compose.runtime.LaunchedEffect(state.resetCompleted) {
                    if (state.resetCompleted) returned.value++
                }
                WordsTheme {
                    StatsScreen(
                        state = state,
                        onRequestReset = vm::onRequestReset,
                        onConfirmReset = vm::onConfirmReset,
                        onDismissReset = vm::onDismissReset,
                    )
                }
            }
            compose.waitUntil(10_000) { vm.uiState.value.statistics != null }
            compose.onNodeWithTag("stats_screen").performScrollToKey("stats_data_section")
            compose.onNodeWithTag("stats_reset_button").performClick()
            compose.onNodeWithTag("stats_reset_cancel").performClick()

            assertEquals(0, returned.value)
            assertEquals(2, progressRepo.observeCampaignProgress().first().highestUnlockedLevel)

            compose.onNodeWithTag("stats_reset_button").performClick()
            compose.onNodeWithTag("stats_reset_confirm").performClick()
            compose.waitUntil(10_000) { returned.value == 1 }

            val afterProgress = progressRepo.observeCampaignProgress().first()
            assertEquals(CampaignProgress(), afterProgress)
            assertEquals(1, afterProgress.highestUnlockedLevel)
            assertEquals(WelcomeState.DONE, progressRepo.resolveWelcomeState())
            assertTrue(
                progressStore.data.first().asMap().keys.none {
                    it.name == "campaignProgressV2Archive" || it.name.startsWith("campaignProgressV2Archive.")
                },
            )
        } finally {
            scope.cancel()
            scope.coroutineContext.job.join()
        }
    }
}
