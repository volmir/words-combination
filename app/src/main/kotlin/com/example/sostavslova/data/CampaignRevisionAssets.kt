package com.example.sostavslova.data

import com.example.sostavslova.R
import com.example.sostavslova.core.Campaign
import com.example.sostavslova.core.CampaignIdentity
import com.example.sostavslova.core.CampaignRevisionMigration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Исторические входы переноса для конкретных редакций кампаний. */
internal class CampaignRevisionAssets(private val readRaw: (Int) -> ByteArray) {
    private data class Source(val resource: Int, val sha: String)

    private data class Transition(val targetSha: String, val sources: List<Source>)

    private val transitions = mapOf(
        CampaignProgressSlot.SHORT to Transition(
            "1b9efd2aa1a380732540c375bce84ec6637315924b7d2cc9cc0a21b89f98ce6b",
            listOf(Source(R.raw.balance_mci02_short10, "ad0809273576bfcfb8b7d3ea1a14f7e4315a8f40f84926104155faa7c1ee5c2b")),
        ),
        CampaignProgressSlot.NORMAL to Transition(
            "d23abe0b098beadfff24d0795144c02474c5be5a0fd31da1740d8cc2d02970fb",
            listOf(
                Source(R.raw.balance_mci02_normal15, "a177158d0d7891cd7d0d05e54428b50961d6a66bd18b8ff0f942ae1b1dd6a57e"),
                Source(R.raw.balance_public_111_normal15, CampaignIdentity.LEGACY_SHORT15_RELEASE_SHA),
            ),
        ),
        CampaignProgressSlot.LONG to Transition(
            "1c5f0c21cd2a14c039e98063db8262bd838a81a4c637f90f00ccf7cc6bd296c9",
            listOf(Source(R.raw.balance_mci02_long20, "57ffdac13f38c4734964cc14a9bceb2f6e72a9ee380abf275d7cfb13b85da00a")),
        ),
        CampaignProgressSlot.TRIALS to Transition(
            "51c6261ffa6db06bc6696e077a19baa828a5e6cd9b9e588723aa397e699f0316",
            listOf(
                Source(R.raw.nc10_trials9, "377f5cf21cc20d7c06fa18dea13f677dc1da1e1d819bb38eee2d7eba2e44b596"),
                Source(R.raw.trials02_trials9, "656e439e0111da99538aa160ca0271cdc649d23990fad002e41606999161d027"),
            ),
        ),
    )

    suspend fun migrationFor(slot: CampaignProgressSlot, target: Campaign): CampaignRevisionMigration? {
        val transition = transitions[slot] ?: return null
        if (target.contentSha256 != transition.targetSha) return null
        val sources = withContext(Dispatchers.IO) {
            transition.sources.map { source ->
                val bytes = readRaw(source.resource)
                require(sha256(bytes) == source.sha) { "Historical campaign SHA mismatch" }
                CampaignJson.decode(bytes.decodeToString(throwOnInvalidSequence = true)).copy(contentSha256 = source.sha)
            }
        }
        val identity = CampaignIdentity.of(target)
        require(sources.all { CampaignIdentity.of(it) == identity }) { "Historical campaign levels differ from target" }
        return CampaignRevisionMigration(sources)
    }
}
