package com.example.sostavslova.ui

import android.app.ActivityManager
import android.content.ContextWrapper
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.espresso.Espresso
import com.example.sostavslova.MainActivity
import com.example.sostavslova.WordsApplication
import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ExitNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Before fun setUp() {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("level_card_1").fetchSemanticsNodes().isNotEmpty() }
        compose.dismissWelcomeIfShown()
    }
    private fun back() = Espresso.pressBack()

    @Suppress("DEPRECATION") // persistentId also identifies finished tasks on Android 7–9.
    @Test fun confirmingDrawerExitClosesActivityAndRemovesTaskFromRecents() {
        val scenario = compose.activityRule.scenario
        val taskId = compose.activity.taskId
        val activityManager = compose.activity.getSystemService(ActivityManager::class.java)
        fun taskIsInRecents() = activityManager.appTasks.any { it.taskInfo.persistentId == taskId }

        assertTrue("The app task should be in Recents before exit", taskIsInRecents())
        compose.onNodeWithTag("app_menu").performClick()
        compose.onNodeWithTag("drawer_exit").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithTag("exit_dialog_confirm").assertIsEnabled() }.isSuccess
        }
        compose.onNodeWithTag("exit_dialog_confirm").performClick()

        compose.waitUntil(10_000) { scenario.state == Lifecycle.State.DESTROYED }
        assertFalse("The app task should be removed from Recents after exit", taskIsInRecents())
    }

    @Test fun drawerBackClosesDrawerAndDialogSurvivesRecreationWithCancel() {
        compose.onNodeWithTag("app_menu").performClick()
        compose.onNodeWithTag("drawer_exit").performScrollTo().assertIsDisplayed()
        back()
        compose.onNodeWithTag("drawer_exit").assertIsNotDisplayed()
        compose.onNodeWithTag("app_menu").performClick()
        compose.onNodeWithTag("drawer_exit").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithTag("exit_dialog_confirm").assertIsEnabled() }.isSuccess
        }
        compose.onNodeWithText("Прогресс сохранён.").assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("exit_dialog_cancel").assertIsDisplayed().performClick()
        compose.onNodeWithTag("exit_dialog_confirm").assertDoesNotExist()
        assertFalse(compose.activity.isFinishing)
    }

    @Test fun recreationWhileSavingKeepsConfirmDisabledAndCancelPreventsExit() {
        val pending = Job()
        (compose.activity.application as WordsApplication).container.progressRepository.trackOperation(pending)
        try {
            compose.onNodeWithTag("app_menu").performClick()
            compose.onNodeWithTag("drawer_exit").performScrollTo().performClick()
            compose.onNodeWithTag("exit_dialog_confirm").assertIsNotEnabled()
            compose.onNodeWithText("Прогресс сохранён.").assertDoesNotExist()
            compose.activityRule.scenario.recreate()
            compose.onNodeWithTag("exit_dialog_confirm").assertIsNotEnabled()
            compose.onNodeWithTag("exit_dialog_cancel").performClick()
            pending.complete()
            compose.waitForIdle()
            compose.onNodeWithTag("exit_dialog_confirm").assertDoesNotExist()
            assertFalse(compose.activity.isFinishing)
        } finally { pending.complete() }
    }

    @Test fun systemBackDismissesDialogAndActivityIsFoundThroughWrappers() {
        assertSame(compose.activity, ContextWrapper(ContextWrapper(compose.activity)).findActivity())
        assertNull(compose.activity.applicationContext.findActivity())
        val pending = Job()
        (compose.activity.application as WordsApplication).container.progressRepository.trackOperation(pending)
        try {
            compose.onNodeWithTag("app_menu").performClick()
            compose.onNodeWithTag("drawer_exit").performScrollTo().performClick()
            compose.onNodeWithTag("exit_dialog_confirm").assertIsDisplayed().assertIsNotEnabled()
            compose.onNodeWithText("Прогресс сохранён.").assertDoesNotExist()
            back()
            compose.onNodeWithTag("exit_dialog_confirm").assertDoesNotExist()
            assertFalse(compose.activity.isFinishing)
            assertFalse(pending.isCompleted)
            pending.complete()
            compose.waitForIdle()
            compose.onNodeWithTag("exit_dialog_confirm").assertDoesNotExist()
            compose.onNodeWithTag("app_menu").assertIsDisplayed().performClick()
            compose.onNodeWithTag("drawer_exit").performScrollTo().assertIsDisplayed()
            assertFalse(compose.activity.isFinishing)
        } finally { pending.complete() }
    }
}
