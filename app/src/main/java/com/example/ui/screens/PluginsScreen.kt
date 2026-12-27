package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.screens.plugins.CanvasPluginPanel
import com.example.ui.screens.plugins.ContactsPluginPanel
import com.example.ui.screens.plugins.SpotifyPluginPanel
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CobaltElectric
import com.example.ui.theme.ObsidianVoid

enum class PluginTab(
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val accentColor: Color
) {
    SPOTIFY("Spotify", "Playback", Icons.Rounded.MusicNote, Color(0xFF1DB954)),
    CONTACTS("Contacts", "Call & SMS", Icons.Rounded.Contacts, CobaltElectric),
    CANVAS("Canvas", "Sketch PNG", Icons.Rounded.Brush, ChampagneGold)
}

@Composable
fun PluginsScreen(
    selectedPlugin: PluginTab,
    onSelectPlugin: (PluginTab) -> Unit,
    onSearchContact: (String) -> Unit,
    onStatusMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by rememberSaveable { mutableStateOf(selectedPlugin) }

    LaunchedEffect(selectedPlugin) {
        activeTab = selectedPlugin
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "PiersonGPT Plugins",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "Control Spotify playback, connect with Contacts, or sketch & export on Canvas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Plugin Switcher Tabs
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                PluginTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) tab.accentColor else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (selected) tab.accentColor else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                activeTab = tab
                                onSelectPlugin(tab)
                            }
                            .testTag("plugin_tab_${tab.name.lowercase()}")
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (selected) ObsidianVoid else tab.accentColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) ObsidianVoid else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tab.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) ObsidianVoid.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Active Plugin Panel
        item {
            when (activeTab) {
                PluginTab.SPOTIFY -> SpotifyPluginPanel(
                    onStatusMessage = onStatusMessage
                )

                PluginTab.CONTACTS -> ContactsPluginPanel(
                    onSearchGoogle = onSearchContact,
                    onStatusMessage = onStatusMessage
                )

                PluginTab.CANVAS -> CanvasPluginPanel(
                    onStatusMessage = onStatusMessage
                )
            }
        }
    }
}
