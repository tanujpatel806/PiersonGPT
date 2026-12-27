package com.example.data.search

import android.text.Html
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

enum class GoogleSearchCategory(
    val label: String,
    val tbmParam: String?
) {
    ALL("All", null),
    NEWS("News", "nws"),
    IMAGES("Images", "isch"),
    VIDEOS("Videos", "vid"),
    SCHOLAR("Scholar", null)
}

data class GoogleNewsHeadline(
    val title: String,
    val url: String,
    val source: String,
    val publishedAt: String
)

data class GoogleAnswerSource(
    val title: String,
    val url: String,
    val sourceName: String,
    val snippet: String = ""
)

data class GoogleBotAnswer(
    val answerText: String,
    val sources: List<GoogleAnswerSource>,
    val followUpSuggestions: List<String>,
    val searchUrl: String,
    val headlines: List<GoogleNewsHeadline>,
    val answerMode: String = "Google Engine"
)

private data class WebSearchSnippet(
    val title: String,
    val url: String,
    val snippet: String,
    val sourceName: String
)

private data class WikiSummaryResult(
    val title: String,
    val extract: String,
    val url: String
)

private data class InstantAnswerResult(
    val heading: String,
    val abstractText: String,
    val directAnswer: String,
    val sourceUrl: String,
    val sourceName: String,
    val relatedFacts: List<Pair<String, String>>
)

/**
 * Autonomous Google Search & Answer Bot Engine (zero Gemini, zero API quota limits).
 * The bot itself searches Google Web, Google News RSS, Wikipedia, Instant Answers,
 * Dictionary, Live FX, and Open-Meteo Weather in real time, then synthesizes a direct,
 * conversational answer with cited sources and follow-up questions.
 */
class GoogleSearchEngine {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val browserUserAgent =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val apiUserAgent = "PiersonGPT-Android/1.0 (GoogleEngineBot)"

    fun buildSearchUrl(
        query: String,
        category: GoogleSearchCategory = GoogleSearchCategory.ALL
    ): String {
        val clean = query.trim()
        if (clean.isBlank()) return "https://www.google.com/"
        val encoded = URLEncoder.encode(clean, "UTF-8")
        return when (category) {
            GoogleSearchCategory.SCHOLAR -> "https://scholar.google.com/scholar?q=$encoded"
            else -> buildString {
                append("https://www.google.com/search?q=")
                append(encoded)
                category.tbmParam?.let { tbm ->
                    append("&tbm=")
                    append(tbm)
                }
            }
        }
    }

    /**
     * Autonomous bot pipeline: takes the user's natural question, searches Google & live web
     * knowledge sources in parallel, and compiles a clear direct answer with citations.
     */
    suspend fun answerQuestion(
        question: String,
        category: GoogleSearchCategory = GoogleSearchCategory.ALL,
        previousUserQuery: String? = null
    ): GoogleBotAnswer = withContext(Dispatchers.IO) {
        val rawQuestion = question.trim()
        val effectiveQuery = resolveContextualQuery(rawQuestion, previousUserQuery)
        val googleUrl = buildSearchUrl(effectiveQuery, category)

        // 1. Conversational greetings / identity
        checkConversationalReply(rawQuestion, googleUrl)?.let { return@withContext it }

        // 2. Local exact time/date queries
        checkDateTimeQuery(rawQuestion, googleUrl)?.let { return@withContext it }

        // 3. Exact math / percentage solver
        checkMathQuery(rawQuestion, googleUrl)?.let { return@withContext it }

        // 4. Live currency conversion via live FX rates
        checkCurrencyQuery(rawQuestion, googleUrl)?.let { return@withContext it }

        // 5. Live weather lookup via Open-Meteo
        checkWeatherQuery(rawQuestion, googleUrl)?.let { return@withContext it }

        // 6. Live dictionary definition lookup
        checkDictionaryQuery(rawQuestion, googleUrl)?.let { return@withContext it }

        // 7. Full parallel live Google Search + Google News + Wikipedia + Instant Answer + Suggestions
        val cleanedTopic = extractCoreTopic(effectiveQuery)
        val isNewsIntent = category == GoogleSearchCategory.NEWS || isNewsOrCurrentEventsQuery(effectiveQuery)

        coroutineScope {
            val googleWebDeferred = async { fetchGoogleWebResults(effectiveQuery) }
            val googleNewsDeferred = async { fetchGoogleNewsHeadlines(effectiveQuery) }
            val wikiDeferred = async {
                if (category == GoogleSearchCategory.NEWS) null
                else fetchWikipediaAnswer(effectiveQuery, cleanedTopic)
            }
            val instantDeferred = async {
                if (category == GoogleSearchCategory.NEWS) null
                else fetchInstantAnswer(cleanedTopic.ifBlank { effectiveQuery })
            }
            val suggestionsDeferred = async { fetchAutocompleteSuggestions(effectiveQuery) }

            val webResults = googleWebDeferred.await()
            val newsHeadlines = googleNewsDeferred.await()
            val wiki = wikiDeferred.await()
            val instant = instantDeferred.await()
            val rawSuggestions = suggestionsDeferred.await()

            synthesizeAnswer(
                originalQuestion = rawQuestion,
                effectiveQuery = effectiveQuery,
                category = category,
                isNewsIntent = isNewsIntent,
                googleUrl = googleUrl,
                webResults = webResults,
                newsHeadlines = newsHeadlines,
                wiki = wiki,
                instant = instant,
                suggestions = rawSuggestions
            )
        }
    }

