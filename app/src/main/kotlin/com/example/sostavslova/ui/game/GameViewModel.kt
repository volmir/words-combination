package com.example.sostavslova.ui.game

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.sostavslova.R
import com.example.sostavslova.core.Campaign
import com.example.sostavslova.core.CampaignIdentity
import com.example.sostavslova.core.LevelCompleteSummary
import com.example.sostavslova.core.rewardAnimation
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.core.AchievementRules
import com.example.sostavslova.core.CampaignSummary
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.CampaignLevelProgress
import com.example.sostavslova.core.TaskRules
import com.example.sostavslova.core.TaskProgress
import com.example.sostavslova.core.TaskType
import com.example.sostavslova.core.HintStep
import com.example.sostavslova.core.HintPanelModel
import com.example.sostavslova.core.HintRules
import com.example.sostavslova.core.HintStatus
import com.example.sostavslova.core.CurrentCampaignLevel
import com.example.sostavslova.core.CampaignRules
import com.example.sostavslova.data.LevelRouteRules
import com.example.sostavslova.core.Alphabet
import com.example.sostavslova.core.LetterOrder
import com.example.sostavslova.core.TileUsage
import com.example.sostavslova.data.InputMode
import com.example.sostavslova.data.CampaignProgressSnapshot
import com.example.sostavslova.data.CampaignProgressSlot
import com.example.sostavslova.core.AnswerResult
import com.example.sostavslova.core.Submission
import com.example.sostavslova.core.GameState
import com.example.sostavslova.core.HistoricalLevelResult
import com.example.sostavslova.core.Statistics
import com.example.sostavslova.data.RiddlesRepository
import com.example.sostavslova.data.LevelsRepository
import com.example.sostavslova.data.CampaignVictory
import com.example.sostavslova.data.ProgressRepository
import com.example.sostavslova.data.WordRepository
import com.example.sostavslova.ui.CampaignScreenContext
import com.example.sostavslova.ui.components.AlertType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random
import kotlin.time.TimeSource

data class GameMessage(@param:StringRes val text: Int, val word: String? = null,
    val missingLetter: com.example.sostavslova.core.MissingLetter? = null,
    val type: AlertType = AlertType.Info,
    @param:PluralsRes val pluralText: Int? = null,
    val count: Int = 0,
    val additionalLines: List<GameMessage> = emptyList(),
    val animateReward: Boolean = false)

/** Баннер звёзд и открытия уровня сохраняет прежнюю анимацию. */
internal fun awardMessage(stars: Int, openedNextLevel: Boolean): GameMessage? {
    val lines = buildList {
        if (stars > 0) add(GameMessage(R.string.star_received, type = AlertType.Success,
            pluralText = R.plurals.stars_received, count = stars))
        if (openedNextLevel) add(GameMessage(R.string.game_next_opened, type = AlertType.Success))
    }
    return lines.firstOrNull()?.copy(additionalLines = lines.drop(1),
        animateReward = rewardAnimation(stars, openedNextLevel, emptyList()))
}

data class AchievementNotice(
    val id: Long,
    val achievements: Set<LevelAchievement>,
    val admissibleWordCount: Int,
)

/** Единый снимок достижений текущего уровня, посчитанный вне UI-потока. */
private data class SessionComputation(
    val stats: Statistics,
    val tasks: List<TaskProgress>,
    val nextShareGoal: AchievementRules.ShareGoal?,
    val earnedAchievements: Set<LevelAchievement>,
    val visibleAchievements: Set<LevelAchievement>,
    val admissibleWordCount: Int,
    val campaignIdentity: String?,
)

private const val ACHIEVEMENT_DISPLAY_MILLIS = 5_000L

