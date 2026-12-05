package com.example.sostavslova.ui

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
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
import com.example.sostavslova.data.CampaignAsset
import com.example.sostavslova.data.CampaignContext
import com.example.sostavslova.data.CampaignDescriptor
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
        compose.onNodeWithTag("stats_summary").assertTextEquals("Звёзды 8/12 · Уровни 8/12")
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

    @Test fun delayedFinaleAndStaleViewModelsStayInTheirSlots() = runTest {
        val fixture = Fixture()
        val a = fixture.idle()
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

    private inner class Fixture(shortLevels: Int = 1) {
        val failShort = AtomicBoolean()
        val pauseNormalFinale = AtomicBoolean()
        val normalFinaleWritten = CompletableDeferred<Unit>()
        val releaseNormalFinale = CompletableDeferred<Unit>()
        val progress: ProgressRepository
        val selection: CampaignSelectionCoordinator
        val short: CampaignContext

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
            val normal = context(NORMAL.campaignKey, "картотека", "Загадка А", 1, words)
            short = context(SHORT.campaignKey, "электрокарта", "Загадка Б", shortLevels, words)
            selection = CampaignSelectionCoordinator(scope,
                loadInstalled = { listOf(normal.descriptor, short.descriptor) },
                loadContext = { key ->
                    if (key == NORMAL.campaignKey) normal
                    else if (failShort.get()) throw IOException("Synthetic load failure")
                    else short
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
                val word = if (number == 1) source else "электрокарта" + ('а' + number)
                CampaignLevel(number, word, null, 1, listOf(task))
            }
            val descriptor = CampaignDescriptor(key, "fixture", "campaign_$key", count, count,
                CampaignAsset("unused", ""), CampaignRiddleAsset("unused", "", 1))
            return CampaignContext(descriptor, Campaign(emptyList(), levels), RiddlesRepository { riddle }, words)
        }
    }
}
