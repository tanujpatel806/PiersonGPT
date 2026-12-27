package com.example.ui.screens.plugins

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.plugins.SpotifyPluginManager
import com.example.data.plugins.SpotifyQueueItem
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ObsidianVoid
import kotlinx.coroutines.launch

private val SpotifyGreen = Color(0xFF1DB954)

@Composable
fun SpotifyPluginPanel(
    onStatusMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val spotifyInstalled = remember(context) { SpotifyPluginManager.isSpotifyInstalled(context) }
    var isAudioActive by remember(context) { mutableStateOf(SpotifyPluginManager.isMusicCurrentlyActive(context)) }
    var searchQuery by remember { mutableStateOf("") }
    var linkInput by remember { mutableStateOf("") }
    var isResolvingLink by remember { mutableStateOf(false) }
    var lastTransportAction by remember { mutableStateOf("Ready to control Spotify playback") }
    var savedQueue by remember { mutableStateOf<List<SpotifyQueueItem>>(emptyList()) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Live Playback Transport Deck
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(SpotifyGreen.copy(alpha = 0.18f))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = "Spotify Playback",
                                tint = SpotifyGreen,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Spotify Playback",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = if (spotifyInstalled) {
                                    "Spotify App Detected · Live Media Controls"
                                } else {
                                    "Web Player & Device Media Transport Ready"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = SpotifyGreen
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val msg = SpotifyPluginManager.openSpotifyApp(context)
                            onStatusMessage(msg)
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.6f)),
                        modifier = Modifier.testTag("spotify_open_app_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInNew,
                            contentDescription = "Open Spotify",
                            tint = SpotifyGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Open", color = SpotifyGreen, style = MaterialTheme.typography.labelMedium)
                    }
                }

                // Live Audio Status Pill
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = lastTransportAction,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = CircleShape,
                            color = if (isAudioActive) SpotifyGreen.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = if (isAudioActive) "● PLAYING" else "STANDBY",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isAudioActive) SpotifyGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                // Transport Controls Row (Vol-, Prev, Play/Pause, Next, Vol+)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            SpotifyPluginManager.adjustMusicVolume(context, raise = false)
                            lastTransportAction = "Volume lowered"
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("spotify_vol_down")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeDown,
                            contentDescription = "Volume down",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .clickable {
                                SpotifyPluginManager.dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                                lastTransportAction = "Skipped to previous track"
                                isAudioActive = SpotifyPluginManager.isMusicCurrentlyActive(context)
                            }
                            .testTag("spotify_previous_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous track",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = SpotifyGreen,
                        modifier = Modifier
                            .size(62.dp)
                            .clip(CircleShape)
                            .clickable {
                                SpotifyPluginManager.dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                                isAudioActive = !isAudioActive
                                lastTransportAction = if (isAudioActive) "Sent Play / Resume signal" else "Sent Pause / Toggle signal"
                            }
                            .testTag("spotify_play_pause_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Play or pause Spotify",
                                tint = ObsidianVoid,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .clickable {
                                SpotifyPluginManager.dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)
                                lastTransportAction = "Skipped to next track"
                                isAudioActive = SpotifyPluginManager.isMusicCurrentlyActive(context)
                            }
                            .testTag("spotify_next_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next track",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            SpotifyPluginManager.adjustMusicVolume(context, raise = true)
                            lastTransportAction = "Volume raised"
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("spotify_vol_up")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Volume up",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 2. Search & Instant Play on Spotify
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Search & Play on Spotify", style = MaterialTheme.typography.titleMedium)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Song, artist, or playlist…") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SpotifyGreen),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (searchQuery.isNotBlank()) {
                                    val msg = SpotifyPluginManager.searchAndPlay(context, searchQuery)
                                    lastTransportAction = msg
                                    onStatusMessage(msg)
                                }
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("spotify_search_input")
                    )
                    Button(
                        onClick = {
                            val msg = SpotifyPluginManager.searchAndPlay(context, searchQuery)
                            lastTransportAction = msg
                            onStatusMessage(msg)
                        },
                        enabled = searchQuery.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpotifyGreen,
                            contentColor = ObsidianVoid
                        ),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("spotify_search_play_button")
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search and play", modifier = Modifier.size(20.dp))
                    }
                }

                Text(
                    text = "Quick-Play Focus & Studio Vibes",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    SpotifyPluginManager.quickVibes.forEach { vibe ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    val msg = SpotifyPluginManager.searchAndPlay(context, vibe.searchQuery)
                                    lastTransportAction = msg
                                    onStatusMessage(msg)
                                }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                Text(
                                    text = vibe.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = vibe.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SpotifyGreen
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Spotify Link Resolver & Playable Queue (Real Spotify oEmbed)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pin Track / Playlist Link", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Paste any open.spotify.com track, album, or playlist link to load real cover art and launch playback anytime.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = linkInput,
                        onValueChange = { linkInput = it },
                        placeholder = { Text("https://open.spotify.com/track/…") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ChampagneGold),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("spotify_link_input")
                    )
                    Button(
                        onClick = {
                            if (linkInput.isBlank() || isResolvingLink) return@Button
                            isResolvingLink = true
                            scope.launch {
                                val res = SpotifyPluginManager.resolveSpotifyOEmbed(linkInput)
                                isResolvingLink = false
                                res.onSuccess { item ->
                                    savedQueue = listOf(item) + savedQueue.filterNot { it.id == item.id }
                                    linkInput = ""
                                    onStatusMessage("Pinned \"${item.title}\" to Spotify Queue.")
                                }.onFailure { err ->
                                    onStatusMessage(err.localizedMessage ?: "Could not load Spotify link.")
                                }
                            }
                        },
                        enabled = linkInput.isNotBlank() && !isResolvingLink,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ChampagneGold,
                            contentColor = ObsidianVoid
                        ),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("spotify_pin_link_button")
                    ) {
                        if (isResolvingLink) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = ObsidianVoid, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.AddLink, contentDescription = "Pin Spotify link")
                        }
                    }
                }

                savedQueue.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                val msg = SpotifyPluginManager.openSpotifyLink(context, item.url)
                                lastTransportAction = "Playing ${item.title}"
                                onStatusMessage(msg)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (item.thumbnailUrl.isNotBlank()) {
                                AsyncImage(
                                    model = item.thumbnailUrl,
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            } else {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(SpotifyGreen.copy(alpha = 0.2f))
                                ) {
                                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = SpotifyGreen)
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SpotifyGreen
                                )
                            }
                            IconButton(
                                onClick = {
                                    val msg = SpotifyPluginManager.openSpotifyLink(context, item.url)
                                    lastTransportAction = "Playing ${item.title}"
                                    onStatusMessage(msg)
                                }
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play on Spotify", tint = SpotifyGreen)
                            }
                            IconButton(
                                onClick = { savedQueue = savedQueue.filterNot { it.id == item.id } }
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove from queue",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
