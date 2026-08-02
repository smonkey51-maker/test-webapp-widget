package com.example.musicshelf.data

import com.example.musicshelf.auth.TokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** Thin Spotify Web API client — only the endpoints the widget needs. */
class SpotifyApi(
    private val client: OkHttpClient,
    private val tokenStore: TokenStore
) {

    private val json = Json { ignoreUnknownKeys = true }

    class NotConnectedException : Exception("No valid Spotify access token")

    class ApiException(val statusCode: Int, message: String) : Exception(message)

    /**
     * Fetches the user's saved albums, following pagination up to [limit].
     *
     * Capped on purpose: a widget browsing thousands of albums by tapping "next" is
     * not a real use case, and every album kept here costs disk and sync time.
     */
    suspend fun fetchSavedAlbums(limit: Int = MAX_ALBUMS): List<Album> =
        withContext(Dispatchers.IO) {
            val albums = mutableListOf<Album>()
            var url: String? = "$API_BASE/me/albums?limit=$PAGE_SIZE"

            while (url != null && albums.size < limit) {
                val page = json.decodeFromString<SavedAlbumsPage>(get(url))
                albums += page.items.map { it.album.toAlbum() }
                url = page.next
            }
            albums.take(limit)
        }

    suspend fun fetchDisplayName(): String? = withContext(Dispatchers.IO) {
        runCatching {
            json.decodeFromString<UserProfile>(get("$API_BASE/me")).displayName
        }.getOrNull()
    }

    private suspend fun get(url: String): String {
        val token = tokenStore.validAccessToken(client) ?: throw NotConnectedException()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .build()

        client.newCall(request).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw ApiException(response.code, "Spotify API ${response.code}: $payload")
            }
            return payload
        }
    }

    private companion object {
        const val API_BASE = "https://api.spotify.com/v1"
        const val PAGE_SIZE = 50
        const val MAX_ALBUMS = 200
    }
}