    suspend fun fetchAutocompleteSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()
        try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val request = Request.Builder()
                .url("https://suggestqueries.google.com/complete/search?client=firefox&q=$encoded")
                .header("User-Agent", browserUserAgent)
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@withContext emptyList()
                val root = JSONArray(body)
                if (root.length() < 2) return@withContext emptyList()
                val suggestions = root.optJSONArray(1) ?: return@withContext emptyList()
                buildList {
                    for (i in 0 until minOf(suggestions.length(), 6)) {
                        val item = suggestions.optString(i).trim()
                        if (item.isNotBlank() && !item.equals(clean, ignoreCase = true)) {
                            add(item)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchGoogleNewsHeadlines(query: String): List<GoogleNewsHeadline> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val request = Request.Builder()
                .url("https://news.google.com/rss/search?q=$encoded&hl=en-US&gl=US&ceid=US:en")
                .header("User-Agent", browserUserAgent)
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                val xml = response.body?.string().orEmpty()
                if (xml.isBlank()) return@withContext emptyList()
                parseGoogleNewsRss(xml)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // --- Live Google Web Search Scraper (Lightweight HTML) ---

    private fun fetchGoogleWebResults(query: String): List<WebSearchSnippet> {
        return try {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val request = Request.Builder()
                .url("https://www.google.com/search?q=$encoded&hl=en&gl=us&gbv=1&num=6")
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept-Language", "en-US,en;q=0.9")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val html = response.body?.string().orEmpty()
                if (html.isBlank() || html.contains("unusual traffic", ignoreCase = true)) {
                    return emptyList()
                }
                parseGoogleBasicHtml(html)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseGoogleBasicHtml(html: String): List<WebSearchSnippet> {
        val results = mutableListOf<WebSearchSnippet>()
        val seenUrls = HashSet<String>()

        // Match classic Google gbv=1 organic link blocks: /url?q=https://...
        val linkPattern = Regex(
            """<a[^>]+href="/url\?q=(https?://[^"&]+)[^"]*"[^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val matches = linkPattern.findAll(html).toList()

        for (match in matches) {
            if (results.size >= 5) break
            val rawUrl = runCatching { URLDecoder.decode(match.groupValues[1], "UTF-8") }.getOrNull() ?: continue
            if (!rawUrl.startsWith("http")) continue
            val host = extractHostName(rawUrl)
            if (host.contains("google.com") || host.contains("gstatic.com") || host.contains("accounts.google")) {
                continue
            }
            if (!seenUrls.add(rawUrl)) continue

            val title = stripHtml(match.groupValues[2]).trim()
            if (title.length < 4) continue

            // Extract nearby snippet text immediately following this link block
            val tailStart = match.range.last + 1
            val tailEnd = minOf(html.length, tailStart + 1400)
            val windowHtml = html.substring(tailStart, tailEnd)
                .substringBefore("<a href=\"/url?q=")
            val cleanedWindow = stripHtml(windowHtml)
                .replace(title, "")
                .replace(Regex("""https?://\S+"""), "")
                .replace(Regex("""\s+"""), " ")
                .trim()

            val snippet = cleanedWindow
                .split(" · ", " › ")
                .maxByOrNull { it.length }
                .orEmpty()
                .take(280)
                .trim()

            results.add(
                WebSearchSnippet(
                    title = title.take(120),
                    url = rawUrl,
                    snippet = if (snippet.length >= 28) snippet else "",
                    sourceName = host.removePrefix("www.")
                )
            )
        }
        return results
    }

    // --- Live Wikipedia Search & Summary API ---

    private fun fetchWikipediaAnswer(fullQuery: String, coreTopic: String): WikiSummaryResult? {
        val candidates = listOf(coreTopic, fullQuery)
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()

        for (searchTerm in candidates) {
            try {
                val encoded = URLEncoder.encode(searchTerm, "UTF-8")
                val searchReq = Request.Builder()
                    .url("https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=3&utf8=1&format=json")
                    .header("User-Agent", apiUserAgent)
                    .get()
                    .build()

                val topPage = client.newCall(searchReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val arr = root.optJSONObject("query")?.optJSONArray("search") ?: return@use null
                    if (arr.length() == 0) return@use null

                    // Prefer result whose title best overlaps the core topic keywords
                    val topicTokens = extractKeywords(coreTopic.ifBlank { fullQuery })
                    var bestObj = arr.optJSONObject(0)
                    var bestScore = -1
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val t = obj.optString("title").lowercase(Locale.US)
                        if (t.contains("(disambiguation)")) continue
                        val score = topicTokens.count { token -> t.contains(token) } * 3 + (3 - i)
                        if (score > bestScore) {
                            bestScore = score
                            bestObj = obj
                        }
                    }
                    bestObj
                } ?: continue

                val pageId = topPage.optInt("pageid", -1)
                val pageTitle = topPage.optString("title")
                if (pageId <= 0 || pageTitle.isBlank()) continue

                // Fetch clean intro extract (up to 6 sentences)
                val extractReq = Request.Builder()
                    .url("https://en.wikipedia.org/w/api.php?action=query&prop=extracts|info&inprop=url&exintro=1&explaintext=1&exsentences=6&pageids=$pageId&format=json")
                    .header("User-Agent", apiUserAgent)
                    .get()
                    .build()

                val summary = client.newCall(extractReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val pageObj = root.optJSONObject("query")
                        ?.optJSONObject("pages")
                        ?.optJSONObject(pageId.toString())
                        ?: return@use null
                    val extract = pageObj.optString("extract").trim()
                    val fullUrl = pageObj.optString("fullurl").ifBlank {
                        "https://en.wikipedia.org/wiki/${URLEncoder.encode(pageTitle.replace(" ", "_"), "UTF-8")}"
                    }
                    if (extract.length < 40) return@use null
                    WikiSummaryResult(title = pageTitle, extract = extract, url = fullUrl)
                }

                if (summary != null && isRelevantToQuery(fullQuery, coreTopic, summary.title, summary.extract)) {
                    return summary
                }
            } catch (_: Exception) {
                // Try next candidate
            }
        }
        return null
    }

    // --- Live Instant Answer API (DuckDuckGo) ---

    private fun fetchInstantAnswer(query: String): InstantAnswerResult? {
        if (query.isBlank()) return null
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
                .header("User-Agent", apiUserAgent)
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                val heading = json.optString("Heading").trim()
                val abstractText = json.optString("AbstractText").trim()
                val directAnswer = json.optString("Answer").trim()
                    .ifBlank { json.optString("Definition").trim() }
                val sourceUrl = json.optString("AbstractURL").trim()
                    .ifBlank { json.optString("DefinitionURL").trim() }
                val sourceName = json.optString("AbstractSource").trim()
                    .ifBlank { "Web Reference" }

                val related = mutableListOf<Pair<String, String>>()
                val topics = json.optJSONArray("RelatedTopics")
                if (topics != null) {
                    for (i in 0 until minOf(topics.length(), 4)) {
                        val obj = topics.optJSONObject(i) ?: continue
                        val text = obj.optString("Text").trim()
                        val url = obj.optString("FirstURL").trim()
                        if (text.length > 25 && url.startsWith("http")) {
                            related.add(text to url)
                        }
                    }
                }

                if (abstractText.isBlank() && directAnswer.isBlank() && related.isEmpty()) {
                    null
                } else {
                    InstantAnswerResult(
                        heading = heading,
                        abstractText = abstractText,
                        directAnswer = directAnswer,
                        sourceUrl = sourceUrl,
                        sourceName = sourceName,
                        relatedFacts = related
                    )
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    // --- Answer Synthesis ---

    private fun synthesizeAnswer(
        originalQuestion: String,
        effectiveQuery: String,
        category: GoogleSearchCategory,
        isNewsIntent: Boolean,
        googleUrl: String,
        webResults: List<WebSearchSnippet>,
        newsHeadlines: List<GoogleNewsHeadline>,
        wiki: WikiSummaryResult?,
        instant: InstantAnswerResult?,
        suggestions: List<String>
    ): GoogleBotAnswer {
        val sources = mutableListOf<GoogleAnswerSource>()
        val seenSourceUrls = HashSet<String>()

        fun addSource(title: String, url: String, sourceName: String, snippet: String = "") {
            if (url.startsWith("http") && seenSourceUrls.add(url) && sources.size < 6) {
                sources.add(
                    GoogleAnswerSource(
                        title = title.take(100),
                        url = url,
                        sourceName = sourceName.ifBlank { extractHostName(url) },
                        snippet = snippet.take(160)
                    )
                )
            }
        }

        val sections = mutableListOf<String>()

        // Gather best primary answer based on intent
        if (isNewsIntent && newsHeadlines.isNotEmpty()) {
            val leadLines = buildString {
                append("Here are the latest updates from Google News for \"")
                append(originalQuestion)
                append("\":\n\n")
                newsHeadlines.take(4).forEachIndexed { index, item ->
                    append("${index + 1}. ${item.title}")
                    val meta = listOf(item.source, item.publishedAt).filter { it.isNotBlank() }.joinToString(" · ")
                    if (meta.isNotBlank()) {
                        append(" ($meta)")
                    }
                    if (index < minOf(newsHeadlines.size, 4) - 1) append("\n")
                }
            }
            sections.add(leadLines)
            newsHeadlines.take(4).forEach { h ->
                addSource(h.title, h.url, h.source, h.publishedAt)
            }

            // Add concise background context if available
            val bg = wiki?.extract?.let { pickBestSentences(it, effectiveQuery, maxSentences = 2) }
            if (!bg.isNullOrBlank()) {
                sections.add("Background: $bg")
                addSource(wiki.title, wiki.url, "Wikipedia", bg)
            }
        } else {
            // Knowledge / Factual / Direct Q&A path
            val directParts = mutableListOf<String>()

            if (instant != null && instant.directAnswer.isNotBlank()) {
                directParts.add(instant.directAnswer)
                if (instant.sourceUrl.isNotBlank()) {
                    addSource(
                        instant.heading.ifBlank { originalQuestion },
                        instant.sourceUrl,
                        instant.sourceName,
                        instant.directAnswer
                    )
                }
            }

            // Use top Google Search snippet if clean and informative
            val topGoogleSnippet = webResults.firstOrNull { it.snippet.length >= 45 }
            if (topGoogleSnippet != null) {
                if (directParts.isEmpty()) {
                    directParts.add(topGoogleSnippet.snippet)
                }
                webResults.take(3).forEach { w ->
                    addSource(w.title, w.url, w.sourceName, w.snippet)
                }
            }

            // Use Wikipedia focused sentences (very strong for who/what/when/where/why/how questions)
            if (wiki != null) {
                val focused = pickBestSentences(wiki.extract, effectiveQuery, maxSentences = 3)
                if (focused.isNotBlank()) {
                    if (directParts.none { similarText(it, focused) }) {
                        directParts.add(focused)
                    }
                    addSource(wiki.title, wiki.url, "Wikipedia", focused)
                }
            } else if (instant != null && instant.abstractText.isNotBlank()) {
                val focused = pickBestSentences(instant.abstractText, effectiveQuery, maxSentences = 3)
                if (focused.isNotBlank() && directParts.none { similarText(it, focused) }) {
                    directParts.add(focused)
                }
                if (instant.sourceUrl.isNotBlank()) {
                    addSource(
                        instant.heading.ifBlank { originalQuestion },
                        instant.sourceUrl,
                        instant.sourceName,
                        focused
                    )
                }
            }

            if (directParts.isNotEmpty()) {
                sections.add(directParts.joinToString("\n\n"))
            }

            // Add additional key highlights from other Google web results or instant related facts
            val extraBullets = mutableListOf<String>()
            webResults.drop(if (topGoogleSnippet != null) 1 else 0).take(2).forEach { w ->
                if (w.snippet.length >= 35 && sections.none { it.contains(w.snippet.take(35)) }) {
                    extraBullets.add("• ${w.title}: ${w.snippet}")
                    addSource(w.title, w.url, w.sourceName, w.snippet)
                }
            }
            if (extraBullets.isEmpty() && instant != null && instant.relatedFacts.isNotEmpty() && directParts.isEmpty()) {
                instant.relatedFacts.take(3).forEach { (fact, url) ->
                    extraBullets.add("• $fact")
                    addSource(fact.take(70), url, extractHostName(url), fact)
                }
            }
            if (extraBullets.isNotEmpty()) {
                sections.add("Key findings from Google:\n" + extraBullets.joinToString("\n"))
            }

            // Include recent Google News highlights if relevant or if no encyclopedic summary was found
            if (newsHeadlines.isNotEmpty() && (sections.isEmpty() || category == GoogleSearchCategory.ALL)) {
                val newsCount = if (sections.isEmpty()) 4 else 2
                val header = if (sections.isEmpty()) {
                    "Based on live Google News results for \"$originalQuestion\":"
                } else {
                    "Recent coverage on Google News:"
                }
                val newsLines = buildString {
                    append(header)
                    append("\n")
                    newsHeadlines.take(newsCount).forEach { h ->
                        val src = if (h.source.isNotBlank()) " — ${h.source}" else ""
                        append("• ${h.title}$src\n")
                    }
                }.trim()
                sections.add(newsLines)
                newsHeadlines.take(newsCount).forEach { h ->
                    addSource(h.title, h.url, h.source, h.publishedAt)
                }
            }
        }

        val finalAnswer = if (sections.isNotEmpty()) {
            sections.joinToString("\n\n")
        } else {
            "I searched Google for \"$originalQuestion\", but live web snippets were limited for this exact phrasing. Try asking with a specific topic name or open the cited Google link below to inspect full pages."
        }

        val followUps = suggestions
            .filter { it.length in 4..70 && !it.equals(originalQuestion, ignoreCase = true) }
            .take(3)

        return GoogleBotAnswer(
            answerText = finalAnswer,
            sources = sources,
            followUpSuggestions = followUps,
            searchUrl = googleUrl,
            headlines = newsHeadlines,
            answerMode = if (isNewsIntent) "Google News Synthesis" else "Google Engine Answer"
        )
    }

    // --- Direct Instant Solvers (Greetings, Time, Math, FX, Weather, Dictionary) ---

    private fun checkConversationalReply(question: String, googleUrl: String): GoogleBotAnswer? {
        val lower = question.lowercase(Locale.US).trim().trimEnd('!', '.', '?')
        val reply = when {
            lower in setOf("hi", "hello", "hey", "yo", "sup", "good morning", "good afternoon", "good evening") ->
                "Hi! I'm PiersonGPT powered by Google Engine. Ask me any question — I'll search Google in real time and give you a direct answer with sources."
            lower.contains("who are you") || lower.contains("what are you") || lower.contains("what can you do") ->
                "I'm PiersonGPT, your live Google-powered assistant. Just ask any question — facts, latest news, definitions, weather, math, or live currency conversions — and I'll search Google for you and answer right here."
            lower in setOf("thanks", "thank you", "thx", "ty") ->
                "You're welcome! Ask another question anytime and I'll look it up on Google for you."
            else -> null
        } ?: return null

        return GoogleBotAnswer(
            answerText = reply,
            sources = emptyList(),
            followUpSuggestions = listOf(
                "Latest technology news today",
                "What is quantum computing?",
                "Convert 100 USD to INR"
            ),
            searchUrl = googleUrl,
            headlines = emptyList(),
            answerMode = "PiersonGPT Assistant"
        )
    }

    private fun checkDateTimeQuery(question: String, googleUrl: String): GoogleBotAnswer? {
        val lower = question.lowercase(Locale.US)
        val asksTime = lower.contains("what time is it") || lower == "time" || lower.contains("current time")
        val asksDate = lower.contains("what is today's date") || lower.contains("what is todays date") ||
            lower.contains("what date is") || lower.contains("today's date") || lower.contains("current date") ||
            lower == "date" || lower.contains("what day is today")

        if (!asksTime && !asksDate) return null
        // Let city-specific time queries go to web search
        if (Regex("""\bin\s+[a-z]{3,}""").containsMatchIn(lower)) return null

        val now = Date()
        val dateStr = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US).format(now)
        val timeStr = SimpleDateFormat("h:mm a z", Locale.US).format(now)
        val answer = when {
            asksTime && asksDate -> "Today is $dateStr, and the current local time is $timeStr."
            asksTime -> "The current local time is $timeStr ($dateStr)."
            else -> "Today is $dateStr."
        }
        return GoogleBotAnswer(
            answerText = answer,
            sources = emptyList(),
            followUpSuggestions = listOf("Top global news today", "Weather in New York"),
            searchUrl = googleUrl,
            headlines = emptyList(),
            answerMode = "Live Clock"
        )
    }

    private fun checkMathQuery(question: String, googleUrl: String): GoogleBotAnswer? {
        val lower = question.lowercase(Locale.US).trim()

        // Percentage query: "15% of 420" or "what is 20 percent of 350"
        val pctRegex = Regex("""(\d+(?:\.\d+)?)\s*(?:%|percent)\s+of\s+(\d+(?:\.\d+)?)""")
        pctRegex.find(lower)?.let { m ->
            val pct = m.groupValues[1].toDoubleOrNull() ?: return null
            val base = m.groupValues[2].toDoubleOrNull() ?: return null
            val res = (pct / 100.0) * base
            return GoogleBotAnswer(
                answerText = "${formatNumber(pct)}% of ${formatNumber(base)} is ${formatNumber(res)}.",
                sources = emptyList(),
                followUpSuggestions = emptyList(),
                searchUrl = googleUrl,
                headlines = emptyList(),
                answerMode = "Instant Calculator"
            )
        }

        // Standard math expression
        val candidate = lower
            .removePrefix("what is ")
            .removePrefix("calculate ")
            .removePrefix("compute ")
            .removePrefix("solve ")
            .removePrefix("evaluate ")
            .replace("×", "*")
            .replace("÷", "/")
            .replace("x", "*")
            .replace("plus", "+")
            .replace("minus", "-")
            .replace("times", "*")
            .replace("divided by", "/")
            .trimEnd('?', '=', ' ')
            .trim()

        val hasOperator = candidate.any { it in charArrayOf('+', '-', '*', '/', '^') } || candidate.contains("sqrt(")
        val validCharsOnly = candidate.matches(Regex("""^[0-9.\s+\-*/^()sqrt]+$"""))
        if (!hasOperator || !validCharsOnly) return null

        val value = evaluateMathExpression(candidate) ?: return null
        return GoogleBotAnswer(
            answerText = "$candidate = ${formatNumber(value)}",
            sources = emptyList(),
            followUpSuggestions = emptyList(),
            searchUrl = googleUrl,
            headlines = emptyList(),
            answerMode = "Instant Calculator"
        )
    }

    private fun checkCurrencyQuery(question: String, googleUrl: String): GoogleBotAnswer? {
        val regex = Regex(
            """(?i)(?:convert\s+|what\s+is\s+)?(\d+(?:,\d{3})*(?:\.\d+)?)?\s*\b([A-Z]{3})\b\s+(?:to|in|into)\s+\b([A-Z]{3})\b"""
        )
        val match = regex.find(question) ?: return null
        val knownCurrencies = setOf(
            "USD", "EUR", "GBP", "INR", "JPY", "AUD", "CAD", "CHF", "CNY", "SGD",
            "AED", "SAR", "BRL", "MXN", "KRW", "ZAR", "NGN", "PHP", "IDR", "TRY",
            "SEK", "NOK", "NZD", "HKD", "PLN", "THB", "VND", "PKR", "BDT", "EGP"
        )
        val from = match.groupValues[2].uppercase(Locale.US)
        val to = match.groupValues[3].uppercase(Locale.US)
        if (from !in knownCurrencies || to !in knownCurrencies || from == to) return null

        val amount = match.groupValues[1].replace(",", "").toDoubleOrNull() ?: 1.0
        return try {
            val req = Request.Builder()
                .url("https://open.er-api.com/v6/latest/$from")
                .header("User-Agent", apiUserAgent)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                val rate = json.optJSONObject("rates")?.optDouble(to, Double.NaN) ?: Double.NaN
                if (rate.isNaN()) return null
                val converted = amount * rate
                val updated = json.optString("time_last_update_utc").take(16)
                val answer = buildString {
                    append("${formatNumber(amount)} $from ≈ ${String.format(Locale.US, "%,.2f", converted)} $to\n\n")
                    append("• Live rate: 1 $from = ${String.format(Locale.US, "%.4f", rate)} $to")
                    if (updated.isNotBlank()) append("\n• Market update: $updated UTC")
                }
                GoogleBotAnswer(
                    answerText = answer,
                    sources = listOf(
                        GoogleAnswerSource(
                            title = "$from to $to Live Exchange Rate",
                            url = "https://www.google.com/finance/quote/$from-$to",
                            sourceName = "Google Finance · ExchangeRate-API",
                            snippet = "1 $from = ${String.format(Locale.US, "%.4f", rate)} $to"
                        )
                    ),
                    followUpSuggestions = listOf("100 $to to $from", "$from to EUR exchange rate"),
                    searchUrl = googleUrl,
                    headlines = emptyList(),
                    answerMode = "Live Currency Engine"
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun checkWeatherQuery(question: String, googleUrl: String): GoogleBotAnswer? {
        val weatherRegex = Regex(
            """(?i)(?:weather|temperature|forecast|climate)\s+(?:in|for|at|of)\s+([a-zA-Z\s,.-]{2,40})"""
        )
        val reverseRegex = Regex(
            """(?i)^([a-zA-Z\s]{2,32})\s+(?:weather|temperature|forecast)\??$"""
        )
        val city = (weatherRegex.find(question)?.groupValues?.get(1)
            ?: reverseRegex.find(question.trim())?.groupValues?.get(1))
            ?.replace(Regex("""(?i)\b(today|now|right now|currently|tomorrow)\b"""), "")
            ?.trim(' ', '?', '.', '!')
            ?.takeIf { it.length >= 2 }
            ?: return null

        return try {
            val encodedCity = URLEncoder.encode(city, "UTF-8")
            val geoReq = Request.Builder()
                .url("https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=1&language=en&format=json")
                .header("User-Agent", apiUserAgent)
                .get()
                .build()

            val location = client.newCall(geoReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: return@use null
                arr.optJSONObject(0)
            } ?: return null

            val lat = location.optDouble("latitude", Double.NaN)
            val lon = location.optDouble("longitude", Double.NaN)
            if (lat.isNaN() || lon.isNaN()) return null
            val resolvedName = listOf(
                location.optString("name"),
                location.optString("admin1"),
                location.optString("country")
            ).filter { it.isNotBlank() }.distinct().joinToString(", ")

            val forecastReq = Request.Builder()
                .url(
                    "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                        "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m" +
                        "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1"
                )
                .header("User-Agent", apiUserAgent)
                .get()
                .build()

            client.newCall(forecastReq).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                val current = json.optJSONObject("current") ?: return null
                val tempC = current.optDouble("temperature_2m", Double.NaN)
                if (tempC.isNaN()) return null
                val tempF = tempC * 9.0 / 5.0 + 32.0
                val feelsC = current.optDouble("apparent_temperature", tempC)
                val humidity = current.optInt("relative_humidity_2m", -1)
                val windKmh = current.optDouble("wind_speed_10m", -1.0)
                val condition = weatherCodeLabel(current.optInt("weather_code", -1))

                val daily = json.optJSONObject("daily")
                val highC = daily?.optJSONArray("temperature_2m_max")?.optDouble(0, Double.NaN) ?: Double.NaN
                val lowC = daily?.optJSONArray("temperature_2m_min")?.optDouble(0, Double.NaN) ?: Double.NaN

                val answer = buildString {
                    append("Current weather in $resolvedName: $condition at ${String.format(Locale.US, "%.1f", tempC)}°C (${String.format(Locale.US, "%.0f", tempF)}°F).\n\n")
                    append("• Feels like: ${String.format(Locale.US, "%.1f", feelsC)}°C")
                    if (humidity >= 0) append("\n• Humidity: $humidity%")
                    if (windKmh >= 0) append("\n• Wind: ${String.format(Locale.US, "%.1f", windKmh)} km/h")
                    if (!highC.isNaN() && !lowC.isNaN()) {
                        append("\n• Today's range: Low ${String.format(Locale.US, "%.0f", lowC)}°C / High ${String.format(Locale.US, "%.0f", highC)}°C")
                    }
                }

                GoogleBotAnswer(
                    answerText = answer,
                    sources = listOf(
                        GoogleAnswerSource(
                            title = "Live Weather for $resolvedName",
                            url = googleUrl,
                            sourceName = "Open-Meteo · Google Weather",
                            snippet = "$condition · ${String.format(Locale.US, "%.1f", tempC)}°C"
                        )
                    ),
                    followUpSuggestions = listOf("Top news in ${location.optString("name")}", "Best places to visit in ${location.optString("name")}"),
                    searchUrl = googleUrl,
                    headlines = emptyList(),
                    answerMode = "Live Weather Engine"
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun checkDictionaryQuery(question: String, googleUrl: String): GoogleBotAnswer? {
        val dictRegex = Regex(
            """(?i)^(?:define|definition of|meaning of|what does\s+([a-zA-Z-]+)\s+mean)\s*([a-zA-Z-]+)?\??$"""
        )
        val match = dictRegex.find(question.trim()) ?: return null
        val word = match.groupValues[1].ifBlank { match.groupValues[2] }.trim().lowercase(Locale.US)
        if (word.length < 2) return null

        return try {
            val req = Request.Builder()
                .url("https://api.dictionaryapi.dev/api/v2/entries/en/${URLEncoder.encode(word, "UTF-8")}")
                .header("User-Agent", apiUserAgent)
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val arr = JSONArray(resp.body?.string().orEmpty())
                val entry = arr.optJSONObject(0) ?: return null
                val phonetic = entry.optString("phonetic").trim()
                val meanings = entry.optJSONArray("meanings") ?: return null
                val lines = mutableListOf<String>()
                for (i in 0 until minOf(meanings.length(), 3)) {
                    val m = meanings.optJSONObject(i) ?: continue
                    val pos = m.optString("partOfSpeech")
                    val defs = m.optJSONArray("definitions") ?: continue
                    val firstDef = defs.optJSONObject(0) ?: continue
                    val defText = firstDef.optString("definition").trim()
                    val example = firstDef.optString("example").trim()
                    if (defText.isNotBlank()) {
                        val line = buildString {
                            append("• ($pos) $defText")
                            if (example.isNotBlank()) append("\n  Example: \"$example\"")
                        }
                        lines.add(line)
                    }
                }
                if (lines.isEmpty()) return null
                val header = buildString {
                    append(word.replaceFirstChar { it.uppercase() })
                    if (phonetic.isNotBlank()) append(" $phonetic")
                }
                GoogleBotAnswer(
                    answerText = "$header\n\n${lines.joinToString("\n")}",
                    sources = listOf(
                        GoogleAnswerSource(
                            title = "Definition of $word",
                            url = googleUrl,
                            sourceName = "Dictionary · Google Search",
                            snippet = lines.first().take(120)
                        )
                    ),
                    followUpSuggestions = listOf("Synonyms of $word", "Use $word in a sentence"),
                    searchUrl = googleUrl,
                    headlines = emptyList(),
                    answerMode = "Dictionary Engine"
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    // --- Helpers ---

    private fun parseGoogleNewsRss(xml: String): List<GoogleNewsHeadline> {
        val items = mutableListOf<GoogleNewsHeadline>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xml))

            var inItem = false
            var title = ""
            var link = ""
            var source = ""
            var pubDate = ""

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT && items.size < 10) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name
                        if (tag == "item") {
                            inItem = true
                            title = ""
                            link = ""
                            source = ""
                            pubDate = ""
                        } else if (inItem) {
                            when (tag) {
                                "title" -> title = parser.nextText().trim()
                                "link" -> link = parser.nextText().trim()
                                "source" -> source = parser.nextText().trim()
                                "pubDate" -> pubDate = parser.nextText().trim()
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        if (parser.name == "item" && inItem) {
                            if (title.isNotBlank() && link.startsWith("http")) {
                                val cleanedTitle = if (source.isNotBlank() && title.endsWith(" - $source")) {
                                    title.removeSuffix(" - $source").trim()
                                } else {
                                    title
                                }
                                items.add(
                                    GoogleNewsHeadline(
                                        title = cleanedTitle,
                                        url = link,
                                        source = source.ifBlank { "Google News" },
                                        publishedAt = pubDate.substringBefore(" GMT").take(22)
                                    )
                                )
                            }
                            inItem = false
                        }
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Exception) {
            // Return cleanly parsed subset
        }
        return items
    }

    private fun resolveContextualQuery(question: String, previousQuery: String?): String {
        if (previousQuery.isNullOrBlank()) return question
        val lower = question.lowercase(Locale.US)
        val hasPronounFollowUp = Regex("""\b(it|its|they|them|he|him|she|her|that|this|more details|tell me more)\b""")
            .containsMatchIn(lower)
        val wordCount = question.split(Regex("""\s+""")).size
        return if (hasPronounFollowUp && wordCount <= 8) {
            val prevTopic = extractCoreTopic(previousQuery).ifBlank { previousQuery }
            "$question $prevTopic"
        } else {
            question
        }
    }

    private fun extractCoreTopic(query: String): String {
        val cleaned = query.trim().trimEnd('?', '.', '!')
            .replace(
                Regex(
                    """(?i)^(what is|what are|what was|what were|who is|who was|who are|where is|where was|when was|when did|why is|why does|why did|how does|how do|how is|how to|tell me about|explain|describe|summary of|give me info on|can you tell me)\s+"""
                ),
                ""
            )
            .replace(Regex("""(?i)^(a|an|the)\s+"""), "")
            .trim()
        return cleaned.ifBlank { query.trim() }
    }

    private fun isNewsOrCurrentEventsQuery(query: String): Boolean {
        val lower = query.lowercase(Locale.US)
        val newsTriggers = listOf(
            "latest", "news", "today", "breaking", "recent", "currently",
            "update", "updates", "2026", "2025", "score", "match", "trending",
            "headlines", "announced", "release date", "stock price"
        )
        return newsTriggers.any { lower.contains(it) }
    }

    private fun extractKeywords(text: String): Set<String> {
        val stopWords = setOf(
            "what", "when", "where", "who", "whom", "which", "why", "how",
            "is", "are", "was", "were", "the", "a", "an", "of", "in", "on",
            "to", "for", "with", "about", "from", "by", "at", "as", "and",
            "or", "do", "does", "did", "can", "could", "tell", "me", "please",
            "explain", "give", "describe", "that", "this", "it"
        )
        return text.lowercase(Locale.US)
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.length >= 2 && it !in stopWords }
            .toSet()
    }

    private fun isRelevantToQuery(
        fullQuery: String,
        coreTopic: String,
        wikiTitle: String,
        wikiExtract: String
    ): Boolean {
        val keywords = extractKeywords(coreTopic.ifBlank { fullQuery })
        if (keywords.isEmpty()) return true
        val haystack = "${wikiTitle.lowercase(Locale.US)} ${wikiExtract.take(400).lowercase(Locale.US)}"
        val matched = keywords.count { haystack.contains(it) }
        return matched >= 1 && (matched.toFloat() / keywords.size.toFloat() >= 0.4f || wikiTitle.lowercase(Locale.US).contains(coreTopic.lowercase(Locale.US)))
    }

    private fun pickBestSentences(text: String, query: String, maxSentences: Int): String {
        val sentences = text
            .replace(Regex("""\s+"""), " ")
            .split(Regex("""(?<=[.!?])\s+"""))
            .map { it.trim() }
            .filter { it.length >= 20 }
        if (sentences.size <= maxSentences) return sentences.joinToString(" ")

        val keywords = extractKeywords(query)
        val lowerQ = query.lowercase(Locale.US)
        val scored = sentences.mapIndexed { idx, sentence ->
            val lowerS = sentence.lowercase(Locale.US)
            var score = keywords.count { lowerS.contains(it) } * 3
            if (idx == 0) score += 4 // Lead sentence usually defines the subject clearly
            if (lowerQ.startsWith("when") && Regex("""\b(1\d{3}|20\d{2})\b""").containsMatchIn(sentence)) score += 5
            if ((lowerQ.startsWith("how many") || lowerQ.startsWith("how much")) && Regex("""\d""").containsMatchIn(sentence)) score += 4
            if (lowerQ.startsWith("where") && Regex("""\b(located|in|city|country|state|region|capital)\b""").containsMatchIn(lowerS)) score += 3
            Triple(idx, sentence, score)
        }

        val chosen = scored
            .sortedByDescending { it.third }
            .take(maxSentences)
            .sortedBy { it.first }
            .map { it.second }

        return chosen.joinToString(" ")
    }

    private fun similarText(a: String, b: String): Boolean {
        val ka = extractKeywords(a)
        val kb = extractKeywords(b)
        if (ka.isEmpty() || kb.isEmpty()) return false
        val overlap = ka.intersect(kb).size.toFloat() / minOf(ka.size, kb.size).toFloat()
        return overlap >= 0.72f
    }

    private fun stripHtml(raw: String): String {
        val noScripts = raw
            .replace(Regex("""<script[\s\S]*?</script>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<style[\s\S]*?</style>""", RegexOption.IGNORE_CASE), " ")
        return Html.fromHtml(noScripts, Html.FROM_HTML_MODE_COMPACT)
            .toString()
            .replace('\u00A0', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun extractHostName(url: String): String {
        return try {
            URI(url).host?.removePrefix("www.").orEmpty().ifBlank { "Google" }
        } catch (_: Exception) {
            "Google"
        }
    }

    private fun formatNumber(value: Double): String {
        return if (abs(value - value.toLong()) < 1e-9) {
            String.format(Locale.US, "%,d", value.toLong())
        } else {
            String.format(Locale.US, "%,.4f", value).trimEnd('0').trimEnd('.')
        }
    }

    private fun weatherCodeLabel(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        51, 53, 55 -> "Light drizzle"
        61, 63, 65 -> "Rain"
        66, 67 -> "Freezing rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Rain showers"
        85, 86 -> "Snow showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Live conditions"
    }

    private fun evaluateMathExpression(expr: String): Double? {
        return try {
            val parser = object {
                private val s = expr.replace(" ", "")
                private var pos = 0

                fun eval(): Double? {
                    val result = parseExpression()
                    return if (pos != s.length || result.isNaN() || result.isInfinite()) null else result
                }

                private fun parseExpression(): Double {
                    var x = parseTerm()
                    while (pos < s.length) {
                        x = when (s[pos]) {
                            '+' -> { pos++; x + parseTerm() }
                            '-' -> { pos++; x - parseTerm() }
                            else -> break
                        }
                    }
                    return x
                }

                private fun parseTerm(): Double {
                    var x = parsePower()
                    while (pos < s.length) {
                        x = when (s[pos]) {
                            '*' -> { pos++; x * parsePower() }
                            '/' -> {
                                pos++
                                val d = parsePower()
                                if (d == 0.0) throw ArithmeticException("Division by zero")
                                x / d
                            }
                            else -> break
                        }
                    }
                    return x
                }

                private fun parsePower(): Double {
                    var x = parseFactor()
                    if (pos < s.length && s[pos] == '^') {
                        pos++
                        x = x.pow(parsePower())
                    }
                    return x
                }

                private fun parseFactor(): Double {
                    if (pos < s.length && s[pos] == '+') { pos++; return parseFactor() }
                    if (pos < s.length && s[pos] == '-') { pos++; return -parseFactor() }
                    if (s.startsWith("sqrt(", pos)) {
                        pos += 5
                        val v = parseExpression()
                        if (pos < s.length && s[pos] == ')') pos++
                        return sqrt(v)
                    }
                    if (pos < s.length && s[pos] == '(') {
                        pos++
                        val v = parseExpression()
                        if (pos < s.length && s[pos] == ')') pos++
                        return v
                    }
                    val start = pos
                    while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
                    if (start == pos) throw IllegalArgumentException("Unexpected token")
                    return s.substring(start, pos).toDouble()
                }
            }
            parser.eval()
        } catch (_: Exception) {
            null
        }
    }
}
