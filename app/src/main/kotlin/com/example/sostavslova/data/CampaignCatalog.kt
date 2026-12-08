package com.example.sostavslova.data

import com.example.sostavslova.core.ProductionCampaignProfile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement

@Serializable
data class CampaignDescriptor(
    @SerialName("id") val key: String,
    val profile: String,
    @SerialName("title_key") val titleKey: String,
    @SerialName("levels") val levelCount: Int,
    @SerialName("max_stars") val maxStars: Int,
    val campaign: CampaignAsset,
    val riddles: CampaignRiddleAsset,
)

@Serializable
data class CampaignAsset(val path: String, val sha256: String)

@Serializable
data class CampaignRiddleAsset(val path: String, val sha256: String, val count: Int)

class CampaignCatalog internal constructor(
    val defaultKey: String,
    private val byKey: Map<String, CampaignDescriptor>,
) {
    val descriptors: List<CampaignDescriptor> get() = byKey.values.toList()

    fun requireDescriptor(key: String): CampaignDescriptor =
        requireNotNull(byKey[key]) { "Campaign is not installed: $key" }

    companion object {
        internal const val ASSET_PATH = "campaign_catalog.json"
        private val normal = CampaignProgressSlot.NORMAL.campaignKey
        private val short = CampaignProgressSlot.SHORT.campaignKey
        private val shaPattern = Regex("[0-9a-f]{64}")
        private val profiles = mapOf(
            short to ProductionCampaignProfile.SHORT10_ALL_STARS_V1,
            normal to ProductionCampaignProfile.NORMAL15_ALL_STARS_V1,
            CampaignProgressSlot.LONG.campaignKey to ProductionCampaignProfile.LONG20_ALL_STARS_V1,
        )

        internal fun decode(bytes: ByteArray, expectedSha256: String): CampaignCatalog {
            require(sha256(bytes) == expectedSha256) { "Campaign catalog SHA mismatch" }
            val text = bytes.decodeToString(throwOnInvalidSequence = true)
            val wire = Json.decodeFromString<CatalogJson>(text)
            // The producer sorts keys. Round-tripping also rejects duplicate fields and coerced values.
            require(text == canonical(Json.encodeToJsonElement(wire)).toString() + "\n") {
                "Noncanonical campaign catalog JSON"
            }
            require(wire.version == 1) { "Unsupported campaign catalog version" }
            val byKey = wire.campaigns.associateBy(CampaignDescriptor::key)
            require(byKey.size == wire.campaigns.size) { "Duplicate campaign key" }
            val single = byKey.keys == setOf(normal)
            require(single || byKey.keys == profiles.keys) { "Unsupported installed campaign keys: ${byKey.keys}" }
            require(wire.defaultKey == if (single) normal else short) { "Invalid campaign catalog default" }
            for (entry in wire.campaigns) {
                val suffix = if (entry.key == normal) "" else "_${entry.key}"
                val profile = if (single) ProductionCampaignProfile.SHORT15_ALL_STARS_V1
                    else profiles.getValue(entry.key)
                require(entry.profile == profile.id) { "Invalid profile for ${entry.key}: ${entry.profile}" }
                require(entry.titleKey == "campaign_${entry.key}") { "Invalid title key for ${entry.key}" }
                require(entry.campaign.path == "campaign$suffix.json" &&
                    entry.riddles.path == "owned_riddles$suffix.json"
                ) { "Invalid asset paths for ${entry.key}" }
                require(shaPattern.matches(entry.campaign.sha256) && shaPattern.matches(entry.riddles.sha256)) {
                    "Invalid asset SHA for ${entry.key}"
                }
                require(entry.levelCount > 0 && entry.maxStars > 0 && entry.riddles.count >= 0) {
                    "Invalid content counts for ${entry.key}"
                }
            }
            return CampaignCatalog(wire.defaultKey, byKey)
        }

        private fun canonical(element: JsonElement): JsonElement = when (element) {
            is JsonObject -> JsonObject(element.toSortedMap().mapValues { canonical(it.value) })
            is JsonArray -> JsonArray(element.map(::canonical))
            else -> element
        }
    }

    @Serializable
    private data class CatalogJson(
        val version: Int,
        val defaultKey: String,
        val campaigns: List<CampaignDescriptor>,
    )
}
