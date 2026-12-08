package com.example.sostavslova.data

import androidx.annotation.StringRes
import com.example.sostavslova.R
import com.example.sostavslova.core.CampaignRules
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** У каждого входа в кампанию свой экземпляр, даже при A → B → A. */
class CampaignSession internal constructor(val context: CampaignContext, internal val navigationId: String)

internal data class StoredCampaignSelection(val key: String, val navigationId: String)

data class CampaignSelectionError(
    @get:StringRes val message: Int,
    val campaignKey: String?,
)

data class CampaignSelectionState(
    val session: CampaignSession? = null,
    val installed: List<CampaignDescriptor> = emptyList(),
    val busy: Boolean = true,
    val error: CampaignSelectionError? = null,
)

class CampaignSelectionCoordinator internal constructor(
    scope: CoroutineScope,
    private val loadCatalog: suspend () -> CampaignCatalog,
    private val loadContext: suspend (String) -> CampaignContext,
    private val progress: ProgressRepository,
) {
    internal constructor(scope: CoroutineScope, registry: CampaignRegistry, progress: ProgressRepository) :
        this(scope, registry::catalog, registry::context, progress)

    private sealed interface Request {
        data object Restore : Request
        data class Select(val key: String) : Request
    }

    private val lock = Any()
    internal val instanceId = UUID.randomUUID().toString()
    private val requests = Channel<Request>(Channel.UNLIMITED)
    private val mutableState = MutableStateFlow(CampaignSelectionState())
    val state = mutableState.asStateFlow()
    private var pending = 0
    private var failedRequest: Request? = null

    init {
        synchronized(lock) { enqueue(Request.Restore) }
        scope.launch(Dispatchers.Default) {
            for (request in requests) process(request)
        }.invokeOnCompletion { requests.close() }
    }

    fun select(key: String) = synchronized(lock) {
        val current = state.value
        if (current.busy || current.error != null || current.session?.context?.descriptor?.key != key) {
            enqueue(Request.Select(key))
        }
    }

    fun retry() {
        synchronized(lock) {
            if (!state.value.busy) failedRequest?.let(::enqueue)
        }
    }

    internal fun isCurrent(session: CampaignSession): Boolean = state.value.session === session

    internal fun acceptsActions(session: CampaignSession): Boolean =
        state.value.let { it.session === session && !it.busy }

    internal fun observeStars(session: CampaignSession, descriptor: CampaignDescriptor) = flow<Int?> {
        val context = if (descriptor == session.context.descriptor) session.context else loadContext(descriptor.key)
        emitAll(progress.observeCampaignProgress(context.progressSlot).map { saved ->
            context.campaign.levels.sumOf { CampaignRules.stars(it, saved) }
        })
    }.catch { emit(null) }.distinctUntilChanged().flowOn(Dispatchers.Default)

    /** Принятие и регистрация операции происходят под тем же замком, что и приём смены. */
    fun tryStartOperation(
        session: CampaignSession,
        scope: CoroutineScope,
        block: suspend CoroutineScope.() -> Unit,
    ): Job? = startOperation(session, scope, afterSaving = false) { block() }

    internal fun startAfterSaving(
        session: CampaignSession,
        scope: CoroutineScope,
        block: suspend (suspend () -> Unit) -> Unit,
    ): Job? = startOperation(session, scope, afterSaving = true) { barrier -> block(barrier) }

    private fun startOperation(
        session: CampaignSession,
        scope: CoroutineScope,
        afterSaving: Boolean,
        block: suspend CoroutineScope.(suspend () -> Unit) -> Unit,
    ): Job? {
        val job = synchronized(lock) {
            if (!acceptsActions(session)) return null
            val saveBarrier: suspend () -> Unit = if (afterSaving) progress.precedingSaveBarrier() else ({})
            scope.launch(start = CoroutineStart.LAZY) { block(saveBarrier) }.also(progress::trackOperation)
        }
        job.start()
        return job
    }

    private fun enqueue(request: Request) {
        if (requests.trySend(request).isSuccess) {
            pending++
            mutableState.value = state.value.copy(busy = true, error = null)
        }
    }

    private suspend fun process(request: Request) {
        var key = (request as? Request.Select)?.key
        var errorMessage = R.string.campaign_selection_load_error
        try {
            val catalog = loadCatalog()
            val installed = catalog.descriptors
            synchronized(lock) { mutableState.value = state.value.copy(installed = installed) }
            val restored = if (request == Request.Restore) {
                progress.observeCampaignSelection(catalog.defaultKey).first()
            } else null
            val target = when (request) {
                Request.Restore -> requireNotNull(restored).key
                is Request.Select -> request.key
            }
            key = target
            if (installed.none { it.key == target }) {
                val message = if (request == Request.Restore) R.string.campaign_selection_unknown_saved
                else R.string.campaign_selection_unavailable
                finish(request, error = CampaignSelectionError(message, target))
                return
            }
            if (state.value.session?.context?.descriptor?.key == target) {
                finish(request)
                return
            }
            if (request is Request.Select) {
                errorMessage = R.string.campaign_selection_save_error
                progress.awaitSaved()
            }
            errorMessage = R.string.campaign_selection_load_error
            val context = loadContext(target)
            progress.migrateCampaign(
                context.campaign, context.wordRepository.requireIndex(), context.progressSlot,
                rememberDefaultSelection = request == Request.Restore && target == catalog.defaultKey,
            )
            // После commit публикация не зависит от отмены вызывающей стороны.
            withContext(NonCancellable) {
                val selection = if (request is Request.Select) {
                    errorMessage = R.string.campaign_selection_save_error
                    progress.saveCampaignSelection(context.progressSlot)
                } else requireNotNull(restored)
                finish(request, CampaignSession(context, selection.navigationId))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            finish(request, error = CampaignSelectionError(errorMessage, key))
        }
    }

    private fun finish(request: Request, session: CampaignSession? = null, error: CampaignSelectionError? = null) {
        synchronized(lock) {
            pending--
            failedRequest = request.takeIf { error != null }
            mutableState.value = state.value.copy(
                session = session ?: state.value.session,
                busy = pending != 0,
                error = error,
            )
        }
    }
}
