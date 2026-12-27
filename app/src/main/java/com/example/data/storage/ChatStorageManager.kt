package com.example.data.storage

import android.content.Context
import com.example.data.search.GoogleAnswerSource
import com.example.data.search.GoogleNewsHeadline
import com.example.data.search.GoogleSearchCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

data class SavedChatTurn(
    val id: String,
    val query: String,
    val answerText: String = "",
    val answerMode: String = "Google Engine",
    val sources: List<GoogleAnswerSource> = emptyList(),
    val followUps: List<String> = emptyList(),
    val category: GoogleSearchCategory,
    val searchUrl: String,
    val headlines: List<GoogleNewsHeadline> = emptyList(),
    val timestampMs: Long = System.currentTimeMillis()
)

data class SavedChatThread(
    val id: String,
    val title: String,
    val lastQuery: String,
    val lastUrl: String,
    val lastCategory: GoogleSearchCategory,
    val turns: List<SavedChatTurn>,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val sizeBytes: Long
) {
    val turnCount: Int get() = turns.size
}

data class VaultRenewalNotice(
    val newCycleLabel: String,
    val clearedThreadCount: Int,
    val freedBytes: Long
)

data class ChatStorageStats(
    val usedBytes: Long = 0L,
    val maxBytes: Long = ChatStorageManager.MAX_STORAGE_BYTES,
    val threadCount: Int = 0,
    val totalTurns: Int = 0,
    val cycleLabel: String = "",
    val nextRenewalAtMs: Long = 0L,
    val daysUntilRenewal: Int = 0,
    val nextRenewalDateLabel: String = ""
) {
    val remainingBytes: Long get() = (maxBytes - usedBytes).coerceAtLeast(0L)
    val usageFraction: Float
        get() = if (maxBytes <= 0L) 0f else (usedBytes.toDouble() / maxBytes.toDouble()).toFloat().coerceIn(0f, 1f)
    val isNearLimit: Boolean get() = usageFraction >= 0.85f
    val isFull: Boolean get() = usedBytes >= maxBytes
}

data class VaultSnapshot(
    val threads: List<SavedChatThread>,
    val stats: ChatStorageStats,
    val renewalNotice: VaultRenewalNotice? = null
)

sealed interface ChatSaveResult {
    data class Saved(
        val thread: SavedChatThread,
        val stats: ChatStorageStats,
        val renewalNotice: VaultRenewalNotice? = null
    ) : ChatSaveResult

    data class LimitExceeded(
        val usedBytes: Long,
        val maxBytes: Long
    ) : ChatSaveResult
}

private data class VaultCycleMeta(
    val cycleKey: String,
    val cycleStartMs: Long,
    val nextRenewalAtMs: Long,
    val lastRenewedAtMs: Long,
    val renewalCount: Int
)

/**
 * Persistent on-device Chat Storage Vault with a strict 1 GB (1,073,741,824 bytes) monthly quota per user.
 * - Saves multi-turn Google Engine chats in app-private storage (zero Android storage permissions)
 *   so users can exit and continue any conversation right where they left off.
 * - Automatically renews at the start of every calendar month, clearing expired monthly storage
 *   and resetting the full 1.00 GB allowance.
 */
