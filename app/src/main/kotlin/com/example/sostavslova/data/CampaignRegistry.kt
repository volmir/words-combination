package com.example.sostavslova.data

import com.example.sostavslova.core.Campaign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class CampaignContext internal constructor(
    val descriptor: CampaignDescriptor,
    val campaign: Campaign,
    val riddlesRepository: RiddlesRepository,
    val wordRepository: WordRepository,
) {
    val progressSlot = CampaignProgressSlot.forKey(descriptor.key)
}

/** Only fully validated contexts are published. Failed reads can be retried. */
class CampaignRegistry internal constructor(
    private val readAsset: (String) -> ByteArray,
    private val expectedCatalogSha256: String,
    private val wordRepository: WordRepository,
) {
    private val catalogMutex = Mutex()
    private var cachedCatalog: CampaignCatalog? = null
    private val contextMutex = Mutex()
    private val contexts = mutableMapOf<CampaignDescriptor, CampaignContext>()

    suspend fun catalog(): CampaignCatalog = catalogMutex.withLock {
        cachedCatalog ?: withContext(Dispatchers.IO) {
            CampaignCatalog.decode(readAsset(CampaignCatalog.ASSET_PATH), expectedCatalogSha256)
        }.also { cachedCatalog = it }
    }

    suspend fun defaultContext(): CampaignContext = context(catalog().defaultKey)

    suspend fun context(key: String): CampaignContext {
        val descriptor = catalog().requireDescriptor(key)
        return contextMutex.withLock {
            contexts[descriptor] ?: loadContext(descriptor).also { contexts[descriptor] = it }
        }
    }

    private suspend fun loadContext(descriptor: CampaignDescriptor): CampaignContext {
        val asset = descriptor.campaign
        val bytes = withContext(Dispatchers.IO) { readAsset(asset.path) }
        val campaign = withContext(Dispatchers.Default) {
            val hash = sha256(bytes)
            require(hash == asset.sha256) { "Campaign asset SHA mismatch: ${asset.path}" }
            val decoded = CampaignJson.decode(bytes.decodeToString(throwOnInvalidSequence = true), descriptor.profile)
            require(decoded.levels.size == descriptor.levelCount && decoded.maxStars == descriptor.maxStars) {
                "Campaign content counts differ from the catalog: ${descriptor.key}"
            }
            decoded.copy(contentSha256 = hash)
        }
        val riddles = JsonRiddlesRepository(
            readAsset = { readAsset(descriptor.riddles.path) },
            readCampaign = { campaign },
            expectedSha256 = descriptor.riddles.sha256,
        )
        riddles.validateCount(descriptor.riddles.count)
        return CampaignContext(descriptor, campaign, riddles, wordRepository)
    }
}
