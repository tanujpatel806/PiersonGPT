package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.auth.DiscordProfile
import com.example.data.model.ChatMessage
import com.example.data.model.ChatSession
import com.example.data.model.CreationRecord
import com.example.data.model.CreationType
import com.example.data.model.CreditCost
import com.example.data.model.CreditLedgerEntry
import com.example.data.model.SearchCitation
import com.example.data.model.SubscriptionTier
import com.example.data.model.UserProfile
import com.example.data.pricing.DynamicPricingEngine
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class PiersonFirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user profile observation." }
        val path = "users/$uid"
        emitAll(
            userDoc(uid).snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeChats(userId: String): Flow<List<ChatSession>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/chats"
        emitAll(
            userDoc(uid).collection("chats")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(userId: String, chatId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        require(chatId.isNotBlank())
        val path = "users/$uid/chats/$chatId/messages"
        emitAll(
            userDoc(uid).collection("chats").document(chatId).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCreations(userId: String): Flow<List<CreationRecord>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/creations"
        emitAll(
            userDoc(uid).collection("creations")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CreationRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCreditLedger(userId: String): Flow<List<CreditLedgerEntry>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/creditLedger"
        emitAll(
            userDoc(uid).collection("creditLedger")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(40)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CreditLedgerEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(): Result<Unit> {
        val currentUser = auth.currentUser
            ?: return Result.failure(IllegalStateException("Not signed in"))
        val uid = currentUser.uid
        val path = "users/$uid"
        return try {
            val docRef = userDoc(uid)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val detectedCountry = DynamicPricingEngine.detectDeviceCountryCode()
                val safeName = (currentUser.displayName ?: currentUser.email?.substringBefore("@") ?: "Pierson User")
                    .take(100).ifBlank { "Pierson User" }
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("displayName", safeName)
                    currentUser.email?.takeIf { it.isNotBlank() }?.let { put("email", it.take(160)) }
                    currentUser.photoUrl?.toString()?.takeIf { it.isNotBlank() }?.let { put("photoUrl", it.take(500)) }
                    put("planId", SubscriptionTier.FREE.id)
                    put("countryCode", detectedCountry)
                    put("creditsBalance", CreditCost.SIGNUP_STARTER_CREDITS.toLong())
                    put("totalCreditsUsed", 0L)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()

                val ledgerPayload = mapOf(
                    "actionType" to "SIGNUP_BONUS",
                    "description" to "Welcome to PiersonGPT (${CreditCost.SIGNUP_STARTER_CREDITS} starter credits)",
                    "delta" to CreditCost.SIGNUP_STARTER_CREDITS.toLong(),
                    "balanceAfter" to CreditCost.SIGNUP_STARTER_CREDITS.toLong(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.collection("creditLedger").document().set(ledgerPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun spendCredits(
        actionType: String,
        cost: Int,
        description: String
    ): Result<Long> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            require(cost in listOf(CreditCost.CHAT, CreditCost.IMAGE, CreditCost.PPTX, CreditCost.PDF)) {
                "Unsupported credit cost: $cost"
            }
            val docRef = userDoc(uid)
            path = docRef.path

            val newBalance = db.runTransaction { tx ->
                val snap = tx.get(docRef)
                val currentBalance = snap.getLong("creditsBalance") ?: 0L
                val currentUsed = snap.getLong("totalCreditsUsed") ?: 0L
                if (currentBalance < cost) {
                    throw InsufficientCreditsException(
                        required = cost,
                        available = currentBalance
                    )
                }
                val updatedBalance = currentBalance - cost
                val updatedUsed = currentUsed + cost
                tx.update(
                    docRef,
                    mapOf(
                        "creditsBalance" to updatedBalance,
                        "totalCreditsUsed" to updatedUsed,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                updatedBalance
            }.await()

            val ledgerRef = docRef.collection("creditLedger").document()
            ledgerRef.set(
                mapOf(
                    "actionType" to actionType,
                    "description" to description.take(200).ifBlank { actionType },
                    "delta" to -cost.toLong(),
                    "balanceAfter" to newBalance,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(newBalance)
        } catch (e: CancellationException) {
            throw e
        } catch (e: InsufficientCreditsException) {
            Result.failure(e)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun upgradeSubscriptionPlan(
        tier: SubscriptionTier,
        countryCode: String,
        formattedLocalPrice: String
    ): Result<Long> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid)
            path = docRef.path
            val safeCountry = countryCode.uppercase().take(4).ifBlank { "IN" }

            val newBalance = db.runTransaction { tx ->
                val snap = tx.get(docRef)
                val currentBalance = snap.getLong("creditsBalance") ?: 0L
                val grant = if (tier == SubscriptionTier.FREE) 0L else tier.monthlyCredits.toLong()
                val updatedBalance = (currentBalance + grant).coerceAtMost(10_000_000L)
                tx.update(
                    docRef,
                    mapOf(
                        "planId" to tier.id,
                        "creditsBalance" to updatedBalance,
                        "countryCode" to safeCountry,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                updatedBalance
            }.await()

            if (tier != SubscriptionTier.FREE) {
                val ledgerRef = docRef.collection("creditLedger").document()
                ledgerRef.set(
                    mapOf(
                        "actionType" to "PLAN_GRANT",
                        "description" to "${tier.displayName} activated ($formattedLocalPrice/mo · +${tier.monthlyCredits} credits)",
                        "delta" to tier.monthlyCredits.toLong(),
                        "balanceAfter" to newBalance,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(newBalance)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun linkDiscordProfile(profile: DiscordProfile): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "discordId" to profile.id.take(64),
                    "discordUsername" to profile.username.take(80),
                    "discordAvatarUrl" to profile.avatarUrl.take(500),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun unlinkDiscordProfile(): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "discordId" to "",
                    "discordUsername" to "",
                    "discordAvatarUrl" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCountryCode(countryCode: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "countryCode" to countryCode.uppercase().take(4).ifBlank { "IN" },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createChatSession(initialTitle: String): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/chats"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("chats").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "title" to initialTitle.trim().take(120).ifBlank { "New Chat" },
                    "lastMessagePreview" to "",
                    "messageCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun appendChatMessage(
        chatId: String,
        role: String,
        text: String,
        citations: List<SearchCitation> = emptyList(),
        searchGrounded: Boolean = false,
        creditsCharged: Int = 0,
        newTitleIfFirst: String? = null
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            val chatRef = userDoc(uid).collection("chats").document(chatId)
            val msgRef = chatRef.collection("messages").document()
            path = msgRef.path

            val safeCitations = citations.take(10).map { "${it.title.take(80)}||${it.url.take(300)}" }
            val msgPayload = buildMap<String, Any> {
                put("role", role)
                put("text", text.take(20000).ifBlank { " " })
                if (safeCitations.isNotEmpty()) {
                    put("citations", safeCitations)
                }
                put("searchGrounded", searchGrounded)
                put("creditsCharged", creditsCharged.coerceIn(0, 5).toLong())
                put("createdAt", FieldValue.serverTimestamp())
            }
            msgRef.set(msgPayload).await()

            val chatUpdate = buildMap<String, Any> {
                newTitleIfFirst?.trim()?.take(120)?.takeIf { it.isNotBlank() }?.let { put("title", it) }
                put("lastMessagePreview", text.replace("\n", " ").take(280))
                put("messageCount", FieldValue.increment(1))
                put("updatedAt", FieldValue.serverTimestamp())
            }
            chatRef.update(chatUpdate).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteChatSession(chatId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/chats/$chatId"
        return try {
            val uid = requireUserId()
            val chatRef = userDoc(uid).collection("chats").document(chatId)
            path = chatRef.path
            chatRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun recordCreation(
        type: CreationType,
        title: String,
        prompt: String,
        localFilePath: String,
        engineLabel: String
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/creations"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("creations").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "type" to type.id,
                    "title" to title.trim().take(140).ifBlank { type.label },
                    "prompt" to prompt.trim().take(2000).ifBlank { title.take(200) },
                    "localFilePath" to localFilePath.take(500),
                    "engineLabel" to engineLabel.take(100),
                    "creditsUsed" to type.creditCost.toLong(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCreation(creationId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/creations/$creationId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("creations").document(creationId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}

class InsufficientCreditsException(
    val required: Int,
    val available: Long
) : Exception("You need $required credits for this action, but you currently have $available.")
