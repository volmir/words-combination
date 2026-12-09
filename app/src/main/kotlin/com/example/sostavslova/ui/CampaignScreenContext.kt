package com.example.sostavslova.ui

import com.example.sostavslova.R
import com.example.sostavslova.core.Campaign
import com.example.sostavslova.data.CampaignProgressSlot
import com.example.sostavslova.data.CampaignSelectionCoordinator
import com.example.sostavslova.data.CampaignSession
import com.example.sostavslova.data.ProgressRepository
import com.example.sostavslova.data.WordRepository
import com.example.sostavslova.ui.components.titleResource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class CampaignScreenContext private constructor(
    val progress: ProgressRepository,
    val words: WordRepository,
    val loadCampaign: suspend () -> Campaign?,
    private val selection: CampaignSelectionCoordinator?,
    private val session: CampaignSession?,
) {
    constructor(progress: ProgressRepository, selection: CampaignSelectionCoordinator, session: CampaignSession) :
        this(progress, session.context.wordRepository, { session.context.campaign }, selection, session)

    // Used by standalone ViewModel fixtures with their own repository and synthetic content.
    constructor(progress: ProgressRepository, words: WordRepository, loadCampaign: suspend () -> Campaign?) :
        this(progress, words, loadCampaign, null, null)

    val titleResource = session?.context?.descriptor?.titleResource() ?: R.string.campaign_normal15
    val slot = session?.context?.progressSlot ?: CampaignProgressSlot.NORMAL
    // Игровой маршрут может открыться снова до окончания записи с предыдущего экрана.
    var pendingFoundGroupWrite: Job? = null

    val isCurrent: Boolean get() = session == null || selection?.isCurrent(session) == true
    val acceptsActions: Boolean get() = session == null || selection?.acceptsActions(session) == true

    fun start(scope: CoroutineScope, block: suspend CoroutineScope.() -> Unit): Job? =
        if (session != null) requireNotNull(selection).tryStartOperation(session, scope, block)
        else scope.launch(start = CoroutineStart.LAZY, block = block).also {
            progress.trackOperation(it)
            it.start()
        }

    fun startAfterSaving(scope: CoroutineScope, block: suspend (suspend () -> Unit) -> Unit): Job? {
        if (session != null) return requireNotNull(selection).startAfterSaving(session, scope, block)
        val barrier = progress.precedingSaveBarrier()
        return start(scope) { block(barrier) }
    }
}
