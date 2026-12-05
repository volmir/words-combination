package com.example.sostavslova.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.sostavslova.R
import com.example.sostavslova.data.CampaignSelectionState
import com.example.sostavslova.data.CampaignSelectionCoordinator
import com.example.sostavslova.data.CampaignSession
import com.example.sostavslova.data.ProgressRepository
import com.example.sostavslova.di.appContainer
import com.example.sostavslova.nav.Destination
import com.example.sostavslova.nav.WordsNavHost
import com.example.sostavslova.nav.returnToLevels
import com.example.sostavslova.ui.components.WordsDrawer
import com.example.sostavslova.ui.components.WordsTopBar
import com.example.sostavslova.ui.components.campaignLabel
import com.example.sostavslova.ui.components.titleResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun WordsApp() {
    val container = appContainer()
    WordsApp(container.campaignSelection, container.progressRepository)
}

@Composable
internal fun WordsApp(selection: CampaignSelectionCoordinator, progress: ProgressRepository) {
    val selected by selection.state.collectAsStateWithLifecycle()
    val session = selected.session
    var launchSessionId by rememberSaveable { mutableStateOf<String?>(null) }
    val models: CampaignNavigationModels = viewModel(
        key = "campaign-navigation:${selection.instanceId}",
        factory = viewModelFactory { initializer { CampaignNavigationModels() } },
    )
    if (session == null) {
        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            val error = selected.error
            if (error == null) CircularProgressIndicator()
            else Column(
                Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(error.message))
                if (error.message == R.string.campaign_selection_unknown_saved) {
                    for (campaign in selected.installed.sortedBy { it.levelCount }) {
                        TextButton(onClick = {
                            if (!selection.state.value.busy) selection.select(campaign.key)
                        }) { Text(campaignLabel(campaign)) }
                    }
                } else {
                    TextButton(onClick = selection::retry) { Text(stringResource(R.string.retry)) }
                }
            }
        }
        return
    }

    SideEffect { if (launchSessionId == null) launchSessionId = session.navigationId }
    val context = LocalContext.current
    val navOwner = remember(models, session) { models.ownerFor(session) }
    key(session.navigationId) {
        // Navigation reads the Activity launch intent when a fresh graph is set.
        // Its deep link belongs to the launch session only.
        val controllerContext = if (launchSessionId == null || launchSessionId == session.navigationId) {
            context
        } else context.applicationContext
        CompositionLocalProvider(LocalContext provides controllerContext) {
            val navController = rememberNavController()
            CompositionLocalProvider(LocalContext provides context) {
                WordsSessionApp(navController, navOwner, session, selection, progress, selected)
            }
        }
    }
}

private class CampaignNavigationModels : ViewModel() {
    private var current: CampaignSession? = null
    private var owner = newOwner()

    fun ownerFor(session: CampaignSession): ViewModelStoreOwner {
        if (current !== session) {
            owner.viewModelStore.clear()
            owner = newOwner()
            current = session
        }
        return owner
    }

    override fun onCleared() = owner.viewModelStore.clear()

    private fun newOwner() = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
}

