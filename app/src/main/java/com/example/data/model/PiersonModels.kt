package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

object CreditCost {
    const val CHAT = 1
    const val IMAGE = 2
    const val PPTX = 4
    const val PDF = 5
    const val SIGNUP_STARTER_CREDITS = 25
}

enum class SubscriptionTier(
    val id: String,
    val displayName: String,
    val basePriceInr: Double,
    val monthlyCredits: Int,
    val tagline: String,
    val highlights: List<String>
) {
    FREE(
        id = "FREE",
        displayName = "Starter",
        basePriceInr = 0.0,
        monthlyCredits = 25,
        tagline = "Explore PiersonGPT essentials",
        highlights = listOf(
            "25 starter credits included",
            "Unlimited live Google Search Engine",
            "On-device PDF & PowerPoint studio"
        )
    ),
    GO(
        id = "GO",
        displayName = "PiersonGPT Go",
        basePriceInr = 99.0,
        monthlyCredits = 150,
        tagline = "Everyday creators & students",
        highlights = listOf(
            "150 credits every month",
            "Unlimited Google Web, News & Scholar",
            "Full on-device PDF & PPTX Studio exports",
            "Dynamic regional pricing & tax invoice"
        )
    ),
    PRO(
        id = "PRO",
        displayName = "PiersonGPT Pro",
        basePriceInr = 399.0,
        monthlyCredits = 800,
        tagline = "Power users, developers & analysts",
        highlights = listOf(
            "800 credits every month",
            "Synced Google Engine search history",
            "Multi-page Executive PDF & 10-slide Decks",
            "Discord Pro link badge & cloud history"
        )
    ),
    BUSINESS(
        id = "BUSINESS",
        displayName = "PiersonGPT Business",
        basePriceInr = 10000.0,
        monthlyCredits = 25000,
        tagline = "Enterprise teams & agencies",
        highlights = listOf(
            "25,000 credits every month",
            "Unlimited Google Search Engine & Plugins",
            "Commercial rights on Studio exports",
            "Macro-indexed corporate tax compliance"
        )
    );

    companion object {
        fun fromId(raw: String?): SubscriptionTier =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: FREE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Pierson User",
    val email: String = "",
    val photoUrl: String = "",
    val discordId: String = "",
    val discordUsername: String = "",
    val discordAvatarUrl: String = "",
    val planId: String = SubscriptionTier.FREE.id,
    val countryCode: String = "IN",
    val creditsBalance: Long = CreditCost.SIGNUP_STARTER_CREDITS.toLong(),
    val totalCreditsUsed: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val tier: SubscriptionTier get() = SubscriptionTier.fromId(planId)
    val discordLinked: Boolean get() = discordId.isNotBlank() && discordUsername.isNotBlank()
}

@Keep
@IgnoreExtraProperties
data class ChatSession(
    @DocumentId val id: String = "",
    val title: String = "New Chat",
    val lastMessagePreview: String = "",
    val messageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val role: String = "user",
    val text: String = "",
    val citations: List<String> = emptyList(),
    val searchGrounded: Boolean = false,
    val creditsCharged: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun parsedCitations(): List<SearchCitation> = citations.mapNotNull { entry ->
        val parts = entry.split("||", limit = 2)
        if (parts.size == 2 && parts[1].startsWith("http")) {
            SearchCitation(title = parts[0].ifBlank { "Source" }, url = parts[1])
        } else {
            null
        }
    }
}

data class SearchCitation(
    val title: String,
    val url: String
)

enum class CreationType(val id: String, val creditCost: Int, val label: String) {
    IMAGE("IMAGE", CreditCost.IMAGE, "Image"),
    PPTX("PPTX", CreditCost.PPTX, "PowerPoint"),
    PDF("PDF", CreditCost.PDF, "PDF");

    companion object {
        fun fromId(raw: String?): CreationType =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: IMAGE
    }
}

@Keep
@IgnoreExtraProperties
data class CreationRecord(
    @DocumentId val id: String = "",
    val type: String = CreationType.IMAGE.id,
    val title: String = "",
    val prompt: String = "",
    val localFilePath: String = "",
    val engineLabel: String = "",
    val creditsUsed: Long = CreditCost.IMAGE.toLong(),
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val creationType: CreationType get() = CreationType.fromId(type)
}

@Keep
@IgnoreExtraProperties
data class CreditLedgerEntry(
    @DocumentId val id: String = "",
    val actionType: String = "CHAT",
    val description: String = "",
    val delta: Long = 0L,
    val balanceAfter: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)
