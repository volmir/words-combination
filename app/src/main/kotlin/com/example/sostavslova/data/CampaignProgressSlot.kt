package com.example.sostavslova.data

import com.example.sostavslova.data.jsonstore.stringPreferencesKey
import com.example.sostavslova.data.jsonstore.stringSetPreferencesKey

/** Persistent namespace. Content identity and checksums can change within a slot. */
enum class CampaignProgressSlot(val campaignKey: String, suffix: String) {
    NORMAL("normal15", ""),
    SHORT("short10", ".short10"),
    LONG("long20", ".long20"),
    THEMES("themes10", ".themes10"),
    TRIALS("trials9", ".trials9");

    internal val progressKey = stringPreferencesKey("campaignProgressV2$suffix")
    internal val revisionKey = stringPreferencesKey("campaignProgressV2Revision$suffix")
    internal val archiveKey = stringPreferencesKey("campaignProgressV2Archive$suffix")
    internal val collapsedGroupsPrefix = "collapsedFoundGroupsV1.$campaignKey."

    internal fun collapsedGroupsKey(sourceWord: String) =
        stringSetPreferencesKey(collapsedGroupsPrefix + sourceWord)

    private val archiveNames = Regex("${Regex.escape(archiveKey.name)}(?:\\.[0-9]+)?")

    internal fun ownsArchive(name: String): Boolean = archiveNames.matches(name)

    companion object {
        fun forKey(key: String): CampaignProgressSlot =
            requireNotNull(entries.firstOrNull { it.campaignKey == key }) { "Unknown progress slot: $key" }
    }
}