@Composable
private fun WordsSessionApp(
    navController: NavHostController,
    navOwner: ViewModelStoreOwner,
    session: CampaignSession,
    selection: CampaignSelectionCoordinator,
    progress: ProgressRepository,
    selected: CampaignSelectionState,
) {
    val switching = selected.busy
    val selectionError = selected.error
    val context = LocalContext.current
    val exit: ExitViewModel = viewModel(factory = viewModelFactory {
        initializer { ExitViewModel(createSavedStateHandle(), progress::awaitSaved) }
    })
    SideEffect { exit.bindToSession(session.navigationId) }
    val savedExitState by exit.uiState.collectAsStateWithLifecycle()
    val exitState = if (savedExitState.navigationId == session.navigationId) savedExitState else ExitUiState()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(exitState.finish, switching, lifecycleOwner, context) {
        if (exitState.finish && !switching) lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (selection.acceptsActions(session)) context.findActivity()?.finishAffinity()
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val route = backStackEntry?.destination?.route
    val inLevel = route == Destination.Game.route
    val showCampaignTitle = inLevel || route == Destination.Levels.route || route == Destination.Stats.route
    val drawerVisible = drawerState.isOpen || drawerState.targetValue == DrawerValue.Open

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !inLevel && !switching,
        drawerContent = {
            val stars = if (drawerVisible) selected.installed.associate { descriptor ->
                key(descriptor.key) {
                    val counts = remember(selection, session, descriptor) { selection.observeStars(session, descriptor) }
                    descriptor.key to counts.collectAsStateWithLifecycle(initialValue = null).value
                }
            } else emptyMap()
            WordsDrawer(
                route,
                campaigns = selected.installed,
                activeCampaignKey = session.context.descriptor.key,
                stars = stars,
                switching = switching,
                selectionError = selectionError.takeIf { drawerVisible },
                onSelectCampaign = { campaignKey ->
                    if (campaignKey != session.context.descriptor.key && selection.acceptsActions(session)) {
                        selection.select(campaignKey)
                    }
                },
                onRetrySelection = selection::retry,
                onExit = {
                    if (selection.acceptsActions(session)) {
                        exit.open()
                        scope.launch { drawerState.close() }
                    }
                },
            ) navigate@{ destination ->
                if (!selection.acceptsActions(session)) return@navigate
                if (inLevel) navController.returnToLevels()
                navController.navigate(destination.route) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
                // Восстановленный стек «Карта уровней → Игра» может содержать дочерний экран.
                // Выбор пункта меню должен показывать именно выбранный раздел.
                navController.popBackStack(destination.route, inclusive = false)
                scope.launch { drawerState.close() }
            }
        },
        content = {
            Scaffold(
                snackbarHost = {
                    if (selectionError != null && !drawerVisible) Snackbar(action = {
                        TextButton(onClick = selection::retry) { Text(stringResource(R.string.retry)) }
                    }) {
                        Text(stringResource(selectionError.message))
                    } else if (exitState.backDeadline != null) Snackbar {
                        Text(stringResource(R.string.exit_press_back_again))
                    }
                },
                topBar = {
                    WordsTopBar(
                        onBack = if (inLevel) ({
                            if (selection.acceptsActions(session)) navController.returnToLevels()
                        }) else null,
                        campaignTitle = session.context.descriptor.titleResource().takeIf { showCampaignTitle },
                        enabled = !switching,
                    ) {
                        if (selection.acceptsActions(session)) scope.launch { drawerState.open() }
                    }
                },
            ) { innerPadding ->
                CompositionLocalProvider(LocalViewModelStoreOwner provides navOwner) {
                    WordsNavHost(
                        navController, session, selection, progress,
                        Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
                        gameObscured = drawerVisible,
                        gameBlockingDialog = exitState.dialog,
                    )
                }
            }
        },
    )

    // После NavHost: перекрываем его BackHandler только на карте и поверх drawer.
    BackHandler(enabled = backStackEntry?.destination?.route == Destination.Levels.route &&
        !drawerState.isOpen && !exitState.dialog) {
        if (selection.acceptsActions(session)) exit.backOnMap()
    }
    BackHandler(enabled = drawerState.isOpen && !exitState.dialog) {
        exit.resetBack()
        scope.launch { drawerState.close() }
    }
    LaunchedEffect(backStackEntry?.destination?.route, drawerState.isOpen) { exit.resetBack() }
    LaunchedEffect(exitState.backDeadline) {
        exitState.backDeadline?.let {
            delay((it - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            exit.resetBack()
        }
    }
    ExitDialog(exitState, onConfirm = {
        if (selection.acceptsActions(session)) exit.confirm()
    }, onCancel = {
        if (selection.isCurrent(session)) exit.cancel()
    })
}

@Composable
internal fun ExitDialog(state: ExitUiState, onConfirm: () -> Unit, onCancel: () -> Unit) {
    if (!state.dialog) return
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.exit_title)) },
        text = { Text(stringResource(when {
            state.error -> R.string.exit_save_error
            state.saved -> R.string.exit_saved
            else -> R.string.exit_saving
        })) },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !state.busy,
                modifier = Modifier.testTag("exit_dialog_confirm")) { Text(stringResource(R.string.exit_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.testTag("exit_dialog_cancel")) {
                Text(stringResource(R.string.exit_cancel))
            }
        },
    )
}

internal fun Context.findActivity(): Activity? {
    var current: Context = this
    val visited = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Context, Boolean>())
    while (visited.add(current)) {
        if (current is Activity) return current
        current = (current as? ContextWrapper)?.baseContext ?: return null
    }
    return null
}