class ChatStorageManager(
    private val vaultDir: File,
    val maxBytes: Long = MAX_STORAGE_BYTES,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val MAX_STORAGE_BYTES: Long = 1024L * 1024L * 1024L // 1.00 GB
        private const val FILE_PREFIX = "thread_"
        private const val FILE_SUFFIX = ".json"
        private const val META_FILE_NAME = "vault_meta.json"
        private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L

        fun forUser(context: Context, userKey: String): ChatStorageManager {
            val safeKey = userKey
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .take(64)
                .ifBlank { "default_user" }
            val dir = File(context.applicationContext.filesDir, "chat_vault/$safeKey").apply {
                mkdirs()
            }
            return ChatStorageManager(vaultDir = dir, maxBytes = MAX_STORAGE_BYTES)
        }

        fun formatBytes(bytes: Long): String {
            val safe = bytes.coerceAtLeast(0L)
            return when {
                safe >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
                safe >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
                safe >= 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
                else -> "$safe B"
            }
        }
    }

    init {
        if (!vaultDir.exists()) {
            vaultDir.mkdirs()
        }
    }

    private fun threadFile(threadId: String): File {
        val safeId = threadId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(80)
        return File(vaultDir, "$FILE_PREFIX$safeId$FILE_SUFFIX")
    }

    private fun metaFile(): File = File(vaultDir, META_FILE_NAME)

    private fun listThreadFiles(): Array<File> {
        if (!vaultDir.exists()) return emptyArray()
        return vaultDir.listFiles { f ->
            f.isFile && f.name.startsWith(FILE_PREFIX) && f.name.endsWith(FILE_SUFFIX)
        } ?: emptyArray()
    }

    private fun buildCurrentCycleMeta(nowMs: Long, previousRenewalCount: Int): VaultCycleMeta {
        val startCal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nextCal = (startCal.clone() as Calendar).apply {
            add(Calendar.MONTH, 1)
        }
        val cycleKey = String.format(
            Locale.US,
            "%04d-%02d",
            startCal.get(Calendar.YEAR),
            startCal.get(Calendar.MONTH) + 1
        )
        return VaultCycleMeta(
            cycleKey = cycleKey,
            cycleStartMs = startCal.timeInMillis,
            nextRenewalAtMs = nextCal.timeInMillis,
            lastRenewedAtMs = nowMs,
            renewalCount = previousRenewalCount
        )
    }

    private fun readCycleMeta(): VaultCycleMeta? {
        val file = metaFile()
        if (!file.exists()) return null
        return try {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val cycleKey = obj.optString("cycleKey")
            val nextRenewal = obj.optLong("nextRenewalAtMs", 0L)
            if (cycleKey.isBlank() || nextRenewal <= 0L) return null
            VaultCycleMeta(
                cycleKey = cycleKey,
                cycleStartMs = obj.optLong("cycleStartMs", 0L),
                nextRenewalAtMs = nextRenewal,
                lastRenewedAtMs = obj.optLong("lastRenewedAtMs", 0L),
                renewalCount = obj.optInt("renewalCount", 0)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun writeCycleMeta(meta: VaultCycleMeta) {
        if (!vaultDir.exists()) vaultDir.mkdirs()
        val obj = JSONObject().apply {
            put("cycleKey", meta.cycleKey)
            put("cycleStartMs", meta.cycleStartMs)
            put("nextRenewalAtMs", meta.nextRenewalAtMs)
            put("lastRenewedAtMs", meta.lastRenewedAtMs)
            put("renewalCount", meta.renewalCount)
        }
        val target = metaFile()
        val tmp = File(vaultDir, "$META_FILE_NAME.tmp")
        tmp.writeText(obj.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(obj.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    /**
     * Ensures the vault matches the active calendar month.
     * If the stored cycle has expired (now >= nextRenewalAtMs or different YYYY-MM),
     * clears the previous month's chat files and resets the full 1.00 GB quota.
     */
    private fun ensureMonthlyCycle(): Pair<VaultCycleMeta, VaultRenewalNotice?> {
        val nowMs = clockMs()
        val currentTarget = buildCurrentCycleMeta(nowMs, previousRenewalCount = 0)
        val existing = readCycleMeta()

        if (existing == null) {
            writeCycleMeta(currentTarget)
            return currentTarget to null
        }

        val isExpired = nowMs >= existing.nextRenewalAtMs || existing.cycleKey != currentTarget.cycleKey
        if (!isExpired) {
            return existing to null
        }

        // Monthly renewal triggered: clear expired cycle's threads and restore full 1.00 GB
        val oldFiles = listThreadFiles()
        val freedBytes = oldFiles.sumOf { it.length() }
        val clearedCount = oldFiles.size
        oldFiles.forEach { it.delete() }

        val renewedMeta = currentTarget.copy(renewalCount = existing.renewalCount + 1)
        writeCycleMeta(renewedMeta)

        val cycleLabel = SimpleDateFormat("MMMM yyyy", Locale.US).format(Date(renewedMeta.cycleStartMs))
        val notice = VaultRenewalNotice(
            newCycleLabel = cycleLabel,
            clearedThreadCount = clearedCount,
            freedBytes = freedBytes
        )
        return renewedMeta to notice
    }

    suspend fun loadVault(): VaultSnapshot = withContext(Dispatchers.IO) {
        loadVaultBlocking()
    }

    fun loadVaultBlocking(): VaultSnapshot {
        val (meta, renewalNotice) = ensureMonthlyCycle()
        val threads = listThreadFiles()
            .mapNotNull { file -> parseThreadFile(file) }
            .sortedByDescending { it.updatedAtMs }
        val stats = computeStats(threads, meta)
        return VaultSnapshot(
            threads = threads,
            stats = stats,
            renewalNotice = renewalNotice
        )
    }

    suspend fun getThread(threadId: String): SavedChatThread? = withContext(Dispatchers.IO) {
        ensureMonthlyCycle()
        val file = threadFile(threadId)
        if (!file.exists()) null else parseThreadFile(file)
    }

    suspend fun appendTurn(
        existingThreadId: String?,
        query: String,
        answerText: String = "",
        answerMode: String = "Google Engine",
        sources: List<GoogleAnswerSource> = emptyList(),
        followUps: List<String> = emptyList(),
        category: GoogleSearchCategory = GoogleSearchCategory.ALL,
        searchUrl: String = "",
        headlines: List<GoogleNewsHeadline> = emptyList()
    ): ChatSaveResult = withContext(Dispatchers.IO) {
        appendTurnBlocking(
            existingThreadId = existingThreadId,
            query = query,
            answerText = answerText,
            answerMode = answerMode,
            sources = sources,
            followUps = followUps,
            category = category,
            searchUrl = searchUrl,
            headlines = headlines
        )
    }

    fun appendTurnBlocking(
        existingThreadId: String?,
        query: String,
        answerText: String = "",
        answerMode: String = "Google Engine",
        sources: List<GoogleAnswerSource> = emptyList(),
        followUps: List<String> = emptyList(),
        category: GoogleSearchCategory = GoogleSearchCategory.ALL,
        searchUrl: String = "",
        headlines: List<GoogleNewsHeadline> = emptyList()
    ): ChatSaveResult {
        val (meta, renewalNotice) = ensureMonthlyCycle()
        val cleanQuery = query.trim()
        val now = clockMs()
        val existing = existingThreadId?.let { id ->
            val file = threadFile(id)
            if (file.exists()) parseThreadFile(file) else null
        }

        val targetId = existing?.id ?: "chat_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val newTurn = SavedChatTurn(
            id = "turn_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            query = cleanQuery,
            answerText = answerText,
            answerMode = answerMode,
            sources = sources.take(6),
            followUps = followUps.take(4),
            category = category,
            searchUrl = searchUrl,
            headlines = headlines.take(8),
            timestampMs = now
        )

        val updatedThread = if (existing != null) {
            existing.copy(
                lastQuery = cleanQuery,
                lastUrl = searchUrl,
                lastCategory = category,
                turns = existing.turns + newTurn,
                updatedAtMs = now
            )
        } else {
            SavedChatThread(
                id = targetId,
                title = cleanQuery.take(80).ifBlank { "Saved Chat" },
                lastQuery = cleanQuery,
                lastUrl = searchUrl,
                lastCategory = category,
                turns = listOf(newTurn),
                createdAtMs = now,
                updatedAtMs = now,
                sizeBytes = 0L
            )
        }

        return writeThreadWithQuotaCheck(updatedThread, meta, renewalNotice)
    }

    suspend fun updateLatestTurnHeadlines(
        threadId: String,
        turnId: String,
        headlines: List<GoogleNewsHeadline>
    ): ChatSaveResult? = withContext(Dispatchers.IO) {
        val (meta, renewalNotice) = ensureMonthlyCycle()
        val file = threadFile(threadId)
        if (!file.exists()) return@withContext null
        val existing = parseThreadFile(file) ?: return@withContext null
        val updatedTurns = existing.turns.map { turn ->
            if (turn.id == turnId) turn.copy(headlines = headlines.take(8)) else turn
        }
        writeThreadWithQuotaCheck(existing.copy(turns = updatedTurns), meta, renewalNotice)
    }

    suspend fun updateLastVisitedUrl(
        threadId: String,
        url: String
    ): ChatSaveResult? = withContext(Dispatchers.IO) {
        if (!url.startsWith("http")) return@withContext null
        val (meta, renewalNotice) = ensureMonthlyCycle()
        val file = threadFile(threadId)
        if (!file.exists()) return@withContext null
        val existing = parseThreadFile(file) ?: return@withContext null
        if (existing.lastUrl == url) return@withContext null
        writeThreadWithQuotaCheck(
            existing.copy(
                lastUrl = url,
                updatedAtMs = clockMs()
            ),
            meta,
            renewalNotice
        )
    }

    suspend fun deleteThread(threadId: String): VaultSnapshot = withContext(Dispatchers.IO) {
        deleteThreadBlocking(threadId)
    }

    fun deleteThreadBlocking(threadId: String): VaultSnapshot {
        val file = threadFile(threadId)
        if (file.exists()) {
            file.delete()
        }
        return loadVaultBlocking()
    }

    suspend fun clearAllThreads(): VaultSnapshot = withContext(Dispatchers.IO) {
        clearAllThreadsBlocking()
    }

    fun clearAllThreadsBlocking(): VaultSnapshot {
        listThreadFiles().forEach { it.delete() }
        return loadVaultBlocking()
    }

    private fun writeThreadWithQuotaCheck(
        thread: SavedChatThread,
        meta: VaultCycleMeta,
        renewalNotice: VaultRenewalNotice?
    ): ChatSaveResult {
        val targetFile = threadFile(thread.id)
        val existingFileSize = if (targetFile.exists()) targetFile.length() else 0L
        val currentTotalBytes = calculateVaultBytes()

        val serializedBytes = serializeThread(thread).toByteArray(Charsets.UTF_8)
        val projectedTotalBytes = (currentTotalBytes - existingFileSize).coerceAtLeast(0L) + serializedBytes.size.toLong()

        if (projectedTotalBytes > maxBytes) {
            return ChatSaveResult.LimitExceeded(
                usedBytes = currentTotalBytes,
                maxBytes = maxBytes
            )
        }

        if (!vaultDir.exists()) vaultDir.mkdirs()
        val tempFile = File(vaultDir, "${targetFile.name}.tmp")
        tempFile.writeBytes(serializedBytes)
        if (!tempFile.renameTo(targetFile)) {
            targetFile.writeBytes(serializedBytes)
            tempFile.delete()
        }

        val savedThread = thread.copy(sizeBytes = targetFile.length())
        val threads = listThreadFiles()
            .mapNotNull { parseThreadFile(it) }
            .sortedByDescending { it.updatedAtMs }
        val stats = computeStats(threads, meta)
        return ChatSaveResult.Saved(
            thread = savedThread,
            stats = stats,
            renewalNotice = renewalNotice
        )
    }

    private fun calculateVaultBytes(): Long = listThreadFiles().sumOf { it.length() }

    private fun computeStats(threads: List<SavedChatThread>, meta: VaultCycleMeta): ChatStorageStats {
        val nowMs = clockMs()
        val used = threads.sumOf { it.sizeBytes }
        val turns = threads.sumOf { it.turns.size }
        val remainingMs = (meta.nextRenewalAtMs - nowMs).coerceAtLeast(0L)
        val daysLeft = ((remainingMs + MILLIS_PER_DAY - 1L) / MILLIS_PER_DAY).toInt().coerceAtLeast(1)
        val cycleLabel = SimpleDateFormat("MMM yyyy", Locale.US).format(Date(meta.cycleStartMs))
        val nextDateLabel = SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(meta.nextRenewalAtMs))

        return ChatStorageStats(
            usedBytes = used,
            maxBytes = maxBytes,
            threadCount = threads.size,
            totalTurns = turns,
            cycleLabel = cycleLabel,
            nextRenewalAtMs = meta.nextRenewalAtMs,
            daysUntilRenewal = daysLeft,
            nextRenewalDateLabel = nextDateLabel
        )
    }

    private fun serializeThread(thread: SavedChatThread): String {
        val root = JSONObject().apply {
            put("id", thread.id)
            put("title", thread.title)
            put("lastQuery", thread.lastQuery)
            put("lastUrl", thread.lastUrl)
            put("lastCategory", thread.lastCategory.name)
            put("createdAtMs", thread.createdAtMs)
            put("updatedAtMs", thread.updatedAtMs)
            val turnsArr = JSONArray()
            thread.turns.forEach { turn ->
                val turnObj = JSONObject().apply {
                    put("id", turn.id)
                    put("query", turn.query)
                    put("answerText", turn.answerText)
                    put("answerMode", turn.answerMode)
                    put("category", turn.category.name)
                    put("searchUrl", turn.searchUrl)
                    put("timestampMs", turn.timestampMs)

                    val sArr = JSONArray()
                    turn.sources.forEach { src ->
                        sArr.put(
                            JSONObject().apply {
                                put("title", src.title)
                                put("url", src.url)
                                put("sourceName", src.sourceName)
                                put("snippet", src.snippet)
                            }
                        )
                    }
                    put("sources", sArr)

                    val fArr = JSONArray()
                    turn.followUps.forEach { f -> fArr.put(f) }
                    put("followUps", fArr)

                    val hArr = JSONArray()
                    turn.headlines.forEach { h ->
                        hArr.put(
                            JSONObject().apply {
                                put("title", h.title)
                                put("url", h.url)
                                put("source", h.source)
                                put("publishedAt", h.publishedAt)
                            }
                        )
                    }
                    put("headlines", hArr)
                }
                turnsArr.put(turnObj)
            }
            put("turns", turnsArr)
        }
        return root.toString()
    }

    private fun parseThreadFile(file: File): SavedChatThread? {
        return try {
            val raw = file.readText(Charsets.UTF_8)
            val root = JSONObject(raw)
            val id = root.optString("id").ifBlank { return null }
            val title = root.optString("title").ifBlank { "Saved Chat" }
            val lastQuery = root.optString("lastQuery", title)
            val lastUrl = root.optString("lastUrl", "")
            val lastCat = runCatching {
                GoogleSearchCategory.valueOf(root.optString("lastCategory", GoogleSearchCategory.ALL.name))
            }.getOrDefault(GoogleSearchCategory.ALL)
            val createdAt = root.optLong("createdAtMs", file.lastModified())
            val updatedAt = root.optLong("updatedAtMs", file.lastModified())

            val turnsArr = root.optJSONArray("turns")
            val turns = mutableListOf<SavedChatTurn>()
            if (turnsArr != null) {
                for (i in 0 until turnsArr.length()) {
                    val obj = turnsArr.optJSONObject(i) ?: continue
                    val cat = runCatching {
                        GoogleSearchCategory.valueOf(obj.optString("category", GoogleSearchCategory.ALL.name))
                    }.getOrDefault(GoogleSearchCategory.ALL)
                    val hArr = obj.optJSONArray("headlines")
                    val headlines = mutableListOf<GoogleNewsHeadline>()
                    if (hArr != null) {
                        for (j in 0 until hArr.length()) {
                            val hObj = hArr.optJSONObject(j) ?: continue
                            val hTitle = hObj.optString("title")
                            val hUrl = hObj.optString("url")
                            if (hTitle.isNotBlank() && hUrl.startsWith("http")) {
                                headlines.add(
                                    GoogleNewsHeadline(
                                        title = hTitle,
                                        url = hUrl,
                                        source = hObj.optString("source", "Google News"),
                                        publishedAt = hObj.optString("publishedAt", "")
                                    )
                                )
                            }
                        }
                    }
                    val sArr = obj.optJSONArray("sources")
                    val sources = mutableListOf<GoogleAnswerSource>()
                    if (sArr != null) {
                        for (k in 0 until sArr.length()) {
                            val sObj = sArr.optJSONObject(k) ?: continue
                            val sUrl = sObj.optString("url")
                            val sTitle = sObj.optString("title")
                            if (sTitle.isNotBlank() && sUrl.startsWith("http")) {
                                sources.add(
                                    GoogleAnswerSource(
                                        title = sTitle,
                                        url = sUrl,
                                        sourceName = sObj.optString("sourceName", "Google"),
                                        snippet = sObj.optString("snippet", "")
                                    )
                                )
                            }
                        }
                    }

                    val fArr = obj.optJSONArray("followUps")
                    val followUps = mutableListOf<String>()
                    if (fArr != null) {
                        for (k in 0 until fArr.length()) {
                            val fText = fArr.optString(k).trim()
                            if (fText.isNotBlank()) followUps.add(fText)
                        }
                    }

                    turns.add(
                        SavedChatTurn(
                            id = obj.optString("id", "turn_$i"),
                            query = obj.optString("query"),
                            answerText = obj.optString("answerText", ""),
                            answerMode = obj.optString("answerMode", "Google Engine"),
                            sources = sources,
                            followUps = followUps,
                            category = cat,
                            searchUrl = obj.optString("searchUrl"),
                            headlines = headlines,
                            timestampMs = obj.optLong("timestampMs", updatedAt)
                        )
                    )
                }
            }

            SavedChatThread(
                id = id,
                title = title,
                lastQuery = lastQuery,
                lastUrl = lastUrl,
                lastCategory = lastCat,
                turns = turns,
                createdAtMs = createdAt,
                updatedAtMs = updatedAt,
                sizeBytes = file.length()
            )
        } catch (_: Exception) {
            null
        }
    }
}