/** Формулировка отказа сохраняет различие точного словаря и вероятного совпадения. */
internal fun submissionMessage(submission: Submission, answer: String, threeLetterCampaignAnswer: Boolean = false): GameMessage? {
    return when (submission.result) {
        AnswerResult.CORRECT -> GameMessage(when {
            !TaskRules.acceptsWordLength(answer.length) -> R.string.correct_found_only_answer
            threeLetterCampaignAnswer -> R.string.correct_three_letter_answer
            else -> R.string.correct_answer
        }, type = AlertType.Success)
        AnswerResult.ALREADY_FOUND -> GameMessage(R.string.answer_already_found, answer)
        AnswerResult.NOT_FOUND -> GameMessage(R.string.answer_unknown, answer, type = AlertType.Danger)
        AnswerResult.NOT_COUNTED -> GameMessage(R.string.answer_not_counted, answer, type = AlertType.Danger)
        AnswerResult.LETTERS_MISSING -> {
            val missing = submission.missingLetter
            if (missing == null) GameMessage(R.string.answer_letters_missing_error, type = AlertType.Danger)
            else GameMessage(if (submission.probabilistic) R.string.answer_letters_missing_probable
                else R.string.answer_letters_missing, answer, missing, AlertType.Danger)
        }
        AnswerResult.TOO_SHORT -> GameMessage(R.string.word_too_short, type = AlertType.Danger)
        AnswerResult.SAME_AS_SOURCE -> GameMessage(R.string.answer_same_as_source)
        AnswerResult.EMPTY -> null
    }
}

/** Поле очищают только зачёт и повтор уже найденного; любой отказ сохраняет набранный текст. */
internal fun submissionClearsInput(result: AnswerResult): Boolean = when (result) {
    AnswerResult.CORRECT, AnswerResult.ALREADY_FOUND -> true
    AnswerResult.NOT_FOUND, AnswerResult.LETTERS_MISSING, AnswerResult.NOT_COUNTED,
    AnswerResult.SAME_AS_SOURCE, AnswerResult.EMPTY, AnswerResult.TOO_SHORT -> false
}

// Только безопасный текст и открытая часть слова; полного ответа в UI-модели загадки нет.
data class RiddleUiState(val text: String, val solved: Boolean = false)

data class LevelComplete(val summary: LevelCompleteSummary)

data class GameUiState(
    val loading: Boolean = true,
    val loadError: Boolean = false,
    val game: GameState? = null,
    val campaignLevel: CurrentCampaignLevel? = null,
    val countMinLength: Int = 4,
    val totalLevels: Int = 0,
    val stageTitleKey: String? = null,
    val finaleSummary: CampaignSummary? = null,
    val finaleClosing: Boolean = false,
    val finaleAchievements: Int = 0,
    val migrationFinale: Boolean = false,
    val history: HistoricalLevelResult? = null,
    val levelComplete: LevelComplete? = null,
    val taskProgress: List<TaskProgress> = emptyList(),
    val riddles: Map<String, List<RiddleUiState>> = emptyMap(),
    val explanations: List<TaskType> = emptyList(),
    val statistics: Statistics = Statistics(emptyList()),
    val collapsedFoundLengths: Set<Int> = emptySet(),
    val input: String = "",
    val inputMode: InputMode = InputMode.TOUCH,
    val tileOrder: List<Int> = game?.word?.let(LetterOrder::natural).orEmpty(),
    val inputModeSaving: Boolean = false,
    val busy: Boolean = false,
    val message: GameMessage? = null,
    val achievementNotice: AchievementNotice? = null,
    val earnedAchievements: Set<LevelAchievement> = emptySet(),
    val visibleAchievements: Set<LevelAchievement> = emptySet(),
    val admissibleWordCount: Int = 0,
    val campaignIdentity: String? = null,
    val campaignSlot: CampaignProgressSlot = CampaignProgressSlot.NORMAL,
    val nextShareGoal: AchievementRules.ShareGoal? = null,
    val campaignHint: HintStep? = null,
    val campaignHints: List<HintStep> = emptyList(),
    val hintCost: Int? = null,
    val hintRemaining: Int = 0,
    val hintLoading: Boolean = false,
    val hintPanel: HintPanelModel? = null,
    val returnLevels: Boolean = false,
    val nextLevelNumber: Int? = null,
    val navigatingNext: Boolean = false,
    val nextLevelNavigation: Int? = null,
    @param:StringRes val levelsMessage: Int = 0,
) {
    val canPlay: Boolean get() = game != null && !loading && !loadError && !busy && !hintLoading && !returnLevels && !navigatingNext && finaleSummary == null && levelComplete == null
}

