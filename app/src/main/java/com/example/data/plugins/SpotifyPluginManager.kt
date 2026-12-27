package com.example.data.plugins

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SpotifyQueueItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val url: String,
    val thumbnailUrl: String = ""
)

data class SpotifyPresetVibe(
    val label: String,
    val searchQuery: String,
    val subtitle: String
)

/**
 * Real Android Spotify Playback Plugin Engine (zero API key required):
 * - Dispatches real Android AudioManager media transport keys (Play/Pause, Next, Previous, Volume)
 *   to control active Spotify playback on the device.
 * - Launches immediate track/artist/playlist playback via MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH
 *   targeting com.spotify.music, with automatic fallback to spotify: URI and open.spotify.com web player.
 * - Resolves real Spotify track/album/playlist metadata & album art via Spotify's public oEmbed API.
 */
object SpotifyPluginManager {
    private const val SPOTIFY_PACKAGE = "com.spotify.music"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val quickVibes: List<SpotifyPresetVibe> = listOf(
        SpotifyPresetVibe("Lo-Fi Coding", "lofi beats coding focus", "Chill instrumental beats"),
        SpotifyPresetVibe("Deep Focus", "deep focus ambient piano", "Distraction-free flow"),
        SpotifyPresetVibe("Synthwave Drive", "synthwave night drive", "Retro electronic energy"),
        SpotifyPresetVibe("Acoustic Chill", "acoustic chill coffeehouse", "Warm guitar sessions"),
        SpotifyPresetVibe("Workout Boost", "high energy workout hits", "Up-tempo motivation"),
        SpotifyPresetVibe("Late Night Jazz", "late night jazz lounge", "Smooth studio jazz")
    )

    fun isSpotifyInstalled(context: Context): Boolean {
        return try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(SPOTIFY_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun isMusicCurrentlyActive(context: Context): Boolean {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audioManager?.isMusicActive == true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Dispatches a hardware-equivalent media key event to active media sessions (including Spotify).
     */
    fun dispatchMediaKey(context: Context, keyCode: Int): Boolean {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return false
            val now = SystemClock.uptimeMillis()
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now + 20, KeyEvent.ACTION_UP, keyCode, 0))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun adjustMusicVolume(context: Context, raise: Boolean): Boolean {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return false
            audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (raise) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openSpotifyApp(context: Context): String {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            return "Opened Spotify app."
        }
        return openUrlFallback(context, "https://open.spotify.com/")
    }

    /**
     * Searches and triggers instant playback in Spotify app via Android Media Play From Search,
     * gracefully falling back to spotify:search: URI or open.spotify.com web search.
     */
    fun searchAndPlay(context: Context, rawQuery: String): String {
        val query = rawQuery.trim()
        if (query.isBlank()) return "Enter a song, artist, or playlist name."

        if (isSpotifyInstalled(context)) {
            // 1. Direct play-from-search intent (starts playback automatically in Spotify)
            try {
                val playIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                    `package` = SPOTIFY_PACKAGE
                    putExtra(SearchManager.QUERY, query)
                    putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(playIntent)
                return "Playing \"$query\" on Spotify."
            } catch (_: Exception) {
                // Fall through to spotify:search URI
            }

            try {
                val encoded = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
                val uriIntent = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:$encoded")).apply {
                    `package` = SPOTIFY_PACKAGE
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(uriIntent)
                return "Opened \"$query\" in Spotify."
            } catch (_: Exception) {
                // Fall through to web player
            }
        }

        val encoded = URLEncoder.encode(query, "UTF-8")
        return openUrlFallback(context, "https://open.spotify.com/search/$encoded")
    }

    fun openSpotifyLink(context: Context, rawUrl: String): String {
        val clean = rawUrl.trim()
        if (clean.isBlank()) return "Enter a valid Spotify link."
        val targetUri = Uri.parse(clean)
        if (isSpotifyInstalled(context)) {
            try {
                val appIntent = Intent(Intent.ACTION_VIEW, targetUri).apply {
                    `package` = SPOTIFY_PACKAGE
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(appIntent)
                return "Launched in Spotify."
            } catch (_: Exception) {
                // Fall through to default handler
            }
        }
        return openUrlFallback(context, clean)
    }

    /**
     * Fetches authentic track/album/playlist title & album cover artwork using Spotify's
     * public oEmbed endpoint (no API key or OAuth token needed).
     */
    suspend fun resolveSpotifyOEmbed(rawUrl: String): Result<SpotifyQueueItem> = withContext(Dispatchers.IO) {
        val clean = rawUrl.trim()
        val normalizedUrl = when {
            clean.startsWith("https://open.spotify.com/") -> clean
            clean.startsWith("http://open.spotify.com/") -> clean.replaceFirst("http://", "https://")
            clean.startsWith("spotify:") -> {
                val parts = clean.split(":")
                if (parts.size >= 3) "https://open.spotify.com/${parts[1]}/${parts[2]}" else clean
            }
            else -> return@withContext Result.failure(
                IllegalArgumentException("Paste a valid open.spotify.com or spotify: track/playlist link.")
            )
        }

        try {
            val encoded = URLEncoder.encode(normalizedUrl, "UTF-8")
            val request = Request.Builder()
                .url("https://open.spotify.com/oembed?url=$encoded")
                .header("User-Agent", "PiersonGPT-Android/1.0")
                .header("Accept", "application/json")
                .build()

            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Could not load Spotify link metadata (HTTP ${resp.code}).")
                    )
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                val title = json.optString("title").ifBlank { "Spotify Audio" }
                val thumb = json.optString("thumbnail_url")
                val kind = when {
                    "/track/" in normalizedUrl -> "Spotify Track"
                    "/playlist/" in normalizedUrl -> "Spotify Playlist"
                    "/album/" in normalizedUrl -> "Spotify Album"
                    "/episode/" in normalizedUrl -> "Spotify Podcast"
                    else -> "Spotify Link"
                }
                Result.success(
                    SpotifyQueueItem(
                        id = normalizedUrl,
                        title = title,
                        subtitle = kind,
                        url = normalizedUrl,
                        thumbnailUrl = thumb
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun openUrlFallback(context: Context, url: String): String {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Opened Spotify Web Player."
        } catch (_: Exception) {
            "No browser or Spotify app found on this device."
        }
    }
}
