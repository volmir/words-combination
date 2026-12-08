package com.example.sostavslova.nav

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.example.sostavslova.R
import com.example.sostavslova.data.CampaignProgressSlot
import com.example.sostavslova.data.CampaignSelectionCoordinator
import com.example.sostavslova.data.CampaignSession
import com.example.sostavslova.data.ProgressRepository
import com.example.sostavslova.ui.CampaignScreenContext
import com.example.sostavslova.ui.game.GameRoute
import com.example.sostavslova.ui.levels.LevelsRoute
import com.example.sostavslova.ui.screens.*
import com.example.sostavslova.ui.stats.StatsRoute

fun NavHostController.returnToLevels(message: Int = 0) {
    if (!popBackStack(Destination.Levels.route, inclusive = false)) {
        navigate(Destination.Levels.route) {
            popUpTo(graph.id) { inclusive = false }
            launchSingleTop = true
        }
    }
    currentBackStackEntry?.savedStateHandle?.set("levels.notice", message)
}

@Composable
internal fun WordsNavHost(
    navController: NavHostController,
    session: CampaignSession,
    selection: CampaignSelectionCoordinator,
    progress: ProgressRepository,
    modifier: Modifier = Modifier,
    gameObscured: Boolean = false,
    gameBlockingDialog: Boolean = false,
) {
    val obscured by rememberUpdatedState(gameObscured)
    val blockingDialog by rememberUpdatedState(gameBlockingDialog)
    val selected by selection.state.collectAsStateWithLifecycle()
    val enabled = selected.session === session && !selected.busy
    val canNavigate by rememberUpdatedState(enabled)
    val context = remember(session, selection, progress) { CampaignScreenContext(progress, selection, session) }
    val campaignKey = session.context.descriptor.key
    fun canLeave(entry: NavBackStackEntry): Boolean =
        context.acceptsActions && navController.currentBackStackEntry == entry

    NavHost(navController, startDestination = Destination.Levels.route, modifier = modifier) {
        composable(Destination.Levels.route) { entry ->
            val notice by entry.savedStateHandle.getStateFlow("levels.notice", 0).collectAsStateWithLifecycle()
            LevelsRoute(context, canNavigate, notice) { index ->
                if (canLeave(entry)) {
                    entry.savedStateHandle["levels.notice"] = 0
                    navController.navigate(Destination.level(campaignKey, index)) { launchSingleTop = true }
                }
            }
        }
        composable(Destination.Game.route,
            arguments = listOf(
                navArgument("campaignKey") {
                    type = NavType.StringType
                    defaultValue = CampaignProgressSlot.NORMAL.campaignKey
                },
                navArgument("index") { type = NavType.StringType },
            ),
            deepLinks = listOf(
                navDeepLink { uriPattern = "sostavslova://level/{campaignKey}/{index}" },
                navDeepLink { uriPattern = "sostavslova://level/{index}" },
            ),
        ) { entry ->
            if (entry.arguments?.getString("campaignKey") != campaignKey) {
                LaunchedEffect(entry, canNavigate) {
                    if (canLeave(entry)) navController.returnToLevels(R.string.level_invalid)
                }
                return@composable
            }
            val currentEntry by navController.currentBackStackEntryAsState()
            GameRoute(context, session.context.riddlesRepository, canNavigate, currentEntry == entry, onOpenLevel = { number ->
                if (canLeave(entry)) {
                    navController.navigate(Destination.level(campaignKey, number)) {
                        popUpTo(entry.destination.id) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }, onOpenStatistics = {
                if (canLeave(entry)) {
                    navController.navigate(Destination.Stats.route) { launchSingleTop = true }
                }
            }, obscured = obscured, blockingDialog = blockingDialog) { message ->
                if (canLeave(entry)) navController.returnToLevels(message)
            }
        }
        composable(Destination.Stats.route) { entry ->
            StatsRoute(context, canNavigate) {
                if (canLeave(entry)) navController.returnToLevels()
            }
        }
        composable(Destination.Rules.route) { RulesScreen(selected.installed) }
        composable(Destination.About.route) { AboutScreen(selected.installed) }
    }
    BackHandler(enabled = !enabled) { }
}
