package com.example.sostavslova.data

import androidx.datastore.core.DataStore
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.BuildConfig
import com.example.sostavslova.R
import com.example.sostavslova.core.CampaignRules
import com.example.sostavslova.core.ProductionCampaignProfile
import com.example.sostavslova.core.TaskType
import com.example.sostavslova.data.CampaignProgressSlot.LONG
import com.example.sostavslova.data.CampaignProgressSlot.NORMAL
import com.example.sostavslova.data.CampaignProgressSlot.SHORT
import com.example.sostavslova.data.jsonstore.PreferenceDataStoreFactory
import com.example.sostavslova.data.jsonstore.Preferences
import com.example.sostavslova.data.jsonstore.PreferencesSerializer
import com.example.sostavslova.data.jsonstore.edit
import com.example.sostavslova.data.jsonstore.stringPreferencesKey
import com.example.sostavslova.di.AppContainer
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CampaignSelectionCoordinatorTest {
    @get:Rule val temporary = TemporaryFolder()
    private val selectionKey = stringPreferencesKey("activeCampaignKeyV1")
    private val currentCatalogOrder = listOf("short10", "normal15", "long20", "themes10", "trials9")

    @Test fun rapidRequestsWaitForOldOperationAndPublishOnlyAfterDurableSelection() = runTest {
        val file = progressFile()
        withStore(file) { scope, store ->
            val savedShort = CompletableDeferred<Unit>()
            val releaseShort = CompletableDeferred<Unit>()
            val savingLong = CompletableDeferred<Unit>()
            val releaseLong = CompletableDeferred<Unit>()
            val committedSelections = mutableListOf<String>()
            val delayedStore = SelectionStore(
                store,
                beforeSelection = { key ->
                    if (key == LONG.campaignKey) {
                        savingLong.complete(Unit)
                        releaseLong.await()
                    }
                },
                afterSelection = { key ->
                    committedSelections += key
                    if (key == SHORT.campaignKey) {
                        savedShort.complete(Unit)
                        releaseShort.await()
                    }
                },
            )
            val progress = ProgressRepository(delayedStore)
            val coordinator = restoreExistingNormal(scope, progress)
            val original = requireNotNull(coordinator.idle().session)
            assertEquals(NORMAL.campaignKey, original.navigationId)
            val releaseOldOperation = CompletableDeferred<Unit>()
            assertEquals(NORMAL, original.context.progressSlot)
            assertNull(store.data.first()[selectionKey])
            assertEquals(currentCatalogOrder, coordinator.state.value.installed.map { it.key })
            checkNotNull(coordinator.tryStartOperation(original, scope) {
                releaseOldOperation.await()
                progress.markCampaignExplanationSeen(TaskType.T1, original.context.progressSlot)
            })

            coordinator.select(SHORT.campaignKey)
            coordinator.select(LONG.campaignKey)
            assertTrue(coordinator.state.value.busy)
            assertSame(original, coordinator.state.value.session)
            assertNull(coordinator.tryStartOperation(original, scope) { error("Old session accepted an action") })
            assertNull(store.data.first()[selectionKey])
            releaseOldOperation.complete(Unit)
            savedShort.await()
            try {
                assertEquals(SHORT.campaignKey, store.data.first()[selectionKey])
                assertSame(original, coordinator.state.value.session)
                assertEquals(setOf(TaskType.T1), progress.observeCampaignProgress(NORMAL).first().seenExplanations)
                // Снимок файла в момент, когда запись уже завершена, а UI ещё видит Обычную.
                withStore(file.copyTo(progressFile())) { restartedScope, restartedStore ->
                    val restarted = CampaignSelectionCoordinator(
                        restartedScope, CampaignRegistryTest.Fixtures().registry(), ProgressRepository(restartedStore),
                    )
                    assertEquals(SHORT, restarted.idle().session?.context?.progressSlot)
                }
            } finally {
                releaseShort.complete(Unit)
            }
            savingLong.await()
            try {
                assertEquals(SHORT, coordinator.state.value.session?.context?.progressSlot)
                assertTrue(coordinator.state.value.busy)
            } finally {
                releaseLong.complete(Unit)
            }

            val final = coordinator.idle()
            assertNull(final.error)
            assertEquals(LONG, final.session?.context?.progressSlot)
            assertEquals(listOf(SHORT.campaignKey, LONG.campaignKey), committedSelections)
            assertEquals(emptySet<TaskType>(), progress.observeCampaignProgress(SHORT).first().seenExplanations)
            assertEquals(emptySet<TaskType>(), progress.observeCampaignProgress(LONG).first().seenExplanations)

            coordinator.select(NORMAL.campaignKey)
            val returned = requireNotNull(coordinator.idle().session)
            assertNotSame(original, returned)
            assertTrue(original.navigationId != returned.navigationId)
            assertSame(original.context, returned.context)
            assertNull(coordinator.tryStartOperation(original, scope) { error("Obsolete session accepted an action") })
            coordinator.select(NORMAL.campaignKey)
            assertFalse(coordinator.state.value.busy)
            assertSame(returned, coordinator.state.value.session)
            assertEquals(setOf(TaskType.T1), progress.observeCampaignProgress(NORMAL).first().seenExplanations)
            withStore(file.copyTo(progressFile())) { restartedScope, restartedStore ->
                val restarted = CampaignSelectionCoordinator(
                    restartedScope, CampaignRegistryTest.Fixtures().registry(), ProgressRepository(restartedStore),
                )
                assertEquals(returned.navigationId, restarted.idle().session?.navigationId)
            }
        }
    }

    @Test fun failureOfGameSavePreventsSwitchUntilExplicitRetry() = runTest {
        withStore(progressFile()) { scope, store ->
            var failureEnabled = true
            val failing = object : DataStore<Preferences> by store {
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                    store.updateData { before ->
                        transform(before).also { after ->
                            if (failureEnabled && before[NORMAL.progressKey] != after[NORMAL.progressKey] &&
                                before[NORMAL.progressKey] != null
                            ) throw IOException("Game save failed")
                        }
                    }
            }
            val progress = ProgressRepository(failing)
            val coordinator = restoreExistingNormal(scope, progress)
            val original = requireNotNull(coordinator.idle().session)
            val operationFailure = CompletableDeferred<Throwable?>()
            checkNotNull(coordinator.tryStartOperation(original, scope) {
                operationFailure.complete(runCatching {
                    progress.markCampaignExplanationSeen(TaskType.T4, NORMAL)
                }.exceptionOrNull())
            })
            coordinator.select(SHORT.campaignKey)
            assertTrue(operationFailure.await() is IOException)
            val failed = coordinator.idle()
            assertSame(original, failed.session)
            assertEquals(R.string.campaign_selection_save_error, failed.error?.message)
            assertNull(store.data.first()[selectionKey])
            assertNull(store.data.first()[SHORT.progressKey])
            failureEnabled = false
            coordinator.retry()
            assertEquals(SHORT, coordinator.idle().session?.context?.progressSlot)
            assertEquals(setOf(TaskType.T4), progress.observeCampaignProgress(NORMAL).first().seenExplanations)
        }
    }

    @Test fun failedSelectionIsNotRetriedByTheSaveBarrierAndRestartReadsTheDurableChoice() = runTest {
        val file = progressFile()
        val registry = CampaignRegistryTest.Fixtures().registry()
        withStore(file) { scope, store ->
            var reject = true
            val progress = ProgressRepository(SelectionStore(store, beforeSelection = {
                if (reject) throw IOException("Selection write failed")
            }))
            migrateNormal(progress, registry)
            val coordinator = CampaignSelectionCoordinator(scope, registry, progress)
            val original = coordinator.idle().session
            progress.setInputMode(InputMode.KEYBOARD)
            coordinator.select(SHORT.campaignKey)
            val failed = coordinator.idle()
            assertSame(original, failed.session)
            assertEquals(R.string.campaign_selection_save_error, failed.error?.message)
            reject = false
            progress.awaitSaved()
            assertNull(store.data.first()[selectionKey])
            assertSame(original, coordinator.state.value.session)
        }
        withStore(file) { scope, store ->
            val progress = ProgressRepository(store)
            val coordinator = CampaignSelectionCoordinator(scope, registry, progress)
            assertEquals(NORMAL, coordinator.idle().session?.context?.progressSlot)
            coordinator.select(SHORT.campaignKey)
            assertEquals(SHORT, coordinator.idle().session?.context?.progressSlot)
            progress.markCampaignExplanationSeen(TaskType.T4, SHORT)
        }
        withStore(file) { scope, store ->
            val progress = ProgressRepository(store)
            val coordinator = CampaignSelectionCoordinator(scope, registry, progress)
            assertEquals(SHORT, coordinator.idle().session?.context?.progressSlot)
            assertEquals(InputMode.KEYBOARD, progress.observeInputMode().first())
            assertEquals(setOf(TaskType.T4), progress.observeCampaignProgress(SHORT).first().seenExplanations)
            assertEquals(emptySet<TaskType>(), progress.observeCampaignProgress(NORMAL).first().seenExplanations)
        }
    }

    @Test fun failedFirstSwitchToNormalDoesNotMaskTheCatalogDefaultOnRestart() = runTest {
        val file = progressFile()
        val registry = CampaignRegistryTest.Fixtures().registry()
        withStore(file) { scope, store ->
            val progress = ProgressRepository(SelectionStore(store, beforeSelection = { key ->
                if (key == NORMAL.campaignKey) throw IOException("Selection write failed")
            }))
            val coordinator = CampaignSelectionCoordinator(scope, registry, progress)
            val fresh = requireNotNull(coordinator.idle().session)
            assertEquals(SHORT, fresh.context.progressSlot)
            coordinator.select(NORMAL.campaignKey)
            val failed = coordinator.idle()
            assertSame(fresh, failed.session)
            assertEquals(R.string.campaign_selection_save_error, failed.error?.message)
            assertTrue(store.data.first()[NORMAL.progressKey] != null)
            assertEquals(SHORT.campaignKey, store.data.first()[selectionKey])
        }
        withStore(file) { scope, store ->
            val restored = CampaignSelectionCoordinator(scope, registry, ProgressRepository(store)).idle()
            assertEquals(SHORT, restored.session?.context?.progressSlot)
        }
    }

    @Test fun badDescriptorAndBrokenProgressLeaveTheCurrentSessionAndPreserveTargetBytes() = runTest {
        withStore(progressFile()) { scope, store ->
            val fixtures = CampaignRegistryTest.Fixtures()
            val registry = fixtures.registry()
            val shortAsset = checkNotNull(fixtures.assets.remove("owned_riddles_short10.json"))
            val progress = ProgressRepository(store)
            migrateNormal(progress, registry)
            val coordinator = CampaignSelectionCoordinator(scope, registry, progress)
            val original = coordinator.idle().session
            coordinator.select(SHORT.campaignKey)
            assertSame(original, coordinator.idle().session)
            assertEquals(R.string.campaign_selection_load_error, coordinator.state.value.error?.message)
            assertNull(store.data.first()[SHORT.progressKey])

            fixtures.assets["owned_riddles_short10.json"] = shortAsset
            store.edit { it[SHORT.progressKey] = "{broken" }
            val before = store.data.first().asMap()
            coordinator.retry()
            assertSame(original, coordinator.idle().session)
            assertEquals(R.string.campaign_selection_load_error, coordinator.state.value.error?.message)
            assertEquals(before, store.data.first().asMap())

            store.edit { it.remove(SHORT.progressKey) }
            coordinator.retry()
            assertEquals(SHORT, coordinator.idle().session?.context?.progressSlot)
            assertNull(coordinator.state.value.error)
        }
    }

    @Test fun unknownPersistedKeyRequiresAnExplicitChoiceAndKeepsExistingSlots() = runTest {
        withStore(progressFile()) { scope, store ->
            val registry = CampaignRegistryTest.Fixtures().registry()
            val progress = ProgressRepository(store)
            val short = registry.context(SHORT.campaignKey)
            progress.migrateCampaign(short.campaign, short.wordRepository.requireIndex(), SHORT)
            progress.markCampaignExplanationSeen(TaskType.T4, SHORT)
            store.edit { it[selectionKey] = "unknown" }
            val before = store.data.first().asMap()
            val coordinator = CampaignSelectionCoordinator(scope, registry, progress)
            val failed = coordinator.idle()
            assertNull(failed.session)
            assertEquals(currentCatalogOrder, failed.installed.map { it.key })
            assertEquals(CampaignSelectionError(R.string.campaign_selection_unknown_saved, "unknown"), failed.error)
            coordinator.retry()
            assertEquals(failed, coordinator.idle())
            assertEquals(before, store.data.first().asMap())
            coordinator.select(NORMAL.campaignKey)
            assertEquals(NORMAL, coordinator.idle().session?.context?.progressSlot)
            assertEquals(NORMAL.campaignKey, store.data.first()[selectionKey])
            assertEquals(before[SHORT.progressKey], store.data.first()[SHORT.progressKey])
        }
    }

    @Test fun startupReadFailureCanRestoreTheStoredCampaignOnRetry() = runTest {
        withStore(progressFile()) { scope, store ->
            store.edit { it[selectionKey] = LONG.campaignKey }
            var reject = true
            val failing = object : DataStore<Preferences> by store {
                override val data = flow {
                    if (reject) throw IOException("Selection read failed")
                    emitAll(store.data)
                }
            }
            val coordinator = CampaignSelectionCoordinator(
                scope, CampaignRegistryTest.Fixtures().registry(), ProgressRepository(failing),
            )
            val failed = coordinator.idle()
            assertNull(failed.session)
            assertEquals(R.string.campaign_selection_load_error, failed.error?.message)
            assertEquals(LONG.campaignKey, store.data.first()[selectionKey])
            assertNull(store.data.first()[NORMAL.progressKey])
            reject = false
            coordinator.retry()
            assertEquals(LONG, coordinator.idle().session?.context?.progressSlot)
            assertNull(coordinator.state.value.error)
        }
    }

    @Test fun installedPackageOffersOnlyItsCatalogCampaigns() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = progressFile()
        val app = AppContainer(context, progressFile = { file })
        try {
            val coordinator = app.campaignSelection
            val initial = coordinator.idle()
            val legacy = BuildConfig.CAMPAIGN_PROFILE == ProductionCampaignProfile.SHORT15_ALL_STARS_V1.id
            val campaign = requireNotNull(initial.session).context
            assertEquals(if (legacy) NORMAL else SHORT, campaign.progressSlot)
            assertTrue(CampaignRules.isUnlocked(campaign.campaign,
                app.progressRepository.observeCampaignProgress(campaign.progressSlot).first(), 1))
            if (legacy) {
                assertEquals(listOf(NORMAL.campaignKey), initial.installed.map { it.key })
                coordinator.select(LONG.campaignKey)
                val refused = coordinator.idle()
                assertSame(initial.session, refused.session)
                assertEquals(R.string.campaign_selection_unavailable, refused.error?.message)
            } else {
                assertEquals(currentCatalogOrder, initial.installed.map { it.key })
                coordinator.select(LONG.campaignKey)
                assertEquals(LONG, coordinator.idle().session?.context?.progressSlot)
            }
        } finally {
            app.applicationScope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test fun historicalSingleCatalogStartsNormalAndRejectsAnUnavailableSavedChoice() = runTest {
        val fixtures = CampaignRegistryTest.Fixtures(historical = true)
        val registry = fixtures.registry(fixtures.catalogJson(listOf(NORMAL.campaignKey)))
        withStore(progressFile()) { scope, store ->
            val progress = ProgressRepository(store)
            assertEquals(NORMAL, CampaignSelectionCoordinator(scope, registry, progress).idle().session?.context?.progressSlot)
            progress.setActiveCampaignSlot(SHORT)
            val before = store.data.first()
            val restored = CampaignSelectionCoordinator(scope, registry, progress).idle()
            assertNull(restored.session)
            assertEquals(CampaignSelectionError(R.string.campaign_selection_unknown_saved, SHORT.campaignKey), restored.error)
            assertEquals(before, store.data.first())
        }
    }

    @Test fun resettingImplicitNormalKeepsItsRouteAndOtherSlotsOnRestart() = runTest {
        val file = progressFile()
        val registry = CampaignRegistryTest.Fixtures().registry()
        withStore(file) { scope, store ->
            val progress = ProgressRepository(store)
            store.edit {
                it[NORMAL.revisionKey] = """{"sha256":"${"a".repeat(64)}"}"""
                it[LONG.archiveKey] = """{"version":2}"""
            }
            val long = registry.context(LONG.campaignKey)
            progress.migrateCampaign(long.campaign, long.wordRepository.requireIndex(), LONG)
            progress.markCampaignExplanationSeen(TaskType.T4, LONG)
            val before = store.data.first()
            val coordinator = CampaignSelectionCoordinator(scope, registry, progress)
            assertEquals(NORMAL, coordinator.idle().session?.context?.progressSlot)
            assertNull(before[selectionKey])
            progress.resetCampaignProgress(NORMAL)
            val after = store.data.first()
            assertNull(after[NORMAL.progressKey])
            assertNull(after[NORMAL.revisionKey])
            assertEquals(NORMAL.campaignKey, after[selectionKey])
            assertEquals(before[LONG.progressKey], after[LONG.progressKey])
            assertEquals(before[LONG.archiveKey], after[LONG.archiveKey])
            assertNull(after[SHORT.progressKey])
        }
        withStore(file) { scope, store ->
            val restored = CampaignSelectionCoordinator(scope, registry, ProgressRepository(store)).idle()
            assertEquals(NORMAL, restored.session?.context?.progressSlot)
        }
    }

    @Test fun installedPackageRestoresPublicAndMcSnapshotsWithOrWithoutAnExplicitChoice() = runTest {
        if (BuildConfig.CAMPAIGN_PROFILE == ProductionCampaignProfile.SHORT15_ALL_STARS_V1.id) return@runTest
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (resource in listOf(R.raw.balance_public_111_normal15, R.raw.balance_mci02_normal15)) {
            val historicalBytes = context.resources.openRawResource(resource).use { it.readBytes() }
            val historical = CampaignJson.decode(historicalBytes.decodeToString())
            val level = historical.levels.first()
            val raw = """{"version":2,"campaignId":"${sha256(historicalBytes)}","highestUnlockedLevel":2,"levels":{"${level.word}":{"completedTaskIds":["${level.tasks.first().id}"]}}}"""
            for (explicit in listOf(null, SHORT)) {
                val file = progressFile()
                withStore(file) { _, store ->
                    store.edit {
                        it[NORMAL.progressKey] = raw
                        it[NORMAL.archiveKey] = """{"version":2}"""
                        explicit?.let { slot -> it[selectionKey] = slot.campaignKey }
                    }
                }
                val app = AppContainer(context, progressFile = { file })
                try {
                    val coordinator = app.campaignSelection
                    assertEquals(explicit ?: NORMAL, coordinator.idle().session?.context?.progressSlot)
                    if (explicit != null) {
                        assertEquals(raw, file.inputStream().use { PreferencesSerializer.readFrom(it) }[NORMAL.progressKey])
                        coordinator.select(NORMAL.campaignKey)
                        assertEquals(NORMAL, coordinator.idle().session?.context?.progressSlot)
                    }
                    val saved = file.inputStream().use { PreferencesSerializer.readFrom(it) }
                    assertEquals("""{"version":2}""", saved[NORMAL.archiveKey])
                    assertEquals(raw, saved[stringPreferencesKey("${NORMAL.archiveKey.name}.2")])
                    val campaign = requireNotNull(coordinator.state.value.session).context.campaign
                    val migrated = app.progressRepository.observeCampaignSnapshot(campaign, NORMAL).first()
                    assertTrue(CampaignRules.isUnlocked(campaign, migrated.progress, 2))
                    assertEquals(1, migrated.revision?.history?.stars)
                    assertEquals(if (explicit == null) null else NORMAL.campaignKey, saved[selectionKey])
                } finally {
                    app.applicationScope.coroutineContext.job.cancelAndJoin()
                }
            }
        }
    }

    private suspend fun restoreExistingNormal(scope: CoroutineScope, progress: ProgressRepository): CampaignSelectionCoordinator {
        val registry = CampaignRegistryTest.Fixtures().registry()
        migrateNormal(progress, registry)
        return CampaignSelectionCoordinator(scope, registry, progress)
    }

    private suspend fun migrateNormal(progress: ProgressRepository, registry: CampaignRegistry) {
        val context = registry.context(NORMAL.campaignKey)
        progress.migrateCampaign(context.campaign, context.wordRepository.requireIndex(), NORMAL)
    }

    private fun progressFile(): File = File(temporary.newFolder(), "progress.json")

    private suspend fun CampaignSelectionCoordinator.idle() = state.first { !it.busy }

    private suspend fun withStore(
        file: File,
        block: suspend (CoroutineScope, DataStore<Preferences>) -> Unit,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        try {
            block(scope, store)
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    private inner class SelectionStore(
        private val delegate: DataStore<Preferences>,
        private val beforeSelection: suspend (String) -> Unit = {},
        private val afterSelection: suspend (String) -> Unit = {},
    ) : DataStore<Preferences> by delegate {
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            var changedKey: String? = null
            val committed = delegate.updateData { before ->
                transform(before).also { after ->
                    changedKey = after[selectionKey]?.takeIf { it != before[selectionKey] }
                    changedKey?.let { beforeSelection(it) }
                }
            }
            changedKey?.let { afterSelection(it) }
            return committed
        }
    }
}
