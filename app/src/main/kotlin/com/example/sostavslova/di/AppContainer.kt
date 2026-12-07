package com.example.sostavslova.di

import android.content.Context
import com.example.sostavslova.data.jsonstore.PreferenceDataStoreFactory
import com.example.sostavslova.BuildConfig
import com.example.sostavslova.data.CampaignRegistry
import com.example.sostavslova.data.CampaignRevisionAssets
import com.example.sostavslova.data.CampaignSelectionCoordinator
import com.example.sostavslova.data.RiddlesRepository
import com.example.sostavslova.data.LevelsRepository
import com.example.sostavslova.data.ProgressRepository
import com.example.sostavslova.data.JsonRiddlesRepository
import com.example.sostavslova.data.LegacyTimeStoreCleanup
import com.example.sostavslova.data.WordRepository
import com.example.sostavslova.data.readInstallEvidence
import com.example.sostavslova.data.jsonstore.LegacyPreferencesMigration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class AppContainer(
    context: Context,
    readCampaign: (suspend () -> String?)? = null,
    words: WordRepository? = null,
    riddles: RiddlesRepository? = null,
    progressFile: (() -> File)? = null,
) {
    private val appContext = context.applicationContext
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun categoryName(resource: Int): String = appContext.getString(resource)

    var random: kotlin.random.Random = kotlin.random.Random.Default

    val wordRepository = words ?: WordRepository(
        readWords = { readAsset("words.txt") },
        readFamiliarity = { readAsset("word_familiarity.txt") },
    )
    val campaignRegistry = CampaignRegistry(
        readAsset = ::readAssetBytes,
        expectedCatalogSha256 = BuildConfig.CAMPAIGN_CATALOG_SHA256,
        wordRepository = wordRepository,
    )
    val levelsRepository = if (readCampaign == null) {
        LevelsRepository(load = { campaignRegistry.defaultContext().campaign })
    } else {
        LevelsRepository(readCampaign = readCampaign)
    }
    val riddlesRepository: RiddlesRepository = riddles ?: if (readCampaign == null) {
        RiddlesRepository { word -> campaignRegistry.defaultContext().riddlesRepository.textFor(word) }
    } else {
        JsonRiddlesRepository(
            readAsset = { readAssetBytes("owned_riddles.json") },
            readCampaign = levelsRepository::getCampaign,
        )
    }

    private val storeDirectory = File(appContext.filesDir, "datastore")
    private val oldProgressFile = File(storeDirectory, "progress.preferences_pb")
    private val progressFileProvider = progressFile ?: { File(storeDirectory, "progress.json") }
    private val legacyProgressMigration = if (progressFile == null) {
        LegacyPreferencesMigration(oldProgressFile, !progressFileProvider().exists())
    } else null

    // Снимок до первого edit: отсутствие файла не доказывает новую установку,
    // но его наличие подтверждает локальное состояние старого запуска.
    private val hadLocalStateAtStartup = try {
        progressFileProvider().exists() || (progressFile == null && oldProgressFile.exists())
    } catch (_: Exception) {
        true
    }

    private val progressDataStore by lazy {
        PreferenceDataStoreFactory.create(
            scope = CoroutineScope(applicationScope.coroutineContext + Dispatchers.IO),
            migrations = listOfNotNull(legacyProgressMigration),
            produceFile = { progressFileProvider().also { it.parentFile?.mkdirs() } },
        )
    }
    val progressRepository: ProgressRepository by lazy {
        ProgressRepository(
            dataStore = progressDataStore,
            installEvidence = appContext::readInstallEvidence,
            hadLocalStateAtStartup = hadLocalStateAtStartup,
            legacyPreferences = legacyProgressMigration,
            campaignRevisionMigration = CampaignRevisionAssets { id ->
                appContext.resources.openRawResource(id).use { it.readBytes() }
            }::migrationFor,
        )
    }
    val campaignSelection: CampaignSelectionCoordinator by lazy {
        CampaignSelectionCoordinator(applicationScope, campaignRegistry, progressRepository)
    }

    fun discardLegacyTimeFiles() {
        applicationScope.launch(Dispatchers.IO) { LegacyTimeStoreCleanup.delete(storeDirectory) }
    }

    suspend fun awaitSaved() {
        progressRepository.awaitSaved()
    }

    private fun readAssetBytes(name: String): ByteArray =
        appContext.assets.open(name).use { it.readBytes() }

    private fun readAsset(name: String): String =
        appContext.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }
}
