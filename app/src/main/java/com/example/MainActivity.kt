package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.data.auth.DiscordAuthResult
import com.example.data.auth.DiscordOAuthManager
import com.example.data.auth.DiscordProfile
import com.example.data.auth.signOutUser
import com.example.data.model.UserProfile
import com.example.firebase.configureAppCheck
import com.example.ui.DataUiState
import com.example.ui.PiersonViewModel
import com.example.ui.screens.AccountScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.PlansScreen
import com.example.ui.screens.PluginTab
import com.example.ui.screens.PluginsScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.PiersonGPTTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth

private enum class PiersonDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    CHAT("Chat", Icons.Rounded.Forum, Icons.Outlined.Forum),
    STUDIO("Studio", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    PLUGINS("Plugins", Icons.Rounded.Extension, Icons.Outlined.Extension),
    PLANS("Plans", Icons.Rounded.WorkspacePremium, Icons.Outlined.WorkspacePremium),
    ACCOUNT("Account", Icons.Rounded.AccountCircle, Icons.Outlined.AccountCircle)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE setContent or ViewModels
        configureAppCheck(this, intent)

        // Route Discord OAuth2 callback if activity launched from deep link
        DiscordOAuthManager.onDeepLinkReceived(intent?.data)

        enableEdgeToEdge()

        setContent {
            PiersonGPTTheme(darkTheme = true) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    PiersonAppRoot()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        DiscordOAuthManager.onDeepLinkReceived(intent.data)
    }
}

