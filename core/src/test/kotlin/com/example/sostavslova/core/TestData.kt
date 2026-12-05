package com.example.sostavslova.core

import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

internal class InstalledCampaignData(
    val id: String,
    val profile: String,
    val levels: Int,
    val maxStars: Int,
    private val source: JSONObject,
    val riddles: JSONObject,
    private val witness: JSONObject?,
) {
    val campaignJson: JSONObject by lazy { JSONObject(TestData.checkedText(source)) }
    val campaign: Campaign by lazy {
        val productionProfile = requireNotNull(ProductionCampaignProfile.fromId(profile))
        CampaignDatasetAudit.decode(campaignJson, productionProfile)
            .copy(contentSha256 = source.getString("sha256"))
    }
    val witnesses: JSONArray by lazy {
        JSONArray(if (witness == null) TestData.text("bal-05-witnesses.json") else TestData.checkedText(witness))
    }
}

object TestData {
    private fun bytes(name: String): ByteArray =
        checkNotNull(TestData::class.java.classLoader.getResourceAsStream(name)) { "нет ресурса $name" }
            .use { it.readBytes() }

    internal fun text(name: String): String = bytes(name).decodeToString()

    internal fun checkedText(reference: JSONObject): String {
        val name = reference.getString("path")
        val bytes = bytes(name)
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(sha == reference.getString("sha256")) { "SHA-256 не совпадает с манифестом для $name" }
        return bytes.decodeToString()
    }

    val wordsText: String by lazy { text("words.txt") }
    val index: WordIndex by lazy { WordIndex.fromText(wordsText) }
    val manifest: JSONObject by lazy { JSONObject(text("manifest.json")) }
    val golden: JSONObject by lazy { JSONObject(text("golden_search.json")) }
    internal val installedCampaigns: List<InstalledCampaignData> by lazy {
        if (manifest.has("campaigns")) {
            val rows = manifest.getJSONArray("campaigns")
            (0 until rows.length()).map { index ->
                val row = rows.getJSONObject(index)
                InstalledCampaignData(
                    id = row.getString("id"), profile = row.getString("profile"),
                    levels = row.getInt("levels"), maxStars = row.getInt("max_stars"),
                    source = row.getJSONObject("campaign"), riddles = row.getJSONObject("riddles"),
                    witness = row.getJSONObject("evidence").getJSONObject("witness"),
                )
            }
        } else {
            val source = manifest.optJSONObject("campaign_source")
            if (source == null) return@lazy emptyList()
            val riddles = manifest.getJSONObject("owned_riddles")
            listOf(InstalledCampaignData(
                id = "normal15", profile = source.getString("profile"),
                levels = source.getInt("levels"), maxStars = source.getInt("max_stars"),
                source = JSONObject().put("path", "campaign.json").put("sha256", source.getString("sha256")),
                riddles = JSONObject().put("path", "owned_riddles.json")
                    .put("sha256", riddles.getString("sha256")).put("count", riddles.getInt("count")),
                witness = null,
            ))
        }
    }

    internal val normalCampaign: InstalledCampaignData? get() = installedCampaigns.singleOrNull { it.id == "normal15" }
    val campaign: Campaign? get() = normalCampaign?.campaign
    val campaignProfile: String? get() = normalCampaign?.profile
    val currentSourceWords: Set<String> get() = if (installedCampaigns.isEmpty()) levels.map { it.word }.toSet()
        else installedCampaigns.flatMap { it.campaign.levels }.map { it.word }.toSet()

    val levels: List<Level> by lazy {
        // Immutable v1 fixture tests legacy rules; v2 may replace its sources.
        val arr = JSONArray(text("legacy_levels_v1.json"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Level(
                index = o.getInt("index"),
                word = o.getString("word"),
                answers = o.getInt("answers"),
                words = o.getInt("words"),
                letter = o.getString("letter")[0],
                letterCount = o.getInt("letterCount"),
            )
        }
    }
}
