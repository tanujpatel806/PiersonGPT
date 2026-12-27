package com.example.data.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class DiscordProfile(
    val id: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String,
    val email: String?
)

sealed interface DiscordAuthResult {
    data class Success(val profile: DiscordProfile) : DiscordAuthResult
    data class Error(val message: String) : DiscordAuthResult
}

object DiscordOAuthManager {
    private const val TAG = "DiscordOAuth"
    private const val PREFS_NAME = "piersongpt_discord_oauth"
    private const val KEY_STATE = "pending_state"
    private const val KEY_VERIFIER = "pending_code_verifier"
    private const val KEY_SAVED_ID = "saved_discord_id"
    private const val KEY_SAVED_USERNAME = "saved_discord_username"
    private const val KEY_SAVED_DISPLAY_NAME = "saved_discord_display_name"
    private const val KEY_SAVED_AVATAR = "saved_discord_avatar"
    private const val KEY_SAVED_EMAIL = "saved_discord_email"

    const val REDIRECT_URI = "piersongpt://oauth/discord"
    const val OAUTH_SCOPE = "identify email connections"
    private const val AUTHORIZE_URL = "https://discord.com/oauth2/authorize"
    private const val TOKEN_URL = "https://discord.com/api/oauth2/token"
    private const val USER_ME_URL = "https://discord.com/api/users/@me"
    private const val USER_AGENT = "PiersonGPT-Android/1.0"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    // StateFlow preserves a callback URI even if MainActivity is cold-launched from the redirect
    private val _pendingCallbackUri = MutableStateFlow<Uri?>(null)
    val pendingCallbackUri: StateFlow<Uri?> = _pendingCallbackUri.asStateFlow()

    fun getClientId(context: Context): String =
        context.getString(R.string.discord_client_id).trim()

    fun onDeepLinkReceived(uri: Uri?) {
        if (uri == null) return
        if (uri.scheme == "piersongpt" && uri.host == "oauth" && uri.path?.startsWith("/discord") == true) {
            _pendingCallbackUri.value = uri
        }
    }

    fun consumeCallbackUri(uri: Uri) {
        if (_pendingCallbackUri.value == uri) {
            _pendingCallbackUri.value = null
        }
    }

    internal fun buildAuthorizeUri(
        clientId: String,
        state: String,
        codeChallenge: String
    ): Uri = Uri.parse(AUTHORIZE_URL).buildUpon()
        .appendQueryParameter("client_id", clientId)
        .appendQueryParameter("response_type", "code")
        .appendQueryParameter("redirect_uri", REDIRECT_URI)
        .appendQueryParameter("scope", OAUTH_SCOPE)
        .appendQueryParameter("state", state)
        .appendQueryParameter("code_challenge", codeChallenge)
        .appendQueryParameter("code_challenge_method", "S256")
        .build()

    fun launchDiscordLogin(context: Context): Result<Unit> {
        val clientId = getClientId(context)
        if (clientId.isBlank()) {
            return Result.failure(IllegalStateException("Discord Client ID is not configured."))
        }
        return try {
            val state = generateRandomUrlSafe(24)
            val codeVerifier = generateRandomUrlSafe(48)
            val codeChallenge = sha256Base64Url(codeVerifier)

            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_STATE, state)
                .putString(KEY_VERIFIER, codeVerifier)
                .apply()

            val authUri = buildAuthorizeUri(
                clientId = clientId,
                state = state,
                codeChallenge = codeChallenge
            )

            val intent = Intent(Intent.ACTION_VIEW, authUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch Discord OAuth", e)
            Result.failure(e)
        }
    }