@Composable
private fun PiersonAppRoot() {
    val context = LocalContext.current
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var activeDiscordProfile by remember(context) {
        mutableStateOf(DiscordOAuthManager.loadSavedSession(context))
    }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val firebaseUser = currentUser
    val discordUser = activeDiscordProfile

    if (firebaseUser == null && discordUser == null) {
        AuthScreen(
            pendingDiscordProfile = null,
            onDiscordAuthenticated = { profile ->
                activeDiscordProfile = profile
            },
            onGoogleAuthSuccess = {
                currentUser = Firebase.auth.currentUser
            }
        )
    } else {
        val sessionKey = firebaseUser?.uid ?: "discord_${discordUser?.id.orEmpty()}"
        key(sessionKey) {
            PiersonWorkspace(
                firebaseUser = firebaseUser,
                activeDiscordProfile = discordUser,
                onDiscordUpdated = { updated -> activeDiscordProfile = updated },
                onGoogleConnected = { currentUser = Firebase.auth.currentUser },
                onSignedOut = {
                    DiscordOAuthManager.clearSavedSession(context)
                    activeDiscordProfile = null
                    currentUser = null
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PiersonWorkspace(
    firebaseUser: FirebaseUser?,
    activeDiscordProfile: DiscordProfile?,
    onDiscordUpdated: (DiscordProfile?) -> Unit,
    onGoogleConnected: () -> Unit,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val databaseId = remember(context) { context.getString(R.string.firestore_database_id) }

    val viewModelKey = firebaseUser?.uid ?: "discord_${activeDiscordProfile?.id.orEmpty()}"
    val viewModel: PiersonViewModel = viewModel(
        key = viewModelKey,
        factory = PiersonViewModel.factory(
            context = context,
            databaseId = databaseId,
            currentUserId = firebaseUser?.uid,
            discordSessionProfile = activeDiscordProfile
        )
    )

    var currentTab by rememberSaveable { mutableStateOf(PiersonDestination.CHAT) }
    var activePluginTab by rememberSaveable { mutableStateOf(PluginTab.SPOTIFY) }
    val snackbarHostState = remember { SnackbarHostState() }

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val insufficientCredits by viewModel.insufficientCredits.collectAsStateWithLifecycle()

    val profile = (profileState as? DataUiState.Success)?.data
    val creditsBalance = profile?.creditsBalance ?: 0L

    // Auto-link Discord profile into Firestore once user is signed in with Google
    LaunchedEffect(activeDiscordProfile?.id, firebaseUser?.uid, profile?.discordId) {
        if (firebaseUser != null && activeDiscordProfile != null && profile != null && profile.discordId != activeDiscordProfile.id) {
            viewModel.linkDiscordAccount(activeDiscordProfile)
        }
    }

    // Handle Discord OAuth2 deep-link callbacks while signed in
    LaunchedEffect(Unit) {
        DiscordOAuthManager.pendingCallbackUri.collect { uri ->
            if (uri != null) {
                when (val result = DiscordOAuthManager.handleCallbackUri(context, uri)) {
                    is DiscordAuthResult.Success -> {
                        onDiscordUpdated(result.profile)
                        viewModel.linkDiscordAccount(result.profile)
                    }
                    is DiscordAuthResult.Error -> snackbarHostState.showSnackbar(result.message)
                }
            }
        }
    }

    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeBanner()
    }

    // Back press on secondary tabs returns cleanly to Chat home
    BackHandler(enabled = currentTab != PiersonDestination.CHAT) {
        currentTab = PiersonDestination.CHAT
    }

    val primaryTabs = listOf(
        PiersonDestination.CHAT,
        PiersonDestination.STUDIO,
        PiersonDestination.PLANS
    )

    // Resolve bottom-left profile identity cleanly from Google and/or Discord
    val bottomProfileName = resolveDisplayName(profile, firebaseUser, activeDiscordProfile)
    val bottomProfileSubtitle = resolveSubtitle(profile, firebaseUser, activeDiscordProfile)
    val bottomProfileAvatar = resolveAvatarUrl(profile, firebaseUser, activeDiscordProfile)
    val isDiscordPrimary = (firebaseUser == null && activeDiscordProfile != null) ||
        (profile?.discordLinked == true && firebaseUser == null)
    val isGoogleConnected = firebaseUser != null
    val isDiscordConnected = activeDiscordProfile != null || profile?.discordLinked == true

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = R.drawable.piersongpt_logo),
                                contentDescription = stringResource(R.string.content_desc_logo),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(9.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge
                            )
                        }
                    },
                    actions = {
                        // Plugins Quick Hub Pill (Spotify, Contacts, Canvas)
                        val pluginsSelected = currentTab == PiersonDestination.PLUGINS
                        Surface(
                            shape = CircleShape,
                            color = if (pluginsSelected) ChampagneGold else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                1.dp,
                                if (pluginsSelected) ChampagneGold else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .clip(CircleShape)
                                .clickable { currentTab = PiersonDestination.PLUGINS }
                                .testTag("top_bar_plugins_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Extension,
                                    contentDescription = "Open Plugins",
                                    tint = if (pluginsSelected) MaterialTheme.colorScheme.onPrimary else ChampagneGold,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Plugins",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (pluginsSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        // Live Credit Pill with 💎 credit logo
                        Surface(
                            shape = CircleShape,
                            color = ChampagneGold.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .clip(CircleShape)
                                .clickable { currentTab = PiersonDestination.PLANS }
                                .testTag("credit_balance_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "💎",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "$creditsBalance",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ChampagneGold
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.navigationBarsPadding()) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // Bottom-Left User Profile Pill (Discord / Google)
                                BottomLeftProfileCard(
                                    displayName = bottomProfileName,
                                    subtitle = bottomProfileSubtitle,
                                    avatarUrl = bottomProfileAvatar,
                                    isDiscordPrimary = isDiscordPrimary,
                                    isGoogleConnected = isGoogleConnected,
                                    isDiscordConnected = isDiscordConnected,
                                    isSelected = currentTab == PiersonDestination.ACCOUNT,
                                    compactForRail = false,
                                    onClick = { currentTab = PiersonDestination.ACCOUNT },
                                    modifier = Modifier
                                        .weight(1.45f)
                                        .testTag("bottom_left_profile_card")
                                )

                                // Primary Navigation Items
                                primaryTabs.forEach { dest ->
                                    val selected = currentTab == dest
                                    CompactBottomNavTab(
                                        destination = dest,
                                        selected = selected,
                                        onClick = { currentTab = dest },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("nav_${dest.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.width(92.dp)
                    ) {
                        Spacer(modifier = Modifier.weight(0.1f))
                        val railTabs = listOf(
                            PiersonDestination.CHAT,
                            PiersonDestination.STUDIO,
                            PiersonDestination.PLUGINS,
                            PiersonDestination.PLANS
                        )
                        railTabs.forEach { dest ->
                            val selected = currentTab == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_rail_${dest.name.lowercase()}")
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        // Bottom-Left User Profile anchored cleanly at the base of the rail
                        BottomLeftProfileCard(
                            displayName = bottomProfileName,
                            subtitle = bottomProfileSubtitle,
                            avatarUrl = bottomProfileAvatar,
                            isDiscordPrimary = isDiscordPrimary,
                            isGoogleConnected = isGoogleConnected,
                            isDiscordConnected = isDiscordConnected,
                            isSelected = currentTab == PiersonDestination.ACCOUNT,
                            compactForRail = true,
                            onClick = { currentTab = PiersonDestination.ACCOUNT },
                            modifier = Modifier
                                .padding(horizontal = 6.dp, vertical = 12.dp)
                                .testTag("bottom_left_profile_card")
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (currentTab) {
                        PiersonDestination.CHAT -> ChatScreen(
                            viewModel = viewModel,
                            onOpenPlugin = { tab ->
                                activePluginTab = tab
                                currentTab = PiersonDestination.PLUGINS
                            }
                        )
                        PiersonDestination.STUDIO -> StudioScreen(viewModel = viewModel)
                        PiersonDestination.PLUGINS -> PluginsScreen(
                            selectedPlugin = activePluginTab,
                            onSelectPlugin = { activePluginTab = it },
                            onSearchContact = { query ->
                                currentTab = PiersonDestination.CHAT
                                viewModel.submitGoogleSearch(query)
                            },
                            onStatusMessage = { msg -> viewModel.showBanner(msg) }
                        )
                        PiersonDestination.PLANS -> PlansScreen(viewModel = viewModel)
                        PiersonDestination.ACCOUNT -> AccountScreen(
                            viewModel = viewModel,
                            onNavigateToPlans = { currentTab = PiersonDestination.PLANS },
                            onGoogleConnected = onGoogleConnected,
                            onSignOut = {
                                if (firebaseUser != null) {
                                    signOutUser(
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        onSignOutComplete = onSignedOut
                                    )
                                } else {
                                    onSignedOut()
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // Friendly Insufficient Credits Dialog
    insufficientCredits?.let { prompt ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissInsufficientCredits() },
            title = { Text("💎 More Credits Needed") },
            text = {
                Text(
                    "${prompt.actionLabel} requires 💎 ${prompt.requiredCredits} credits, " +
                        "and your balance is currently 💎 ${prompt.availableCredits} credits. " +
                        "Upgrade to PiersonGPT Go, Pro, or Business for instant monthly credits."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.dismissInsufficientCredits()
                        currentTab = PiersonDestination.PLANS
                    }
                ) {
                    Text("View Plans", color = ChampagneGold)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissInsufficientCredits() }) {
                    Text("Not Now")
                }
            }
        )
    }
}

@Composable
private fun BottomLeftProfileCard(
    displayName: String,
    subtitle: String,
    avatarUrl: String,
    isDiscordPrimary: Boolean,
    isGoogleConnected: Boolean,
    isDiscordConnected: Boolean,
    isSelected: Boolean,
    compactForRail: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        isSelected -> ChampagneGold
        isDiscordPrimary -> DiscordBlurple.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.outline
    }
    val containerColor = if (isSelected) {
        ChampagneGold.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        if (compactForRail) {
            Column(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ProfileAvatarWithProviderBadge(
                    avatarUrl = avatarUrl,
                    isDiscordPrimary = isDiscordPrimary,
                    isGoogleConnected = isGoogleConnected,
                    isDiscordConnected = isDiscordConnected
                )
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) ChampagneGold else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProfileAvatarWithProviderBadge(
                    avatarUrl = avatarUrl,
                    isDiscordPrimary = isDiscordPrimary,
                    isGoogleConnected = isGoogleConnected,
                    isDiscordConnected = isDiscordConnected
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) ChampagneGold else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileAvatarWithProviderBadge(
    avatarUrl: String,
    isDiscordPrimary: Boolean,
    isGoogleConnected: Boolean,
    isDiscordConnected: Boolean
) {
    Box(modifier = Modifier.size(36.dp)) {
        if (avatarUrl.isNotBlank()) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = "User profile picture",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(34.dp)
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .border(
                        width = 1.dp,
                        color = if (isDiscordPrimary) DiscordBlurple else ChampagneGold,
                        shape = CircleShape
                    )
            )
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .background(ChampagneGold.copy(alpha = 0.2f))
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = "User profile",
                    tint = ChampagneGold,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // Provider badge (only show Google G when connected via Google; no Discord badge near profile)
        if (isGoogleConnected) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(16.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(1.dp, MaterialTheme.colorScheme.surface, CircleShape)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_google_logo),
                    contentDescription = "Signed in with Google",
                    modifier = Modifier.size(10.dp)
                )
            }
        }
    }
}

@Composable
private fun CompactBottomNavTab(
    destination: PiersonDestination,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeTint = if (selected) ChampagneGold else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) ChampagneGold.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp)
    ) {
        Icon(
            imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
            contentDescription = destination.label,
            tint = activeTint,
            modifier = Modifier.size(21.dp)
        )
        Text(
            text = destination.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = activeTint,
            maxLines = 1
        )
    }
}

private fun resolveDisplayName(
    profile: UserProfile?,
    firebaseUser: FirebaseUser?,
    discordProfile: DiscordProfile?
): String = when {
    !profile?.displayName.isNullOrBlank() -> profile!!.displayName
    !firebaseUser?.displayName.isNullOrBlank() -> firebaseUser!!.displayName!!
    !discordProfile?.displayName.isNullOrBlank() -> discordProfile!!.displayName
    !discordProfile?.username.isNullOrBlank() -> discordProfile!!.username
    else -> "Member"
}

private fun resolveSubtitle(
    profile: UserProfile?,
    firebaseUser: FirebaseUser?,
    discordProfile: DiscordProfile?
): String = when {
    !profile?.discordUsername.isNullOrBlank() -> "@${profile!!.discordUsername}"
    !discordProfile?.username.isNullOrBlank() -> "@${discordProfile!!.username}"
    !profile?.email.isNullOrBlank() -> profile!!.email
    !firebaseUser?.email.isNullOrBlank() -> firebaseUser!!.email!!
    else -> "Google"
}

private fun resolveAvatarUrl(
    profile: UserProfile?,
    firebaseUser: FirebaseUser?,
    discordProfile: DiscordProfile?
): String = when {
    !profile?.photoUrl.isNullOrBlank() -> profile!!.photoUrl
    firebaseUser?.photoUrl != null -> firebaseUser.photoUrl.toString()
    !profile?.discordAvatarUrl.isNullOrBlank() -> profile!!.discordAvatarUrl
    !discordProfile?.avatarUrl.isNullOrBlank() -> discordProfile!!.avatarUrl
    else -> ""
}
