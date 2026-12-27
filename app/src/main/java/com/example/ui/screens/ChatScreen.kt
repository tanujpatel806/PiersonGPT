package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.search.GoogleAnswerSource
import com.example.data.search.GoogleSearchCategory
import com.example.data.storage.ChatStorageManager
import com.example.data.storage.ChatStorageStats
import com.example.data.storage.SavedChatThread
import com.example.data.storage.SavedChatTurn
import com.example.data.studio.ExportedChatPdfResult
import com.example.data.studio.FileShareHelper
import com.example.ui.ChatPdfExportState
import com.example.ui.PiersonViewModel
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CobaltElectric
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoseError
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Conversational PiersonGPT Bot Screen powered by autonomous Google Search & Live Web Engine
 * with a 1 GB monthly auto-renewing Saved Chat Vault.
 * The bot searches Google on the user's behalf and replies directly with synthesized answers & citations.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: PiersonViewModel,
    onOpenPlugin: (PluginTab) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val clipboardManager = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current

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

    val savedThreads by viewModel.savedThreads.collectAsStateWithLifecycle()
    val storageStats by viewModel.chatStorageStats.collectAsStateWithLifecycle()
    val activeThread by viewModel.activeThread.collectAsStateWithLifecycle()
    val storageWarning by viewModel.storageLimitWarning.collectAsStateWithLifecycle()

    val chatTurns by viewModel.chatTurns.collectAsStateWithLifecycle()
    val pendingQuestion by viewModel.pendingUserQuestion.collectAsStateWithLifecycle()
    val isBotAnswering by viewModel.isBotAnswering.collectAsStateWithLifecycle()
    val activeCategory by viewModel.activeSearchCategory.collectAsStateWithLifecycle()
    val suggestions by viewModel.autocompleteSuggestions.collectAsStateWithLifecycle()
    val pdfExportState by viewModel.chatPdfExportState.collectAsStateWithLifecycle()

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        val ready = pdfExportState as? ChatPdfExportState.Ready
        if (destUri != null && ready != null) {
            viewModel.saveExportedPdfToUri(context, ready.result.file, destUri)
        }
    }

    var inputText by remember { mutableStateOf("") }
    var showVaultSheet by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val hasActiveChat = chatTurns.isNotEmpty() || pendingQuestion != null

    // Scroll smoothly to the newest message or bot thinking indicator
    LaunchedEffect(chatTurns.size, pendingQuestion, isBotAnswering) {
        val totalItems = chatTurns.size + if (pendingQuestion != null) 1 else 0
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    // Back press returns cleanly to the Chat Home screen when inside an active conversation
    BackHandler(enabled = hasActiveChat) {
        viewModel.startNewChat()
    }

    fun sendQuestion(
        question: String,
        category: GoogleSearchCategory = activeCategory,
        startNewThread: Boolean = false
    ) {
        val clean = question.trim()
        if (clean.isBlank() || isBotAnswering) return
        focusManager.clearFocus()
        inputText = ""
        viewModel.askGoogleBot(clean, category = category, startNewThread = startNewThread)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        // 1. Top Toolbar: Saved Chats (1 GB Monthly Vault), Google Engine ON Pill, + New Chat
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (storageStats.isNearLimit) RoseError else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable { showVaultSheet = true }
                        .testTag("saved_chats_vault_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = "Saved chats vault",
                            tint = if (storageStats.isNearLimit) RoseError else ChampagneGold,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Saved (${savedThreads.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Always-ON Google Engine Bot Indicator
                Surface(
                    shape = CircleShape,
                    color = CobaltElectric.copy(alpha = 0.20f),
                    border = BorderStroke(1.dp, CobaltElectric.copy(alpha = 0.55f)),
                    modifier = Modifier.testTag("google_engine_status_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_google_logo),
                            contentDescription = "Google Engine",
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Google Engine ON",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = CobaltElectric
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (chatTurns.isNotEmpty()) {
                    Surface(
                        shape = CircleShape,
                        color = ChampagneGold.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(enabled = pdfExportState !is ChatPdfExportState.Exporting) {
                                viewModel.exportActiveChatToPdf(context)
                            }
                            .testTag("export_chat_pdf_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureAsPdf,
                                contentDescription = "Export chat transcript to PDF",
                                tint = ChampagneGold,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "PDF",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = ChampagneGold
                            )
                        }
                    }
                }

                IconButton(
                    onClick = {
                        viewModel.startNewChat()
                        inputText = ""
                    },
                    modifier = Modifier.testTag("new_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.content_desc_new_chat),
                        tint = ChampagneGold
                    )
                }
            }
        }

        // 1 GB Storage Limit Warning Banner (if vault is full)
        if (!storageWarning.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = storageWarning.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { showVaultSheet = true }) {
                        Text(
                            text = "Manage",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }

        // 2. Answer Focus Strip (All Answers vs News Briefing vs Scholar)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 2.dp)
        ) {
            val botModes = listOf(
                GoogleSearchCategory.ALL to "Smart Answer",
                GoogleSearchCategory.NEWS to "News Brief",
                GoogleSearchCategory.SCHOLAR to "Research"
            )
            botModes.forEach { (category, chipLabel) ->
                val selected = activeCategory == category
                FilterChip(
                    selected = selected,
                    onClick = { viewModel.selectSearchCategory(category) },
                    label = {
                        Text(
                            text = chipLabel,
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ChampagneGold.copy(alpha = 0.22f),
                        selectedLabelColor = ChampagneGold
                    ),
                    modifier = Modifier.testTag("bot_mode_${category.name.lowercase()}")
                )
            }
        }

        // 3. Main Area: Chat Home OR Live Conversational Bot Q&A Feed
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (!hasActiveChat) {
                BotChatHome(
                    savedThreads = savedThreads,
                    storageStats = storageStats,
                    onContinueThread = { thread ->
                        viewModel.continueSavedThread(thread.id)
                    },
                    onOpenVault = { showVaultSheet = true },
                    onAskStarter = { q -> sendQuestion(q, startNewThread = true) },
                    onOpenPlugin = onOpenPlugin,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("bot_chat_messages_list")
                ) {
                    itemsIndexed(chatTurns, key = { _, turn -> turn.id }) { index, turn ->
                        val isLatest = index == chatTurns.lastIndex && pendingQuestion == null
                        ChatTurnExchange(
                            turn = turn,
                            showFollowUps = isLatest && !isBotAnswering,
                            onCopyAnswer = { text ->
                                clipboardManager.setText(AnnotatedString(text))
                                viewModel.showBanner("Answer copied to clipboard")
                            },
                            onExportTurnPdf = { selectedTurn ->
                                viewModel.exportSingleTurnToPdf(context, selectedTurn)
                            },
                            onOpenSource = { url -> FileShareHelper.openUrl(context, url) },
                            onFollowUpClick = { followUp -> sendQuestion(followUp) },
                            onReAskLegacyTurn = { q -> sendQuestion(q) }
                        )
                    }

                    if (pendingQuestion != null) {
                        item(key = "pending_bot_answer") {
                            PendingExchangeBubble(question = pendingQuestion!!)
                        }
                    }
                }
            }
        }

        // 4. Optional Autocomplete Suggestions while typing
        if (suggestions.isNotEmpty() && !isBotAnswering) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                suggestions.forEach { suggestion ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, CobaltElectric.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { sendQuestion(suggestion) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = CobaltElectric,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = suggestion,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 5. Sticky Conversational Question Composer
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                if (activeThread != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp, start = 4.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Chat: ${activeThread!!.title}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ChampagneGold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${ChatStorageManager.formatBytes(storageStats.usedBytes)} / 1.00 GB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { next ->
                            inputText = next
                            viewModel.updateSearchSuggestions(next)
                        },
                        enabled = !isBotAnswering,
                        placeholder = {
                            Text(
                                text = if (activeThread != null) {
                                    "Ask a follow-up question…"
                                } else {
                                    stringResource(R.string.chat_placeholder)
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        trailingIcon = {
                            if (inputText.isNotEmpty() && !isBotAnswering) {
                                IconButton(
                                    onClick = {
                                        inputText = ""
                                        viewModel.updateSearchSuggestions("")
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear message",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        maxLines = 3,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = { sendQuestion(inputText) }
                        ),
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ChampagneGold,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_question_input")
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    val canSend = inputText.isNotBlank() && !isBotAnswering
                    Surface(
                        shape = CircleShape,
                        color = if (canSend) ChampagneGold else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(enabled = canSend) {
                                sendQuestion(inputText)
                            }
                            .testTag("chat_send_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isBotAnswering) {
                                CircularProgressIndicator(
                                    color = ChampagneGold,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = stringResource(R.string.content_desc_send),
                                    tint = if (canSend) ObsidianVoid else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Saved Chats & 1 GB Monthly Storage Vault Bottom Sheet
    if (showVaultSheet) {
        ModalBottomSheet(
            onDismissRequest = { showVaultSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Saved Chats Vault",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (savedThreads.isNotEmpty()) {
                            TextButton(
                                onClick = { showClearConfirm = true },
                                modifier = Modifier.testTag("clear_all_saved_chats_button")
                            ) {
                                Text("Clear All", color = RoseError)
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = ChampagneGold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    viewModel.startNewChat()
                                    inputText = ""
                                    showVaultSheet = false
                                }
                        ) {
                            Text(
                                text = "+ New Chat",
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianVoid,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                // 1 GB Monthly Storage Quota Card
                ChatStorageMeterCard(stats = storageStats)

                if (savedThreads.isEmpty()) {
                    Text(
                        text = "No saved chats yet. Your Q&A conversations are saved automatically up to 1.00 GB and renew every month so you can continue anytime.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                    ) {
                        itemsIndexed(savedThreads, key = { _, t -> t.id }) { _, thread ->
                            val isActive = activeThread?.id == thread.id
                            SavedChatThreadRow(
                                thread = thread,
                                isActive = isActive,
                                onContinue = {
                                    showVaultSheet = false
                                    viewModel.continueSavedThread(thread.id)
                                },
                                onExportPdf = {
                                    showVaultSheet = false
                                    viewModel.exportSavedThreadToPdf(context, thread.id)
                                },
                                onDelete = { viewModel.deleteSavedThread(thread.id) }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    // Exported Chat Transcript PDF Preview, Share & Save Sheet
    if (pdfExportState !is ChatPdfExportState.Idle) {
        ChatPdfExportModalSheet(
            state = pdfExportState,
            onDismiss = { viewModel.dismissChatPdfExport() },
            onSharePdf = { result ->
                FileShareHelper.shareFile(context, result.file, "application/pdf", result.title)
            },
            onOpenPdf = { result ->
                FileShareHelper.openFile(context, result.file, "application/pdf")
            },
            onSaveCopy = { result ->
                savePdfLauncher.launch(result.file.name)
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear Saved Chat Vault?") },
            text = {
                Text(
                    "This removes all ${savedThreads.size} saved chats from your current monthly cycle and frees ${ChatStorageManager.formatBytes(storageStats.usedBytes)} of your 1.00 GB chat vault."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        showVaultSheet = false
                        viewModel.clearAllSavedChats()
                    }
                ) {
                    Text("Clear All", color = RoseError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ChatTurnExchange(
    turn: SavedChatTurn,
    showFollowUps: Boolean,
    onCopyAnswer: (String) -> Unit,
    onExportTurnPdf: (SavedChatTurn) -> Unit,
    onOpenSource: (String) -> Unit,
    onFollowUpClick: (String) -> Unit,
    onReAskLegacyTurn: (String) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        // 1. User Question Bubble (Right-aligned)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = 18.dp,
                    bottomEnd = 4.dp
                ),
                color = ChampagneGold.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f)),
                modifier = Modifier.widthIn(max = 310.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        text = turn.query,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formatRelativeTime(turn.timestampMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.End)
                    )
                }
            }
        }

        // 2. Bot Synthesized Answer Bubble (Left-aligned)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.Top
        ) {
            Image(
                painter = painterResource(id = R.drawable.piersongpt_logo),
                contentDescription = "PiersonGPT Bot",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(28.dp)
                    .clip(CircleShape)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(
                    topStart = 4.dp,
                    topEnd = 18.dp,
                    bottomStart = 18.dp,
                    bottomEnd = 18.dp
                ),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Header row: PiersonGPT + Engine badge + Export PDF & Copy buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "PiersonGPT",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = ChampagneGold
                            )
                            Surface(
                                shape = CircleShape,
                                color = CobaltElectric.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = turn.answerMode.ifBlank { "Google Engine" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CobaltElectric,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }

                        if (turn.answerText.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onExportTurnPdf(turn) },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("export_turn_pdf_${turn.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PictureAsPdf,
                                        contentDescription = "Export response to PDF",
                                        tint = ChampagneGold,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onCopyAnswer(turn.answerText) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy answer",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Answer text (or upgrade button for legacy saved turns)
                    if (turn.answerText.isNotBlank()) {
                        Text(
                            text = turn.answerText,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "This earlier search was saved before direct bot answers were enabled.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                shape = CircleShape,
                                color = ChampagneGold.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onReAskLegacyTurn(turn.query) }
                            ) {
                                Text(
                                    text = "Ask PiersonGPT to answer now",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = ChampagneGold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    // Cited Sources strip (clickable if user wants to read original source)
                    val displaySources = remember(turn.sources, turn.headlines) {
                        if (turn.sources.isNotEmpty()) {
                            turn.sources
                        } else {
                            turn.headlines.take(3).map { h ->
                                GoogleAnswerSource(
                                    title = h.title,
                                    url = h.url,
                                    sourceName = h.source,
                                    snippet = h.publishedAt
                                )
                            }
                        }
                    }

                    if (displaySources.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Sources searched by bot",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                displaySources.forEach { src ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, CobaltElectric.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .widthIn(max = 210.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onOpenSource(src.url) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                                Text(
                                                    text = src.sourceName,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = CobaltElectric,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = src.title,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Icon(
                                                imageVector = Icons.Rounded.OpenInNew,
                                                contentDescription = "Open source",
                                                tint = CobaltElectric,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Follow-up Question Chips on latest bot reply
                    if (showFollowUps && turn.followUps.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Ask follow-up",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                turn.followUps.forEach { followUp ->
                                    Surface(
                                        shape = CircleShape,
                                        color = EmeraldVerified.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, EmeraldVerified.copy(alpha = 0.45f)),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { onFollowUpClick(followUp) }
                                    ) {
                                        Text(
                                            text = followUp,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = EmeraldVerified,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingExchangeBubble(question: String) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        // User question immediately visible
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = 18.dp,
                    bottomEnd = 4.dp
                ),
                color = ChampagneGold.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f)),
                modifier = Modifier.widthIn(max = 310.dp)
            ) {
                Text(
                    text = question,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        // Bot actively searching Google indicator
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(id = R.drawable.piersongpt_logo),
                contentDescription = "PiersonGPT Bot",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, CobaltElectric.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = ChampagneGold,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Searching Google and compiling your answer…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun BotChatHome(
    savedThreads: List<SavedChatThread>,
    storageStats: ChatStorageStats,
    onContinueThread: (SavedChatThread) -> Unit,
    onOpenVault: () -> Unit,
    onAskStarter: (String) -> Unit,
    onOpenPlugin: (PluginTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val starters = listOf(
        "What is quantum computing?",
        "Latest Android Jetpack Compose news today",
        "Weather in Tokyo",
        "Convert 100 USD to INR"
    )

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = EmeraldVerified.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, EmeraldVerified.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_google_logo),
                    contentDescription = "Google",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Google Answer Bot · 1 GB Monthly Vault",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldVerified
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Ask PiersonGPT Anything",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "I search Google in real time and answer your questions directly — saved in your 1.00 GB auto-renewing monthly vault.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 460.dp)
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Quick-Launch Plugin Chips (Spotify, Contacts, Canvas)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            PluginTab.entries.forEach { plugin ->
                Surface(
                    shape = CircleShape,
                    color = plugin.accentColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, plugin.accentColor.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onOpenPlugin(plugin) }
                        .testTag("chat_quick_plugin_${plugin.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = plugin.icon,
                            contentDescription = plugin.label,
                            tint = plugin.accentColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = plugin.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = plugin.accentColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Continue Saved Chats Card (visible immediately when user has saved conversations)
        if (savedThreads.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Continue Where You Left Off",
                        style = MaterialTheme.typography.titleSmall,
                        color = ChampagneGold
                    )
                    Text(
                        text = "${ChatStorageManager.formatBytes(storageStats.usedBytes)} / 1.00 GB",
                        style = MaterialTheme.typography.labelSmall,
                        color = CobaltElectric,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onOpenVault)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                savedThreads.take(3).forEach { thread ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onContinueThread(thread) }
                            .testTag("continue_thread_${thread.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = thread.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${thread.turnCount} turn${if (thread.turnCount == 1) "" else "s"} · ${ChatStorageManager.formatBytes(thread.sizeBytes)} · ${formatRelativeTime(thread.updatedAtMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = CircleShape,
                                color = ChampagneGold.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "Continue chat",
                                        tint = ChampagneGold,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "Continue",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = ChampagneGold
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Quick Starter Questions
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
        ) {
            Text(
                text = "Try Asking PiersonGPT",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            starters.forEachIndexed { idx, query ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onAskStarter(query) }
                        .testTag("starter_prompt_$idx")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QuestionAnswer,
                            contentDescription = null,
                            tint = ChampagneGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = query,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ChatStorageMeterCard(
    stats: ChatStorageStats,
    modifier: Modifier = Modifier
) {
    val barColor = when {
        stats.isFull -> RoseError
        stats.isNearLimit -> ChampagneGold
        else -> EmeraldVerified
    }
    val percentText = String.format(Locale.US, "%.2f%%", stats.usageFraction * 100f)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, barColor.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Storage,
                        contentDescription = "Chat storage quota",
                        tint = barColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Chat Vault · 1 GB Monthly",
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (stats.cycleLabel.isNotBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = CircleShape,
                            color = ChampagneGold.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = stats.cycleLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = ChampagneGold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = percentText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = barColor
                )
            }

            LinearProgressIndicator(
                progress = { stats.usageFraction.coerceAtLeast(if (stats.usedBytes > 0L) 0.01f else 0f) },
                color = barColor,
                trackColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(CircleShape)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${ChatStorageManager.formatBytes(stats.usedBytes)} / ${ChatStorageManager.formatBytes(stats.maxBytes)} used",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${stats.threadCount} chats · ${stats.totalTurns} turns",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CobaltElectric.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, CobaltElectric.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_monthly_renewal_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Autorenew,
                        contentDescription = "Monthly auto-renewal",
                        tint = CobaltElectric,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val renewalCopy = if (stats.nextRenewalDateLabel.isNotBlank()) {
                        val dayText = if (stats.daysUntilRenewal == 1) "1 day left" else "${stats.daysUntilRenewal} days left"
                        "Auto-renews monthly · Next: ${stats.nextRenewalDateLabel} ($dayText)"
                    } else {
                        "Auto-renews on the 1st of every month"
                    }
                    Text(
                        text = renewalCopy,
                        style = MaterialTheme.typography.labelSmall,
                        color = CobaltElectric,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedChatThreadRow(
    thread: SavedChatThread,
    isActive: Boolean,
    onContinue: () -> Unit,
    onExportPdf: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) ChampagneGold.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (isActive) ChampagneGold else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onContinue)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = thread.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isActive) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(shape = CircleShape, color = ChampagneGold) {
                            Text(
                                text = "ACTIVE",
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianVoid,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "Last: ${thread.lastQuery}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${thread.turnCount} turns · ${ChatStorageManager.formatBytes(thread.sizeBytes)} · ${formatRelativeTime(thread.updatedAtMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CobaltElectric
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            Surface(
                shape = CircleShape,
                color = EmeraldVerified.copy(alpha = 0.16f),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onContinue)
            ) {
                Text(
                    text = "Continue",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = EmeraldVerified,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            IconButton(
                onClick = onExportPdf,
                modifier = Modifier.testTag("export_saved_thread_pdf_${thread.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.PictureAsPdf,
                    contentDescription = "Export saved chat to PDF",
                    tint = ChampagneGold
                )
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete saved chat",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatPdfExportModalSheet(
    state: ChatPdfExportState,
    onDismiss: () -> Unit,
    onSharePdf: (ExportedChatPdfResult) -> Unit,
    onOpenPdf: (ExportedChatPdfResult) -> Unit,
    onSaveCopy: (ExportedChatPdfResult) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (state) {
                is ChatPdfExportState.Idle -> Unit

                is ChatPdfExportState.Exporting -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(vertical = 20.dp)
                    ) {
                        CircularProgressIndicator(
                            color = ChampagneGold,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(24.dp)
                        )
                        Column {
                            Text(
                                text = "Generating Chat PDF",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = state.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                is ChatPdfExportState.Error -> {
                    Text(
                        text = "PDF Export Failed",
                        style = MaterialTheme.typography.titleLarge,
                        color = RoseError
                    )
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ChampagneGold,
                            contentColor = ObsidianVoid
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Close", fontWeight = FontWeight.Bold)
                    }
                }

                is ChatPdfExportState.Ready -> {
                    val res = state.result
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = ChampagneGold.copy(alpha = 0.18f),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.PictureAsPdf,
                                        contentDescription = "PDF ready",
                                        tint = ChampagneGold,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (res.isSingleResponse) "Response PDF Ready" else "Transcript PDF Ready",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "${res.pageCount} page${if (res.pageCount == 1) "" else "s"} · ${res.exchangeCount} exchange${if (res.exchangeCount == 1) "" else "s"} · ${ChatStorageManager.formatBytes(res.fileSizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldVerified
                                )
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close PDF preview"
                            )
                        }
                    }

                    // Live rendered A4 page previews
                    if (res.previewBitmaps.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(250.dp)
                                .testTag("exported_pdf_preview_row")
                        ) {
                            itemsIndexed(res.previewBitmaps) { pageIdx, bitmap ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.45f)),
                                    shadowElevation = 4.dp,
                                    modifier = Modifier
                                        .height(242.dp)
                                        .aspectRatio(595f / 842f)
                                ) {
                                    Box {
                                        Image(
                                            bitmap = bitmap.asImageBitmap(),
                                            contentDescription = "PDF page ${pageIdx + 1} preview",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Surface(
                                            shape = CircleShape,
                                            color = ObsidianVoid.copy(alpha = 0.78f),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(6.dp)
                                        ) {
                                            Text(
                                                text = "P.${pageIdx + 1}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ChampagneGold,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Primary Share button
                    Button(
                        onClick = { onSharePdf(res) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ChampagneGold,
                            contentColor = ObsidianVoid
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("share_exported_chat_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Share PDF", fontWeight = FontWeight.Bold)
                    }

                    // Secondary Save Copy & Open actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSaveCopy(res) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, CobaltElectric.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CobaltElectric),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("save_exported_chat_pdf_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Copy")
                        }

                        OutlinedButton(
                            onClick = { onOpenPdf(res) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ChampagneGold),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("open_exported_chat_pdf_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open PDF")
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }
    }
}

private fun formatRelativeTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Just now"
    return SimpleDateFormat("MMM dd · HH:mm", Locale.US).format(Date(timestampMs))
}
