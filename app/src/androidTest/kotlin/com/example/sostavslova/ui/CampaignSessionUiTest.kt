package com.example.sostavslova.ui

import android.content.res.Configuration
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.sostavslova.core.Campaign
import com.example.sostavslova.core.CampaignLevel
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.core.CampaignStatistics
import com.example.sostavslova.data.CampaignAsset
import com.example.sostavslova.data.CampaignCatalog
import com.example.sostavslova.data.CampaignContext
import com.example.sostavslova.data.CampaignDescriptor
import com.example.sostavslova.data.CampaignProgressSlot.LONG
import com.example.sostavslova.data.CampaignProgressSlot.NORMAL
import com.example.sostavslova.data.CampaignProgressSlot.SHORT
import com.example.sostavslova.data.CampaignRiddleAsset
import com.example.sostavslova.data.CampaignSelectionCoordinator
import com.example.sostavslova.data.CampaignSession
import com.example.sostavslova.data.InputMode
import com.example.sostavslova.data.ProgressRepository
import com.example.sostavslova.data.RiddlesRepository
import com.example.sostavslova.data.WordRepository
import com.example.sostavslova.data.jsonstore.PreferenceDataStoreFactory
import com.example.sostavslova.data.jsonstore.Preferences
import com.example.sostavslova.ui.game.GameViewModel
import com.example.sostavslova.ui.levels.LevelsViewModel
import com.example.sostavslova.ui.stats.StatsViewModel
import com.example.sostavslova.ui.theme.WordsTheme
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CampaignSessionUiTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temporary = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val owners = mutableListOf<ViewModelStoreOwner>()
    private lateinit var back: OnBackPressedDispatcher

    @After fun close() = runTest {
        withContext(Dispatchers.Main) { owners.forEach { it.viewModelStore.clear() } }
        scope.coroutineContext.job.cancelAndJoin()
    }

    @Test fun switchOpensRecommendedMapAndRestoresItsPositionAndGame() = runTest {
        val fixture = Fixture(shortLevels = 12)
        val a = fixture.idle()
        val b = fixture.short
        val index = b.wordRepository.requireIndex()
        fixture.progress.migrateCampaign(b.campaign, index, SHORT)
        for (number in 1..8) {
            fixture.progress.submitCampaignAnswer(b.campaign, number,
                if (number == 1) "кот" else "крот", index, slot = SHORT)
        }
        val restoration = mount(fixture)
        openFirstLevel()
        compose.onNodeWithTag("level_header").assertTextEquals("Уровень 1 из 1")
        fixture.selection.select(SHORT.campaignKey)
        assertNotSame(a, fixture.idle())
        awaitTag("level_card_9")
        compose.onNodeWithTag("level_card_9").assertIsDisplayed()
        compose.onNodeWithTag("game_screen").assertDoesNotExist()

        compose.onNodeWithTag("levels_grid").performScrollToKey(b.campaign.levels.first().word)
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("level_card_1").assertIsDisplayed()
        openFirstLevel()
        compose.onNodeWithTag("level_header").assertTextEquals("Уровень 1 из 12")
        restoration.emulateSavedInstanceStateRestore()
        awaitTag("game_submit")
        compose.onNodeWithTag("level_header").assertTextEquals("Уровень 1 из 12")
        assertEquals(1, fixture.progress.observeCampaignProgress(SHORT).first().lastVisitedLevel)
        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithTag("levels_screen").assertIsDisplayed()
        compose.onNodeWithTag("level_card_1").assertIsDisplayed()

        compose.onNodeWithTag("app_menu").performClick()
        compose.onNodeWithText("Статистика").performClick()
        awaitTag("stats_summary")
        compose.onNodeWithTag("stats_passed_levels").assertTextEquals("Пройдено уровней", "8 из 12")
        compose.onNodeWithTag("stats_collected_stars").assertTextEquals("Собрано звёзд", "8 из 12")
    }

    @Test fun failureKeepsOldGameAndRapidRoundTripDropsItsStack() = runTest {
        val fixture = Fixture()
        val a = fixture.idle()
        mount(fixture)
        openFirstLevel()
        fixture.failShort.set(true)
        fixture.selection.select(SHORT.campaignKey)
        assertSame(a, fixture.idle())
        val error = "Не удалось загрузить кампанию или её прогресс. Повторите попытку."
        compose.waitUntil(10_000) { compose.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("game_screen").assertIsDisplayed()

        fixture.failShort.set(false)
        compose.onNodeWithText("Повторить").performClick()
        assertEquals(SHORT, fixture.idle().context.progressSlot)
        awaitTag("level_card_1")
        compose.onNodeWithTag("game_screen").assertDoesNotExist()
        openFirstLevel()
        val b = fixture.idle()
        compose.runOnIdle {
            fixture.selection.select(NORMAL.campaignKey)
            fixture.selection.select(SHORT.campaignKey)
        }
        assertNotSame(b, fixture.idle())
        awaitTag("level_card_1")
        compose.onNodeWithTag("game_screen").assertDoesNotExist()
        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithTag("levels_screen").assertIsDisplayed()
    }

    @Test fun drawerSelectsInstalledCampaignAndKeepsSelectionUntilRetryCommits() = runTest {
        val fixture = Fixture(shortLevels = 10, normalLevels = 15)
        val normal = fixture.idle()
        val short = fixture.short
        val index = short.wordRepository.requireIndex()
        fixture.progress.migrateCampaign(short.campaign, index, SHORT)
        fixture.progress.submitCampaignAnswer(short.campaign, 1, "кот", index, slot = SHORT)

        mount(fixture)
        compose.onNodeWithTag("app_campaign_title").assertTextEquals("Обычная")
        openFirstLevel()
        compose.onNodeWithTag("app_campaign_title").assertTextEquals("Обычная")
        compose.onNodeWithTag("app_menu").performClick()
        val normalRow = compose.onNodeWithTag("drawer_campaign_normal15")
        val shortRow = compose.onNodeWithTag("drawer_campaign_short10")
        val longRow = compose.onNodeWithTag("drawer_campaign_long20")
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("drawer_campaign_short10") and hasText("Звёзды 1/10"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        shortRow.assertTextEquals("Короткая (10)", "Звёзды 1/10").assertIsNotSelected()
        longRow.performScrollTo().assertTextEquals("Длинная (20)", "Звёзды 0/20").assertIsNotSelected()
        normalRow.performScrollTo().assertTextEquals("Обычная (15)", "Звёзды 0/15").assertIsSelected()
            .performClick()
        assertSame(normal, fixture.selection.state.value.session)
        assertFalse(fixture.selection.state.value.busy)

        val release = CompletableDeferred<Unit>()
        requireNotNull(fixture.selection.tryStartOperation(normal, scope) { release.await() })
        fixture.failShort.set(true)
        try {
            shortRow.performScrollTo().performClick()
            shortRow.assertIsNotEnabled().assertIsNotSelected()
            normalRow.assertIsNotEnabled().assertIsSelected()
            longRow.assertIsNotEnabled()
            assertSame(normal, fixture.selection.state.value.session)
        } finally {
            release.complete(Unit)
        }
        assertSame(normal, fixture.idle())
        compose.onNodeWithTag("drawer_campaign_error").performScrollTo().assertIsDisplayed()
        normalRow.assertIsSelected()
        fixture.failShort.set(false)
        compose.onNodeWithTag("drawer_campaign_retry").performScrollTo().performClick()
        assertEquals(SHORT, fixture.idle().context.progressSlot)
        awaitTag("level_card_2")
        compose.onNodeWithTag("level_card_2").assertIsDisplayed()
        compose.onNodeWithTag("game_screen").assertDoesNotExist()
        compose.onNodeWithTag("app_campaign_title").assertTextEquals("Короткая")

        compose.onNodeWithTag("app_menu").performClick()
        shortRow.assertIsSelected()
        compose.onNodeWithText("Статистика").performScrollTo().performClick()
        awaitTag("stats_summary")
        compose.onNodeWithTag("app_campaign_title").assertTextEquals("Короткая")
        compose.onNodeWithTag("app_menu").performClick()
        compose.onNodeWithText("Правила").performScrollTo().performClick()
        compose.onNodeWithTag("rules_campaigns").assertIsDisplayed()
        val longRulesRow = hasAnyAncestor(hasTestTag("rules_campaign_long20"))
        compose.onNode(longRulesRow and hasText("Длинная")).assertIsDisplayed()
        compose.onAllNodes(longRulesRow and hasText("20")).assertCountEquals(2)
    }

    @Test fun campaignsRemainReachableInBothThemesAtLargeFontAndSmallSize() = runTest {
        val fixture = Fixture(shortLevels = 10, normalLevels = 15)
        fixture.idle()
        val nightMode = mutableStateOf(Configuration.UI_MODE_NIGHT_NO)
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode.value
            }
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, 2f),
                LocalConfiguration provides configuration,
            ) {
                WordsTheme {
                    Box(Modifier.size(320.dp, 480.dp)) { WordsApp(fixture.selection, fixture.progress) }
                }
            }
        }
        awaitTag("level_card_1")
        compose.dismissWelcomeIfShown()
        compose.onNodeWithTag("app_menu").performClick()
        for (mode in listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES)) {
            compose.runOnIdle { nightMode.value = mode }
            for (key in listOf("short10", "normal15", "long20", "themes10", "trials9")) {
                val rowTag = "drawer_campaign_$key"
                compose.onNodeWithTag(rowTag).performScrollTo().assertIsDisplayed().assertIsEnabled()
                val textNodes = compose.onAllNodes(
                    hasAnyAncestor(hasTestTag(rowTag)) and
                        SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
                    useUnmergedTree = true,
                )
                textNodes.assertCountEquals(2)
                for (index in 0..1) {
                    textNodes[index].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { readLayout ->
                        val layouts = mutableListOf<TextLayoutResult>()
                        assertTrue(readLayout(layouts))
                        layouts.forEach { assertTextLayoutFits(it, "$rowTag, uiMode $mode") }
                    }
                }
            }
        }
        compose.onNodeWithTag("drawer_campaign_long20").performClick()
        assertEquals(LONG, fixture.idle().context.progressSlot)
        awaitTag("level_card_1")
        compose.onNodeWithTag("app_campaign_title").assertTextEquals("Длинная").assertIsDisplayed()
    }

    @Test fun unavailableSavedSelectionOffersOnlyInstalledCampaign() = runTest {
        val restorationGate = CompletableDeferred<Unit>()
        val fixture = Fixture(normalOnly = true, restorationGate = restorationGate)
        fixture.progress.setActiveCampaignSlot(LONG)
        restorationGate.complete(Unit)
        eventually { fixture.selection.state.first { it.error != null } }
        compose.setContent { WordsTheme { WordsApp(fixture.selection, fixture.progress) } }
        compose.onNodeWithText("Длинная (20)").assertDoesNotExist()
        compose.onNodeWithText("Обычная (1)").assertIsDisplayed().performClick()
        assertEquals(NORMAL, fixture.idle().context.progressSlot)
        awaitTag("level_card_1")
    }

    @Test fun switchDismissesExitDialogFromPreviousMap() = runTest {
        val fixture = Fixture(shortLevels = 2)
        fixture.idle()
        mount(fixture)
        compose.onNodeWithTag("app_menu").performClick()
        compose.onNodeWithTag("drawer_exit").performScrollTo().performClick()
        compose.onNodeWithTag("exit_dialog_confirm").assertIsDisplayed()

        fixture.selection.select(SHORT.campaignKey)
        assertEquals(SHORT, fixture.idle().context.progressSlot)
        awaitTag("level_card_1")
        compose.onNodeWithTag("exit_dialog_confirm").assertDoesNotExist()
        compose.onNodeWithTag("level_card_1").performClick()
        awaitTag("game_submit")
        compose.onNodeWithTag("level_header").assertTextEquals("Уровень 1 из 2")
    }

    @Test fun victoryIsNamedAndDoesNotReplayAfterRestorationOrSwitch() = runTest {
        val fixture = Fixture()
        fixture.progress.setInputMode(InputMode.KEYBOARD)
        val restoration = mount(fixture)
        openFirstLevel()
        val fireworks = compose.onNodeWithTag("game_victory_fireworks", useUnmergedTree = true)
        val finale = compose.onNodeWithTag("level_finale_dialog")
        fun submitVictory() {
            compose.onNodeWithTag("game_input").performScrollTo().performTextReplacement("кот")
            compose.mainClock.autoAdvance = false
            compose.onNodeWithTag("game_submit").performScrollTo().performClick()
        }
        fun awaitFireworks() {
            compose.waitUntil(10_000) {
                compose.mainClock.advanceTimeByFrame()
                compose.onAllNodesWithTag("game_victory_fireworks", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            fireworks.assertIsDisplayed()
            finale.assertDoesNotExist()
            compose.onNodeWithTag("game_input").assertIsNotEnabled()
            compose.onNodeWithTag("game_submit").assertIsNotEnabled()
        }
        fun assertNoFinale() {
            fireworks.assertDoesNotExist()
            finale.assertDoesNotExist()
        }

        fixture.pauseNormalFinale.set(true)
        submitVictory()
        try {
            eventually { fixture.normalFinaleWritten.await() }
            compose.mainClock.advanceTimeBy(3_200)
            assertNoFinale()
        } finally {
            fixture.releaseNormalFinale.complete(Unit)
        }
        awaitFireworks()
        assertTrue(fixture.progress.observeCampaignProgress(NORMAL).first().finaleReached)
        assertFalse(fixture.progress.observeCampaignProgress(NORMAL).first().finaleShown)
        compose.mainClock.advanceTimeBy(3_040)
        fireworks.assertDoesNotExist()
        compose.mainClock.autoAdvance = true
        awaitTag("level_finale_dialog")
        compose.onNodeWithText("Кампания «Обычная» пройдена").assertIsDisplayed()

        restoration.emulateSavedInstanceStateRestore()
        awaitTag("game_submit")
        compose.onNodeWithTag("level_finale_dialog").assertDoesNotExist()
        compose.onNodeWithTag("game_victory_fireworks", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("game_input").performScrollTo().performTextReplacement("кот")
        compose.onNodeWithTag("game_submit").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Вы уже нашли слово кот").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("level_finale_dialog").assertDoesNotExist()

        suspend fun resetNormalAndOpenLevel() {
            compose.runOnIdle { back.onBackPressed() }
            awaitTag("level_card_1")
            fixture.progress.resetCampaignProgress(NORMAL)
            openFirstLevel()
        }
        resetNormalAndOpenLevel()
        submitVictory()
        awaitFireworks()
        compose.runOnIdle { back.onBackPressed() }
        compose.mainClock.advanceTimeBy(3_200)
        compose.mainClock.autoAdvance = true
        awaitTag("level_card_1")
        assertNoFinale()
        openFirstLevel()
        assertNoFinale()

        resetNormalAndOpenLevel()
        submitVictory()
        awaitFireworks()
        fixture.selection.select(SHORT.campaignKey)
        assertEquals(SHORT, fixture.idle().context.progressSlot)
        compose.mainClock.advanceTimeBy(3_200)
        compose.mainClock.autoAdvance = true
        awaitTag("level_card_1")
        openFirstLevel()
        assertNoFinale()
        compose.onNodeWithTag("app_menu").performClick()
        compose.onNodeWithText("Статистика").performClick()
        awaitTag("stats_summary")
        compose.onNodeWithTag("stats_screen").performScrollToKey("stats_data_section")
        compose.onNodeWithTag("stats_reset_button").assertTextEquals("Начать кампанию «Короткая» заново").performClick()
        compose.onNodeWithTag("stats_reset_dialog_message")
            .assertTextEquals("Прогресс кампании «Короткая» и найденные в ней слова будут удалены. Это нельзя отменить.")
    }

    @Test fun threeSlotsShowIndependentStatisticsAndAwards() = runTest {
        val fixture = Fixture(shortLevels = 2)
        suspend fun readStats(session: CampaignSession): CampaignStatistics {
            val model = create { StatsViewModel(fixture.screen(session)) }
            return requireNotNull(eventually { model.uiState.first { !it.loading } }.statistics)
        }
        suspend fun answer(session: CampaignSession, word: String) {
            val context = session.context
            val index = context.wordRepository.requireIndex()
            fixture.progress.migrateCampaign(context.campaign, index, context.progressSlot)
            fixture.progress.submitCampaignAnswer(context.campaign, 1, word, index, slot = context.progressSlot)
        }

        val normal = fixture.idle()
        answer(normal, "кот")
        val normalStats = readStats(normal)
        fixture.selection.select(SHORT.campaignKey)
        val short = fixture.idle()
        val shortStats = readStats(short)
        fixture.selection.select(LONG.campaignKey)
        val long = fixture.idle()
        answer(long, "карта")
        answer(long, "крот")
        val longStats = readStats(long)

        assertEquals(listOf(1, 0, 0), listOf(normalStats.stars, shortStats.stars, longStats.stars))
        assertEquals(listOf(1, 0, 2), listOf(normalStats.foundWords, shortStats.foundWords, longStats.foundWords))
        assertEquals(listOf(1, 2, 20), listOf(normalStats.levels.size, shortStats.levels.size, longStats.levels.size))
        assertEquals(listOf(4, 0, 3), listOf(normalStats.achievementsEarned,
            shortStats.achievementsEarned, longStats.achievementsEarned))
        assertEquals(listOf(4, 8, 80), listOf(normalStats.achievementsTotal,
            shortStats.achievementsTotal, longStats.achievementsTotal))
        assertTrue(LevelAchievement.NO_HINTS in normalStats.levels.single().achievements)
        assertFalse(LevelAchievement.NO_HINTS in longStats.levels.first().achievements)
        assertTrue(listOf(normalStats, shortStats, longStats).flatMap { it.levels }.none {
            LevelAchievement.STRAIGHT_A in it.achievements || LevelAchievement.STRAIGHT_A in it.achievementsAvailable
        })
    }

    @Test fun delayedFinaleAndStaleViewModelsStayInTheirSlots() = runTest {
        val fixture = Fixture()
        val a = fixture.idle()
        val long = fixture.long
        val index = long.wordRepository.requireIndex()
        fixture.progress.migrateCampaign(long.campaign, index, LONG)
        fixture.progress.submitCampaignAnswer(long.campaign, 1, "карта", index, slot = LONG)
        val savedC = fixture.progress.observeCampaignProgress(LONG).first()
        val aContext = fixture.screen(a)
        val gameA = create { fixture.game(a) }
        val levelsA = create { LevelsViewModel(aContext) }
        val statsA = create { StatsViewModel(aContext) }
        eventually { gameA.uiState.first { it.game != null } }
        eventually { levelsA.uiState.first { !it.loading } }
        eventually { statsA.uiState.first { !it.loading } }

        withContext(Dispatchers.Main) {
            statsA.onRequestReset()
            fixture.pauseNormalFinale.set(true)
            gameA.onInputChanged("кот")
            gameA.onSubmit()
        }
        eventually { fixture.normalFinaleWritten.await() }
        try {
            assertNull(gameA.uiState.value.finaleSummary)
            assertFalse(withContext(Dispatchers.Main) { gameA.takeVictoryFireworks() })
            fixture.selection.select(SHORT.campaignKey)
            assertSame(a, fixture.selection.state.value.session)
            assertTrue(fixture.selection.state.value.busy)
            withContext(Dispatchers.Main) {
                statsA.onConfirmReset()
                levelsA.onSelectLevel("картотека")
                assertNull(levelsA.uiState.value.openLevel)
            }
        } finally {
            fixture.releaseNormalFinale.complete(Unit)
        }

        val b = fixture.idle()
        assertEquals(SHORT, b.context.progressSlot)
        val gameB = create { fixture.game(b) }
        val stateB = eventually { gameB.uiState.first { it.game != null } }
        assertEquals("электрокарта", stateB.game?.word)
        assertEquals("Загадка Б", stateB.riddles.getValue("task-1").single().text)
        assertTrue(stateB.game?.found.orEmpty().isEmpty())
        assertNull(stateB.finaleSummary)
        withContext(Dispatchers.Main) {
            assertFalse(gameA.takeVictoryFireworks())
            assertFalse(gameB.takeVictoryFireworks())
            gameA.onCloseFinale(toLevels = true)
            gameB.onToggleInputMode()
            gameB.onHint()
        }
        eventually { gameB.uiState.first { it.campaignHint != null && !it.hintLoading && !it.inputModeSaving } }
        assertEquals(InputMode.KEYBOARD, fixture.progress.observeInputMode().first())
        assertEquals(1, fixture.progress.observeCampaignProgress(SHORT).first()
            .levels.getValue("электрокарта").hints.shownSteps)
        withContext(Dispatchers.Main) {
            gameB.onInputChanged("кот")
            gameB.onSubmit()
        }
        eventually { gameB.uiState.first { it.finaleSummary != null && !it.busy } }
        withContext(Dispatchers.Main) {
            assertTrue(gameB.takeVictoryFireworks())
            assertFalse(gameB.takeVictoryFireworks())
            gameB.onCloseFinale(toLevels = false)
        }
        eventually { gameB.uiState.first { !it.finaleClosing && it.finaleSummary == null } }
        assertTrue(fixture.progress.observeCampaignProgress(SHORT).first().finaleShown)
        val savedA = fixture.progress.observeCampaignProgress(NORMAL).first()
        assertTrue(savedA.finaleReached)
        assertFalse(savedA.finaleShown)
        assertEquals(0, savedA.levels.getValue("картотека").hints.shownSteps)

        val statsB = create { StatsViewModel(fixture.screen(b)) }
        assertEquals(1, eventually { statsB.uiState.first { !it.loading } }.statistics?.foundWords)
        val releasePreceding = CompletableDeferred<Unit>()
        requireNotNull(fixture.selection.tryStartOperation(b, scope) { releasePreceding.await() })
        try {
            withContext(Dispatchers.Main) {
                statsB.onRequestReset()
                statsB.onConfirmReset()
                fixture.selection.select(NORMAL.campaignKey)
            }
            assertSame(b, fixture.selection.state.value.session)
        } finally {
            releasePreceding.complete(Unit)
        }
        assertEquals(NORMAL, fixture.idle().context.progressSlot)
        assertTrue(statsB.uiState.value.resetCompleted)
        withContext(Dispatchers.Main) {
            statsA.onConfirmReset()
            gameA.onCloseFinale(toLevels = true)
            levelsA.onSelectLevel("картотека")
        }
        assertNull(levelsA.uiState.value.openLevel)
        assertEquals(savedA, fixture.progress.observeCampaignProgress(NORMAL).first())
        assertEquals(savedC, fixture.progress.observeCampaignProgress(LONG).first())
        assertFalse(fixture.progress.observeCampaignProgress(SHORT).first().finaleReached)
    }

    private fun mount(fixture: Fixture): StateRestorationTester = StateRestorationTester(compose).also {
        it.setContent {
            val dispatcher = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            SideEffect { back = dispatcher }
            WordsTheme { WordsApp(fixture.selection, fixture.progress) }
        }
        awaitTag("level_card_1")
        compose.dismissWelcomeIfShown()
    }

    private fun openFirstLevel() {
        compose.onNodeWithTag("level_card_1").performClick()
        awaitTag("game_submit")
        if (compose.onAllNodesWithText("Новые задания этапа").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Закрыть").performClick()
        }
    }

    private fun awaitTag(tag: String) = compose.waitUntil(10_000) {
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    private suspend inline fun <reified T : ViewModel> create(crossinline factory: () -> T): T =
        withContext(Dispatchers.Main) {
            val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
            owners.add(owner)
            ViewModelProvider(owner, viewModelFactory { initializer { factory() } })[T::class.java]
        }

    private suspend fun <T> eventually(block: suspend () -> T): T =
        withContext(Dispatchers.Default) { withTimeout(10_000) { block() } }

    private inner class Fixture(
        shortLevels: Int = 1,
        normalLevels: Int = 1,
        normalOnly: Boolean = false,
        restorationGate: CompletableDeferred<Unit>? = null,
    ) {
        val failShort = AtomicBoolean()
        val pauseNormalFinale = AtomicBoolean()
        val normalFinaleWritten = CompletableDeferred<Unit>()
        val releaseNormalFinale = CompletableDeferred<Unit>()
        val progress: ProgressRepository
        val selection: CampaignSelectionCoordinator
        val short: CampaignContext
        val long: CampaignContext

        init {
            val file = temporary.root.resolve("progress.json")
            val store = PreferenceDataStoreFactory.create(scope = scope) { file }
            progress = ProgressRepository(object : DataStore<Preferences> by store {
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                    val saved = store.updateData(transform)
                    if (saved[NORMAL.progressKey]?.contains("\"finaleReached\":true") == true &&
                        pauseNormalFinale.compareAndSet(true, false)
                    ) {
                        normalFinaleWritten.complete(Unit)
                        releaseNormalFinale.await()
                    }
                    return saved
                }
            })
            val words = WordRepository({ "кот\nкрот\nкарта" })
            val normal = context(NORMAL.campaignKey, "картотека", "Загадка А", normalLevels, words)
            short = context(SHORT.campaignKey, "электрокарта", "Загадка Б", shortLevels, words)
            long = context(LONG.campaignKey, "термокарта", "Загадка В", 20, words)
            val themes = context("themes10", "микрокарта", "Загадка Г", 10, words)
            val trials = context("trials9", "гидрокарта", "Загадка Д", 9, words)
            val installed = (if (normalOnly) listOf(normal) else listOf(short, normal, long, themes, trials))
                .associateBy { it.descriptor.key }
            selection = CampaignSelectionCoordinator(scope,
                loadCatalog = {
                    restorationGate?.await()
                    CampaignCatalog(NORMAL.campaignKey, installed.mapValues { it.value.descriptor })
                },
                loadContext = { key ->
                    if (key == SHORT.campaignKey && failShort.get()) throw IOException("Synthetic load failure")
                    installed.getValue(key)
                },
                progress = progress)
        }

        suspend fun idle(): CampaignSession =
            requireNotNull(eventually { selection.state.first { !it.busy } }.session)

        fun screen(session: CampaignSession) = CampaignScreenContext(progress, selection, session)

        fun game(session: CampaignSession) = GameViewModel(
            SavedStateHandle(mapOf("index" to "1")), screen(session), session.context.riddlesRepository,
        )

        private fun context(key: String, source: String, riddle: String, count: Int, words: WordRepository): CampaignContext {
            val levels = (1..count).map { number ->
                val task = if (number == 1) CampaignTask.T4("task-1", listOf("кот"))
                    else CampaignTask.T1("task-$number", 1)
                val word = if (number == 1) source else source + ('а' + number)
                CampaignLevel(number, word, null, 1, listOf(task))
            }
            val descriptor = CampaignDescriptor(key, "fixture", "campaign_$key", count, count,
                CampaignAsset("unused", ""), CampaignRiddleAsset("unused", "", 1))
            return CampaignContext(descriptor, Campaign(emptyList(), levels), RiddlesRepository { riddle }, words)
        }
    }
}
