package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.auth.DiscordProfile
import com.example.data.model.CreationRecord
import com.example.data.model.CreationType
import com.example.data.model.CreditCost
import com.example.data.model.CreditLedgerEntry
import com.example.data.model.SubscriptionTier
import com.example.data.model.UserProfile
import com.example.data.pricing.BillingCycle
import com.example.data.pricing.CountryEconomicProfile
import com.example.data.pricing.DetectedUserLocation
import com.example.data.pricing.DynamicPricingEngine
import com.example.data.pricing.LocationCurrencyDetector
import com.example.data.repository.InsufficientCreditsException
import com.example.data.repository.PiersonFirestoreRepository
import com.example.data.search.GoogleNewsHeadline
import com.example.data.search.GoogleSearchCategory
import com.example.data.search.GoogleSearchEngine
import com.example.data.storage.ChatSaveResult
import com.example.data.storage.ChatStorageManager
import com.example.data.storage.ChatStorageStats
import com.example.data.storage.SavedChatThread
import com.example.data.storage.SavedChatTurn
import com.example.data.storage.VaultRenewalNotice
import com.example.data.studio.ChatTranscriptPdfExporter
import com.example.data.studio.DeckTheme
import com.example.data.studio.ExportedChatPdfResult
import com.example.data.studio.GeneratedDeckResult
import com.example.data.studio.GeneratedPdfResult
import com.example.data.studio.NativePdfGenerator
import com.example.data.studio.NativePowerPointGenerator
import com.example.data.studio.PdfTemplateStyle
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

sealed interface PdfStudioState {
    data object Idle : PdfStudioState
    data object Generating : PdfStudioState
    data class Ready(val result: GeneratedPdfResult) : PdfStudioState
    data class Notice(val message: String) : PdfStudioState
}

sealed interface PptxStudioState {
    data object Idle : PptxStudioState
    data object Generating : PptxStudioState
    data class Ready(val result: GeneratedDeckResult) : PptxStudioState
    data class Notice(val message: String) : PptxStudioState
}

sealed interface ChatPdfExportState {
    data object Idle : ChatPdfExportState
    data class Exporting(val label: String) : ChatPdfExportState
    data class Ready(val result: ExportedChatPdfResult) : ChatPdfExportState
    data class Error(val message: String) : ChatPdfExportState
}

data class InsufficientCreditPrompt(
    val actionLabel: String,
    val requiredCredits: Int,
    val availableCredits: Long
)

