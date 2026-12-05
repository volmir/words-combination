package com.example.sostavslova.data

import androidx.annotation.StringRes
import com.example.sostavslova.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** У каждого входа в кампанию свой экземпляр, даже при A → B → A. */
class CampaignSession internal constructor(val context: CampaignContext)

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
    private val registry: CampaignRegistry,
    private val progress: ProgressRepository,
) {
    private sealed interface Request {
        data object Restore : Request
        data class Select(val key: String) : Request
    }

    private val lock = Any()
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

    /** Принятие и регистрация операции происходят под тем же замком, что и приём смены. */
    fun tryStartOperation(
        session: CampaignSession,
        scope: CoroutineScope,
        block: suspend CoroutineScope.() -> Unit,
    ): Job? {
        val job = synchronized(lock) {
            val current = state.value
            if (current.busy || current.session !== session) return null
            scope.launch(start = CoroutineStart.LAZY, block = block).also(progress::trackOperation)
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
            val catalog = registry.catalog()
            synchronized(lock) { mutableState.value = state.value.copy(installed = catalog.descriptors) }
            val target = when (request) {
                Request.Restore -> progress.observeActiveCampaignKey().first()
                is Request.Select -> request.key
            }
            key = target
            if (catalog.descriptors.none { it.key == target }) {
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
            val context = registry.context(target)
            progress.migrateCampaign(context.campaign, context.wordRepository.requireIndex(), context.progressSlot)
            val session = CampaignSession(context)
            // После commit публикация не зависит от отмены вызывающей стороны.
            withContext(NonCancellable) {
                if (request is Request.Select) {
                    errorMessage = R.string.campaign_selection_save_error
                    progress.setActiveCampaignSlot(context.progressSlot)
                }
                finish(request, session)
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