class GameViewModel internal constructor(
    savedState: SavedStateHandle,
    private val context: CampaignScreenContext,
    private val riddles: RiddlesRepository,
    private val computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val shuffleSeed: () -> Long = { Random.nextLong() },
    private val achievementClock: TimeSource = TimeSource.Monotonic,
) : ViewModel() {
    constructor(
        savedState: SavedStateHandle,
        words: WordRepository,
        levels: LevelsRepository,
        progress: ProgressRepository,
        riddles: RiddlesRepository,
        computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
        shuffleSeed: () -> Long = { Random.nextLong() },
        achievementClock: TimeSource = TimeSource.Monotonic,
    ) : this(savedState, CampaignScreenContext(progress, words, levels::getCampaign), riddles,
        computationDispatcher, shuffleSeed, achievementClock)

    private val progress = context.progress
    private val words = context.words
    private val slot = context.slot
    private val mutableState = MutableStateFlow(GameUiState())
    val uiState = mutableState.asStateFlow()
    // Одноразовые уведомления не выводятся из isFinished при каждой перерисовке.
    private val notices = Channel<GameMessage>(Channel.UNLIMITED)
    val events = notices.receiveAsFlow()
    // Маршрут уже проверен навигацией, номер и слот остаются неизменными.
    private val levelNumber = savedState.get<String>("index")?.toIntOrNull()
    private var sessionJob: Job? = null
    private var observation: Job? = null
    private var hintJob: Job? = null
    private var foundWordsWrite: Job? = null
    private var screenVisit = 0L
    private var victoryFireworksPending = false

    private var campaign: Campaign? = null
    // NavBackStackEntry сохраняет ViewModel при повороте. Очередь не пишется в снимок процесса.
    private val achievementQueue = ArrayDeque<AchievementNotice>()
    private var nextAchievementId = 0L
    private var achievementSession = 0L
    private var achievementRemaining = ACHIEVEMENT_DISPLAY_MILLIS

    suspend fun showAchievement(id: Long) {
        if (!context.isCurrent || achievementQueue.firstOrNull()?.id != id) return
        val started = achievementClock.markNow()
        try {
            delay(achievementRemaining)
            dismissAchievement(id)
        } finally {
            if (achievementQueue.firstOrNull()?.id == id) {
                achievementRemaining = (achievementRemaining - started.elapsedNow().inWholeMilliseconds)
                    .coerceAtLeast(0)
            }
        }
    }

    fun dismissAchievement(id: Long) {
        if (achievementQueue.firstOrNull()?.id != id) return
        achievementQueue.removeFirst()
        achievementRemaining = ACHIEVEMENT_DISPLAY_MILLIS
        mutableState.update { it.copy(achievementNotice = achievementQueue.firstOrNull()) }
    }

    fun onLeaveAchievementSession() {
        achievementSession++
        achievementQueue.clear()
        mutableState.update { it.copy(achievementNotice = null) }
    }

    init { onGameOpened() }

    fun onRetry() { if (uiState.value.loadError) onGameOpened() }

    fun onGameOpened() {
        if (!context.acceptsActions || sessionJob?.isActive == true || observation?.isActive == true ||
            uiState.value.returnLevels ||
            (uiState.value.game != null && !uiState.value.loadError)) return
        mutableState.update { it.copy(loading = true, loadError = false) }
        sessionJob = context.start(viewModelScope) {
            try {
                context.pendingFoundGroupWrite?.join()
                val number = levelNumber
                val loadedCampaign = requireNotNull(context.loadCampaign()) { "Campaign asset is required" }
                if (!LevelRouteRules.exists(number, loadedCampaign)) {
                    leave(R.string.level_invalid)
                    return@start
                }
                val index = words.requireIndex()
                val saved = progress.migrateCampaign(loadedCampaign, index, slot)
                if (!LevelRouteRules.isUnlocked(number, loadedCampaign, saved)) {
                    leave(R.string.level_closed)
                    return@start
                }
                campaign = loadedCampaign
                val current = withContext(computationDispatcher) {
                    CampaignRules.openLevel(loadedCampaign, saved, requireNotNull(number), index)
                }
                if (current == null) {
                    leave(R.string.level_closed)
                    return@start
                }
                val game = current.game
                if (game.hasNoWords) {
                    leave(R.string.no_combinations)
                    return@start
                }
                progress.visitCampaignLevel(loadedCampaign, requireNotNull(number), slot)
                // Поясняем тип ровно при его первом фактическом появлении в кампании.
                // Ротация внутри этапа не должна показывать урок раньше нужного уровня.
                val introduced = current.level.tasks.map { it.type }.distinct().filter { type ->
                    loadedCampaign.levels.none { earlier ->
                        earlier.number < current.level.number && earlier.tasks.any { task -> task.type == type }
                    }
                }
                val explanations = introduced.filter { progress.markCampaignExplanationSeen(it, slot) }
                val riddles = loadRiddles(current)
                val inputMode = progress.observeInputMode().first()
                mutableState.update { it.copy(totalLevels = loadedCampaign.levels.size,
                    riddles = riddles, explanations = explanations, inputMode = inputMode) }
                currentCoroutineContext().ensureActive()
                observeGame(loadedCampaign, current)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(loading = false, loadError = true) }
            }
        }
    }

    private fun observeGame(loadedCampaign: Campaign, current: CurrentCampaignLevel) {
        val game = current.game
        // Поток — единственный источник игрового снимка. Результат записи не
        // публикуется отдельно: он мог уже уступить место более свежей транзакции.
        observation = viewModelScope.launch {
            try {
                var previous: CampaignProgressSnapshot? = null
                progress.observeCampaignSnapshot(loadedCampaign, slot, game.word).collect { committed ->
                    val (savedCampaign, revision, collapsedFoundLengths) = committed
                    val last = previous
                    previous = committed
                    if (last != null && last.progress == savedCampaign && last.revision == revision) {
                        mutableState.update { it.copy(collapsedFoundLengths = collapsedFoundLengths) }
                        return@collect
                    }
                    val snapshot = savedCampaign.levels[game.word] ?: CampaignLevelProgress()
                    val restored = withContext(computationDispatcher) {
                        current.copy(game = game.restoreFound(snapshot.found.map(Alphabet::normalize)),
                            completedTaskIds = snapshot.completedTaskIds.intersect(current.level.tasks.map { it.id }.toSet()),
                            hints = snapshot.hints).let { HintRules.restore(it) }
                    }
                    publishSession(restored.game, restored,
                        earnedAchievements = snapshot.achievements,
                        collapsedFoundLengths = collapsedFoundLengths,
                        history = revision?.history?.levels?.get(game.word),
                        migrationFinale = CampaignVictory.migration(loadedCampaign, savedCampaign, revision),
                        nextLevelNumber = (current.level.number + 1).takeIf {
                            LevelRouteRules.isUnlocked(it, loadedCampaign, savedCampaign)
                        })
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(loading = false, loadError = true) }
            }
        }
    }

    private suspend fun publishSession(game: GameState, current: CurrentCampaignLevel,
        earnedAchievements: Set<LevelAchievement>,
        collapsedFoundLengths: Set<Int>,
        history: HistoricalLevelResult?,
        migrationFinale: CampaignVictory?,
        nextLevelNumber: Int? = null) {
        val (shownHints, panel) = withContext(computationDispatcher) {
            val shown = current.takeIf { HintRules.currentStep(it) != null }?.hints?.ladder?.shown.orEmpty()
            val countMinLength = campaign?.countMinLength ?: 4
            shown to HintPanelModel.of(current, HintRules.nextCost(current, countMinLength),
                HintRules.budget(current).remaining, countMinLength)
        }
        val computed = withContext(computationDispatcher) {
            val availability = AchievementRules.levelAvailability(game)
            SessionComputation(
                stats = game.statistics(),
                tasks = TaskRules.evaluate(current, campaign?.countMinLength ?: 4).progress,
                nextShareGoal = AchievementRules.nextShareGoal(game, earnedAchievements),
                earnedAchievements = AchievementRules.active(earnedAchievements),
                visibleAchievements = AchievementRules.visible(availability.achievements, earnedAchievements),
                admissibleWordCount = availability.admissibleWordCount,
                campaignIdentity = campaign?.let(CampaignIdentity::of),
            )
        }
        val solved = current.level.tasks.filterIsInstance<CampaignTask.T4>().associate { task ->
            task.id to task.targets.map { it in game.found }
        }
        currentCoroutineContext().ensureActive()
        mutableState.update { it.copy(loading = false, loadError = false, game = game,
            history = history,
            finaleSummary = migrationFinale?.summary ?: it.finaleSummary.takeUnless { _ -> it.migrationFinale },
            finaleAchievements = migrationFinale?.earnedAchievements ?: it.finaleAchievements,
            migrationFinale = migrationFinale != null,
            tileOrder = if (it.game?.word == game.word) it.tileOrder else LetterOrder.natural(game.word),
            nextLevelNumber = nextLevelNumber,
            stageTitleKey = campaign?.stages?.find { it.number == current.level.stage }?.titleKey,
            campaignLevel = current, campaignHint = shownHints.lastOrNull(), campaignHints = shownHints,
            countMinLength = campaign?.countMinLength ?: 4,
            hintCost = panel.cost, hintRemaining = panel.remaining, hintPanel = panel,
            statistics = computed.stats, collapsedFoundLengths = collapsedFoundLengths,
            taskProgress = computed.tasks, nextShareGoal = computed.nextShareGoal,
            earnedAchievements = computed.earnedAchievements,
            visibleAchievements = computed.visibleAchievements,
            admissibleWordCount = computed.admissibleWordCount,
            campaignIdentity = computed.campaignIdentity,
            campaignSlot = slot,
            riddles = it.riddles.mapValues { (id, items) -> items.mapIndexed { index, riddle ->
                riddle.copy(solved = solved[id]?.getOrNull(index) == true)
            } }) }
    }

    // События экрана и черновик не переносятся при повторном входе.
    fun onScreenClosed() {
        screenVisit++
        victoryFireworksPending = false
        mutableState.update { it.copy(input = "", finaleSummary = null) }
    }

    internal fun takeVictoryFireworks(): Boolean {
        val pending = victoryFireworksPending && context.acceptsActions
        victoryFireworksPending = false
        return pending
    }

    fun onCloseLevelComplete(openNext: Boolean) {
        val event = uiState.value.levelComplete ?: return
        if (uiState.value.busy || !context.acceptsActions) return
        mutableState.update { it.copy(levelComplete = null) }
        if (openNext && event.summary.hasNextLevel) onNextLevel()
    }

    fun onNextLevel() {
        val before = uiState.value
        val target = before.nextLevelNumber ?: return
        if (!before.canPlay || !context.acceptsActions) return
        // Захватываем переход синхронно: повторное нажатие не создаёт второй маршрут.
        mutableState.update { it.copy(navigatingNext = true) }
        viewModelScope.launch {
            try {
                // Не регистрируем сам барьер через trackOperation: иначе он ждал бы себя.
                progress.awaitSaved()
                val activeCampaign = requireNotNull(campaign)
                val saved = progress.observeCampaignProgress(slot).first()
                if (LevelRouteRules.isUnlocked(target, activeCampaign, saved)) {
                    onLeaveAchievementSession()
                    mutableState.update { it.copy(input = "", nextLevelNavigation = target) }
                } else mutableState.update { it.copy(navigatingNext = false, nextLevelNumber = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(navigatingNext = false,
                    message = GameMessage(R.string.game_save_error, type = AlertType.Danger)) }
            }
        }
    }

    fun onInputChanged(raw: String) {
        if (!context.acceptsActions || uiState.value.finaleSummary != null) return
        // Правильный ответ не длиннее исходника (≤ MAX_WORD_LENGTH), поэтому
        // произвольный ввод не обрезаем: скрытая потеря последних символов недопустима.
        mutableState.update { it.copy(input = raw, message = null) }
    }

    fun onTileTap(char: Char) {
        if (!context.acceptsActions) return
        mutableState.update { state ->
            val game = state.game
            if (!state.canPlay || game == null) return@update state
            val used = TileUsage.usedMask(game.word, state.tileOrder, state.input)
            val letter = Alphabet.normalize(char.toString())
            val available = state.tileOrder.indices.any { position ->
                !used[position] && Alphabet.normalize(game.word[state.tileOrder[position]].toString()) == letter
            }
            if (available) state.copy(input = state.input + char, message = null) else state
        }
    }

    fun onBackspace() {
        if (uiState.value.canPlay) onInputChanged(uiState.value.input.dropLast(1))
    }

    fun onClearInput() {
        if (uiState.value.canPlay) onInputChanged("")
    }

    fun onShuffle() {
        val before = uiState.value
        val word = before.game?.word ?: return
        if (!before.canPlay || !context.acceptsActions) return
        val order = LetterOrder.shuffled(word, shuffleSeed(), before.tileOrder)
        mutableState.update { it.copy(tileOrder = order) }
    }

    fun onToggleInputMode() {
        val before = uiState.value
        if (!before.canPlay || before.inputModeSaving || !context.acceptsActions) return
        val mode = if (before.inputMode == InputMode.TOUCH) InputMode.KEYBOARD else InputMode.TOUCH
        mutableState.update { it.copy(inputModeSaving = true) }
        val job = context.start(viewModelScope) {
            try {
                progress.setInputMode(mode)
                mutableState.update { it.copy(inputMode = mode) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(message = GameMessage(R.string.game_save_error, type = AlertType.Danger)) }
            } finally {
                mutableState.update { it.copy(inputModeSaving = false) }
            }
        }
        if (job == null) mutableState.update { it.copy(inputModeSaving = false) }
    }

    fun onToggleFoundGroup(length: Int) {
        val state = uiState.value
        val source = state.campaignLevel?.level?.word ?: return
        val campaignId = state.campaignIdentity ?: return
        if (!context.acceptsActions || state.loading || state.loadError || state.returnLevels ||
            state.navigatingNext || state.statistics.rows.none { it.length == length && it.found > 0 }) return

        val previous = foundWordsWrite
        val job = context.start(viewModelScope) {
            try {
                // Уже принятое нажатие переживает удаление BackStackEntry,
                // включая очередь быстрых нажатий перед выходом на карту.
                withContext(NonCancellable) {
                    previous?.join()
                    progress.toggleFoundGroup(slot, campaignId, source, length)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(message = GameMessage(R.string.game_save_error, type = AlertType.Danger)) }
            }
        }
        if (job != null) {
            foundWordsWrite = job
            context.pendingFoundGroupWrite = job
        }
    }

    fun onSubmit() {
        val before = uiState.value
        val game = before.game ?: return
        if (!before.canPlay || !context.acceptsActions) return
        val raw = before.input
        // Не отбрасываем посторонние символы молча: иначе проверяется не то
        // слово, которое набрал игрок.
        if (Alphabet.hasForeignCharacters(raw)) {
            mutableState.update { it.copy(message = GameMessage(R.string.answer_invalid_characters, type = AlertType.Danger)) }
            return
        }
        // Пустой ввод после нормализации получает отдельное сообщение.
        if (Alphabet.normalize(raw).isEmpty()) {
            mutableState.update { it.copy(message = GameMessage(R.string.answer_empty, type = AlertType.Danger)) }
            return
        }
        val noticeSession = achievementSession
        val visit = screenVisit
        val previous = foundWordsWrite
        mutableState.update { it.copy(busy = true) }
        val job = context.start(viewModelScope) {
            try {
                previous?.join()
                val activeCampaign = requireNotNull(campaign)
                val submitted = progress.submitCampaignAnswerWithTransitions(
                    activeCampaign, requireNotNull(before.campaignLevel).level.number, raw, words.requireIndex(),
                    slot = slot)
                val submission = Submission(submitted.submission.evaluation.state.game, submitted.submission.result,
                    submitted.submission.missingLetter, submitted.submission.probabilistic)
                if (submission.result == AnswerResult.EMPTY) {
                    mutableState.update { it.copy(message = GameMessage(R.string.answer_empty, type = AlertType.Danger)) }
                    return@start
                }
                val next = submission.state
                currentCoroutineContext().ensureActive()
                // Дождаться подтверждённого снимка перед следующим вводом.
                if (submission.result == AnswerResult.CORRECT) uiState.first { state ->
                    next.found.all { it in state.game?.found.orEmpty() }
                }
                val answer = Alphabet.normalize(raw)
                val message = submissionMessage(submission, answer,
                    threeLetterCampaignAnswer = answer.length == 3)
                // Отказ оставляет набранный текст: опечатку можно исправить без повторного ввода.
                if (uiState.value.input == raw && submissionClearsInput(submission.result)) {
                    mutableState.update { it.copy(input = "") }
                }
                val complete = withContext(computationDispatcher) {
                    LevelCompleteSummary.build(submitted.submission.evaluation.state,
                        submitted.levelProgress, activeCampaign.levels.size, submitted.levelPassedNow,
                        submitted.newAchievements.map { it.second }.toSet())
                }
                val victory = submitted.victory?.takeIf { visit == screenVisit && context.acceptsActions }
                val dialog = complete != null || victory != null
                if (dialog) onLeaveAchievementSession()
                if (!dialog && context.isCurrent && noticeSession == achievementSession && submission.result == AnswerResult.CORRECT &&
                    uiState.value.finaleSummary == null) {
                    val earned = AchievementRules.active(submitted.newAchievements
                        .filter { it.first == levelNumber }.map { it.second })
                    if (earned.isNotEmpty()) {
                        val count = withContext(computationDispatcher) {
                            AchievementRules.levelAvailability(next).admissibleWordCount
                        }
                        if (noticeSession == achievementSession && context.isCurrent) {
                            if (achievementQueue.isEmpty()) achievementRemaining = ACHIEVEMENT_DISPLAY_MILLIS
                            achievementQueue.addLast(AchievementNotice(nextAchievementId++, earned, count))
                        }
                    }
                }
                if (victory != null) victoryFireworksPending = true
                mutableState.update { it.copy(message = if (complete == null) message else null,
                    finaleSummary = victory?.summary, finaleAchievements = victory?.earnedAchievements ?: 0,
                    levelComplete = if (victory == null) complete?.let(::LevelComplete) else null,
                    achievementNotice = achievementQueue.firstOrNull()) }
                if (complete == null) awardMessage(
                    stars = submitted.submission.evaluation.newlyCompletedTaskIds.size,
                    openedNextLevel = submitted.openedNextLevel,
                )?.let { notices.send(it) }
                if (!game.isFinished && next.isFinished) notices.send(GameMessage(R.string.all_words_found, type = AlertType.Success))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(message = GameMessage(R.string.game_save_error, type = AlertType.Danger)) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
        if (job == null) mutableState.update { it.copy(busy = false) }
        else foundWordsWrite = job
    }

    fun onHint() {
        val state = uiState.value
        if (!state.canPlay || hintJob?.isActive == true || !context.acceptsActions) return
        val current = state.campaignLevel ?: return
        val activeCampaign = campaign ?: return
        mutableState.update { it.copy(hintLoading = true) }
        hintJob = context.start(viewModelScope) {
            try {
                val result = progress.requestCampaignHint(activeCampaign, current.level.number,
                    current.hints.shownSteps, words.requireIndex(), words.hintWordData(current.game.allWords), slot)
                currentCoroutineContext().ensureActive()
                if (result != null) {
                    uiState.first { (it.campaignLevel?.hints?.shownSteps ?: 0) >= result.state.hints.shownSteps }
                    mutableState.update { it.copy(message = when (result.status) {
                        HintStatus.BUDGET_EXHAUSTED -> GameMessage(R.string.hint_budget_exhausted)
                        HintStatus.NO_TARGET -> GameMessage(R.string.hint_all_found)
                        HintStatus.LADDER_COMPLETE -> GameMessage(R.string.hint_ladder_complete)
                        HintStatus.SHOWN -> null
                    }) }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                mutableState.update { it.copy(message = GameMessage(R.string.game_save_error, type = AlertType.Danger)) }
            } finally {
                mutableState.update { it.copy(hintLoading = false) }
            }
        }
        if (hintJob == null) mutableState.update { it.copy(hintLoading = false) }
    }

    fun onHintTask(taskId: String?) {
        val state = uiState.value
        if (!state.canPlay || hintJob?.isActive == true || state.hintPanel?.selectionLocked == true ||
            !context.acceptsActions) return
        val current = state.campaignLevel ?: return
        val activeCampaign = campaign ?: return
        mutableState.update { it.copy(hintLoading = true) }
        hintJob = context.start(viewModelScope) {
            try {
                val selected = progress.selectCampaignHintTask(activeCampaign, current.level.number,
                    taskId, words.requireIndex(), slot)
                currentCoroutineContext().ensureActive()
                uiState.first { it.campaignLevel?.hints?.preferredTaskId == selected.hints.preferredTaskId }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                mutableState.update { it.copy(message = GameMessage(R.string.game_save_error, type = AlertType.Danger)) }
            } finally {
                mutableState.update { it.copy(hintLoading = false) }
            }
        }
        if (hintJob == null) mutableState.update { it.copy(hintLoading = false) }
    }

    private suspend fun loadRiddles(current: CurrentCampaignLevel): Map<String, List<RiddleUiState>> =
        current.level.tasks.filterIsInstance<CampaignTask.T4>().associate { task ->
            task.id to task.targets.map { answer -> RiddleUiState(riddles.textFor(answer)) }
        }

    // Отмечаем закрытие в сохранении текущего слота.
    fun onCloseFinale(toLevels: Boolean) {
        if (uiState.value.finaleSummary == null || uiState.value.finaleClosing || !context.acceptsActions) return
        victoryFireworksPending = false
        mutableState.update { it.copy(finaleClosing = true) }
        val job = context.start(viewModelScope) {
            try {
                progress.consumeCampaignFinaleDialog(slot)
                mutableState.update { it.copy(finaleSummary = null) }
                if (toLevels) leave()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(message = GameMessage(R.string.game_save_error, type = AlertType.Danger)) }
            } finally {
                mutableState.update { it.copy(finaleClosing = false) }
            }
        }
        if (job == null) mutableState.update { it.copy(finaleClosing = false) }
    }

    fun onDismissExplanations() { mutableState.update { it.copy(explanations = emptyList()) } }

    private fun leave(@StringRes message: Int = 0) {
        onLeaveAchievementSession()
        mutableState.update { it.copy(loading = false, returnLevels = true, levelsMessage = message) }
    }
}