    suspend fun handleCallbackUri(context: Context, uri: Uri): DiscordAuthResult =
        withContext(Dispatchers.IO) {
            consumeCallbackUri(uri)

            val errorParam = uri.getQueryParameter("error")
            if (!errorParam.isNullOrBlank()) {
                val desc = uri.getQueryParameter("error_description") ?: errorParam
                return@withContext DiscordAuthResult.Error("Discord authorization cancelled: $desc")
            }

            val prefs = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val expectedState = prefs.getString(KEY_STATE, null)
            val verifier = prefs.getString(KEY_VERIFIER, null)
            prefs.edit().remove(KEY_STATE).remove(KEY_VERIFIER).apply()

            val returnedState = uri.getQueryParameter("state")
            if (expectedState.isNullOrBlank() || returnedState != expectedState) {
                return@withContext DiscordAuthResult.Error("Security state verification failed. Please retry Discord sign-in.")
            }

            val code = uri.getQueryParameter("code")
            if (code.isNullOrBlank() || verifier.isNullOrBlank()) {
                return@withContext DiscordAuthResult.Error("Discord did not return an authorization code.")
            }

            val clientId = getClientId(context)
            try {
                val tokenBody = FormBody.Builder()
                    .add("client_id", clientId)
                    .add("grant_type", "authorization_code")
                    .add("code", code)
                    .add("redirect_uri", REDIRECT_URI)
                    .add("code_verifier", verifier)
                    .build()

                val tokenRequest = Request.Builder()
                    .url(TOKEN_URL)
                    .post(tokenBody)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("User-Agent", USER_AGENT)
                    .build()

                val accessToken = httpClient.newCall(tokenRequest).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val detail = runCatching {
                            val errJson = JSONObject(raw)
                            listOf(
                                errJson.optString("error"),
                                errJson.optString("error_description")
                            ).filter { it.isNotBlank() }.joinToString(": ")
                        }.getOrDefault("")
                        Log.e(TAG, "Discord token exchange HTTP ${resp.code}: $raw")
                        return@withContext DiscordAuthResult.Error(
                            buildString {
                                append("Discord token exchange failed (HTTP ${resp.code})")
                                if (detail.isNotBlank()) append(" — $detail")
                                append(". Confirm 'Public Client' is enabled and '$REDIRECT_URI' is saved in the Discord Developer Portal.")
                            }
                        )
                    }
                    JSONObject(raw).optString("access_token")
                }

                if (accessToken.isBlank()) {
                    return@withContext DiscordAuthResult.Error("Discord returned an empty access token.")
                }

                val profileRequest = Request.Builder()
                    .url(USER_ME_URL)
                    .get()
                    .header("Authorization", "Bearer $accessToken")
                    .header("User-Agent", USER_AGENT)
                    .build()

                httpClient.newCall(profileRequest).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext DiscordAuthResult.Error("Failed to fetch Discord profile (HTTP ${resp.code}).")
                    }
                    val json = JSONObject(raw)
                    val id = json.optString("id")
                    val username = json.optString("username")
                    val globalName = json.optString("global_name").ifBlank { username }
                    val avatarHash = json.optString("avatar")
                    val email = json.optString("email").takeIf { it.isNotBlank() }
                    val avatarUrl = if (id.isNotBlank() && avatarHash.isNotBlank()) {
                        "https://cdn.discordapp.com/avatars/$id/$avatarHash.png?size=256"
                    } else {
                        "https://cdn.discordapp.com/embed/avatars/0.png"
                    }

                    val profile = DiscordProfile(
                        id = id,
                        username = username,
                        displayName = globalName,
                        avatarUrl = avatarUrl,
                        email = email
                    )
                    saveSession(context, profile)
                    DiscordAuthResult.Success(profile)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Discord OAuth exchange error", e)
                DiscordAuthResult.Error(e.localizedMessage ?: "Unable to connect to Discord.")
            }
        }

    fun saveSession(context: Context, profile: DiscordProfile) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SAVED_ID, profile.id)
            .putString(KEY_SAVED_USERNAME, profile.username)
            .putString(KEY_SAVED_DISPLAY_NAME, profile.displayName)
            .putString(KEY_SAVED_AVATAR, profile.avatarUrl)
            .putString(KEY_SAVED_EMAIL, profile.email)
            .apply()
    }

    fun loadSavedSession(context: Context): DiscordProfile? {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val id = prefs.getString(KEY_SAVED_ID, null).orEmpty()
        val username = prefs.getString(KEY_SAVED_USERNAME, null).orEmpty()
        if (id.isBlank() || username.isBlank()) return null
        return DiscordProfile(
            id = id,
            username = username,
            displayName = prefs.getString(KEY_SAVED_DISPLAY_NAME, null)?.ifBlank { username } ?: username,
            avatarUrl = prefs.getString(KEY_SAVED_AVATAR, null).orEmpty(),
            email = prefs.getString(KEY_SAVED_EMAIL, null)
        )
    }

    fun clearSavedSession(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_SAVED_ID)
            .remove(KEY_SAVED_USERNAME)
            .remove(KEY_SAVED_DISPLAY_NAME)
            .remove(KEY_SAVED_AVATAR)
            .remove(KEY_SAVED_EMAIL)
            .apply()
    }

    private fun generateRandomUrlSafe(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private fun sha256Base64Url(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }
}
