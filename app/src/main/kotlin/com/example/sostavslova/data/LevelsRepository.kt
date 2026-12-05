package com.example.sostavslova.data

import com.example.sostavslova.core.Campaign
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest

internal fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

class LevelsRepository internal constructor(private val load: suspend () -> Campaign?) {
    constructor(
        readCampaign: suspend () -> String?,
        computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        expectedCampaignSha256: String? = null,
        productionProfile: String? = null,
    ) : this(load = {
        val text = withContext(ioDispatcher) { readCampaign() }
        withContext(computationDispatcher) {
            text?.let {
                val hash = sha256(it.toByteArray(Charsets.UTF_8))
                require(expectedCampaignSha256 == null || expectedCampaignSha256 == hash) {
                    "Campaign asset hash does not match BuildConfig.CAMPAIGN_SHA256"
                }
                CampaignJson.decode(it, productionProfile).copy(contentSha256 = hash)
            }
        }
    })

    private val mutex = Mutex()
    private var campaignLoaded = false
    private var cachedCampaign: Campaign? = null

    /** null означает, что кампания не поставляется; ошибки чтения и валидации пробрасываются. */
    suspend fun getCampaign(): Campaign? = mutex.withLock {
        if (campaignLoaded) return@withLock cachedCampaign
        load().also {
            cachedCampaign = it
            campaignLoaded = true
        }
    }
}
