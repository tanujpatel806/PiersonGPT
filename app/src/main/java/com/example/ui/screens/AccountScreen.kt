package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.DisposableEffect
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.auth.DiscordOAuthManager
import com.example.data.auth.onGoogleSignInClicked
import com.example.data.model.CreditLedgerEntry
import com.example.ui.DataUiState
import com.example.ui.PiersonViewModel
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CobaltElectric
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoseError
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun AccountScreen(
    viewModel: PiersonViewModel,
    onNavigateToPlans: () -> Unit,
    onGoogleConnected: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.checkMonthlyVaultRenewal()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    var googleConnectError by remember { mutableStateOf<String?>(null) }
    var showClearStorageDialog by remember { mutableStateOf(false) }
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val ledger by viewModel.creditLedger.collectAsStateWithLifecycle()
    val storageStats by viewModel.chatStorageStats.collectAsStateWithLifecycle()
    val profile = (profileState as? DataUiState.Success)?.data
    val isGoogleSynced = viewModel.isGoogleCloudSynced

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Text("Account & Credit Ledger", style = MaterialTheme.typography.headlineSmall)
        }

        // Google Identity Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!profile?.photoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = profile?.photoUrl,
                            contentDescription = "Profile avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = ChampagneGold.copy(alpha = 0.2f),
                            modifier = Modifier.size(54.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.AccountCircle, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(32.dp))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = profile?.displayName ?: "PiersonGPT Member",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            if (isGoogleSynced) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.White,
                                    modifier = Modifier.size(20.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Image(
                                            painter = painterResource(id = R.drawable.ic_google_logo),
                                            contentDescription = "Google account",
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (!profile?.email.isNullOrBlank()) {
                            Text(
                                text = profile?.email.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(shape = CircleShape, color = ChampagneGold.copy(alpha = 0.18f)) {
                            Text(
                                text = "${profile?.tier?.displayName ?: "Starter"} · Region ${profile?.countryCode ?: "IN"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ChampagneGold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Optional Google Cloud Sync Card when user signed in directly via Discord
        if (!isGoogleSynced) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, CobaltElectric.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Enable Google Cloud Sync", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Connect your Google account to sync chats, credits, and subscription across devices.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                googleConnectError = null
                                onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    onAuthSuccess = onGoogleConnected,
                                    onAuthError = { msg -> googleConnectError = msg },
                                    scope = scope
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF1F1F1F)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("connect_google_sync_button")
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_google_logo),
                                contentDescription = "Google logo",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Connect Google Account", fontWeight = FontWeight.SemiBold)
                        }
                        if (!googleConnectError.isNullOrBlank()) {
                            Text(
                                text = googleConnectError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = RoseError
                            )
                        }
                    }
                }
            }
        }

        // Credit Balance Overview Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("💎", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Available Credits", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "💎 ${profile?.creditsBalance ?: 0}",
                            style = MaterialTheme.typography.headlineMedium,
                            color = ChampagneGold
                        )
                    }
                    Text(
                        text = "Lifetime used: 💎 ${profile?.totalCreditsUsed ?: 0} · Google Engine Free · PPTX 💎4 · PDF 💎5",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onNavigateToPlans,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ChampagneGold, contentColor = ObsidianVoid),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .testTag("manage_plans_button")
                    ) {
                        Text("Upgrade Plan / Add 💎 Credits", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 1 GB Chat Storage Vault Card
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChatStorageMeterCard(
                    stats = storageStats,
                    modifier = Modifier.testTag("account_chat_storage_card")
                )
                if (storageStats.threadCount > 0) {
                    OutlinedButton(
                        onClick = { showClearStorageDialog = true },
                        border = BorderStroke(1.dp, RoseError.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = RoseError),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("account_clear_chats_button")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear Saved Chats (${storageStats.threadCount})")
                    }
                }
            }
        }

        // Discord OAuth2 Connection Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, DiscordBlurple.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = CircleShape,
                                color = DiscordBlurple,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_discord_logo),
                                        contentDescription = "Discord logo",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Discord Connection", style = MaterialTheme.typography.titleMedium)
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (profile?.discordLinked == true) {
                                EmeraldVerified.copy(alpha = 0.2f)
                            } else {
                                DiscordBlurple.copy(alpha = 0.2f)
                            }
                        ) {
                            Text(
                                text = if (profile?.discordLinked == true) "LINKED" else "NOT LINKED",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (profile?.discordLinked == true) EmeraldVerified else DiscordBlurple,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (profile?.discordLinked == true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (profile.discordAvatarUrl.isNotBlank()) {
                                AsyncImage(
                                    model = profile.discordAvatarUrl,
                                    contentDescription = "Discord avatar",
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("@${profile.discordUsername}", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Discord ID: ${profile.discordId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = { viewModel.unlinkDiscordAccount() },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("unlink_discord_button")
                            ) {
                                Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Unlink")
                            }
                        }
                    } else {
                        Text(
                            text = "Connect your Discord account via OAuth2 PKCE (App ID ${DiscordOAuthManager.getClientId(context)}) to link your identity.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { DiscordOAuthManager.launchDiscordLogin(context) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple, contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("link_discord_button")
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_discord_logo),
                                contentDescription = "Discord logo",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Connect Discord Account")
                        }
                    }
                }
            }
        }

        // Credit Usage Ledger
        item {
            Text(
                text = "Recent Credit Activity (${ledger.size})",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (ledger.isEmpty()) {
            item {
                Text(
                    text = "Your credit transactions will appear here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(ledger, key = { it.id.ifBlank { "${it.actionType}_${it.balanceAfter}_${it.description}" } }) { entry ->
                LedgerRow(entry)
            }
        }

        // Sign Out Action
        item {
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(
                onClick = onSignOut,
                border = BorderStroke(1.dp, RoseError.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RoseError),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sign Out")
            }
            Spacer(modifier = Modifier.height(18.dp))
        }
    }

    if (showClearStorageDialog) {
        AlertDialog(
            onDismissRequest = { showClearStorageDialog = false },
            title = { Text("Clear Saved Chat Vault?") },
            text = {
                Text(
                    "Delete all ${storageStats.threadCount} saved chats from your current monthly cycle and reset your 1.00 GB chat vault?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearStorageDialog = false
                        viewModel.clearAllSavedChats()
                    }
                ) {
                    Text("Clear All", color = RoseError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearStorageDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun LedgerRow(entry: CreditLedgerEntry) {
    val isPositive = entry.delta >= 0
    val dateLabel = entry.createdAt?.toDate()?.let {
        SimpleDateFormat("MMM dd · HH:mm", Locale.US).format(it)
    } ?: "Just now"

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.description, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "${entry.actionType} · $dateLabel · Bal: 💎 ${entry.balanceAfter}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isPositive) "+💎 ${entry.delta}" else "-💎 ${kotlin.math.abs(entry.delta)}",
                style = MaterialTheme.typography.titleMedium,
                color = if (isPositive) EmeraldVerified else CobaltElectric
            )
        }
    }
}
