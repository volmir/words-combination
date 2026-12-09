package com.example.sostavslova.ui.levels

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.sostavslova.R
import com.example.sostavslova.core.AchievementRules
import com.example.sostavslova.core.Campaign
import com.example.sostavslova.core.CampaignHistory
import com.example.sostavslova.core.CampaignRules
import com.example.sostavslova.core.CampaignSummary
import com.example.sostavslova.core.GameState
import com.example.sostavslova.core.HistoricalLevelResult
import com.example.sostavslova.core.LevelAchievement
import com.example.sostavslova.core.Stage
import com.example.sostavslova.core.WelcomeState
import com.example.sostavslova.data.LevelRouteRules
import com.example.sostavslova.data.CampaignVictory
import com.example.sostavslova.data.LevelsRepository
import com.example.sostavslova.data.ProgressRepository
import com.example.sostavslova.data.WordRepository
import com.example.sostavslova.ui.CampaignScreenContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LevelUiState(
    val index: Int, val word: String, val stars: Int, val unlocked: Boolean,
    val maxStars: Int = 3, val requiredStars: Int = 1,
    val recommended: Boolean = false, val crowned: Boolean = false,
    val achievements: Set<LevelAchievement> = emptySet(),
    val achievementsAvailable: Set<LevelAchievement> = emptySet(),
    val admissibleWordCount: Int? = null,
    val history: HistoricalLevelResult? = null,
)

data class LevelsUiState(
    val loading: Boolean = true,
    val summary: CampaignSummary? = null,
    val campaignStarted: Boolean = false,
    val stages: List<Stage> = emptyList(),
    val recommendedLevel: Int? = null,
    val finaleReached: Boolean = false,
    val lockedRequirement: Pair<Int, Int>? = null,
    val loadError: Boolean = false,
    val levels: List<LevelUiState> = emptyList(),
    val openLevel: Int? = null,
    @param:StringRes val message: Int = 0,
    /** Приветствие показывается один раз и только после появления настоящих карточек. */
    val showWelcome: Boolean = false,
    val welcomePresented: Boolean = false,
    val history: CampaignHistory? = null,
    val migrationFinale: CampaignVictory? = null,
    val finaleSaveFailed: Boolean = false,
) {
    val canSelect: Boolean get() = !loading && !loadError && openLevel == null && migrationFinale == null
}

