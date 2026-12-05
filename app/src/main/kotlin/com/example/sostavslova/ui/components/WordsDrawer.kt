package com.example.sostavslova.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.example.sostavslova.R
import com.example.sostavslova.data.CampaignDescriptor
import com.example.sostavslova.data.CampaignSelectionError
import com.example.sostavslova.nav.Destination
import com.example.sostavslova.ui.theme.LocalWordsPalette
import com.example.sostavslova.ui.theme.WordsControlShape

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WordsDrawer(
    currentRoute: String?,
    onExit: () -> Unit = {},
    campaigns: List<CampaignDescriptor> = emptyList(),
    activeCampaignKey: String? = null,
    stars: Map<String, Int?> = emptyMap(),
    switching: Boolean = false,
    selectionError: CampaignSelectionError? = null,
    onSelectCampaign: (String) -> Unit = {},
    onRetrySelection: () -> Unit = {},
    onNavigate: (Destination) -> Unit,
) {
    ModalDrawerSheet(drawerContainerColor = LocalWordsPalette.current.background) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Text(
                stringResource(R.string.app_name),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            DrawerItem(Destination.Levels, currentRoute, !switching, onNavigate)
            DrawerItem(Destination.Stats, currentRoute, !switching, onNavigate)
            if (campaigns.isNotEmpty()) {
                DrawerSection(R.string.campaigns_title, Modifier.testTag("drawer_campaigns"))
                if (selectionError != null) {
                    val revealError = remember { BringIntoViewRequester() }
                    LaunchedEffect(selectionError) { revealError.bringIntoView() }
                    Column(Modifier.bringIntoViewRequester(revealError)) {
                        AlertBanner(AlertType.Danger, stringResource(selectionError.message),
                            Modifier.testTag("drawer_campaign_error"))
                        TextButton(onClick = onRetrySelection, modifier = Modifier.testTag("drawer_campaign_retry")) {
                            Text(stringResource(R.string.retry))
                        }
                    }
                }
                Column(Modifier.selectableGroup()) {
                    for (campaign in campaigns.sortedBy { it.levelCount }) {
                        CampaignItem(campaign, stars[campaign.key], campaign.key == activeCampaignKey, !switching) {
                            onSelectCampaign(campaign.key)
                        }
                    }
                }
            }
            DrawerSection(R.string.nav_help)
            DrawerItem(Destination.Rules, currentRoute, !switching, onNavigate)
            DrawerItem(Destination.About, currentRoute, !switching, onNavigate)
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = LocalWordsPalette.current.wellBorder)
            WordsDrawerItem(stringResource(R.string.drawer_exit), onClick = onExit,
                enabled = !switching, modifier = Modifier.testTag("drawer_exit"))
        }
    }
}

@Composable
private fun DrawerSection(@androidx.annotation.StringRes title: Int, modifier: Modifier = Modifier) {
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = LocalWordsPalette.current.wellBorder)
    Text(
        stringResource(title),
        modifier = modifier.padding(16.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun DrawerItem(
    destination: Destination,
    currentRoute: String?,
    enabled: Boolean,
    onNavigate: (Destination) -> Unit,
) {
    WordsDrawerItem(
        label = stringResource(destination.label),
        selected = currentRoute == destination.route,
        enabled = enabled,
        onClick = { onNavigate(destination) },
    )
}

@Composable
internal fun WordsDrawerItem(
    label: String,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { this.selected = selected },
        shape = WordsControlShape,
        color = if (selected) LocalWordsPalette.current.primary else LocalWordsPalette.current.background,
        contentColor = if (selected) LocalWordsPalette.current.background else LocalWordsPalette.current.text,
    ) {
        Text(label, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun CampaignItem(
    campaign: CampaignDescriptor,
    stars: Int?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalWordsPalette.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .testTag("drawer_campaign_${campaign.key}")
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            colors = RadioButtonDefaults.colors(selectedColor = palette.primary, unselectedColor = palette.text),
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(campaignLabel(campaign), style = MaterialTheme.typography.bodyLarge)
            Text(
                if (stars == null) stringResource(R.string.campaign_stars_pending, campaign.maxStars)
                else stringResource(R.string.campaign_stars, stars, campaign.maxStars),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
