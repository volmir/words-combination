package com.example.sostavslova.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.R
import com.example.sostavslova.core.AchievementRules
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.data.CampaignDescriptor
import com.example.sostavslova.di.AppContainer
import com.example.sostavslova.di.LocalAppContainer
import com.example.sostavslova.ui.theme.WordsTheme
import com.example.sostavslova.ui.assertTextLayoutFits
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Locale

class RulesScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun rulesAndAchievementsFitAtLargeFontOnNarrowScreen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                WordsTheme {
                    Box(Modifier.requiredWidth(320.dp)) { RulesScreen() }
                }
            }
        }
        compose.onNodeWithTag("rules_achievements").assertExists()
        compose.onNodeWithText(context.getString(R.string.rules_achievements_title))
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("rules_achievements_intro")
            .assertTextEquals(context.getString(R.string.rules_achievements_intro))
            .assertTextContains("без платных подсказок", substring = true)
            .assertTextContains("Бесплатная первая буква загадки не влияет", substring = true)
        compose.onNodeWithTag("rules_achievement_no_hints_condition")
            .assertTextEquals("Пройти уровень без платных подсказок")
        val expected = listOf(
            Triple(LevelAchievement.NO_HINTS, R.string.achievement_no_hints, context.getString(R.string.achievement_no_hints_condition)),
            Triple(LevelAchievement.EXPERT, R.string.achievement_expert, context.getString(R.string.achievement_expert_condition)),
            Triple(LevelAchievement.COLLECTOR, R.string.achievement_collector, context.getString(R.string.achievement_collector_condition)),
            Triple(LevelAchievement.EXPLORER, R.string.achievement_explorer, context.getString(R.string.achievement_explorer_condition)),
            Triple(LevelAchievement.LONG_WORD, R.string.achievement_long_word,
                context.getString(R.string.achievement_long_word_condition, AchievementRules.LONG_WORD_LENGTH)),
            Triple(LevelAchievement.LONG_WORD_MASTER, R.string.achievement_long_word_master,
                context.getString(R.string.achievement_long_word_master_condition,
                    AchievementRules.LONG_WORD_MASTER_COUNT, AchievementRules.LONG_WORD_LENGTH)),
            Triple(LevelAchievement.GIANT, R.string.achievement_giant,
                context.getString(R.string.achievement_giant_condition, AchievementRules.GIANT_LENGTH)),
        )
        // Правила и AchievementStrip используют один и тот же порядок активных видов.
        assertEquals(expected.map { it.first }, LevelAchievement.active)
        assertFalse(LevelAchievement.STRAIGHT_A in LevelAchievement.active)
        // Общие правила показывают долю без числа уровня и без привязки к конкретному словарю.
        for (achievement in listOf(LevelAchievement.EXPERT, LevelAchievement.COLLECTOR,
            LevelAchievement.EXPLORER)) {
            val condition = expected.first { it.first == achievement }.third
            assertFalse("Правила не должны содержать число уровня: $condition",
                condition.any { it.isDigit() })
            assertFalse("Правила не должны содержать порог «из»: $condition", " из " in condition)
        }
        var previousBottom = compose.onNodeWithTag("rules_item_8").getUnclippedBoundsInRoot().bottom
        val introBounds = compose.onNodeWithTag("rules_achievements_intro").getUnclippedBoundsInRoot()
        assertTrue(introBounds.top >= previousBottom)
        previousBottom = introBounds.bottom
        expected.forEach { (achievement, name, condition) ->
            val tag = "rules_achievement_${achievement.name.lowercase(Locale.ROOT)}"
            val row = compose.onNodeWithTag(tag)
            val bounds = row.getUnclippedBoundsInRoot()
            assertTrue("Порядок достижений: $achievement", bounds.top >= previousBottom)
            previousBottom = bounds.bottom
            compose.onNodeWithTag("${tag}_name").assertTextEquals(context.getString(name))
            compose.onNodeWithTag("${tag}_condition").assertTextEquals(condition)
            compose.onNodeWithTag("${tag}_icon").assertExists().assertHasNoClickAction()
        }
        val note = compose.onNodeWithTag("rules_achievements_note")
        assertTrue(note.getUnclippedBoundsInRoot().top >= previousBottom)
        note.assertTextEquals(
            "Каждый вид награды можно получить один раз на каждом уровне. " +
                "Полученные награды сохраняются до сброса кампании. Доступность зависит от словаря уровня. " +
                "Например, для «Гиганта мысли» в нём должно быть хотя бы 2 слова от 9 букв.",
        )
        val legend = compose.onNodeWithText(context.getString(R.string.rules_colors_title))
        assertTrue(legend.getUnclippedBoundsInRoot().top >= note.getUnclippedBoundsInRoot().bottom)
        expected.forEach { (achievement, _, _) ->
            val tag = "rules_achievement_${achievement.name.lowercase(Locale.ROOT)}"
            compose.onNodeWithTag("${tag}_name").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("${tag}_condition").performScrollTo().assertIsDisplayed()
        }
        legend.performScrollTo().assertIsDisplayed()
        for ((section, count) in listOf("rules_items" to 8, "rules_achievements" to 17)) {
            val layouts = compose.onAllNodes(
                hasAnyAncestor(hasTestTag(section)) and
                    SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
                useUnmergedTree = true,
            ).fetchSemanticsNodes()
            assertEquals(section, count, layouts.size)
            layouts.forEach { node ->
                val results = mutableListOf<TextLayoutResult>()
                val action = requireNotNull(node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action)
                assertTrue(action(results))
                assertTrue(results.isNotEmpty())
                results.forEach { assertTextLayoutFits(it, "Правила: 320 dp, fontScale 2.0") }
            }
        }
    }

    @Test fun colorLegendExplainsActiveLevelStatesAndRemainsReachable() {
        val nightMode = mutableStateOf(Configuration.UI_MODE_NIGHT_NO)
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode.value
            }
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                WordsTheme { RulesScreen() }
            }
        }
        for ((mode, locked, available) in listOf(
            Triple(Configuration.UI_MODE_NIGHT_NO, "Серый", "Белый"),
            Triple(Configuration.UI_MODE_NIGHT_YES, "Почти чёрный", "Тёмно-серый"),
        )) {
            compose.runOnIdle { nightMode.value = mode }
            compose.onNodeWithText("Цвета уровней").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("rules_level_color_passed").assertDoesNotExist()
            val descriptions = listOf(
                "rules_level_color_locked" to "$locked — уровень пока закрыт.",
                "rules_level_color_available" to "$available — уровень доступен, но ещё не пройден.",
                "rules_level_color_all_stars" to "Золотистый — уровень пройден и все звёзды собраны.",
            )
            for ((tag, text) in descriptions) {
                compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertTextEquals(text)
            }
        }
    }

    @Test fun rulesListContainsEightItemsWithoutCampaign() {
        compose.setContent { WordsTheme { RulesScreen() } }
        compose.onNodeWithTag("rules_campaigns").assertDoesNotExist()
        for (index in 1..8) {
            compose.onNodeWithTag("rules_item_$index").performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithTag("rules_item_9").assertDoesNotExist()
        compose.onNodeWithTag("rules_item_2").performScrollTo()
            .assertTextContains("может продвинуть сразу несколько заданий", substring = true)
            .assertTextContains("5 или 6 букв", substring = true)
        assertAllTasksRequired()
        val item3 = "3. Не все уменьшительные и разговорные формы слов включены в игровой словарь. " +
            "Некоторые слова, закрепившиеся в языке, принимаются."
        compose.onNodeWithTag("rules_item_3").performScrollTo().assertTextEquals(item3)
        val item7 = "7. Подсказки открывают буквы ответов из ещё не выполненных заданий и в конце показывают ответ целиком. " +
            "Каждый уровень задаёт начальный запас подсказок. " +
            "Платные подсказки расходуют этот запас, но не уменьшают число заработанных звёзд. " +
            "За каждые 4 найденных слова от трёх букв добавляется одна подсказка. Первая буква ответа в загадке открывается бесплатно."
        compose.onNodeWithTag("rules_item_7").performScrollTo().assertTextEquals(item7)
        val item8 = "8. Игровой словарь содержит преимущественно существительные в начальной форме, " +
            "а также некоторые слова других частей речи. Существительные, употребляемые только во множественном числе, " +
            "например «ножницы» и «часы», также могут приниматься."
        compose.onNodeWithTag("rules_item_8").performScrollTo().assertTextEquals(item8)
    }

    @Test fun passingRuleMatchesBundledCampaign() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val container = AppContainer(context)
        val campaign = runBlocking { container.campaignRegistry.context("normal15").campaign }
        val descriptors = runBlocking { container.campaignRegistry.catalog().descriptors }
        assertEquals(15, campaign.levels.size)
        assertEquals(6, campaign.stages.size)
        assertEquals(49, campaign.maxStars)
        assertTrue(campaign.levels.all { it.requiredStars == it.maxStars })

        compose.setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                WordsTheme { RulesScreen(descriptors) }
            }
        }
        assertAllTasksRequired()
        compose.onNodeWithTag("rules_item_6").performScrollTo().assertTextEquals(
            "6. Этапы служат для группировки уровней на карте. " +
                "Финал и статус «Мастер» открываются за все звёзды выбранной кампании. " +
                "Салют появляется при завершении кампании, если включены анимации.",
        )
        val headers = listOf("Кампания", "Уровней", "Заданий")
        for (header in headers) {
            campaignCell("rules_campaign_header", header).performScrollTo().assertIsDisplayed()
                .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        }
        val titles = linkedMapOf("short10" to "Короткая", "normal15" to "Обычная", "long20" to "Длинная",
            "themes10" to "Путешествие по темам", "trials9" to "Девять испытаний")
        assertEquals(titles.keys.toList(), descriptors.map { it.key })
        assertCampaignCellCount(18)
        var previousBottom = compose.onNodeWithTag("rules_campaign_header").getUnclippedBoundsInRoot().bottom
        for ((key, title) in titles) {
            val descriptor = descriptors.single { it.key == key }
            val row = compose.onNodeWithTag("rules_campaign_$key").getUnclippedBoundsInRoot()
            assertTrue("Порядок кампаний: $title", row.top >= previousBottom)
            previousBottom = row.bottom
            assertCampaignRow(descriptor, title)
        }
        compose.onNodeWithText(context.getString(R.string.rules_campaigns_length))
            .performScrollTo().assertIsDisplayed()
            .assertTextContains("Короткая, Обычная и Длинная — классические кампании", substring = true)
            .assertTextContains("В «Путешествии по темам» у каждого уровня своя тема", substring = true)
            .assertTextContains("В «Девяти испытаниях» на каждом уровне одно задание", substring = true)
            .assertTextContains("Прогресс сохраняется отдельно", substring = true)
        compose.onNodeWithTag("rules_item_1").performScrollTo()
            .assertTextContains("учитываются в общей статистике", substring = true)
    }

    @Test fun campaignTableUsesSingleCatalogEntry() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val descriptor = runBlocking {
            AppContainer(context).campaignRegistry.catalog().requireDescriptor("normal15")
        }.copy(levelCount = 2, maxStars = 6)
        compose.setContent { WordsTheme { RulesScreen(listOf(descriptor)) } }

        assertCampaignCellCount(6)
        assertCampaignRow(descriptor, "Обычная")
        compose.onNodeWithTag("rules_campaign_short10").assertDoesNotExist()
        compose.onNodeWithTag("rules_campaign_long20").assertDoesNotExist()
    }

    @Test fun campaignTableFitsAtLargeFontInBothThemes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val descriptors = runBlocking { AppContainer(context).campaignRegistry.catalog().descriptors }
        val nightMode = mutableStateOf(Configuration.UI_MODE_NIGHT_NO)
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode.value
            }
            CompositionLocalProvider(
                LocalConfiguration provides configuration,
                LocalDensity provides Density(LocalDensity.current.density, 2f),
            ) {
                WordsTheme {
                    Box(Modifier.requiredWidth(320.dp)) { RulesScreen(descriptors) }
                }
            }
        }

        for (mode in listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES)) {
            compose.runOnIdle { nightMode.value = mode }
            assertCampaignCellCount(18)
            val table = compose.onNodeWithTag("rules_campaign_table").getUnclippedBoundsInRoot()
            val screen = compose.onNodeWithTag("rules_screen").getUnclippedBoundsInRoot()
            assertTrue(table.left >= screen.left && table.right <= screen.right)
            for (node in compose.onAllNodes(campaignCells, useUnmergedTree = true).fetchSemanticsNodes()) {
                val layouts = mutableListOf<TextLayoutResult>()
                val action = requireNotNull(node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action)
                assertTrue(action(layouts))
                assertTrue(layouts.isNotEmpty())
                layouts.forEach { assertTextLayoutFits(it, "Таблица кампаний: 320 dp, fontScale 2.0, uiMode $mode") }
            }
        }
    }

    private val campaignCells = hasAnyAncestor(hasTestTag("rules_campaign_table")) and
        SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

    private fun assertCampaignCellCount(count: Int) {
        compose.onAllNodes(campaignCells, useUnmergedTree = true).assertCountEquals(count)
    }

    private fun campaignCell(rowTag: String, text: String) =
        compose.onNode(hasAnyAncestor(hasTestTag(rowTag)) and hasText(text))

    private fun assertCampaignRow(descriptor: CampaignDescriptor, title: String) {
        val rowTag = "rules_campaign_${descriptor.key}"
        val cells = compose.onAllNodes(hasAnyAncestor(hasTestTag(rowTag)) and
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        cells.assertCountEquals(3)
        for ((index, text) in listOf(title, descriptor.levelCount.toString(), descriptor.maxStars.toString()).withIndex()) {
            cells[index].performScrollTo().assertTextEquals(text).assertIsDisplayed()
        }
        compose.onNodeWithText("$title (${descriptor.levelCount})").assertDoesNotExist()
    }

    private fun assertAllTasksRequired() {
        compose.onNodeWithTag("rules_item_4").performScrollTo().assertTextEquals(
            "4. За каждое выполненное задание даётся звезда. " +
                "Для прохождения уровня необходимо выполнить все задания и получить все звёзды.",
        )
        compose.onNodeWithText("заданий можно пропустить", substring = true, ignoreCase = true)
            .assertDoesNotExist()
    }
}
