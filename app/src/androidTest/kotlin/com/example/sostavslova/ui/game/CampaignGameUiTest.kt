package com.example.sostavslova.ui.game

import com.example.sostavslova.ui.gameKeyboardInput
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.sostavslova.core.*
import com.example.sostavslova.ui.assertTextLayoutFits
import com.example.sostavslova.ui.theme.WordsTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class CampaignGameUiTest {
    private var animationScale = 1f
    @get:Rule val compose = createComposeRule(effectContext = object : MotionDurationScale {
        override val scaleFactor: Float get() = animationScale
    })
    // Собственный синтетический текст; статьи словарей в fixture не используются.
    private val maskedOwnDefinition = "Условный обитатель подземного мира для проверки экрана."
    private val tasks = listOf(
        CampaignTask.T1("count", 2), CampaignTask.T2("initial", 'к', 1),
        CampaignTask.T3("long", 4, "карта"), CampaignTask.T4("riddles", listOf("кот", "крот")),
        CampaignTask.T5("ending", "та", 4), CampaignTask.T6("theme", "animals", 1, listOf("кот", "крот")),
        CampaignTask.T7("contains", 'р', 1),
    )
    private val game = GameState("картотека", listOf("кот", "крот", "карта"), listOf("кот"))
    private val evaluated = TaskRules.evaluate(CurrentCampaignLevel(CampaignLevel(30, game.word, 6, 4, tasks), game), 4)
    private val initial = GameUiState(loading = false, game = game, campaignLevel = evaluated.state,
        totalLevels = 30, stageTitleKey = "stage_master", taskProgress = evaluated.progress, statistics = game.statistics(),
        riddles = mapOf("riddles" to listOf(
            RiddleUiState("Условное безопасное описание животного", solved = true),
            RiddleUiState("Вторая безопасная загадка"))),
    )
    // Ни одно слово не найдено: все задания, у которых есть подходящие слова, доступны для выбора.
    private val pendingGame = GameState("картотека", listOf("кот", "крот", "карта"), emptyList())
    private val pending = GameUiState(loading = false, game = pendingGame,
        campaignLevel = CurrentCampaignLevel(CampaignLevel(30, pendingGame.word, 6, 4, tasks), pendingGame),
        totalLevels = 30, statistics = pendingGame.statistics())

    private fun GameUiState.withHintPanel() = copy(hintPanel = campaignLevel?.let {
        HintPanelModel.of(it, hintCost, hintRemaining, countMinLength)
    })

    @Test fun ungroupedLevelHeaderShowsOnlyLevelNumber() {
        val ungrouped = evaluated.state.copy(level = evaluated.state.level.copy(stage = null))
        compose.setContent { WordsTheme {
            GameScreen(initial.copy(campaignLevel = ungrouped, stageTitleKey = null), {}, {}, {}, {})
        } }
        compose.onNodeWithTag("level_header").assertTextEquals("Уровень 30 из 30")
    }

    @Test fun strictLevelKeepsTasksHeaderThresholdAndFullLevelHeaderWithoutDuplicateStars() {
        val level = CampaignLevel(1, game.word, 1, 2, tasks.take(2))
        val progress = mutableStateOf(emptySet<String>())
        compose.setContent { WordsTheme {
            GameScreen(initial.copy(campaignLevel = CurrentCampaignLevel(level, game, progress.value),
                taskProgress = emptyList(), stageTitleKey = "stage_warmup", totalLevels = 10), {}, {}, {}, {})
        } }
        compose.onNodeWithTag("game_stars_progress").assertDoesNotExist()
        compose.onNodeWithTag("level_header").assertTextEquals("Разминка · уровень 1 из 10")
        compose.onNodeWithTag("game_tasks_summary").assertTextEquals("Задания · 0 из 2")
        compose.onNodeWithTag("level_difficulty").assertTextEquals("Чтобы открыть следующий уровень, выполните все задания")
        compose.runOnIdle { progress.value = setOf("count") }
        compose.onNodeWithTag("game_tasks_summary").assertTextEquals("Задания · 1 из 2")
        compose.onNodeWithTag("level_difficulty").assertExists()
        compose.runOnIdle { progress.value = setOf("count", "initial") }
        compose.onNodeWithTag("game_tasks_summary").assertTextEquals("Задания · 2 из 2")
        compose.onNodeWithTag("level_difficulty").assertDoesNotExist()
        compose.onNodeWithTag("level_task_t1").assertExists()
        compose.onNodeWithTag("level_task_t2").assertExists()
    }

    @Test fun historyAndPartialFinalThresholdRemainWithoutEmptyStarsContainer() {
        val level = CampaignLevel(10, game.word, stage = 1, requiredStars = 1, tasks = tasks.take(2))
        val current = CurrentCampaignLevel(level, game)
        compose.setContent { WordsTheme {
            GameScreen(initial.copy(campaignLevel = current, totalLevels = 10, stageTitleKey = "stage_warmup",
                history = HistoricalLevelResult(setOf("old"), 2, passed = false)), {}, {}, {}, {})
        } }
        compose.onNodeWithTag("game_stars_progress").assertDoesNotExist()
        compose.onNodeWithTag("game_history").assertTextEquals("В прежней редакции · звёзд 1 из 2")
        compose.onNodeWithTag("level_difficulty").assertTextEquals("Чтобы завершить игру, выполните 1 из 2 заданий")
        compose.onNodeWithTag("level_header").assertTextEquals("Разминка · уровень 10 из 10")
    }

    @Test fun t5ShowsPluralTitlePartialProgressAndExplanation() {
        val task = CampaignTask.T5("l1-t5", "ка", 4, n = 2, excludedWords = listOf("стенка"))
        val level = CampaignLevel(1, "электростанция", null, 1, listOf(task))
        val game = GameState.start(level.word, WordIndex(listOf("елка", "леска", "стенка")), listOf("елка", "стенка"))
        val evaluation = TaskRules.evaluate(CurrentCampaignLevel(level, game), 4)
        val state = mutableStateOf(GameUiState(loading = false, game = game, campaignLevel = evaluation.state,
            taskProgress = evaluation.progress, totalLevels = 1))
        compose.setContent { WordsTheme { GameScreen(state.value, {}, {}, {}, {}) } }

        compose.onNodeWithTag("level_task_t5").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Найдите 2 слова с окончанием «ка» длиной от 4 букв").assertIsDisplayed()
        compose.onNodeWithText("Очевидные части исходного слова не засчитываются в этом задании, но идут в общий счёт.")
            .assertIsDisplayed()
        compose.onNodeWithTag("game_task_progress_${task.id}").assertTextEquals("1/2")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Выполнено: 1 из 2")))
        compose.onNodeWithContentDescription("Задание ещё не выполнено").assertExists()
        compose.onNodeWithText("В работе").assertDoesNotExist()

        compose.runOnIdle { state.value = state.value.copy(explanations = listOf(TaskType.T5)) }
        compose.onNodeWithText("Найдите указанное количество разных слов с заданным окончанием и не короче указанной длины.")
            .assertIsDisplayed()
        val completed = TaskRules.submit(evaluation.state, "леска", 4).evaluation
        compose.runOnIdle {
            state.value = state.value.copy(game = completed.state.game, campaignLevel = completed.state,
                taskProgress = completed.progress)
        }
        compose.onNodeWithTag("game_task_progress_${task.id}").assertTextEquals("2/2")
        compose.onNodeWithContentDescription("Задание выполнено").assertExists()
    }

    @Test fun t8ShowsItsCounterHintLabelAndExplanation() {
        val task = CampaignTask.T8("l1-t8", 2, 6)
        val index = WordIndex(listOf("лектор", "электрон"))
        val level = CampaignLevel(1, "электростанция", null, 2, listOf(CampaignTask.T1("l1-t1", 1), task))
        val game = GameState.start(level.word, index, listOf("лектор"))
        val evaluation = TaskRules.evaluate(CurrentCampaignLevel(level, game), 4)
        val purchase = HintRules.next(evaluation.state)
        val state = mutableStateOf(GameUiState(loading = false, game = game, campaignLevel = purchase.state,
            taskProgress = evaluation.progress, totalLevels = 1, hintRemaining = 2))
        compose.setContent { WordsTheme { GameScreen(state.value.withHintPanel(), {}, {}, {}, {}) } }

        compose.onNodeWithTag("level_task_t8").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Наберите 2 слова от 6 букв").assertIsDisplayed()
        compose.onNodeWithTag("game_task_progress_${task.id}").assertTextEquals("1/2")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Выполнено: 1 из 2")))
        compose.onNodeWithTag("game_hint_task").performScrollTo().assertTextContains("Слова от 6 букв", substring = true)

        compose.runOnIdle { state.value = state.value.copy(explanations = listOf(TaskType.T8)) }
        compose.onNodeWithText("Найдите указанное количество разных слов. Подходят слова указанной длины и длиннее.")
            .assertIsDisplayed()
    }

    @Test fun t9ShowsDistinctInitialsAndKeepsCoveredHintVisible() {
        val task = CampaignTask.T9("l1-t9", 2)
        val index = WordIndex(listOf("крот", "ток", "торт"))
        val level = CampaignLevel(1, "картотека", null, 2, listOf(CampaignTask.T2("l1-t2", 'к', 1), task))
        val game = GameState.start(level.word, index)
        val selected = HintRules.selectTask(CurrentCampaignLevel(level, game), task.id)
        val bought = HintRules.next(selected, hintedWords = setOf("крот", "ток"))
        val covered = TaskRules.submit(bought.state, "ток", 4).evaluation
        val current = covered.state
        val state = mutableStateOf(GameUiState(loading = false, game = current.game, campaignLevel = current,
            taskProgress = covered.progress, totalLevels = 1, hintRemaining = 2, hintCost = HintRules.nextCost(current)))
        compose.setContent { WordsTheme { GameScreen(state.value.withHintPanel(), {}, {}, {}, {}) } }

        compose.onNodeWithTag("level_task_t9").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Найдите 2 слова от 3 букв с разными первыми буквами").assertIsDisplayed()
        compose.onNodeWithTag("game_task_progress_${task.id}").assertTextEquals("1/2")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Выполнено: 1 из 2")))
        compose.onNodeWithTag("game_hint_task_change").performScrollTo()
            .assertTextContains("Слова с разными первыми буквами", substring = true)
        compose.onNodeWithTag("game_hint_task_change").performScrollTo().assertIsEnabled()
        compose.onNodeWithTag("game_hint_pattern").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("game_hint_target_covered").performScrollTo().assertIsDisplayed()

        compose.runOnIdle { state.value = state.value.copy(explanations = listOf(TaskType.T9)) }
        compose.onNodeWithText("Найдите слова от 3 букв с разными первыми буквами. Каждая начальная буква засчитывается один раз.")
            .assertIsDisplayed()
    }

    @Test fun allSevenTasksRiddlesGroupsAndLengthTotalsAtNativeSize() {
        val state = mutableStateOf(initial)
        compose.setContent {
            WordsTheme {
                GameScreen(state.value.withHintPanel(), {}, {}, {}, {}, onToggleFoundGroup = { length ->
                    state.value = state.value.copy(collapsedFoundLengths = setOf(length))
                })
            }
        }
        compose.onNodeWithTag("level_header").assertTextEquals("Эксперт · уровень 30 из 30")
        compose.onNodeWithTag("level_difficulty").assertTextEquals("Чтобы завершить игру, выполните 4 из 7 заданий")
        compose.onNodeWithTag("game_tasks_summary").performScrollTo()
            .assertTextEquals("Задания · ${evaluated.state.completedTaskIds.size} из ${tasks.size}")
        compose.onNodeWithTag("game_tasks_toggle").assertDoesNotExist()
        compose.onNodeWithTag("game_riddle_preview").assertDoesNotExist()
        compose.onNodeWithText("Задания").assertDoesNotExist()
        tasks.map { it.type }.forEach { type ->
            val rowTag = "level_task_${type.name.lowercase()}"
            compose.onNodeWithTag(rowTag).performScrollTo().assertExists()
            val task = tasks.single { it.type == type }
            val progress = evaluated.progress.single { it.id == task.id }
            compose.onNodeWithTag("game_task_progress_${task.id}").assertTextEquals("${progress.current}/${progress.target}")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription,
                    listOf("Выполнено: ${progress.current} из ${progress.target}")))
            val done = hasContentDescription("Задание выполнено")
            val pending = hasContentDescription("Задание ещё не выполнено")
            compose.onNode(hasAnyAncestor(hasTestTag(rowTag)) and (done or pending))
                .assert(if (task.id in evaluated.state.completedTaskIds) done else pending)
            compose.onNodeWithText("В работе").assertDoesNotExist()
            compose.onNodeWithText("Выполнено").assertDoesNotExist()
            assertTextFits()
        }
        compose.onNodeWithTag("game_tasks_summary").assert(SemanticsMatcher.expectValue(SemanticsProperties.Heading, Unit))
        compose.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
            val minimum = 48f * compose.density.density - 1f
            assertTrue(node.size.toString(), node.size.width >= minimum && node.size.height >= minimum)
        }
        compose.onNodeWithText("Наберите 2 слова от 4 букв").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Найдите 1 слово на букву «к» (слова от 4 букв)").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Найдите 1 слово по теме «Животные»").performScrollTo().assertIsDisplayed()
        assertRiddleStatus(1, solved = true)
        assertRiddleStatus(2, solved = false)
        compose.onNodeWithText("Вторая безопасная загадка").performScrollTo().assertIsDisplayed()
        // Ни полные ответы загадок, ни адреса их статей не попадают в дерево доступности.
        val semantics = compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        val text = semantics.flatMap { root -> flatten(root) }.flatMap {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { value -> value.text } +
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }.joinToString("\n")
        assertFalse(text.contains("крот", ignoreCase = true))
        assertFalse(text.contains("карта", ignoreCase = true))
        assertFalse(text.contains("https://"))
        compose.onNodeWithTag("level_found_group_3").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Раскрыта"))
            .assertTextEquals("3 буквы", "1/1")
            .assertContentDescriptionEquals("3 буквы, найдено 1 из 1, Раскрыта, Действие: свернуть")
        compose.onNodeWithText("кот").performScrollTo().assertIsDisplayed().assertHasNoClickAction()
        compose.onNodeWithText("кот").performTouchInput { click() }
        compose.onNodeWithText("Значение слова").assertDoesNotExist()
        compose.onNodeWithTag("level_found_group_3").performScrollTo().performClick()
        compose.onNodeWithText("кот").assertDoesNotExist()
        compose.onNodeWithTag("level_found_group_4").performScrollTo()
            .assertHasNoClickAction()
            .assertTextEquals("4 буквы", "0/1")
        compose.onNodeWithTag("level_found_group_5").performScrollTo()
            .assertHasNoClickAction()
            .assertTextEquals("5 букв", "0/1")
        compose.onNodeWithTag("game_word_statistics").assertDoesNotExist()
        compose.onAllNodesWithText("Статистика слов").assertCountEquals(0)
        assertTextFits()
    }

    @Test fun taskCountersStayRightAlignedAtCompactWidthsAndLargeFont() {
        val state = initial.withHintPanel()
        val cases = listOf(320, 400).flatMap { width -> listOf(1f, 2f).map { width to it } }
        val current = mutableStateOf(cases.first())
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, current.value.second)) {
                WordsTheme {
                    Box(Modifier.width(current.value.first.dp)) { GameScreen(state, {}, {}, {}, {}) }
                }
            }
        }
        for (case in cases) {
            compose.runOnIdle { current.value = case }
            compose.waitForIdle()
            val context = "${case.first}dp, fontScale=${case.second}"
            val counters = state.taskProgress.map { progress ->
                val task = state.campaignLevel!!.level.tasks.single { it.id == progress.id }
                compose.onNodeWithTag("game_task_progress_${task.id}").performScrollTo()
                val counter = compose.onNodeWithTag("game_task_progress_${task.id}").fetchSemanticsNode().boundsInRoot
                val row = compose.onNodeWithTag("level_task_${task.type.name.lowercase()}").fetchSemanticsNode().boundsInRoot
                assertTrue("$context: счётчик вышел за строку", counter.left >= row.left && counter.right <= row.right)
                counter
            }
            assertTrue("$context: счётчики не выровнены вправо",
                counters.maxOf { it.right } - counters.minOf { it.right } <= 1f)
            compose.onNodeWithText("В работе").assertDoesNotExist()
            compose.onNodeWithText("Выполнено").assertDoesNotExist()
            assertTextFits()
        }
    }

    @Test fun nextLevelOfferAndHintHaveSeparateAccessibleActions() {
        val state = mutableStateOf(initial.copy(totalLevels = 31, hintCost = 0, hintRemaining = 0))
        var transitions = 0
        var hints = 0
        compose.setContent {
            WordsTheme { GameScreen(state.value.withHintPanel(), {}, {}, { hints++ }, {},
                onNextLevel = { transitions++ }) }
        }
        compose.onNodeWithTag("game_next_level_button").assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(nextLevelNumber = 31) }
        compose.onNodeWithTag("game_next_level").performScrollTo().assertHasNoClickAction()
        compose.onNodeWithText("Следующий уровень открыт!").assertExists()
        compose.onNodeWithText("Вы можете перейти дальше или остаться здесь, чтобы находить новые слова.")
            .assertExists()
        val button = compose.onNodeWithTag("game_next_level_button").performScrollTo()
        button.assertTextEquals("Перейти на уровень 31 →")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Button))
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(1, transitions)
        compose.onNodeWithTag("game_hint").performScrollTo().assertHasNoClickAction()
        compose.onNodeWithTag("game_hint_caption").assertDoesNotExist()
        compose.onNodeWithTag("game_hint_pattern").assertDoesNotExist()
        compose.onNodeWithTag("game_hint_remaining").assertTextEquals("Запас: 0")
        compose.onNodeWithTag("game_hint_button").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Button))
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            .assertTextContains("Открыть букву бесплатно").performClick()
        assertEquals(1, hints)
        compose.runOnIdle { state.value = state.value.copy(navigatingNext = true) }
        compose.onNodeWithTag("game_next_level_button").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("game_hint_button").performScrollTo().assertIsNotEnabled()
        assertTextFits()
    }

    @Test fun installedCampaignTasksMatchEveryLevelWithoutOpeningAnotherList() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val campaign = com.example.sostavslova.data.CampaignJson.decode(
            context.assets.open("campaign.json").bufferedReader().use { it.readText() })
        fun ui(level: CampaignLevel): GameUiState {
            val game = GameState(level.word, emptyList(), emptyList())
            val evaluated = TaskRules.evaluate(CurrentCampaignLevel(level, game), campaign.countMinLength)
            return GameUiState(loading = false, game = game, campaignLevel = evaluated.state,
                taskProgress = evaluated.progress, totalLevels = campaign.levels.size)
        }
        val state = mutableStateOf(ui(campaign.levels.first()))
        compose.setContent { WordsTheme { GameScreen(state.value.withHintPanel(), {}, {}, {}, {}) } }
        for (level in campaign.levels) {
            compose.runOnIdle { state.value = ui(level) }
            compose.onNodeWithTag("game_tasks_summary").assertTextEquals("Задания · 0 из ${level.tasks.size}")
            TaskType.entries.forEach { type ->
                compose.onAllNodesWithTag("level_task_${type.name.lowercase()}")
                    .assertCountEquals(level.tasks.count { it.type == type })
            }
            compose.onNodeWithTag("game_tasks_toggle").assertDoesNotExist()
            compose.onNodeWithText("Задания").assertDoesNotExist()
        }
    }

    @Test fun accumulatedLetterStepsCostAndZeroBudgetAreVisible() {
        val steps = listOf(HintStep(HintStage.FIRST_LETTER, "к___", revealedPositions = setOf(0)),
            HintStep(HintStage.PATTERN, "кр__", revealedPositions = setOf(0, 1)),
            HintStep(HintStage.PATTERN, "кро_", revealedPositions = setOf(0, 1, 2)),
            HintStep(HintStage.ANSWER, "крот", revealedPositions = (0..3).toSet()))
        val state = mutableStateOf(initial.copy(
            campaignLevel = evaluated.state.copy(hints = HintState(ladder = HintLadder(
                target = HintTarget("крот"), steps = steps, letterLadderVersion = 1))),
            hintCost = 0, hintRemaining = 0))
        var clicks = 0
        compose.setContent { WordsTheme { GameScreen(state.value.withHintPanel(), {}, {}, { clicks++ }, {}) } }
        compose.onNodeWithTag("game_hint")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNodeWithTag("game_hint_caption").assertDoesNotExist()
        compose.onNodeWithTag("game_hint_pattern").assertDoesNotExist()
        compose.onNodeWithTag("game_hint_part_1").assertDoesNotExist()
        compose.onNodeWithTag("game_hint_button").performScrollTo().assertIsEnabled()
            .assertTextContains("Открыть букву бесплатно").performClick()
        assertEquals(1, clicks)
        compose.runOnIdle { state.value = state.value.copy(hintCost = 1,
            campaignLevel = state.value.campaignLevel?.let { current -> current.copy(hints = current.hints.copy(
                ladder = current.hints.ladder.copy(nextStepIndex = 1, revealedPositions = setOf(0)))) }) }
        compose.onNodeWithTag("game_hint_caption").performScrollTo().assertTextEquals("Слово из 4 букв · открыто 1")
        compose.onNodeWithTag("game_hint_pattern")
            .assertContentDescriptionEquals("Слово из 4 букв. Открыто: 1-я К.")
        compose.onNodeWithTag("game_hint_part_1").assertDoesNotExist()
        repeat(4) { index -> compose.onNodeWithTag("game_hint_slot_${index + 1}", useUnmergedTree = true).assertExists() }
        assertSlot(1, 'К')
        assertSlot(2, null)
        assertSlot(3, null)
        assertSlot(4, null)
        compose.onAllNodesWithText("_", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithText("к___", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithText("кр__", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithText("кро_", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithText("крот", useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithTag("game_hint_button").performScrollTo().assertIsNotEnabled()
            .assertTextContains("Открыть букву (−1)")
        compose.onNodeWithTag("game_hint_remaining").assertTextEquals("Запас: 0")
        compose.onNodeWithTag("game_hint_budget").performScrollTo()
            .assertTextContains("Каждые 4 найденных слова", substring = true)
        assertTextFits()
    }

    @Test fun preOpenedEndingCountsAsOpenedInLetterSlots() {
        val steps = listOf(
            HintStep(HintStage.PATTERN, "б__ет", revealedPositions = setOf(0, 3, 4)),
            HintStep(HintStage.PATTERN, "би_ет", revealedPositions = setOf(0, 1, 3, 4)),
            HintStep(HintStage.ANSWER, "билет", revealedPositions = (0..4).toSet()),
        )
        val state = mutableStateOf(initial.copy(
            campaignLevel = evaluated.state.copy(hints = HintState(ladder = HintLadder(
                target = HintTarget("билет"), steps = steps, nextStepIndex = 1, letterLadderVersion = 1))),
            hintCost = 1, hintRemaining = 2))
        compose.setContent { WordsTheme { GameScreen(state.value.withHintPanel(), {}, {}, {}, {}) } }
        compose.onNodeWithTag("game_hint_caption").performScrollTo().assertTextEquals("Слово из 5 букв · открыто 3")
        compose.onNodeWithTag("game_hint_pattern")
            .assertContentDescriptionEquals("Слово из 5 букв. Открыто: 1-я Б, 4-я Е, 5-я Т.")
        assertSlot(1, 'Б')
        assertSlot(2, null)
        assertSlot(3, null)
        assertSlot(4, 'Е')
        assertSlot(5, 'Т')
        assertTextFits()
    }

    @Test fun hintShowsOnlyLatestStepAndClearsAfterRestorationOrTargetChange() {
        val steps = listOf(HintStep(HintStage.FIRST_LETTER, "к___", revealedPositions = setOf(0)),
            HintStep(HintStage.PATTERN, "кр__", revealedPositions = setOf(0, 1)),
            HintStep(HintStage.PATTERN, "кро_", revealedPositions = setOf(0, 1, 2)),
            HintStep(HintStage.ANSWER, "крот", revealedPositions = (0..3).toSet()))
        fun snapshot(open: Int, parts: List<HintStep> = steps, target: String = "крот") = initial.copy(
            campaignLevel = evaluated.state.copy(hints = HintState(ladder = HintLadder(
                target = HintTarget(target), steps = parts, nextStepIndex = open, letterLadderVersion = 1))),
            campaignHints = parts.take(open), hintCost = if (open == parts.size) null else 1, hintRemaining = 2)
        val state = mutableStateOf(snapshot(0))
        var clicks = 0
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        restoration.setContent {
            WordsTheme {
                GameScreen(state.value.withHintPanel(), {}, {}, { clicks++ }, {})
            }
        }
        for (open in listOf(0, 1, 3, 4)) {
            compose.runOnIdle { state.value = snapshot(open) }
            repeat(2) { pass ->
                if (pass == 1) restoration.emulateSavedInstanceStateRestore()
                if (open == 0) {
                    compose.onNodeWithTag("game_hint_caption").assertDoesNotExist()
                    compose.onNodeWithTag("game_hint_pattern").assertDoesNotExist()
                } else {
                    compose.onNodeWithTag("game_hint_caption").performScrollTo()
                        .assertTextEquals("Слово из 4 букв · открыто $open")
                    val pattern = requireNotNull(steps[open - 1].text)
                    compose.onNodeWithTag("game_hint_pattern").assertExists()
                    repeat(4) { index ->
                        compose.onNodeWithTag("game_hint_slot_${index + 1}", useUnmergedTree = true).assertExists()
                        assertSlot(index + 1, pattern[index].takeUnless { it == '_' }?.uppercaseChar())
                    }
                    compose.onAllNodesWithText("_", useUnmergedTree = true).assertCountEquals(0)
                }
                // Check the unmerged tree too: no previous full pattern reaches accessibility.
                steps.forEach { step ->
                    step.text?.let { text ->
                        compose.onAllNodesWithText(text, useUnmergedTree = true).assertCountEquals(0)
                    }
                }
                compose.onAllNodes(hasTestTag("game_hint_part_1") or hasTestTag("game_hint_part_2") or
                    hasTestTag("game_hint_part_3") or hasTestTag("game_hint_part_4") or hasTestTag("game_hint_part_5"))
                    .assertCountEquals(0)
                compose.onAllNodesWithTag("game_hint_button").assertCountEquals(1)
                val button = compose.onNodeWithTag("game_hint_button").performScrollTo()
                if (open == 4) {
                    button.assertIsNotEnabled()
                    compose.onNodeWithText("Слово показано целиком. Введите его, чтобы получить новую подсказку.")
                        .assertExists()
                } else {
                    button.assertIsEnabled()
                        .assertTextEquals(if (open == 3) "Показать ответ (−1)" else "Открыть букву (−1)")
                        .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Останется в запасе: 1"))
                }
                compose.onAllNodesWithText("Викисловарь", substring = true).assertCountEquals(0)
                assertTextFits()
            }
        }
        // A new target replaces the entire block, even if a stale auxiliary UI list remained.
        val kartaSteps = listOf(HintStep(HintStage.FIRST_LETTER, "к____", revealedPositions = setOf(0)),
            HintStep(HintStage.PATTERN, "ка___", revealedPositions = setOf(0, 1)),
            HintStep(HintStage.PATTERN, "кар__", revealedPositions = setOf(0, 1, 2)),
            HintStep(HintStage.PATTERN, "карт_", revealedPositions = setOf(0, 1, 2, 3)),
            HintStep(HintStage.ANSWER, "карта", revealedPositions = (0..4).toSet()))
        compose.runOnIdle { state.value = initial.copy(
            campaignLevel = evaluated.state.copy(hints = HintState(ladder = HintLadder(
                target = HintTarget("карта"), steps = kartaSteps, nextStepIndex = 1, letterLadderVersion = 1))),
            campaignHints = steps, hintCost = 1, hintRemaining = 2) }
        compose.onNodeWithTag("game_hint_caption").assertTextEquals("Слово из 5 букв · открыто 1")
        assertSlot(1, 'К')
        assertSlot(2, null)
        compose.onAllNodesWithText("кр__", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithTag("game_hint_part_2").assertCountEquals(0)
        compose.runOnIdle { state.value = snapshot(3, target = "кот") }
        // Once the target has been found, its old pattern is no longer visible.
        compose.onNodeWithTag("game_hint_caption").assertDoesNotExist()
        compose.onNodeWithTag("game_hint_pattern").assertDoesNotExist()
        compose.onNodeWithTag("game_hint_part_1").assertDoesNotExist()
        compose.onAllNodesWithText("кр__", useUnmergedTree = true).assertCountEquals(0)
        compose.runOnIdle { state.value = initial.copy(hintCost = null, hintRemaining = 2) }
        compose.onNodeWithText("Все слова уже найдены").assertExists()
        compose.onNodeWithTag("game_hint_button").performScrollTo().assertIsNotEnabled()
            .assertTextContains("Подсказка · недоступно")
        compose.runOnIdle { state.value = initial.copy(hintCost = 0, hintRemaining = 0) }
        compose.onNodeWithTag("game_hint_caption").assertDoesNotExist()
        compose.onNodeWithTag("game_hint_button").performScrollTo().assertIsEnabled()
            .assertTextContains("Открыть букву бесплатно").performClick()
        assertEquals(1, clicks)
        compose.runOnIdle { state.value = snapshot(1).copy(hintCost = 1, hintRemaining = 0) }
        compose.onNodeWithTag("game_hint_caption").assertTextEquals("Слово из 4 букв · открыто 1")
        assertSlot(1, 'К')
        compose.onNodeWithTag("game_hint_button").performScrollTo().assertIsNotEnabled()
            .assertTextContains("Открыть букву (−1)")
        assertTextFits()
    }

    private fun assertSlot(index: Int, letter: Char?) {
        val slot = compose.onNodeWithTag("game_hint_slot_$index", useUnmergedTree = true)
        slot.assertExists()
        if (letter == null) {
            slot.onChildren().assertCountEquals(0)
        } else {
            slot.onChildren().filter(hasText(letter.uppercaseChar().toString())).assertCountEquals(1)
        }
    }

    @Test fun tasksStayVisibleAcrossUpdatesAndLevelChangesWithoutClearingInput() {
        val state = mutableStateOf(initial)
        compose.setContent {
            WordsTheme {
                GameScreen(state.value.withHintPanel(), { state.value = state.value.copy(input = it) }, {}, {}, {},
                    onToggleInputMode = { state.value = state.value.copy(inputMode = com.example.sostavslova.data.InputMode.KEYBOARD) })
            }
        }
        compose.gameKeyboardInput().performScrollTo().performTextReplacement("кот")
        compose.onNodeWithTag("level_task_t4").performScrollTo().assertExists()
        compose.gameKeyboardInput().performScrollTo().assertTextEquals("кот")
        compose.runOnIdle { state.value = state.value.copy(message = GameMessage(com.example.sostavslova.R.string.correct_answer)) }
        compose.onNodeWithTag("level_task_t6").performScrollTo().assertExists()
        compose.onNodeWithTag("level_task_t7").performScrollTo().assertExists()
        compose.gameKeyboardInput().performScrollTo().assertTextEquals("кот")
        compose.runOnIdle {
            state.value = state.value.copy(
                campaignLevel = evaluated.state.copy(level = evaluated.state.level.copy(number = 8,
                    word = "поздравление", tasks = listOf(CampaignTask.T1("count", 1)))),
                taskProgress = emptyList(), riddles = emptyMap())
        }
        compose.onNodeWithTag("level_task_t1").performScrollTo().assertExists()
        compose.onNodeWithTag("level_task_t4").assertDoesNotExist()
        compose.onNodeWithTag("game_riddle_preview").assertDoesNotExist()
        compose.gameKeyboardInput().performScrollTo().assertTextEquals("кот")
    }

    @Test fun longInputIsNotTruncatedAndKeepsAccessibleLabel() {
        val state = mutableStateOf(initial)
        compose.setContent {
            WordsTheme {
                GameScreen(state.value.withHintPanel(), { state.value = state.value.copy(input = it) }, {}, {}, {},
                    onToggleInputMode = { state.value = state.value.copy(inputMode = com.example.sostavslova.data.InputMode.KEYBOARD) })
            }
        }
        val input = compose.gameKeyboardInput()
        val long = "а".repeat(31)
        input.performScrollTo().performTextInput(long)
        input.assertTextEquals(long)
        input.assert(hasContentDescription("Ваш ответ:"))
        input.performImeAction()
        input.assertIsFocused()
    }

    @Test fun riddlesRemainUnderTaskAndReflectSolvedUpdates() {
        val riddles = listOf(
            RiddleUiState("Первая безопасная загадка", solved = true),
            RiddleUiState(maskedOwnDefinition),
            RiddleUiState("Третья безопасная загадка"))
        val state = mutableStateOf(initial.copy(riddles = mapOf("riddles" to riddles)))
        compose.setContent {
            WordsTheme {
                GameScreen(state.value.withHintPanel(), {}, {}, {}, {})
            }
        }
        compose.onNodeWithTag("game_riddle_preview").assertDoesNotExist()
        compose.onNodeWithText(maskedOwnDefinition).performScrollTo().assertIsDisplayed()
            .assert(hasAnyAncestor(hasTestTag("level_task_t4")))
        assertOwnHintProvenanceAndNoAnswer()
        compose.onNodeWithText("Первая безопасная загадка").assertExists()
        assertRiddleStatus(1, solved = true)
        assertRiddleStatus(2, solved = false)
        assertRiddleStatus(3, solved = false)
        compose.runOnIdle {
            state.value = state.value.copy(riddles = mapOf("riddles" to riddles.mapIndexed { index, riddle ->
                if (index == 1) riddle.copy(solved = true) else riddle
            }))
        }
        assertRiddleStatus(1, solved = true)
        assertRiddleStatus(2, solved = true)
        assertRiddleStatus(3, solved = false)
        assertOwnHintProvenanceAndNoAnswer()
        compose.onNodeWithText("Загадка 3", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Третья безопасная загадка").assertExists()
        compose.runOnIdle {
            state.value = state.value.copy(riddles = mapOf("riddles" to riddles.map { it.copy(solved = true) }))
        }
        compose.onNodeWithTag("game_riddle_preview").assertDoesNotExist()
        (1..3).forEach { assertRiddleStatus(it, solved = true) }
        compose.onNodeWithText("Разгадана", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Ещё не разгадана", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText(maskedOwnDefinition).assert(hasAnyAncestor(hasTestTag("level_task_t4")))
        assertOwnHintProvenanceAndNoAnswer()
        compose.onNodeWithTag("level_task_t4").assertExists()
    }

    private fun assertRiddleStatus(number: Int, solved: Boolean) {
        val status = if (solved) "Разгадана" else "Ещё не разгадана"
        compose.onNodeWithTag("game_riddle_label_$number")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Загадка $number. $status")))
            .assert(hasAnyAncestor(hasTestTag("level_riddle_$number")))
    }

    private fun assertOwnHintProvenanceAndNoAnswer() {
        val text = compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap(::flatten).flatMap {
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { value -> value.text } +
                    it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            }.joinToString("\n")
        assertFalse(text.contains("крот", ignoreCase = true))
        assertFalse(text.contains("Викисловарь", ignoreCase = true))
        assertFalse(text.contains("CC BY-SA", ignoreCase = true))
        assertFalse(text.contains("https://"))
    }

    @Test fun starBannerAndAchievementCardAreVisibleTogether() {
        val achievement = AchievementNotice(1, setOf(LevelAchievement.EXPERT), 32)
        val state = initial.copy(achievementNotice = achievement)
        compose.setContent {
            WordsTheme { GameScreen(state, {}, {}, {}, {}, notice = awardMessage(1, false)) }
        }
        val banner = compose.onNodeWithTag("game_banner")
        val card = compose.onNodeWithTag("game_achievement_card")
        banner.performScrollTo().assertIsDisplayed()
        card.performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithTag("game_achievement_card").assertCountEquals(1)
        val bannerNode = banner.fetchSemanticsNode()
        val cardNode = card.fetchSemanticsNode()
        assertTrue(bannerNode.positionInRoot.y + bannerNode.size.height <= cardNode.positionInRoot.y)
    }

    @Test fun finaleSurvivesScreenRestorationAndBothActionsFit() {
        val summary = CampaignSummary(52, 52, 15, 15, 241, 12, 8)
        val achievement = AchievementNotice(1, setOf(LevelAchievement.EXPERT), 32)
        val state = mutableStateOf(initial.copy(finaleSummary = summary, finaleAchievements = 34,
            achievementNotice = achievement))
        val actions = mutableListOf<Boolean>()
        var fireworksPending = false
        var savingDismissal = false
        var fireworksStarts = 0
        val fireworks = compose.onNodeWithTag("game_victory_fireworks", useUnmergedTree = true)
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        restoration.setContent {
            WordsTheme {
                GameScreen(state.value.withHintPanel(), {}, {}, {}, {}, notice = awardMessage(1, false), onCloseFinale = { toLevels ->
                    actions.add(toLevels)
                    state.value = if (savingDismissal) state.value.copy(finaleClosing = true)
                    else state.value.copy(finaleSummary = null, achievementNotice = null)
                }, onStartVictoryFireworks = {
                    val pending = fireworksPending
                    if (pending) fireworksStarts++
                    fireworksPending = false
                    pending
                })
            }
        }
        compose.onNodeWithTag("level_finale_dialog").assertExists()
        compose.onNodeWithText("Кампания «Обычная» пройдена").assertIsDisplayed()
        compose.onNodeWithText("Звёзды: 52 из 52").assertExists()
        compose.onNodeWithText("Найдено: 241 слово").assertExists()
        compose.onNodeWithText("Использовано подсказок: 12").assertExists()
        compose.onNodeWithText("Достижений получено: 34").assertExists()
        compose.onNodeWithTag("game_achievement_card").assertDoesNotExist()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("level_finale_dialog").assertExists()
        fireworks.assertDoesNotExist()
        compose.onNodeWithTag("game_achievement_card").assertDoesNotExist()
        compose.onNodeWithText("Продолжить поиск слов").performScrollTo().assertIsDisplayed()
        assertTextFits()
        compose.onNodeWithText("Продолжить поиск слов").performClick()
        compose.onNodeWithTag("level_finale_dialog").assertDoesNotExist()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("level_finale_dialog").assertDoesNotExist()
        assertEquals(listOf(false), actions)
        compose.runOnIdle { state.value = state.value.copy(finaleSummary = summary) }
        compose.onNodeWithText("К карте уровней").performScrollTo().performClick()
        assertEquals(listOf(false, true), actions)
        compose.onNodeWithTag("level_finale_dialog").assertDoesNotExist()

        compose.mainClock.autoAdvance = false
        fun showNewFinale(scale: Float = 1f) {
            compose.runOnIdle {
                animationScale = scale
                fireworksPending = true
                state.value = state.value.copy(finaleSummary = summary)
            }
            compose.waitUntil(5_000) {
                compose.mainClock.advanceTimeByFrame()
                compose.runOnIdle { !fireworksPending }
            }
            compose.mainClock.advanceTimeByFrame()
        }
        fun closeFinale() {
            compose.onNodeWithText("Продолжить поиск слов").performClick()
            compose.mainClock.advanceTimeByFrame()
        }

        showNewFinale()
        fireworks.assertIsDisplayed()
        compose.onNodeWithTag("level_finale_dialog").assertDoesNotExist()
        compose.onNodeWithTag("game_submit").assertIsNotEnabled()
        compose.onNodeWithTag("game_hint_task_change").assertDoesNotExist()
        compose.onNodeWithTag("game_hint_task").assertHasNoClickAction()
        compose.onNodeWithTag("game_banner").assertDoesNotExist()
        compose.onNodeWithTag("game_achievement_card").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(1_600)
        compose.runOnIdle { state.value = state.value.copy(finaleAchievements = 35, achievementNotice = achievement) }
        compose.mainClock.advanceTimeBy(1_200)
        fireworks.assertIsDisplayed()
        compose.onNodeWithTag("level_finale_dialog").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(240)
        fireworks.assertDoesNotExist()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("level_finale_dialog").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Достижений получено: 35").assertExists()
        compose.runOnIdle { assertEquals(1, fireworksStarts) }
        compose.runOnIdle { savingDismissal = true }
        closeFinale()
        compose.onNodeWithTag("level_finale_dialog").assertExists()
        fireworks.assertDoesNotExist()
        compose.runOnIdle {
            savingDismissal = false
            state.value = state.value.copy(finaleSummary = null, finaleClosing = false)
        }
        compose.mainClock.advanceTimeByFrame()

        showNewFinale()
        fireworks.assertExists()
        compose.mainClock.autoAdvance = true
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("level_finale_dialog").assertExists()
        fireworks.assertDoesNotExist()
        closeFinale()

        compose.mainClock.autoAdvance = false
        showNewFinale(scale = 0f)
        compose.onNodeWithTag("level_finale_dialog").assertExists()
        fireworks.assertDoesNotExist()
        compose.runOnIdle { assertFalse(fireworksPending) }
    }

    @Test fun stoppingWhileFireworksPlayKeepsFinaleWithoutReplayingAnimation() {
        val state = mutableStateOf(initial)
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry(this)
            override val lifecycle: Lifecycle get() = registry
        }
        var pending = true
        var starts = 0
        compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                WordsTheme {
                    GameScreen(state.value, {}, {}, {}, {}, onStartVictoryFireworks = {
                        starts++
                        pending.also { pending = false }
                    })
                }
            }
        }
        val fireworks = compose.onNodeWithTag("game_victory_fireworks", useUnmergedTree = true)
        val finale = compose.onNodeWithTag("level_finale_dialog")
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { state.value = state.value.copy(finaleSummary = CampaignSummary(1, 1, 1, 1, 1, 0, 0)) }
        compose.mainClock.advanceTimeBy(96)
        fireworks.assertIsDisplayed()
        finale.assertDoesNotExist()
        compose.runOnIdle { owner.registry.currentState = Lifecycle.State.CREATED }
        compose.mainClock.advanceTimeByFrame()
        fireworks.assertDoesNotExist()
        compose.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        compose.mainClock.autoAdvance = true
        finale.assertIsDisplayed()
        fireworks.assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, starts) }
    }

    @Test fun paidActionShowsBalanceAfterPurchase() {
        val state = pending.copy(hintCost = 1, hintRemaining = 4).withHintPanel()
        compose.setContent { WordsTheme { GameScreen(state, {}, {}, {}, {}) } }
        compose.onNodeWithTag("game_hint_remaining").performScrollTo().assertTextEquals("Запас: 4")
        compose.onNodeWithTag("game_hint_button").performScrollTo().assertIsEnabled()
            .assertTextContains("Открыть букву (−1)")
    }

    @Test fun hintTaskHeadingSelectedChoiceAndLockedExplanation() {
        val ladder = HintLadder(target = HintTarget("крот", "initial", TaskType.T2, 'к'))
        val hintState = HintState(ladder, preferredTaskId = "initial")
        val level = checkNotNull(pending.campaignLevel)
        val state = mutableStateOf(pending.copy(campaignLevel = level.copy(hints = hintState)))
        var selected: String? = "unchanged"
        compose.setContent {
            WordsTheme {
                GameScreen(state.value.withHintPanel(), {}, {}, {}, {}, onHintTask = { selected = it })
            }
        }
        val change = compose.onNodeWithTag("game_hint_task_change")
        change.performScrollTo().assertTextEquals("Задание: Слова на букву К")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Button))
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        assertEquals("Сменить задание для подсказки", change.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        compose.onNodeWithTag("game_hint_task", useUnmergedTree = true).assertHasNoClickAction()
        compose.onNodeWithTag("game_hint_task_dialog").assertDoesNotExist()
        change.performClick()
        compose.onNodeWithTag("game_hint_task_dialog").assertExists()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Сменить задание"))
        compose.onNodeWithTag("game_hint_task_option_initial").performScrollTo()
            .assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton))
            .assertContentDescriptionEquals("Подсказка для задания Слова на букву К")
        compose.onNodeWithTag("game_hint_task_option_auto").performScrollTo().assertIsNotSelected()
            .assertContentDescriptionEquals("Подсказка для задания, выбранного автоматически")
        compose.onNodeWithTag("game_hint_task_option_initial").performScrollTo().performClick()
        assertEquals("initial", selected)
        compose.onNodeWithTag("game_hint_task_dialog").assertDoesNotExist()
        change.performScrollTo().performClick()
        compose.onNodeWithTag("game_hint_task_option_auto").performScrollTo().performClick()
        assertNull(selected)
        compose.onNodeWithTag("game_hint_task_dialog").assertDoesNotExist()
        compose.runOnIdle {
            state.value = state.value.copy(campaignLevel = state.value.campaignLevel?.copy(
                hints = hintState.copy(ladder = ladder.copy(paidSteps = 1))))
        }
        change.assertDoesNotExist()
        compose.onNodeWithTag("game_hint_task").assertHasNoClickAction()
        compose.onNodeWithTag("game_hint_task_locked").assertTextEquals(
            "Задание фиксируется после покупки подсказки. Найдите слово, чтобы выбрать другое.")
        compose.onNodeWithTag("game_hint_task")
            .assertTextEquals("Задание: Слова на букву К")

        compose.runOnIdle {
            val foundGame = pendingGame.copy(found = listOf("крот"))
            state.value = pending.copy(game = foundGame, campaignLevel = CurrentCampaignLevel(
                level.level, foundGame, hints = hintState.copy(ladder = ladder.copy(paidSteps = 1))))
        }
        change.assertTextEquals("Задание: Авто")
        compose.onNodeWithTag("game_hint_task_locked").assertDoesNotExist()
        change.performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("game_hint_task_option_count").performScrollTo().assertIsEnabled()
        compose.onNodeWithTag("game_hint_task_option_auto").performScrollTo().assertIsEnabled().assertIsSelected()
    }

    @Test fun hintPurchaseUpdatesStockAndCampaignSwitchClearsTheChooser() {
        val level = checkNotNull(pending.campaignLevel)
        val state = mutableStateOf(pending.copy(hintCost = 1, hintRemaining = 5))
        compose.setContent {
            WordsTheme {
                GameScreen(state.value.withHintPanel(), {}, {}, {
                    state.value = state.value.copy(hintLoading = true)
                }, {})
            }
        }
        compose.onNodeWithTag("game_hint_title").performScrollTo().assertTextEquals("Подсказки")
        compose.onNodeWithTag("game_hint_remaining").assertTextEquals("Запас: 5")
        val change = compose.onNodeWithTag("game_hint_task_change")
        change.assertTextEquals("Задание: Авто")
        val button = compose.onNodeWithTag("game_hint_button")
        button.performScrollTo().assertTextEquals("Открыть букву (−1)")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Останется в запасе: 4"))
            .performClick()
        compose.onNodeWithTag("game_hint_loading").performScrollTo().assertTextEquals("Готовим подсказку…")
        button.assertIsNotEnabled()
        change.assertDoesNotExist()
        val target = HintTarget("крот", "count", TaskType.T1)
        val steps = listOf(
            HintStep(HintStage.FIRST_LETTER, "к___", revealedPositions = setOf(0)),
            HintStep(HintStage.PATTERN, "кр__", revealedPositions = setOf(0, 1)),
        )
        compose.runOnIdle {
            val ladder = HintLadder(target, steps, nextStepIndex = 1, letterLadderVersion = 1, paidSteps = 1)
            state.value = state.value.copy(hintLoading = false, hintRemaining = 4,
                campaignLevel = level.copy(hints = HintState(ladder = ladder)))
        }
        compose.onNodeWithTag("game_hint_remaining").performScrollTo().assertTextEquals("Запас: 4")
        compose.onNodeWithTag("game_hint_task").assertTextEquals("Задание: Слова от 4 букв").assertHasNoClickAction()
        compose.onNodeWithTag("game_hint_caption").assertTextEquals("Слово из 4 букв · открыто 1")
        compose.onNodeWithTag("game_hint_pattern").assertContentDescriptionEquals("Слово из 4 букв. Открыто: 1-я К.")
        compose.runOnIdle { state.value = pending.copy(hintCost = 1, hintRemaining = 4) }
        change.performScrollTo().performClick()
        compose.onNodeWithTag("game_hint_task_dialog").assertIsDisplayed()
        compose.runOnIdle {
            state.value = pending.copy(hintCost = 1, hintRemaining = 3,
                campaignSlot = com.example.sostavslova.data.CampaignProgressSlot.SHORT)
        }
        compose.onNodeWithTag("game_hint_task_dialog").assertDoesNotExist()
        compose.onNodeWithTag("game_hint_remaining").performScrollTo().assertTextEquals("Запас: 3")
        change.assertTextEquals("Задание: Авто")
        compose.onNodeWithTag("game_hint_pattern").assertDoesNotExist()
    }

    @Test fun taskPickerAndAchievementsOpenAsSeparateDialogs() {
        val state = pending.copy(visibleAchievements = setOf(LevelAchievement.NO_HINTS)).withHintPanel()
        compose.setContent { WordsTheme { GameScreen(state, {}, {}, {}, {}) } }
        val achievements = compose.onNodeWithTag("game_achievements")
        val achievementDialog = compose.onNodeWithTag("level_achievements_dialog")
        val taskDialog = compose.onNodeWithTag("game_hint_task_dialog")
        achievements.performScrollTo().performClick()
        achievementDialog.assertIsDisplayed()
        taskDialog.assertDoesNotExist()
        compose.onNodeWithText("Закрыть").performClick()
        compose.onNodeWithTag("game_hint_task_change").performScrollTo().performTouchInput { click() }
        taskDialog.assertIsDisplayed()
        achievementDialog.assertDoesNotExist()
        compose.onNodeWithTag("game_hint_task_option_auto").performScrollTo().performClick()
        taskDialog.assertDoesNotExist()
        achievements.performScrollTo().performClick()
        achievementDialog.assertIsDisplayed()
    }

    @Test fun hintTargetWithoutTaskUsesAutoHeadingAndKeepsTheChooser() {
        val level = checkNotNull(pending.campaignLevel)
        val state = pending.copy(campaignLevel = level.copy(hints = HintState(
            HintLadder(target = HintTarget("чемпион")))))
        compose.setContent { WordsTheme { GameScreen(state.withHintPanel(), {}, {}, {}, {}) } }
        compose.onNodeWithTag("game_hint").performScrollTo()
        compose.onNodeWithTag("game_hint_task_change").performScrollTo()
            .assertTextEquals("Задание: Авто").performClick()
        compose.onNodeWithTag("game_hint_task_option_auto").assertIsSelected()
    }

    @Test fun levelWithOnlyOneTaskHasNoHintTaskChoice() {
        val task = CampaignTask.T1("only", 3)
        val level = CampaignLevel(1, "чемпионство", 1, 1, listOf(task))
        val game = GameState("чемпионство", listOf("чемпион"), emptyList())
        val state = GameUiState(loading = false, game = game,
            campaignLevel = CurrentCampaignLevel(level, game), totalLevels = 15,
            statistics = game.statistics())
        compose.setContent { WordsTheme { GameScreen(state.withHintPanel(), {}, {}, {}, {}) } }
        compose.onNodeWithTag("game_hint").performScrollTo()
        compose.onNodeWithTag("game_hint_task").assertTextEquals("Задание: Авто")
        compose.onNodeWithTag("game_hint_task_change").assertDoesNotExist()
        compose.onNodeWithTag("game_hint_task_dialog").assertDoesNotExist()
    }

    @Test fun levelWithoutEligibleTasksHasNoHintTaskChoice() {
        val found = pendingGame.copy(found = pendingGame.allWords)
        val state = pending.copy(game = found,
            campaignLevel = checkNotNull(pending.campaignLevel).copy(game = found))
        compose.setContent { WordsTheme { GameScreen(state.withHintPanel(), {}, {}, {}, {}) } }
        compose.onNodeWithTag("game_hint").performScrollTo()
        compose.onNodeWithTag("game_hint_task_change").assertDoesNotExist()
    }

    @Test fun hintTaskChoicesWrapAt320To411DpAndBothFontScales() {
        val cases = listOf(320, 360, 411).flatMap { width -> listOf(1f, 2f).map { width to it } }
        val level = checkNotNull(pending.campaignLevel)
        val layoutState = pending.copy(campaignLevel = level.copy(hints = HintState(
            HintLadder(target = HintTarget("крот", "initial", TaskType.T2, 'к')),
            preferredTaskId = "initial")))
        val current = mutableStateOf(cases.first())
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, current.value.second)) {
                WordsTheme {
                    Box(Modifier.width(current.value.first.dp).background(Color.White)) {
                        GameScreen(layoutState.withHintPanel(), {}, {}, {}, {})
                    }
                }
            }
        }
        for (case in cases) {
            compose.runOnIdle { current.value = case }
            compose.waitForIdle()
            val change = compose.onNodeWithTag("game_hint_task_change").performScrollTo()
            val context = "${case.first}dp, fontScale=${case.second}"
            assertTrue("$context: прокрутка внутри панели",
                compose.onAllNodes(hasScrollAction() and hasAnyAncestor(hasTestTag("game_hint")),
                    useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
            compose.onNodeWithTag("game_hint_caption").assertDoesNotExist()
            for (tag in listOf("game_hint_title", "game_hint_remaining", "game_hint_task_change")) {
                val element = compose.onNodeWithTag(tag).performScrollTo()
                val bounds = element.fetchSemanticsNode().boundsInRoot
                val well = compose.onNodeWithTag("game_hint").fetchSemanticsNode().boundsInRoot
                assertTrue("$context: $tag выходит слева", bounds.left >= well.left - 1f)
                assertTrue("$context: $tag выходит справа", bounds.right <= well.right + 1f)
            }
            for (node in compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("game_hint")),
                useUnmergedTree = true).fetchSemanticsNodes()) {
                val minimum = 48f * compose.density.density - 1f
                assertTrue("$context: малая цель ${node.size}",
                    node.size.width >= minimum && node.size.height >= minimum)
            }
            assertTextFits()
            change.performScrollTo().performClick()
            for (id in listOf("auto", "count", "initial", "long", "riddles", "ending", "theme", "contains")) {
                val option = compose.onNodeWithTag("game_hint_task_option_$id").performScrollTo()
                val node = option.fetchSemanticsNode()
                val bounds = node.boundsInRoot
                val dialog = compose.onNodeWithTag("game_hint_task_dialog").fetchSemanticsNode().boundsInRoot
                assertTrue("$context: $id выходит слева", bounds.left >= dialog.left - 1f)
                assertTrue("$context: $id выходит справа", bounds.right <= dialog.right + 1f)
                val minimum = 48f * compose.density.density - 1f
                assertTrue("$context: малая цель $id", node.size.width >= minimum && node.size.height >= minimum)
                assertTextFits()
            }
            compose.onNodeWithTag("game_hint_task_option_auto").performScrollTo().performClick()
            compose.onNodeWithTag("game_hint_task_dialog").assertDoesNotExist()
        }
    }

    private fun flatten(node: androidx.compose.ui.semantics.SemanticsNode): List<androidx.compose.ui.semantics.SemanticsNode> =
        listOf(node) + node.children.flatMap(::flatten)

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
    }

    @Test fun t1AndT2ExplanationsUseConfiguredCountMinLength() {
        val state = pending.copy(
            countMinLength = 5,
            explanations = listOf(TaskType.T1, TaskType.T2),
        )
        compose.setContent { WordsTheme { GameScreen(state.withHintPanel(), {}, {}, {}, {}) } }
        compose.onNodeWithText("Набирайте слова от 5 букв. За каждое выполненное задание даётся звезда.")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("В задании «на букву» учитываются слова от 5 букв с заданной первой буквой.")
            .performScrollTo().assertIsDisplayed()
        assertTextFits()
    }

}
