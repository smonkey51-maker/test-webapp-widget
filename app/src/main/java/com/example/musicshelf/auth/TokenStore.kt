package com.example.musicshelf.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Persists the Spotify token set.
 *
 * Backed by EncryptedSharedPreferences rather than DataStore: refresh tokens are
 * long-lived credentials, and this keeps them encrypted at rest with a keystore-backed
 * master key. The rest of the app's state (catalog, cursor) uses plain DataStore.
 */
class TokenStore(context: Context) {

    private val appContext = context.applicationContext
    private val refreshMutex = Mutex()

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            "spotify_tokens",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun isConnected(): Boolean = prefs.contains(KEY_REFRESH_TOKEN)

    fun save(tokens: TokenSet) {
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, tokens.accessToken)
            .putString(KEY_REFRESH_TOKEN, tokens.refreshToken)
            .putLong(KEY_EXPIRES_AT, tokens.expiresAtMillis)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun read(): TokenSet? {
        val access = prefs.getString(KEY_ACCESS_TOKEN, null) ?: return null
        val refresh = prefs.getString(KEY_REFRESH_TOKEN, null) ?: return null
        return TokenSet(access, refresh, prefs.getLong(KEY_EXPIRES_AT, 0L))
    }

    /**
     * Returns a usable access token, refreshing first if the current one has expired.
     *
     * The mutex matters: the widget host and the sync worker can both ask at once, and
     * two concurrent refreshes race to write different tokens — the loser's token is
     * then rejected on every subsequent call.
     */
    suspend fun validAccessToken(client: OkHttpClient): String? = refreshMutex.withLock {
        val current = withContext(Dispatchers.IO) { read() } ?: return@withLock null
        if (!current.isExpired()) return@withLock current.accessToken

        val refreshed = try {
            SpotifyAuth.refresh(client, current.refreshToken)
        } catch (error: SpotifyAuthException) {
            // 400 on a refresh token means it was revoked — the user must reconnect.
            if (error.statusCode == 400) clear()
            return@withLock null
        }
        withContext(Dispatchers.IO) { save(refreshed) }
        refreshed.accessToken
    }

    private companion object {
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        const val KEY_EXPIRES_AT = "expires_at"
    }
}
