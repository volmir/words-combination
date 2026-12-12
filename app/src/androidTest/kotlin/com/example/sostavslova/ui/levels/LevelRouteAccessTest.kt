package com.example.sostavslova.ui.levels

import android.net.Uri
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.sostavslova.data.CampaignProgressSlot.NORMAL
import com.example.sostavslova.data.CampaignProgressSlot.SHORT
import com.example.sostavslova.di.LocalAppContainer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import com.example.sostavslova.nav.WordsNavHost
import com.example.sostavslova.ui.IsolatedGameStorageRule
import com.example.sostavslova.ui.theme.WordsTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** Ссылки и обычная навигация приходят в тот же маршрут и проверку доступа. */
@RunWith(AndroidJUnit4::class)
class LevelRouteAccessTest {
    private val storage = IsolatedGameStorageRule(NORMAL)
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(storage).around(compose)
    private lateinit var back: OnBackPressedDispatcher
    private lateinit var nav: NavHostController
    private val progress get() = storage.container.progressRepository

    @Before fun setUp() {
        compose.setContent {
            val controller = rememberNavController()
            val dispatcher = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            SideEffect { nav = controller; back = dispatcher }
            val selection = storage.container.campaignSelection
            val selected by selection.state.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalAppContainer provides storage.container) {
                WordsTheme { selected.session?.let { WordsNavHost(controller, it, selection, progress) } }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("level_card_1").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun invalidIndicesReturnToMapWithMessage() {
        for (index in listOf("bad", "0", "-1", "31", "999999999999")) {
            compose.runOnIdle { nav.navigate("level/normal15/$index") }
            awaitMapMessage("Такого уровня нет. Выберите уровень на карте.")
        }
    }

    @Test fun closedDeepLinkReturnsToMapAndAvailableLinkOpensGame() {
        compose.runOnIdle { nav.navigate(Uri.parse("sostavslova://level/2")) }
        awaitMapMessage("Этот уровень ещё закрыт. Пройдите предыдущий уровень.")
        compose.onNodeWithTag("level_card_2").assertIsEnabled()
            .assert(hasContentDescription("Уровень недоступен"))
        compose.runOnIdle { nav.navigate(Uri.parse("sostavslova://level/1")) }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("game_submit").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("game_screen").assertIsDisplayed()
    }

    @Test fun backFromLinkedLevelReturnsToMap() {
        compose.runOnIdle {
            nav.navigate(Uri.parse("sostavslova://level/1"))
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("game_submit").fetchSemanticsNodes().isNotEmpty() &&
            compose.onAllNodesWithTag("game_screen").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle { back.onBackPressed() }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("levels_screen").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("levels_screen").assertIsDisplayed()
    }

    @Test fun linkForAnotherCampaignCannotOpenOrVisitSameNumberInNormal() {
        compose.runOnIdle { nav.navigate(Uri.parse("sostavslova://level/short10/1")) }
        awaitMapMessage("Такого уровня нет. Выберите уровень на карте.")
        compose.onNodeWithTag("game_screen").assertDoesNotExist()
        runBlocking {
            assertNull(progress.observeCampaignProgress(NORMAL).first().lastVisitedLevel)
            assertNull(progress.observeCampaignProgress(SHORT).first().lastVisitedLevel)
        }
    }

    private fun awaitMapMessage(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("levels_screen").fetchSemanticsNodes().isNotEmpty() &&
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("levels_screen").assertIsDisplayed()
        compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }
}
