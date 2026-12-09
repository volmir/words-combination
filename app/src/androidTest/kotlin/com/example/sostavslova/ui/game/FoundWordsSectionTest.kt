package com.example.sostavslova.ui.game

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import com.example.sostavslova.core.CampaignLevel
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.CurrentCampaignLevel
import com.example.sostavslova.core.GameState
import com.example.sostavslova.core.RussianPlural
import com.example.sostavslova.ui.assertTextLayoutFits
import com.example.sostavslova.ui.theme.WordsTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FoundWordsSectionTest {
    @get:Rule val compose = createComposeRule()
    // Synthetic words only: 49 three-letter, 49 four-letter and 48 five-letter strings.
    private val letters = "абвгдежзиклмнопрстуфхцчшщэюя"
    private val words = List(146) { index ->
        "а".repeat(1 + index % 3) + letters[index / 3 / letters.length] + letters[index / 3 % letters.length]
    } + "демонстрационное"

    private fun state(found: List<String>, countMinLength: Int = 4): GameUiState {
        val game = GameState("а".repeat(30), words, found)
        val campaign = CampaignLevel(1, game.word, 1, 1, listOf(
            CampaignTask.T1("count", 150),
            CampaignTask.T2("initial", 'а', 10),
        ))
        return GameUiState(loading = false, game = game, statistics = game.statistics(),
            countMinLength = countMinLength,
            totalLevels = 15, campaignLevel = CurrentCampaignLevel(campaign, game))
    }

    @Test fun emptyStateShowsEveryLengthAndKeepsEmptyGroupsCollapsed() {
        val state = mutableStateOf(state(emptyList()))
        compose.setContent {
            WordsTheme {
                GameScreen(state.value, {}, {}, {}, {})
            }
        }
        compose.onAllNodesWithTag("game_found_summary").assertCountEquals(1)
        compose.onNodeWithTag("game_found_summary").performScrollTo()
            .assertTextEquals("Найденные слова · 0/147")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Heading, Unit))
        compose.onNodeWithTag("game_found_counted").performScrollTo()
            .assertTextEquals("Слов от 4 букв: 0")
            .assertContentDescriptionEquals("В заданиях T1 и T2 учитываются слова от 4 букв. В остальных заданиях действуют свои условия. Найдено слов от 4 букв: 0.")
        val stateBeforeHelp = state.value
        assertRulesDialog()
        assertEquals(stateBeforeHelp, state.value)
        compose.onNodeWithTag("game_found_rules_button").assertContentDescriptionEquals("Правила зачёта слов")
        for (row in state.value.statistics.rows) {
            val expectedTitle = "${row.length} ${RussianPlural.letters(row.length)}"
            compose.onNodeWithTag("level_found_group_${row.length}").performScrollTo()
                .assertHasNoClickAction()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Свёрнута"))
                .assertTextContains(expectedTitle)
                .assertTextContains("0/${row.total}")
            compose.onNodeWithTag("game_found_words_${row.length}").assertDoesNotExist()
        }
        compose.onNodeWithTag("game_word_statistics").assertDoesNotExist()
        compose.onAllNodesWithText("Статистика слов").assertCountEquals(0)
        compose.onAllNodesWithText("Статистика по слову", substring = true).assertCountEquals(0)
        assertTextFits()
    }

    @Test fun foundGroupsUseStatisticsAlphabeticalWordsAndBoldLastFound() {
        val state = mutableStateOf(state(emptyList()))
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            WordsTheme {
                GameScreen(state.value, {}, {}, {}, {})
            }
        }
        compose.runOnIdle { state.value = state(words.take(146)) }
        compose.onNodeWithTag("game_found_summary").performScrollTo().assertTextEquals("Найденные слова · 146/147")
        compose.onNodeWithTag("game_found_counted").performScrollTo()
            .assertTextEquals("Слов от 4 букв: 97")
        compose.onAllNodesWithText("Найденные слова", substring = true).assertCountEquals(1)
        compose.onAllNodesWithText("Найдено", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("Статистика слов").assertCountEquals(0)

        val lastFound = words[145]
        val foundByLength = words.take(146).groupBy { it.length }.toSortedMap()
        for ((length, found) in foundByLength) {
            val expected = if (length == lastFound.length) "Раскрыта" else "Свёрнута"
            val expectedTitle = "$length ${RussianPlural.letters(length)}"
            compose.onNodeWithTag("level_found_group_$length").performScrollTo()
                .assertHasClickAction()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expected))
                .assertTextContains(expectedTitle)
                .assertTextContains("${found.size}/${found.size}")
        }
        val emptyGroup = state.value.statistics.rows.single { it.found == 0 }
        compose.onNodeWithTag("level_found_group_${emptyGroup.length}").performScrollTo()
            .assertHasNoClickAction()
            .assertTextContains("${emptyGroup.length} ${RussianPlural.letters(emptyGroup.length)}")
            .assertTextContains("0/${emptyGroup.total}")
        for (length in listOf(3, 5)) {
            compose.onNodeWithTag("game_found_words_$length").assertDoesNotExist()
        }

        assertEquals(foundByLength.getValue(lastFound.length).sorted(), wordTexts(lastFound.length))
        assertBold(lastFound, true)
        assertBold(foundByLength.getValue(lastFound.length).first { it != lastFound }, false)
        for (word in foundByLength.getValue(3)) {
            compose.onNodeWithText(word).assertDoesNotExist()
        }

        compose.onNodeWithTag("level_found_group_3").performScrollTo().performClick()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Раскрыта"))
        compose.onNodeWithTag("game_found_words_3").assertExists()
        assertEquals(foundByLength.getValue(3).sorted(), wordTexts(3))
        for (word in foundByLength.getValue(3)) {
            compose.onNodeWithText(word).assertHasNoClickAction()
                .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.CustomActions))
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Role))
        }

        // A manually collapsed last-found group stays collapsed after recreation.
        compose.onNodeWithTag("level_found_group_${lastFound.length}").performScrollTo().performClick()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Свёрнута"))
        compose.onNodeWithTag("game_found_words_${lastFound.length}").assertDoesNotExist()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("level_found_group_${lastFound.length}")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Свёрнута"))
        compose.onNodeWithTag("game_found_words_${lastFound.length}").assertDoesNotExist()
        compose.onNodeWithTag("level_found_group_3")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Раскрыта"))

        // The next found word reopens its own length group and is highlighted.
        compose.runOnIdle { state.value = state(words) }
        compose.onNodeWithTag("game_found_counted").performScrollTo()
            .assertTextEquals("Слов от 4 букв: 98")
        val newest = words.last()
        compose.onNodeWithTag("level_found_group_${newest.length}").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Раскрыта"))
        compose.onNodeWithText(newest).performScrollTo().assertIsDisplayed().assertHasNoClickAction()
        assertBold(newest, true)
        compose.onNodeWithTag("level_found_group_${lastFound.length}")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Свёрнута"))
        assertTextFits()
    }

    @Test fun countedSubtitleAndSingleNoteFollowConfiguredCountMinLength() {
        val threeLetter = words.filter { it.length == 3 }.take(2)
        val state = mutableStateOf(state(threeLetter, countMinLength = 4))
        compose.setContent {
            WordsTheme {
                GameScreen(state.value, {}, {}, {}, {})
            }
        }
        compose.onNodeWithTag("game_found_summary").performScrollTo()
            .assertTextEquals("Найденные слова · 2/147")
        compose.onNodeWithTag("game_found_counted").performScrollTo()
            .assertTextEquals("Слов от 4 букв: 0")
        assertRulesDialog()
        compose.onNodeWithTag("level_found_group_3").performScrollTo().assertTextContains("3 буквы")
            .assertTextContains("2/49")
        compose.onNodeWithTag("level_found_group_4").performScrollTo().assertTextContains("4 буквы")
            .assertTextContains("0/49")

        val mixed = threeLetter + words.filter { it.length == 4 }.take(3) + words.filter { it.length == 5 }.take(1)
        compose.runOnIdle { state.value = state(mixed, countMinLength = 5) }
        compose.onNodeWithTag("game_found_summary").performScrollTo()
            .assertTextEquals("Найденные слова · 6/147")
        compose.onNodeWithTag("game_found_counted").performScrollTo()
            .assertTextEquals("Слов от 5 букв: 1")
        assertRulesDialog()
        compose.onNodeWithTag("level_found_group_3").performScrollTo().assertTextContains("2/49")
        compose.onNodeWithTag("level_found_group_4").performScrollTo().assertTextContains("3/49")
        compose.onNodeWithTag("level_found_group_5").performScrollTo().assertTextContains("1/48")
        compose.onNodeWithText("Наберите 150 слов от 5 букв").performScrollTo().assertExists()
        compose.onNodeWithText("Найдите 10 слов на букву «а» (слова от 5 букв)").performScrollTo().assertExists()
        assertTextFits()

        compose.runOnIdle { state.value = state(mixed, countMinLength = 3) }
        compose.onNodeWithTag("game_found_counted").performScrollTo()
            .assertTextEquals("Слов от 3 букв: 6")
        compose.onNodeWithTag("game_found_counted_note").assertDoesNotExist()
    }

    @Test fun twoLetterWordsStayInOverallCountAndFollowTheConfiguredThreshold() {
        val game = GameState("карточка", listOf("ар", "рак", "карта"), listOf("ар", "рак", "карта"))
        val snapshot = mutableStateOf(GameUiState(loading = false, game = game,
            statistics = game.statistics(), countMinLength = 3))
        compose.setContent { WordsTheme { GameScreen(snapshot.value, {}, {}, {}, {}) } }
        compose.onNodeWithTag("game_found_summary").performScrollTo()
            .assertTextEquals("Найденные слова · 3/3")
        compose.onNodeWithTag("game_found_counted").performScrollTo()
            .assertTextEquals("Слов от 3 букв: 2")

        compose.runOnIdle { snapshot.value = snapshot.value.copy(countMinLength = 4) }
        compose.onNodeWithTag("game_found_summary").performScrollTo()
            .assertTextEquals("Найденные слова · 3/3")
        compose.onNodeWithTag("game_found_counted").performScrollTo()
            .assertTextEquals("Слов от 4 букв: 1")
    }

    @Test fun largestInstalledLevelShowsEveryLengthTotalWithAllGroupsExpanded() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val campaign = com.example.sostavslova.data.CampaignJson.decode(
            context.assets.open("campaign.json").bufferedReader().use { it.readText() })
        val index = com.example.sostavslova.core.WordIndex(
            context.assets.open("words.txt").bufferedReader().use { it.readLines() })
        val games = campaign.levels.map { it to GameState.start(it.word, index) }
        val (level, initial) = games.maxBy { it.second.total }
        val game = initial.copy(found = initial.allWords)
        assertEquals("Largest level of the installed Ordinary campaign", 588, game.foundCount)
        val snapshot = GameUiState(loading = false, game = game, statistics = game.statistics(),
            countMinLength = campaign.countMinLength,
            totalLevels = campaign.levels.size, campaignLevel = CurrentCampaignLevel(level, game))
        compose.setContent {
            WordsTheme {
                GameScreen(snapshot, {}, {}, {}, {})
            }
        }
        val counted = game.countedFoundCount(campaign.countMinLength)
        val countedLetters = RussianPlural.form(campaign.countMinLength, "буквы", "букв", "букв")
        compose.onNodeWithTag("game_found_counted").performScrollTo()
            .assertTextEquals("Слов от ${campaign.countMinLength} $countedLetters: $counted")
        assertRulesDialog()
        for (row in snapshot.statistics.rows) {
            val group = compose.onNodeWithTag("level_found_group_${row.length}")
            group.performScrollTo()
            if (group.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription) != "Раскрыта") {
                group.performClick()
            }
            compose.onNodeWithTag("game_found_words_${row.length}").assertExists()
            val lastWord = game.found.filter { it.length == row.length }.max()
            compose.onNodeWithText(lastWord).performScrollTo().assertIsDisplayed().assertHasNoClickAction()
            val title = "${row.length} ${RussianPlural.letters(row.length)}"
            group.assertTextEquals(title, "${row.found}/${row.total}")
                .assertContentDescriptionEquals("$title, найдено ${row.found} из ${row.total}, Раскрыта, Действие: свернуть")
        }
        compose.onNodeWithTag("game_word_statistics").assertDoesNotExist()
        compose.onNodeWithText("Значение слова").assertDoesNotExist()
        for (row in snapshot.statistics.rows) {
            compose.onNodeWithTag("level_found_group_${row.length}").performScrollTo().performClick()
            compose.onNodeWithTag("game_found_words_${row.length}").assertDoesNotExist()
        }
    }

    private fun assertRulesDialog() {
        compose.onNodeWithTag("game_found_rules_button").performScrollTo()
            .assertContentDescriptionEquals("Правила зачёта слов").performClick()
        compose.onNodeWithTag("game_found_rules_dialog").assertExists()
        compose.onNodeWithTag("game_found_rules_explanation").assertTextEquals(
            "Все найденные слова от 2 букв учитываются в общей статистике.\n\n" +
                "Слова от 3 букв могут засчитываться в заданиях и достижениях, а также пополнять запас подсказок.\n\n" +
                "Для каждого задания действуют свои условия зачёта слов.")
        compose.onAllNodesWithText("До ", substring = true).assertCountEquals(0)
        compose.onNodeWithTag("game_found_rules_close").performClick()
    }

    private fun wordTexts(length: Int): List<String> = compose.onAllNodes(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) and
            hasAnyAncestor(hasTestTag("game_found_words_$length")),
        useUnmergedTree = true,
    ).fetchSemanticsNodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    private fun assertBold(word: String, bold: Boolean) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(word).fetchSemanticsNode()
            .config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        val weight = layouts.single().layoutInput.style.fontWeight
        if (bold) assertEquals(FontWeight.Bold, weight) else assertNotEquals(FontWeight.Bold, weight)
    }

    private fun assertTextFits() {
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes().forEach { node ->
                val layouts = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                layouts.forEach { layout ->
                    assertTextLayoutFits(layout, "native, " +
                        "tag=${node.config.getOrNull(SemanticsProperties.TestTag)}")
                }
            }
        compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { node ->
            val minimum = 48f * compose.density.density - 1f
            assertTrue(node.size.toString(), node.size.width >= minimum && node.size.height >= minimum)
        }
    }
}
