package com.example.sostavslova.ui.components

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.sostavslova.R
import com.example.sostavslova.data.CampaignDescriptor

@StringRes
internal fun CampaignDescriptor.titleResource(): Int = when (titleKey) {
    "campaign_short10" -> R.string.campaign_short10
    "campaign_normal15" -> R.string.campaign_normal15
    "campaign_long20" -> R.string.campaign_long20
    "campaign_themes10" -> R.string.campaign_themes10
    "campaign_trials9" -> R.string.campaign_trials9
    else -> error("Unknown campaign title key: $titleKey")
}

@Composable
internal fun campaignLabel(campaign: CampaignDescriptor): String =
    stringResource(R.string.campaign_with_level_count, stringResource(campaign.titleResource()), campaign.levelCount)