class LevelsViewModel internal constructor(
    private val context: CampaignScreenContext,
) : ViewModel() {
    constructor(levels: LevelsRepository, progress: ProgressRepository, words: WordRepository) :
        this(CampaignScreenContext(progress, words, levels::getCampaign))

    private val progress = context.progress
    private val mutableState = MutableStateFlow(LevelsUiState())
    val uiState = mutableState.asStateFlow()
    private var loadJob: Job? = null
    private var observation: Job? = null
    private var welcomeResolved = false
    private var finaleSaveJob: Job? = null

    init { load() }

    fun load() {
        if (!context.acceptsActions || loadJob?.isActive == true || observation?.isActive == true) return
        mutableState.update { it.copy(loading = true, loadError = false) }
        loadJob = context.start(viewModelScope) {
            try {
                // Кампания обязательна: при отсутствии или повреждении показываем ошибку загрузки,
                // а не старый режим отдельных уровней.
                val campaign = requireNotNull(context.loadCampaign()) { "Campaign asset is required" }
                val index = context.words.requireIndex()
                progress.migrateCampaign(campaign, index, context.slot)
                // Один поиск на уровень при загрузке карты; обновления прогресса используют кэш.
                val availabilityByLevel = withContext(Dispatchers.Default) {
                    campaign.levels.associate { level ->
                        level.number to AchievementRules.levelAvailability(GameState.start(level.word, index))
                    }
                }
                val showWelcome = resolveWelcomeAfterReady()
                observeMap(campaign, availabilityByLevel, showWelcome = showWelcome)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutableState.update { it.copy(loading = false, loadError = true) } }
        }
    }

    private fun observeMap(
        campaign: Campaign,
        availabilityByLevel: Map<Int, AchievementRules.LevelAvailability>,
        showWelcome: Boolean,
    ) {
        observation = viewModelScope.launch {
            try {
                progress.observeCampaignSnapshot(campaign, context.slot).collect { (saved, revision) ->
                    val recommended = CampaignRules.continueLevel(campaign, saved).number
                    val items = campaign.levels.map { level ->
                        val earned = AchievementRules.active(saved.levels[level.word]?.achievements.orEmpty())
                        val availability = availabilityByLevel.getValue(level.number)
                        LevelUiState(level.number, level.word, CampaignRules.stars(level, saved),
                            LevelRouteRules.isUnlocked(level.number, campaign, saved), level.maxStars,
                            level.requiredStars, recommended == level.number,
                            saved.finaleReached && level.number == campaign.levels.last().number,
                            achievements = earned,
                            achievementsAvailable = AchievementRules.visible(
                                availability.achievements, earned),
                            admissibleWordCount = availability.admissibleWordCount,
                            history = revision?.history?.levels?.get(level.word))
                    }
                    mutableState.update { it.copy(loading = false, levels = items, stages = campaign.stages,
                        summary = CampaignRules.summary(campaign, saved), recommendedLevel = recommended,
                        campaignStarted = CampaignRules.summary(campaign, saved).let { summary ->
                            summary.foundWords > 0 || summary.stars > 0 || summary.shownHintSteps > 0
                        } || items.any { it.achievements.isNotEmpty() } ||
                            (revision?.history?.let { it.stars > 0 || it.finaleReached } == true),
                        finaleReached = saved.finaleReached,
                        history = revision?.history,
                        migrationFinale = CampaignVictory.migration(campaign, saved, revision),
                        showWelcome = it.showWelcome || (it.loading && showWelcome)) }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutableState.update { it.copy(loading = false, loadError = true) } }
        }
    }

    fun closeMigrationFinale() {
        if (uiState.value.migrationFinale == null || finaleSaveJob?.isActive == true) return
        finaleSaveJob = context.start(viewModelScope) {
            mutableState.update { it.copy(finaleSaveFailed = false) }
            try {
                progress.consumeCampaignFinaleDialog(context.slot)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(finaleSaveFailed = true) }
            }
        }
    }

    /**
     * Вызывается экраном после фактической композиции диалога, не по нажатию.
     * Ошибка записи не должна превращать уже загруженную карту в ошибку.
     */
    fun onWelcomeShown() {
        val state = mutableState.value
        if (!state.showWelcome || state.welcomePresented || state.loading || state.loadError ||
            state.levels.isEmpty()) return
        context.start(viewModelScope) {
            mutableState.update { it.copy(welcomePresented = true) }
            try {
                progress.markWelcomeDone()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Следующий запуск повторит показ, если DONE не успел сохраниться.
            }
        }
    }

    fun dismissWelcome() { mutableState.update { it.copy(showWelcome = false) } }

    private suspend fun resolveWelcomeAfterReady(): Boolean {
        if (welcomeResolved) return false
        welcomeResolved = true
        val resolved = try {
            progress.resolveWelcomeState()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            WelcomeState.UNKNOWN
        }
        return resolved == WelcomeState.SHOW
    }

    fun onSelectLevel(word: String) {
        val state = uiState.value
        if (!state.canSelect || !context.acceptsActions) return
        val item = state.levels.firstOrNull { it.word == word } ?: return
        // Переход не создаёт игру и ничего не сохраняет. Маршрут перепроверяет доступ.
        if (item.unlocked) mutableState.update { it.copy(openLevel = item.index, message = 0, lockedRequirement = null) }
        else {
            val previous = state.levels.firstOrNull { it.index == item.index - 1 } ?: return
            mutableState.update { it.copy(lockedRequirement = previous.index to previous.requiredStars) }
        }
    }

    fun dismissLockedRequirement() { mutableState.update { it.copy(lockedRequirement = null) } }

    fun onGameOpened() { mutableState.update { it.copy(openLevel = null) } }
}
