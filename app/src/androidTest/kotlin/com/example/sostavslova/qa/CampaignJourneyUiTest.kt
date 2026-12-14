package com.example.sostavslova.qa

import com.example.sostavslova.ui.gameKeyboardInput
import android.app.Activity
import android.net.Uri
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.core.CampaignProgress
import com.example.sostavslova.core.CampaignRules
import com.example.sostavslova.core.HintRules
import com.example.sostavslova.core.HintStage
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.core.TaskType
import com.example.sostavslova.data.CampaignJson
import com.example.sostavslova.data.CampaignProgressSlot
import com.example.sostavslova.data.JsonRiddlesRepository
import com.example.sostavslova.data.WordRepository
import com.example.sostavslova.data.sha256
import com.example.sostavslova.di.AppContainer
import com.example.sostavslova.di.LocalAppContainer
import com.example.sostavslova.nav.Destination
import com.example.sostavslova.nav.WordsNavHost
import com.example.sostavslova.ui.WordsApp
import com.example.sostavslova.ui.dismissWelcomeIfShown
import com.example.sostavslova.ui.findActivity
import com.example.sostavslova.ui.theme.WordsTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.json.JSONObject

@RunWith(AndroidJUnit4::class)
class CampaignJourneyUiTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temporary = TemporaryFolder()
    private val mounted = mutableStateOf<AppContainer?>(null)
    private val owners = mutableListOf<ViewModelStoreOwner>()
    private val containers = mutableListOf<AppContainer>()
    private lateinit var container: AppContainer
    private lateinit var file: File
    private lateinit var nav: NavHostController
    private lateinit var back: OnBackPressedDispatcher
    private lateinit var activity: Activity
    private lateinit var createContainer: (File) -> AppContainer

    private fun begin(
        fullApp: Boolean = false,
        factory: (File) -> AppContainer = { QaCampaign.container(it) },
    ) {
        file = File(temporary.root, "qa.json")
        createContainer = factory
        container = createContainer(file).also { containers.add(it) }
        mounted.value = container
        compose.setContent {
            mounted.value?.let { current -> key(current) {
                val hostOwner = requireNotNull(LocalViewModelStoreOwner.current)
                val owner = androidx.compose.runtime.remember {
                    object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
                        .also { owners.add(it) }
                }
                CompositionLocalProvider(LocalAppContainer provides current,
                    LocalViewModelStoreOwner provides if (fullApp) hostOwner else owner) {
                    val controller = rememberNavController()
                    val dispatcher = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
                    val host = requireNotNull(LocalContext.current.findActivity())
                    SideEffect { nav = controller; back = dispatcher; activity = host }
                    val selection = androidx.compose.runtime.remember(current) { QaCampaign.selection(current) }
                    val selected by selection.state.collectAsStateWithLifecycle()
                    WordsTheme {
                        if (fullApp) WordsApp(selection, current.progressRepository)
                        else selected.session?.let {
                            WordsNavHost(controller, it, selection, current.progressRepository)
                        }
                    }
                }
            } }
        }
        awaitTag("level_card_1")
        compose.dismissWelcomeIfShown()
    }

    @After fun close() = runTest {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            mounted.value = null
            owners.forEach { it.viewModelStore.clear() }
        }
        containers.forEach { it.closeQa() }
    }

    private fun awaitTag(tag: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }
    private suspend fun saved(): CampaignProgress = withContext(Dispatchers.Default) {
        container.progressRepository.observeCampaignProgress().first()
    }
    private fun dismissExplanation() {
        if (compose.onAllNodesWithText("Новые задания этапа").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Закрыть").performScrollTo().performClick()
        }
    }
    private fun open(number: Int, explanationExpected: Boolean? = null) {
        compose.onNodeWithTag("levels_grid").performScrollToNode(hasTestTag("level_card_$number"))
        compose.onNodeWithTag("level_card_$number").assertIsEnabled().performClick()
        awaitTag("level_header")
        when (explanationExpected) {
            true -> compose.onNodeWithText("Новые задания этапа").assertExists()
            false -> compose.onNodeWithText("Новые задания этапа").assertDoesNotExist()
            null -> Unit
        }
        dismissExplanation()
        compose.gameKeyboardInput().performScrollTo().assertIsEnabled()
    }
    private fun toMap() {
        compose.runOnUiThread { back.onBackPressed() }
        awaitTag("levels_screen")
    }
    private suspend fun answer(word: String, count: Int) {
        enter(word)
        // Drive Compose until the UI confirms a submission, then check the persisted result.
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("level_complete_dialog").fetchSemanticsNodes().isNotEmpty() ||
                runCatching { compose.gameKeyboardInput().assertTextEquals("").assertIsEnabled() }.isSuccess
        }
        val progress = saved()
        assertEquals("Unexpected saved progress after $word: $progress", count,
            progress.levels.values.sumOf { it.found.size })
        if (compose.onAllNodesWithTag("level_complete_dialog").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithTag("level_complete_stay").performScrollTo().performClick()
            compose.onNodeWithTag("level_complete_dialog").assertDoesNotExist()
        }
        compose.gameKeyboardInput().assertTextEquals("").assertIsEnabled()
    }
    private fun enter(word: String) {
        val input = compose.gameKeyboardInput().performScrollTo()
        input.performTextReplacement(word)
        input.performImeAction()
    }
    private suspend fun restart(visibleLevel: Int = 1) {
        val old = container
        compose.runOnIdle { mounted.value = null; owners.forEach { it.viewModelStore.clear() } }
        compose.waitForIdle()
        old.closeQa()
        container = createContainer(file).also { containers.add(it) }
        assertNotSame(old.progressRepository, container.progressRepository)
        compose.runOnIdle { mounted.value = container }
        awaitTag("level_card_$visibleLevel")
        compose.dismissWelcomeIfShown()
    }

    @Test fun singleTaskLevelsWithoutStagesPersistAndReachMaster() = runTest {
        val fixture = InstrumentationRegistry.getInstrumentation().context.assets
            .open("nc01-single-task.json").bufferedReader().use { JSONObject(it.readText()) }
        val json = fixture.getJSONObject("campaign").toString()
        val dictionary = fixture.getJSONArray("dictionary")
        val words = (0 until dictionary.length()).map(dictionary::getString).sorted().joinToString("\n")
        val campaign = CampaignJson.decode(json, requireInitialHintBudget = true)
        val routes = fixture.getJSONArray("routes")
        val riddleBytes = (fixture.getJSONObject("riddleAsset").toString() + "\n").encodeToByteArray()
        begin { file ->
            val riddles = JsonRiddlesRepository({ riddleBytes }, { campaign }, sha256(riddleBytes))
            QaCampaign.container(file, WordRepository({ words }), json, riddles)
        }

        assertEquals(9, campaign.levels.size)
        assertTrue(campaign.stages.isEmpty())
        compose.onNodeWithTag("levels_stage_1").assertDoesNotExist()
        compose.onNodeWithTag("level_card_2").assert(hasContentDescription("Уровень недоступен"))
        var found = 0
        for ((position, level) in campaign.levels.withIndex()) {
            val task = level.tasks.single()
            val last = position == campaign.levels.lastIndex
            open(level.number)
            compose.onNodeWithTag("level_header").assertTextEquals("Уровень ${level.number} из 9")
            compose.onNodeWithTag("level_task_${task.type.name.lowercase()}").performScrollTo().assertIsDisplayed()
            if (task.type != TaskType.T1) compose.onNodeWithTag("level_task_t1").assertDoesNotExist()
            compose.onNodeWithTag("game_tasks_summary").assertTextEquals("Задания · 0 из 1")
            compose.onNodeWithTag("game_hint_task_change").assertDoesNotExist()
            if (task.type == TaskType.T4) {
                compose.onNodeWithText("Загадка для проверки первой цели.").performScrollTo().assertIsDisplayed()
                compose.onNodeWithText("Загадка для проверки второй цели.").assertExists()
            }
            if (position == 0) {
                compose.onNodeWithTag("game_hint_remaining").assertTextEquals("Запас: 4")
                compose.onNodeWithTag("game_hint_button").performScrollTo().performClick()
                awaitTag("game_hint_pattern")
                val purchased = saved()
                assertEquals(task.id, purchased.levels.getValue(level.word).hints.ladder.target?.taskId)
                assertEquals("крот", purchased.levels.getValue(level.word).hints.ladder.target?.word)
                assertEquals(1, purchased.levels.getValue(level.word).hints.paidUnits)
                restart()
                assertEquals(purchased, saved())
                open(1, explanationExpected = false)
                compose.onNodeWithTag("game_hint_pattern").performScrollTo().assertIsDisplayed()
                compose.onNodeWithTag("game_hint_remaining").assertTextEquals("Запас: 3")
            }
            val answers = routes.getJSONObject(position).getJSONArray("words")
            for (step in 0 until answers.length()) {
                val word = answers.getString(step)
                found++
                if (last && step == answers.length() - 1) {
                    enter(word)
                    awaitTag("level_finale_dialog")
                    compose.onNodeWithText("Звёзды: 9 из 9").assertExists()
                    compose.onNodeWithText("Продолжить поиск слов").performScrollTo().performClick()
                    compose.waitUntil(10_000) {
                        runCatching { compose.gameKeyboardInput().assertIsEnabled() }.isSuccess
                    }
                } else {
                    answer(word, found)
                }
                if (step < answers.length() - 1) {
                    compose.onNodeWithTag("game_tasks_summary").assertTextEquals("Задания · 0 из 1")
                    assertEquals(level.number, saved().highestUnlockedLevel)
                }
                if (position == 0 && step in 4..5) {
                    compose.onNodeWithTag("game_hint_remaining").assertTextEquals("Запас: ${step - 1}")
                }
            }
            compose.onNodeWithTag("game_tasks_summary").assertTextEquals("Задания · 1 из 1")
            val progress = saved()
            val levelProgress = progress.levels.getValue(level.word)
            assertEquals(setOf(task.id), levelProgress.completedTaskIds)
            assertEquals(last, progress.finaleReached)
            assertEquals(last, CampaignRules.summary(campaign, progress).isMaster)
            assertEquals(position != 0, LevelAchievement.NO_HINTS in levelProgress.achievements)
            if (last) {
                assertTrue(progress.finaleShown)
                answer("карта", ++found)
                assertEquals(setOf(task.id), saved().levels.getValue(level.word).completedTaskIds)
            } else {
                assertEquals(level.number + 1, progress.highestUnlockedLevel)
            }
            if (position == 0) {
                compose.onNodeWithTag("game_hint_button").performScrollTo().performClick()
                awaitTag("game_hint_pattern")
                val hint = saved().levels.getValue(level.word).hints
                assertNull(requireNotNull(hint.ladder.target).taskId)
                assertFalse(hint.ladder.target?.word in levelProgress.found)
                assertEquals(2, hint.paidUnits)
            }
            toMap()
        }

        compose.onNodeWithTag("levels_grid").performScrollToNode(hasTestTag("levels_finale_banner"))
        compose.onNodeWithTag("levels_finale_banner").assertTextEquals("Мастер — все звёзды собраны!")
        val finished = saved()
        restart(visibleLevel = 9)
        assertEquals(finished, saved())
        open(9, explanationExpected = false)
        compose.onNodeWithTag("level_finale_dialog").assertDoesNotExist()
        compose.onNodeWithTag("game_tasks_summary").assertTextEquals("Задания · 1 из 1")
        toMap()
        compose.runOnIdle { nav.navigate(Destination.Stats.route) }
        awaitTag("stats_summary")
        compose.onNodeWithTag("stats_passed_levels").assertTextEquals("Пройдено уровней", "9 из 9")
        compose.onNodeWithTag("stats_collected_stars").assertTextEquals("Собрано звёзд", "9 из 9")
        compose.onNodeWithTag("stats_found_words").assertTextEquals("Найдено слов", found.toString())
        compose.onNodeWithTag("stats_screen").performScrollToNode(hasTestTag("stats_row_9"))
        compose.onNodeWithTag("stats_row_9").assertIsDisplayed()
        compose.onNodeWithTag("stats_level_9", useUnmergedTree = true)
            .assertTextContains("МАРИОНЕТКА", substring = true)
        compose.onNodeWithTag("stats_stage_1").assertDoesNotExist()
        assertEquals(CampaignProgress(), container.progressRepository
            .observeCampaignProgress(CampaignProgressSlot.SHORT).first())
    }

    @Test fun directNextLevelKeepsAnswersStarsAndHintsAndDropsOnlyDraft() = runTest {
        begin(); open(1)
        compose.onNodeWithTag("game_next_level_button").assertDoesNotExist()
        answer("карта", 1)
        compose.onNodeWithTag("game_next_level_button").performScrollTo()
            .assertTextEquals("Перейти на уровень 2 →").assertIsEnabled()
        assertEquals(1, saved().levels.getValue("картотека").completedTaskIds.size)
        // Предложение не мешает остаться и заработать следующую звезду.
        answer("крот", 2)
        compose.onNodeWithTag("game_hint_button").performScrollTo().performClick()
        awaitTag("game_hint_pattern")
        val first = saved().levels.getValue("картотека")
        assertEquals(2, first.completedTaskIds.size)
        assertTrue(first.completedTaskIds.size < 3)
        compose.gameKeyboardInput().performScrollTo().performTextReplacement("Неотправленный черновик")
        val next = compose.onNodeWithTag("game_next_level_button").performScrollTo()
        val click = requireNotNull(next.fetchSemanticsNode().config[
            androidx.compose.ui.semantics.SemanticsActions.OnClick].action)
        compose.runOnUiThread { repeat(4) { click() } }
        compose.waitUntil(10_000) { nav.currentBackStackEntry?.arguments?.getString("index") == "2" }
        awaitTag("level_header"); dismissExplanation()
        assertEquals("levels", nav.previousBackStackEntry?.destination?.route)
        compose.onNodeWithTag("level_header").assertTextContains("уровень 2 из 3", substring = true)
        compose.gameKeyboardInput().performScrollTo().assertTextEquals("")
        assertEquals(first, saved().levels.getValue("картотека"))
        toMap(); open(1, explanationExpected = false)
        compose.onNodeWithTag("game_next_level_button").performScrollTo().assertIsEnabled()
        compose.gameKeyboardInput().performScrollTo().assertTextEquals("")
        assertEquals(first, saved().levels.getValue("картотека"))
        compose.onNodeWithTag("game_hint_pattern").performScrollTo().assertExists()
        toMap(); open(2)
        answer("трек", 3)
        compose.onNodeWithTag("game_next_level_button").performScrollTo()
            .assertTextEquals("Перейти на уровень 3 →").performClick()
        compose.waitUntil(10_000) { nav.currentBackStackEntry?.arguments?.getString("index") == "3" }
        awaitTag("level_header"); dismissExplanation()
        compose.onNodeWithTag("game_next_level").assertDoesNotExist()
        compose.onNodeWithTag("game_next_level_button").assertDoesNotExist()
        assertEquals(first, saved().levels.getValue("картотека"))
        assertEquals(listOf("трек"), saved().levels.getValue("электротрактор").found)
    }

    @Test fun newInstallToFinaleRestartAndAllStars() = runTest {
        // Текст загадки не раскрывает буквы: три оплачиваемых действия с первой бесплатной ступенью.
        begin()
        assertEquals(1, saved().highestUnlockedLevel)
        val clean = saved()
        for (number in 2..3) {
            compose.onNodeWithTag("levels_grid").performScrollToNode(hasTestTag("level_card_$number"))
            compose.onNodeWithTag("level_card_$number")
                .assert(hasContentDescription("Уровень недоступен")).performClick()
            // Уровни QA-фикстуры имеют частичный порог (requiredStars < maxStars),
            // поэтому диалог использует формулировку «нужно заданий: R из M».
            val previous = CampaignJson.decode(QaCampaign.json).levels.single { it.number == number - 1 }
            compose.onNodeWithText(
                "Чтобы открыть этот уровень, на уровне ${number - 1} выполните " +
                    "${previous.requiredStars} из ${previous.maxStars} заданий.",
                substring = true,
            ).assertExists()
            compose.onNodeWithTag("game_screen").assertDoesNotExist()
            compose.onNodeWithText("Закрыть").performClick()
            assertEquals(clean, saved())
        }
        open(1, explanationExpected = true)
        assertTrue(setOf(TaskType.T1, TaskType.T2, TaskType.T4).all { it in saved().seenExplanations })
        val stages = listOf(HintStage.FIRST_LETTER, HintStage.PATTERN, HintStage.ANSWER)
        val paidUnits = listOf(0, 1, 2)
        compose.onNodeWithText("кот").assertDoesNotExist()
        stages.forEachIndexed { step, stage ->
            // A saved hint can precede the UI collector clearing hintLoading.
            // Wait for the next action to become available before clicking it.
            compose.waitUntil(10_000) {
                runCatching { compose.onNodeWithTag("game_hint_button").assertIsEnabled() }.isSuccess
            }
            compose.onNodeWithTag("game_hint_button").performScrollTo().assertIsEnabled().performClick()
            compose.waitForIdle()
            try {
                withContext(Dispatchers.Default) { withTimeout(10_000) {
                    container.progressRepository.observeCampaignProgress().first {
                        it.levels["картотека"]?.hints?.shownSteps == step + 1
                    }
                } }
            } catch (failure: TimeoutCancellationException) {
                throw AssertionError("Hint step ${step + 1} was not saved: ${saved()}", failure)
            }
            compose.waitForIdle()
            val hints = saved().levels.getValue("картотека").hints
            assertEquals(stages, hints.ladder.steps.map { it.stage })
            assertEquals(stages.take(step + 1), hints.ladder.shown.map { it.stage })
            assertEquals(stage, hints.ladder.stage)
            assertEquals(paidUnits[step], hints.paidUnits)
            compose.onNodeWithTag("game_hint_caption").performScrollTo()
                .assertTextEquals("Слово из 3 букв · открыто ${step + 1}")
            val pattern = requireNotNull(hints.ladder.shown.last().text)
            compose.onNodeWithTag("game_hint_pattern")
                .assertContentDescriptionEquals("Слово из 3 букв. Открыто: " +
                    pattern.mapIndexedNotNull { index, char ->
                        if (char == '_') null else "${index + 1}-я ${char.uppercaseChar()}"
                    }.joinToString(", ") + ".")
            for (index in pattern.indices) {
                val slot = compose.onNodeWithTag("game_hint_slot_${index + 1}", useUnmergedTree = true)
                slot.assertExists()
                val letter = pattern[index].takeUnless { it == '_' }
                if (letter == null) slot.onChildren().assertCountEquals(0)
                else slot.onChildren().filter(hasText(letter.uppercaseChar().toString())).assertCountEquals(1)
            }
            compose.onAllNodesWithText("_", useUnmergedTree = true).assertCountEquals(0)
            if (stage != HintStage.ANSWER) {
                assertTrue(hints.ladder.shown.none { it.text?.contains("кот", ignoreCase = true) == true })
                compose.onNodeWithText("кот").assertDoesNotExist()
            } else {
                compose.onNodeWithTag("game_hint_budget").performScrollTo()
                    .assertTextEquals("Слово показано целиком. Введите его, чтобы получить новую подсказку.")
            }
        }
        val hinted = saved()
        val hints = hinted.levels.getValue("картотека").hints
        assertEquals("кот", hints.ladder.target?.word)
        assertEquals(2, hints.paidUnits)
        restart()
        assertEquals(hinted, saved())
        open(1, explanationExpected = false)
        compose.onNodeWithTag("game_hint_caption").performScrollTo().assertTextEquals("Слово из 3 букв · открыто 3")
        val campaign = requireNotNull(container.levelsRepository.getCampaign())
        val current = requireNotNull(CampaignRules.openLevel(campaign, saved(), 1, container.wordRepository.requireIndex()))
        assertEquals(3, HintRules.budget(current).remaining)
        answer("кот", 1)
        val first = saved().levels.getValue("картотека")
        assertEquals(setOf("riddle1"), first.completedTaskIds) // Три буквы не продвигают T1/T2.
        toMap(); open(2)
        answer("кот", 2) // Общий ответ на другом уровне разрешён.
        assertEquals(3, saved().highestUnlockedLevel)
        toMap(); open(1)
        answer("крот", 3); answer("торт", 4)
        assertEquals(3, saved().levels.getValue("картотека").completedTaskIds.size)
        toMap(); open(2); answer("трек", 5)
        toMap(); open(3); answer("кот", 6)
        assertFalse(saved().finaleReached)
        // Старый порог 2/3 сохраняется для карты, но победного события нет.
        answer("крот", 7)
        val pending = saved()
        assertEquals(2, pending.levels.getValue("электрокарта").completedTaskIds.size)
        assertTrue(pending.finaleReached)
        assertFalse(pending.finaleShown)
        assertFalse(CampaignRules.summary(campaign, pending).isMaster)
        compose.onNodeWithTag("level_finale_dialog").assertDoesNotExist()
        restart()
        assertEquals(pending, saved())
        open(3)
        compose.onNodeWithTag("level_finale_dialog").assertDoesNotExist()
        answer("карта", 8); answer("река", 9)
        val master = saved()
        assertTrue(CampaignRules.summary(campaign, master).isMaster)
        enter("крот")
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Вы уже нашли слово крот").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(master, saved())
        compose.onNodeWithTag("level_finale_dialog").assertDoesNotExist()
        toMap()
        compose.onNodeWithTag("levels_grid").performScrollToNode(hasTestTag("levels_finale_banner"))
        compose.onNodeWithTag("levels_finale_banner").assertTextEquals("Мастер — все звёзды собраны!")
        restart()
        assertEquals(master, saved())
        open(3)
        compose.onNodeWithTag("level_finale_dialog").assertDoesNotExist()
    }


    @Test fun closedDeepLinkUsesInjectedCampaignWithoutChangingProgress() = runTest {
        begin()
        val before = saved()
        compose.runOnIdle { nav.navigate(Uri.parse("sostavslova://level/3")) }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Этот уровень ещё закрыт. Пройдите предыдущий уровень.")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("game_screen").assertDoesNotExist()
        assertEquals(before, saved())
        compose.runOnIdle { nav.navigate(Uri.parse("sostavslova://level/1")) }
        awaitTag("level_header"); dismissExplanation()
        answer("кот", 1)
    }

    @Test fun t4UsesRiddleTextAndItsFirstLetterHintIsFree() = exactRiddle()

    private fun exactRiddle() = runTest {
        begin(); open(1)
        compose.onNodeWithText("Синтетическое существо для проверки игрового сценария.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("кот").assertDoesNotExist()
        compose.onNodeWithTag("game_hint_button").performScrollTo().assertIsEnabled().performClick()
        awaitTag("game_hint_pattern")
        val hints = saved().levels.getValue("картотека").hints
        assertEquals(0, hints.paidUnits)
        answer("кот", 1)
        assertEquals(setOf("riddle1"), saved().levels.getValue("картотека").completedTaskIds)
    }

    @Test fun exitFromMenuWaitsForSaveAndClosesHost() = runTest {
        begin(fullApp = true); open(1); answer("кот", 1)
        compose.onNodeWithTag("app_menu").performClick()
        compose.onNodeWithTag("drawer_exit").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Прогресс сохранён.").fetchSemanticsNodes().isNotEmpty()
        }
        assertFalse(activity.isFinishing)
        compose.onNodeWithTag("exit_dialog_confirm").assertIsEnabled().performClick()
        compose.waitUntil(10_000) { activity.isFinishing }
        assertEquals(listOf("кот"), saved().levels.getValue("картотека").found)
    }

    @Test fun doubleSystemBackFromMapExitsWithSavedAnswers() = runTest {
        begin(fullApp = true); open(1); answer("кот", 1); toMap()
        compose.runOnUiThread { back.onBackPressed() }
        compose.onNodeWithText("Нажмите «Назад» ещё раз, чтобы выйти").assertIsDisplayed()
        assertFalse(activity.isFinishing)
        compose.runOnUiThread { back.onBackPressed() }
        compose.waitUntil(10_000) { activity.isFinishing }
        assertEquals(listOf("кот"), saved().levels.getValue("картотека").found)
    }
}