class PiersonViewModel(
    private val repository: PiersonFirestoreRepository?,
    private val googleEngine: GoogleSearchEngine,
    private val chatStorage: ChatStorageManager,
    private val currentUserId: String?,
    private val discordSessionProfile: DiscordProfile?
) : ViewModel() {

    val isGoogleCloudSynced: Boolean = currentUserId != null && repository != null

    companion object {
        private const val TAG = "PiersonVM"
        private const val STOP_TIMEOUT_MS = 5000L

        fun factory(
            context: Context,
            databaseId: String,
            currentUserId: String?,
            discordSessionProfile: DiscordProfile?
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val repo = if (currentUserId != null) {
                    PiersonFirestoreRepository(FirebaseFirestore.getInstance(databaseId))
                } else {
                    null
                }
                val vaultUserKey = currentUserId ?: "discord_${discordSessionProfile?.id.orEmpty()}"
                PiersonViewModel(
                    repository = repo,
                    googleEngine = GoogleSearchEngine(),
                    chatStorage = ChatStorageManager.forUser(context.applicationContext, vaultUserKey),
                    currentUserId = currentUserId,
                    discordSessionProfile = discordSessionProfile
                )
            }
        }
    }

    // Local session state used ONLY when user signed in via Discord without linking Google Cloud Sync yet
    private val _localProfile = MutableStateFlow(
        discordSessionProfile?.let { dp ->
            UserProfile(
                userId = "discord_${dp.id}",
                displayName = dp.displayName.ifBlank { dp.username },
                email = dp.email ?: "@${dp.username}",
                photoUrl = dp.avatarUrl,
                planId = SubscriptionTier.FREE.id,
                creditsBalance = CreditCost.SIGNUP_STARTER_CREDITS.toLong(),
                totalCreditsUsed = 0L,
                countryCode = DynamicPricingEngine.detectDeviceCountryCode(),
                discordId = dp.id,
                discordUsername = dp.username,
                discordAvatarUrl = dp.avatarUrl
            )
        }
    )
    private val _localCreations = MutableStateFlow<List<CreationRecord>>(emptyList())
    private val _localLedger = MutableStateFlow(
        if (discordSessionProfile != null && currentUserId == null) {
            listOf(
                CreditLedgerEntry(
                    id = "starter_${UUID.randomUUID()}",
                    actionType = "SIGNUP_BONUS",
                    description = "Welcome to PiersonGPT (💎 ${CreditCost.SIGNUP_STARTER_CREDITS} starter credits)",
                    delta = CreditCost.SIGNUP_STARTER_CREDITS.toLong(),
                    balanceAfter = CreditCost.SIGNUP_STARTER_CREDITS.toLong(),
                    createdAt = Timestamp.now()
                )
            )
        } else {
            emptyList()
        }
    )

    val profileState: StateFlow<DataUiState<UserProfile?>> =
        if (currentUserId != null && repository != null) {
            repository.observeUserProfile(currentUserId)
                .map<UserProfile?, DataUiState<UserProfile?>> { DataUiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val root = firestoreError ?: error
                    Log.w(TAG, "Error observing profile", root)
                    emit(DataUiState.Error(root.message ?: "Failed to load profile"))
                }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)
        } else {
            _localProfile
                .map<UserProfile?, DataUiState<UserProfile?>> { DataUiState.Success(it) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Success(_localProfile.value))
        }

    val creations: StateFlow<List<CreationRecord>> =
        if (currentUserId != null && repository != null) {
            repository.observeCreations(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing creations", firestoreError ?: error)
                    emit(emptyList())
                }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())
        } else {
            _localCreations.asStateFlow()
        }

    val creditLedger: StateFlow<List<CreditLedgerEntry>> =
        if (currentUserId != null && repository != null) {
            repository.observeCreditLedger(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing credit ledger", firestoreError ?: error)
                    emit(emptyList())
                }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())
        } else {
            _localLedger.asStateFlow()
        }

    // 1 GB Persistent Saved Chat Vault State
    private val _savedThreads = MutableStateFlow<List<SavedChatThread>>(emptyList())
    val savedThreads: StateFlow<List<SavedChatThread>> = _savedThreads.asStateFlow()

    private val _chatStorageStats = MutableStateFlow(ChatStorageStats(maxBytes = ChatStorageManager.MAX_STORAGE_BYTES))
    val chatStorageStats: StateFlow<ChatStorageStats> = _chatStorageStats.asStateFlow()

    private val _activeThread = MutableStateFlow<SavedChatThread?>(null)
    val activeThread: StateFlow<SavedChatThread?> = _activeThread.asStateFlow()

    private val _storageLimitWarning = MutableStateFlow<String?>(null)
    val storageLimitWarning: StateFlow<String?> = _storageLimitWarning.asStateFlow()

    // Pure Live Google Answer Bot State (Zero Gemini, Zero Quota)
    private val _chatTurns = MutableStateFlow<List<SavedChatTurn>>(emptyList())
    val chatTurns: StateFlow<List<SavedChatTurn>> = _chatTurns.asStateFlow()

    private val _pendingUserQuestion = MutableStateFlow<String?>(null)
    val pendingUserQuestion: StateFlow<String?> = _pendingUserQuestion.asStateFlow()

    private val _isBotAnswering = MutableStateFlow(false)
    val isBotAnswering: StateFlow<Boolean> = _isBotAnswering.asStateFlow()

    private val _activeSearchCategory = MutableStateFlow(GoogleSearchCategory.ALL)
    val activeSearchCategory: StateFlow<GoogleSearchCategory> = _activeSearchCategory.asStateFlow()

    private val _autocompleteSuggestions = MutableStateFlow<List<String>>(emptyList())
    val autocompleteSuggestions: StateFlow<List<String>> = _autocompleteSuggestions.asStateFlow()

    private var suggestionJob: Job? = null
    private var answerJob: Job? = null

    private val _chatPdfExportState = MutableStateFlow<ChatPdfExportState>(ChatPdfExportState.Idle)
    val chatPdfExportState: StateFlow<ChatPdfExportState> = _chatPdfExportState.asStateFlow()

    // On-Device Native Studio States (PDF & PowerPoint only — zero Gemini)
    private val _pdfStudioState = MutableStateFlow<PdfStudioState>(PdfStudioState.Idle)
    val pdfStudioState: StateFlow<PdfStudioState> = _pdfStudioState.asStateFlow()

    private val _pptxStudioState = MutableStateFlow<PptxStudioState>(PptxStudioState.Idle)
    val pptxStudioState: StateFlow<PptxStudioState> = _pptxStudioState.asStateFlow()

    // Dynamic Pricing & Real-Time Location state
    private val _selectedCountry = MutableStateFlow(
        DynamicPricingEngine.countryForCode(DynamicPricingEngine.detectDeviceCountryCode())
    )
    val selectedCountry: StateFlow<CountryEconomicProfile> = _selectedCountry.asStateFlow()

    private val _detectedLocation = MutableStateFlow<DetectedUserLocation?>(null)
    val detectedLocation: StateFlow<DetectedUserLocation?> = _detectedLocation.asStateFlow()

    private val _isDetectingLocation = MutableStateFlow(false)
    val isDetectingLocation: StateFlow<Boolean> = _isDetectingLocation.asStateFlow()

    private val _billingCycle = MutableStateFlow(BillingCycle.MONTHLY)
    val billingCycle: StateFlow<BillingCycle> = _billingCycle.asStateFlow()

    private val _liveFxLoaded = MutableStateFlow(false)
    val liveFxLoaded: StateFlow<Boolean> = _liveFxLoaded.asStateFlow()

    private val _fxTimestampLabel = MutableStateFlow(DynamicPricingEngine.lastUpdatedTimestampLabel)
    val fxTimestampLabel: StateFlow<String> = _fxTimestampLabel.asStateFlow()

    private val _includeGovtTax = MutableStateFlow(true)
    val includeGovtTax: StateFlow<Boolean> = _includeGovtTax.asStateFlow()

    // Global banners & insufficient credit dialog
    private val _insufficientCredits = MutableStateFlow<InsufficientCreditPrompt?>(null)
    val insufficientCredits: StateFlow<InsufficientCreditPrompt?> = _insufficientCredits.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    init {
        viewModelScope.launch {
            refreshSavedChatVault()
        }
        if (repository != null) {
            viewModelScope.launch {
                repository.ensureUserProfile()
            }
        }
        viewModelScope.launch {
            val fxOk = DynamicPricingEngine.refreshLiveFxRates()
            _liveFxLoaded.value = fxOk
            _fxTimestampLabel.value = DynamicPricingEngine.lastUpdatedTimestampLabel
        }
        viewModelScope.launch {
            _isDetectingLocation.value = true
            val detected = LocationCurrencyDetector.detectLocation(context = null, preferDeviceLocation = false)
            _detectedLocation.value = detected
            val matched = DynamicPricingEngine.countryForCode(detected.countryCode)
            _selectedCountry.value = matched
            _isDetectingLocation.value = false
        }
    }

    private suspend fun refreshSavedChatVault() {
        val snapshot = chatStorage.loadVault()
        _savedThreads.value = snapshot.threads
        _chatStorageStats.value = snapshot.stats
        if (!snapshot.stats.isFull) {
            _storageLimitWarning.value = null
        }
        handleVaultRenewalNotice(snapshot.renewalNotice, snapshot.threads)
    }

    fun checkMonthlyVaultRenewal() {
        viewModelScope.launch {
            refreshSavedChatVault()
        }
    }

    private fun handleVaultRenewalNotice(
        notice: VaultRenewalNotice?,
        currentThreads: List<SavedChatThread>
    ) {
        if (notice == null) return
        val activeId = _activeThread.value?.id
        if (activeId != null && currentThreads.none { it.id == activeId }) {
            _activeThread.value = null
            _chatTurns.value = emptyList()
        }
        val freedText = if (notice.freedBytes > 0L) {
            " (${ChatStorageManager.formatBytes(notice.freedBytes)} freed)"
        } else {
            ""
        }
        _bannerMessage.value = "Monthly Chat Vault renewed for ${notice.newCycleLabel}$freedText · Fresh 1.00 GB ready!"
    }

    private fun spendCreditsLocalOrCloud(
        actionType: String,
        cost: Int,
        description: String,
        onResult: suspend (Result<Long>) -> Unit
    ) {
        viewModelScope.launch {
            if (repository != null) {
                onResult(repository.spendCredits(actionType, cost, description))
            } else {
                val cur = _localProfile.value
                val available = cur?.creditsBalance ?: 0L
                if (available < cost) {
                    onResult(Result.failure(InsufficientCreditsException(cost, available)))
                    return@launch
                }
                val newBal = available - cost
                val newUsed = (cur?.totalCreditsUsed ?: 0L) + cost
                _localProfile.value = cur?.copy(creditsBalance = newBal, totalCreditsUsed = newUsed)
                val entry = CreditLedgerEntry(
                    id = "local_${UUID.randomUUID()}",
                    actionType = actionType,
                    description = description,
                    delta = -cost.toLong(),
                    balanceAfter = newBal,
                    createdAt = Timestamp.now()
                )
                _localLedger.value = listOf(entry) + _localLedger.value
                onResult(Result.success(newBal))
            }
        }
    }

    fun consumeBanner() {
        _bannerMessage.value = null
    }

    fun showBanner(message: String) {
        _bannerMessage.value = message
    }

    fun dismissInsufficientCredits() {
        _insufficientCredits.value = null
    }

    fun dismissStorageLimitWarning() {
        _storageLimitWarning.value = null
    }

    // --- Autonomous Google Answer Bot + 1 GB Monthly Saved Chat Vault ---

    fun updateSearchSuggestions(rawQuery: String) {
        suggestionJob?.cancel()
        val clean = rawQuery.trim()
        if (clean.length < 2) {
            _autocompleteSuggestions.value = emptyList()
            return
        }
        suggestionJob = viewModelScope.launch {
            delay(220L)
            _autocompleteSuggestions.value = googleEngine.fetchAutocompleteSuggestions(clean)
        }
    }

    fun selectSearchCategory(category: GoogleSearchCategory) {
        _activeSearchCategory.value = category
    }

    fun submitGoogleSearch(
        rawQuery: String,
        category: GoogleSearchCategory = _activeSearchCategory.value,
        startNewThread: Boolean = false
    ) {
        askGoogleBot(rawQuery, category, startNewThread)
    }

    /**
     * Bot searches Google & live web sources on behalf of the user and answers directly
     * inside the conversation, saving the full Q&A turn into the 1 GB monthly vault.
     */
    fun askGoogleBot(
        rawQuestion: String,
        category: GoogleSearchCategory = _activeSearchCategory.value,
        startNewThread: Boolean = false
    ) {
        val question = rawQuestion.trim()
        if (question.isBlank() || _isBotAnswering.value) return

        _autocompleteSuggestions.value = emptyList()
        _activeSearchCategory.value = category

        if (startNewThread) {
            _activeThread.value = null
            _chatTurns.value = emptyList()
        }

        val previousQuery = _chatTurns.value.lastOrNull()?.query
        val targetThreadId = if (startNewThread) null else _activeThread.value?.id

        _pendingUserQuestion.value = question
        _isBotAnswering.value = true

        answerJob?.cancel()
        answerJob = viewModelScope.launch {
            try {
                val botAnswer = googleEngine.answerQuestion(
                    question = question,
                    category = category,
                    previousUserQuery = previousQuery
                )

                when (
                    val saveRes = chatStorage.appendTurn(
                        existingThreadId = targetThreadId,
                        query = question,
                        answerText = botAnswer.answerText,
                        answerMode = botAnswer.answerMode,
                        sources = botAnswer.sources,
                        followUps = botAnswer.followUpSuggestions,
                        category = category,
                        searchUrl = botAnswer.searchUrl,
                        headlines = botAnswer.headlines
                    )
                ) {
                    is ChatSaveResult.Saved -> {
                        _activeThread.value = saveRes.thread
                        _chatTurns.value = saveRes.thread.turns
                        _chatStorageStats.value = saveRes.stats
                        _storageLimitWarning.value = null
                        saveRes.renewalNotice?.let { notice ->
                            handleVaultRenewalNotice(notice, listOf(saveRes.thread))
                        }
                        refreshSavedChatVault()

                        // Mirror Q&A summary into Firestore when signed in with Google
                        if (repository != null && targetThreadId == null) {
                            val created = repository.createChatSession(question.take(80))
                            created.getOrNull()?.let { sessionId ->
                                repository.appendChatMessage(
                                    chatId = sessionId,
                                    role = "user",
                                    text = question,
                                    searchGrounded = true,
                                    creditsCharged = 0
                                )
                                repository.appendChatMessage(
                                    chatId = sessionId,
                                    role = "model",
                                    text = botAnswer.answerText.take(1500),
                                    searchGrounded = true,
                                    creditsCharged = 0
                                )
                            }
                        }
                    }

                    is ChatSaveResult.LimitExceeded -> {
                        // Still display the live answer in the conversation even if vault is full
                        val tempTurn = SavedChatTurn(
                            id = "ephemeral_${UUID.randomUUID().toString().take(10)}",
                            query = question,
                            answerText = botAnswer.answerText,
                            answerMode = botAnswer.answerMode,
                            sources = botAnswer.sources,
                            followUps = botAnswer.followUpSuggestions,
                            category = category,
                            searchUrl = botAnswer.searchUrl,
                            headlines = botAnswer.headlines,
                            timestampMs = System.currentTimeMillis()
                        )
                        _chatTurns.value = _chatTurns.value + tempTurn
                        val usedText = ChatStorageManager.formatBytes(saveRes.usedBytes)
                        val maxText = ChatStorageManager.formatBytes(saveRes.maxBytes)
                        val nextRenewal = _chatStorageStats.value.nextRenewalDateLabel
                        val renewalHint = if (nextRenewal.isNotBlank()) " or wait for renewal on $nextRenewal" else ""
                        val warning = "1 GB monthly vault limit reached ($usedText / $maxText). Delete an older chat$renewalHint."
                        _storageLimitWarning.value = warning
                        _bannerMessage.value = warning
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Google bot answer error", e)
                val fallbackTurn = SavedChatTurn(
                    id = "err_${UUID.randomUUID().toString().take(8)}",
                    query = question,
                    answerText = "I couldn't reach Google right now (${e.localizedMessage ?: "network error"}). Please check your connection and try again.",
                    answerMode = "Connection Notice",
                    category = category,
                    searchUrl = googleEngine.buildSearchUrl(question, category),
                    timestampMs = System.currentTimeMillis()
                )
                _chatTurns.value = _chatTurns.value + fallbackTurn
            } finally {
                _pendingUserQuestion.value = null
                _isBotAnswering.value = false
            }
        }
    }

    /**
     * Resumes a previously saved conversation right where the user left off.
     * Follow-up questions continue appending to this saved thread inside the 1 GB monthly vault.
     */
    fun continueSavedThread(threadId: String) {
        answerJob?.cancel()
        _pendingUserQuestion.value = null
        _isBotAnswering.value = false
        viewModelScope.launch {
            val thread = chatStorage.getThread(threadId)
            if (thread == null) {
                refreshSavedChatVault()
                return@launch
            }
            _activeThread.value = thread
            _chatTurns.value = thread.turns
            _activeSearchCategory.value = thread.lastCategory
            _bannerMessage.value = "Continuing \"${thread.title.take(36)}\" (${thread.turnCount} saved turns)"
        }
    }

    fun startNewChat() {
        answerJob?.cancel()
        _activeThread.value = null
        _chatTurns.value = emptyList()
        _pendingUserQuestion.value = null
        _isBotAnswering.value = false
        _autocompleteSuggestions.value = emptyList()
    }

    fun deleteSavedThread(threadId: String) {
        viewModelScope.launch {
            if (_activeThread.value?.id == threadId) {
                startNewChat()
            }
            val snapshot = chatStorage.deleteThread(threadId)
            _savedThreads.value = snapshot.threads
            _chatStorageStats.value = snapshot.stats
            if (!snapshot.stats.isFull) {
                _storageLimitWarning.value = null
            }
            handleVaultRenewalNotice(snapshot.renewalNotice, snapshot.threads)
            if (snapshot.renewalNotice == null) {
                _bannerMessage.value = "Saved chat deleted · ${ChatStorageManager.formatBytes(snapshot.stats.usedBytes)} / 1.00 GB used"
            }
        }
    }

    fun clearAllSavedChats() {
        viewModelScope.launch {
            startNewChat()
            val snapshot = chatStorage.clearAllThreads()
            _savedThreads.value = snapshot.threads
            _chatStorageStats.value = snapshot.stats
            _storageLimitWarning.value = null
            handleVaultRenewalNotice(snapshot.renewalNotice, snapshot.threads)
            if (snapshot.renewalNotice == null) {
                _bannerMessage.value = "Cleared saved chat vault · 1.00 GB available"
            }
        }
    }

    // --- Export Chat Transcripts & Bot Responses to PDF (Free, On-Device) ---

    fun dismissChatPdfExport() {
        _chatPdfExportState.value = ChatPdfExportState.Idle
    }

    fun exportActiveChatToPdf(context: Context) {
        val turns = _chatTurns.value
        if (turns.isEmpty()) {
            _bannerMessage.value = "Ask a question first before exporting a chat PDF."
            return
        }
        val title = _activeThread.value?.title?.ifBlank { null }
            ?: turns.first().query.take(64)
        runChatPdfExport(
            context = context,
            title = title,
            turns = turns,
            isSingleResponse = false,
            progressLabel = "Formatting ${turns.size} exchange${if (turns.size == 1) "" else "s"} to A4 PDF…"
        )
    }

    fun exportSingleTurnToPdf(context: Context, turn: SavedChatTurn) {
        runChatPdfExport(
            context = context,
            title = turn.query.take(64).ifBlank { "PiersonGPT Response" },
            turns = listOf(turn),
            isSingleResponse = true,
            progressLabel = "Formatting response to A4 PDF…"
        )
    }

    fun exportSavedThreadToPdf(context: Context, threadId: String) {
        val appContext = context.applicationContext
        _chatPdfExportState.value = ChatPdfExportState.Exporting("Loading saved chat transcript…")
        viewModelScope.launch {
            val thread = chatStorage.getThread(threadId)
            if (thread == null || thread.turns.isEmpty()) {
                _chatPdfExportState.value = ChatPdfExportState.Error("This saved chat has no messages to export.")
                return@launch
            }
            runChatPdfExport(
                context = appContext,
                title = thread.title,
                turns = thread.turns,
                isSingleResponse = false,
                progressLabel = "Exporting \"${thread.title.take(36)}\" (${thread.turnCount} turns)…"
            )
        }
    }

    fun saveExportedPdfToUri(context: Context, sourceFile: File, destinationUri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openOutputStream(destinationUri)?.use { out ->
                        sourceFile.inputStream().use { input ->
                            input.copyTo(out)
                        }
                    } ?: error("Could not open destination file.")
                }
            }
            _bannerMessage.value = if (result.isSuccess) {
                "Saved PDF transcript to your device."
            } else {
                "Could not save PDF: ${result.exceptionOrNull()?.localizedMessage ?: "unknown error"}"
            }
        }
    }

    private fun runChatPdfExport(
        context: Context,
        title: String,
        turns: List<SavedChatTurn>,
        isSingleResponse: Boolean,
        progressLabel: String
    ) {
        val appContext = context.applicationContext
        val author = (profileState.value as? DataUiState.Success)?.data?.displayName?.ifBlank { null }
            ?: discordSessionProfile?.displayName?.ifBlank { null }
            ?: "PiersonGPT Member"

        _chatPdfExportState.value = ChatPdfExportState.Exporting(progressLabel)
        viewModelScope.launch {
            try {
                val exported = ChatTranscriptPdfExporter.exportTranscript(
                    context = appContext,
                    title = title,
                    turns = turns,
                    exportedBy = author,
                    isSingleResponse = isSingleResponse
                )
                _chatPdfExportState.value = ChatPdfExportState.Ready(exported)
            } catch (e: CancellationException) {
                _chatPdfExportState.value = ChatPdfExportState.Idle
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat PDF export failed", e)
                _chatPdfExportState.value = ChatPdfExportState.Error(
                    e.localizedMessage ?: "Could not export chat transcript to PDF."
                )
            }
        }
    }

    // --- On-Device Native PDF Studio (Zero Gemini, Zero Quota) ---

    fun generatePdf(
        context: Context,
        title: String,
        topicPrompt: String,
        authorName: String,
        template: PdfTemplateStyle,
        targetPages: Int
    ) {
        val cleanTitle = title.trim().ifBlank { topicPrompt.trim().take(54) }
        if (cleanTitle.isBlank() || _pdfStudioState.value is PdfStudioState.Generating) return

        val available = (profileState.value as? DataUiState.Success)?.data?.creditsBalance ?: 0L
        if (available < CreditCost.PDF) {
            _insufficientCredits.value = InsufficientCreditPrompt("PDF Generation", CreditCost.PDF, available)
            return
        }

        _pdfStudioState.value = PdfStudioState.Generating
        val appContext = context.applicationContext
        val brief = topicPrompt.ifBlank { cleanTitle }

        viewModelScope.launch {
            try {
                val result = NativePdfGenerator.generatePdf(
                    context = appContext,
                    title = cleanTitle,
                    topicPrompt = brief,
                    authorName = authorName,
                    template = template,
                    targetPages = targetPages
                )
                _pdfStudioState.value = PdfStudioState.Ready(result)

                spendCreditsLocalOrCloud(
                    actionType = "PDF",
                    cost = CreditCost.PDF,
                    description = "PDF (${template.label}): ${cleanTitle.take(45)}"
                ) { _ -> }

                if (repository != null) {
                    repository.recordCreation(
                        type = CreationType.PDF,
                        title = cleanTitle,
                        prompt = brief,
                        localFilePath = result.file.absolutePath,
                        engineLabel = result.engineLabel
                    )
                } else {
                    val rec = CreationRecord(
                        id = "local_${UUID.randomUUID()}",
                        type = CreationType.PDF.name,
                        title = cleanTitle,
                        prompt = brief,
                        localFilePath = result.file.absolutePath,
                        creditsUsed = CreditCost.PDF.toLong(),
                        engineLabel = result.engineLabel,
                        createdAt = Timestamp.now()
                    )
                    _localCreations.value = listOf(rec) + _localCreations.value
                }
                _bannerMessage.value = "PDF ready (${result.pageCount} pages · -💎 ${CreditCost.PDF})"
            } catch (e: CancellationException) {
                _pdfStudioState.value = PdfStudioState.Idle
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "PDF generation failed", e)
                _pdfStudioState.value = PdfStudioState.Notice(
                    e.localizedMessage ?: "Could not generate PDF. No 💎 credit was charged."
                )
            }
        }
    }

    // --- On-Device Native PowerPoint Studio (Zero Gemini, Zero Quota) ---

    fun generatePowerPoint(
        context: Context,
        title: String,
        topicPrompt: String,
        audience: String,
        slideCount: Int,
        theme: DeckTheme
    ) {
        val cleanTitle = title.trim().ifBlank { topicPrompt.trim().take(54) }
        if (cleanTitle.isBlank() || _pptxStudioState.value is PptxStudioState.Generating) return

        val available = (profileState.value as? DataUiState.Success)?.data?.creditsBalance ?: 0L
        if (available < CreditCost.PPTX) {
            _insufficientCredits.value = InsufficientCreditPrompt("PowerPoint Generation", CreditCost.PPTX, available)
            return
        }

        _pptxStudioState.value = PptxStudioState.Generating
        val appContext = context.applicationContext
        val brief = topicPrompt.ifBlank { cleanTitle }

        viewModelScope.launch {
            try {
                val result = NativePowerPointGenerator.generatePptx(
                    context = appContext,
                    title = cleanTitle,
                    topicPrompt = brief,
                    audience = audience,
                    slideCount = slideCount,
                    theme = theme
                )
                _pptxStudioState.value = PptxStudioState.Ready(result)

                spendCreditsLocalOrCloud(
                    actionType = "PPTX",
                    cost = CreditCost.PPTX,
                    description = "PowerPoint ($slideCount slides): ${cleanTitle.take(42)}"
                ) { _ -> }

                if (repository != null) {
                    repository.recordCreation(
                        type = CreationType.PPTX,
                        title = cleanTitle,
                        prompt = brief,
                        localFilePath = result.file.absolutePath,
                        engineLabel = result.engineLabel
                    )
                } else {
                    val rec = CreationRecord(
                        id = "local_${UUID.randomUUID()}",
                        type = CreationType.PPTX.name,
                        title = cleanTitle,
                        prompt = brief,
                        localFilePath = result.file.absolutePath,
                        creditsUsed = CreditCost.PPTX.toLong(),
                        engineLabel = result.engineLabel,
                        createdAt = Timestamp.now()
                    )
                    _localCreations.value = listOf(rec) + _localCreations.value
                }
                _bannerMessage.value = "PowerPoint ready (${result.slides.size} slides · -💎 ${CreditCost.PPTX})"
            } catch (e: CancellationException) {
                _pptxStudioState.value = PptxStudioState.Idle
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "PowerPoint generation failed", e)
                _pptxStudioState.value = PptxStudioState.Notice(
                    e.localizedMessage ?: "Could not build PowerPoint. No 💎 credit was charged."
                )
            }
        }
    }

    // --- Dynamic Pricing & Account ---

    fun selectCountry(country: CountryEconomicProfile) {
        _selectedCountry.value = country
        viewModelScope.launch {
            if (repository != null) {
                repository.updateCountryCode(country.countryCode)
            } else {
                _localProfile.value = _localProfile.value?.copy(countryCode = country.countryCode)
            }
        }
    }

    fun selectBillingCycle(cycle: BillingCycle) {
        _billingCycle.value = cycle
    }

    fun detectUserLocation(context: Context, preferDeviceLocation: Boolean) {
        if (_isDetectingLocation.value) return
        viewModelScope.launch {
            _isDetectingLocation.value = true
            val detected = LocationCurrencyDetector.detectLocation(
                context = context.applicationContext,
                preferDeviceLocation = preferDeviceLocation
            )
            _detectedLocation.value = detected
            val country = DynamicPricingEngine.countryForCode(detected.countryCode)
            _selectedCountry.value = country
            val fxOk = DynamicPricingEngine.refreshLiveFxRates(forceRefresh = true)
            _liveFxLoaded.value = fxOk
            _fxTimestampLabel.value = DynamicPricingEngine.lastUpdatedTimestampLabel
            if (repository != null) {
                repository.updateCountryCode(country.countryCode)
            } else {
                _localProfile.value = _localProfile.value?.copy(countryCode = country.countryCode)
            }
            _isDetectingLocation.value = false
            _bannerMessage.value = "Detected ${country.flagEmoji} ${country.countryName} (${country.currencyCode}) via ${detected.source.label}"
        }
    }

    fun toggleGovtTax(include: Boolean) {
        _includeGovtTax.value = include
    }

    fun refreshFxRates() {
        viewModelScope.launch {
            val refreshed = DynamicPricingEngine.refreshLiveFxRates(forceRefresh = true)
            _liveFxLoaded.value = refreshed
            _fxTimestampLabel.value = DynamicPricingEngine.lastUpdatedTimestampLabel
            _bannerMessage.value = if (refreshed) {
                "Updated live currency exchange rates (${DynamicPricingEngine.lastUpdatedTimestampLabel})."
            } else {
                "Using cached macro economic baseline rates."
            }
        }
    }

    fun activatePlan(tier: SubscriptionTier) {
        val currentPlan = (profileState.value as? DataUiState.Success)?.data?.tier
        if (currentPlan == tier) {
            _bannerMessage.value = "${tier.displayName} is already your active plan."
            return
        }
        val country = _selectedCountry.value
        val cycle = _billingCycle.value
        val quote = DynamicPricingEngine.calculateQuote(tier, country, _includeGovtTax.value, cycle)

        viewModelScope.launch {
            if (repository != null) {
                val res = repository.upgradeSubscriptionPlan(
                    tier = tier,
                    countryCode = country.countryCode,
                    formattedLocalPrice = "${quote.formattedPrice} (${cycle.label})"
                )
                if (res.isSuccess) {
                    val creditNote = if (tier == SubscriptionTier.FREE) "" else " · +💎 ${tier.monthlyCredits} added"
                    _bannerMessage.value = "Switched to ${tier.displayName} (${quote.formattedPrice}${cycle.periodSuffix})$creditNote"
                } else {
                    _bannerMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to update subscription."
                }
            } else {
                val cur = _localProfile.value
                val grant = if (tier == SubscriptionTier.FREE) 0L else tier.monthlyCredits.toLong()
                val newBal = (cur?.creditsBalance ?: 0L) + grant
                _localProfile.value = cur?.copy(
                    planId = tier.id,
                    creditsBalance = newBal,
                    countryCode = country.countryCode
                )
                if (grant > 0L) {
                    _localLedger.value = listOf(
                        CreditLedgerEntry(
                            id = "plan_${UUID.randomUUID()}",
                            actionType = "PLAN_UPGRADE",
                            description = "${tier.displayName} activated (${quote.formattedPrice}${cycle.periodSuffix} · +💎 $grant)",
                            delta = grant,
                            balanceAfter = newBal,
                            createdAt = Timestamp.now()
                        )
                    ) + _localLedger.value
                }
                val creditNote = if (grant == 0L) "" else " · +💎 $grant added"
                _bannerMessage.value = "Switched to ${tier.displayName} (${quote.formattedPrice}${cycle.periodSuffix})$creditNote"
            }
        }
    }

    fun linkDiscordAccount(discordProfile: DiscordProfile) {
        viewModelScope.launch {
            if (repository != null) {
                val res = repository.linkDiscordProfile(discordProfile)
                _bannerMessage.value = if (res.isSuccess) {
                    "Linked Discord account @${discordProfile.username}"
                } else {
                    res.exceptionOrNull()?.localizedMessage ?: "Could not save Discord link."
                }
            } else {
                _localProfile.value = _localProfile.value?.copy(
                    displayName = discordProfile.displayName.ifBlank { discordProfile.username },
                    photoUrl = discordProfile.avatarUrl,
                    discordId = discordProfile.id,
                    discordUsername = discordProfile.username,
                    discordAvatarUrl = discordProfile.avatarUrl
                )
                _bannerMessage.value = "Connected Discord @${discordProfile.username}"
            }
        }
    }

    fun unlinkDiscordAccount() {
        viewModelScope.launch {
            if (repository != null) {
                val res = repository.unlinkDiscordProfile()
                _bannerMessage.value = if (res.isSuccess) {
                    "Discord account unlinked."
                } else {
                    res.exceptionOrNull()?.localizedMessage ?: "Could not unlink Discord."
                }
            } else {
                _bannerMessage.value = "Sign out to disconnect your active Discord session."
            }
        }
    }

    fun deleteCreation(creationId: String) {
        viewModelScope.launch {
            if (repository != null) {
                repository.deleteCreation(creationId)
            } else {
                _localCreations.value = _localCreations.value.filterNot { it.id == creationId }
            }
        }
    }
}
