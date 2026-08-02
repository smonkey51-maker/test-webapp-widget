package com.example.musicshelf.auth

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.example.musicshelf.BuildConfig
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Spotify authorization-code flow with PKCE.
 *
 * PKCE is the required flow for public clients: there is no client secret to ship,
 * so the app proves it started the request by sending a `code_verifier` that hashes
 * to the `code_challenge` it sent up front. A stolen authorization code is useless
 * without the verifier, which never leaves the device.
 */
object SpotifyAuth {

    private const val AUTHORIZE_ENDPOINT = "https://accounts.spotify.com/authorize"
    private const val TOKEN_ENDPOINT = "https://accounts.spotify.com/api/token"

    /** Read access to the user's saved albums. Nothing more — keep the ask minimal. */
    private const val SCOPES = "user-library-read"

    private val json = Json { ignoreUnknownKeys = true }

    class MissingClientIdException :
        IllegalStateException("SPOTIFY_CLIENT_ID is not set in local.properties")

    /**
     * Builds the authorization URL and hands back the verifier the caller must keep
     * until the redirect arrives.
     */
    fun beginAuthorization(context: Context): PendingAuthorization {
        val clientId = BuildConfig.SPOTIFY_CLIENT_ID
        if (clientId.isEmpty()) throw MissingClientIdException()

        val verifier = randomUrlSafeString(64)
        val state = randomUrlSafeString(16)

        val url = Uri.parse(AUTHORIZE_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", BuildConfig.SPOTIFY_REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", codeChallengeOf(verifier))
            .appendQueryParameter("state", state)
            .appendQueryParameter("scope", SCOPES)
            .build()

        CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
            .launchUrl(context, url)

        return PendingAuthorization(verifier = verifier, state = state)
    }

    /** Exchanges the authorization code for an access/refresh token pair. */
    suspend fun exchangeCode(
        client: OkHttpClient,
        code: String,
        verifier: String
    ): TokenSet {
        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", BuildConfig.SPOTIFY_REDIRECT_URI)
            .add("client_id", BuildConfig.SPOTIFY_CLIENT_ID)
            .add("code_verifier", verifier)
            .build()
        return postForToken(client, body, previousRefreshToken = null)
    }

    /**
     * Trades a refresh token for a fresh access token.
     *
     * Spotify may or may not return a new refresh token on refresh. When it does not,
     * the previous one stays valid and must be carried forward — dropping it here is
     * the classic bug that silently logs the user out days later.
     */
    suspend fun refresh(client: OkHttpClient, refreshToken: String): TokenSet {
        val body = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", BuildConfig.SPOTIFY_CLIENT_ID)
            .build()
        return postForToken(client, body, previousRefreshToken = refreshToken)
    }

    /** Blocking OkHttp call, kept off the caller's thread. */
    private suspend fun postForToken(
        client: OkHttpClient,
        body: FormBody,
        previousRefreshToken: String?
    ): TokenSet = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(TOKEN_ENDPOINT)
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw SpotifyAuthException(response.code, payload)
            }
            val parsed = json.decodeFromString<TokenResponse>(payload)
            TokenSet(
                accessToken = parsed.accessToken,
                refreshToken = parsed.refreshToken ?: previousRefreshToken.orEmpty(),
                // Refresh a minute early so a request never starts on a token that
                // expires mid-flight.
                expiresAtMillis = System.currentTimeMillis() +
                    (parsed.expiresInSeconds - 60).coerceAtLeast(0) * 1000L
            )
        }
    }

    private fun randomUrlSafeString(byteCount: Int): String {
        val bytes = ByteArray(byteCount).also { SecureRandom().nextBytes(it) }
        return android.util.Base64.encodeToString(bytes, BASE64_URL_FLAGS)
    }

    private fun codeChallengeOf(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return android.util.Base64.encodeToString(digest, BASE64_URL_FLAGS)
    }

    private const val BASE64_URL_FLAGS =
        android.util.Base64.URL_SAFE or
            android.util.Base64.NO_PADDING or
            android.util.Base64.NO_WRAP
}

data class PendingAuthorization(val verifier: String, val state: String)

data class TokenSet(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long
) {
    fun isExpired(now: Long = System.currentTimeMillis()): Boolean = now >= expiresAtMillis
}

class SpotifyAuthException(val statusCode: Int, val payload: String) :
    Exception("Spotify token endpoint returned $statusCode: $payload")

@Serializable
private data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresInSeconds: Int
)
