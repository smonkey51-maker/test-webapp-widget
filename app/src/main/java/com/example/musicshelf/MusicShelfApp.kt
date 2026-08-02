package com.example.musicshelf

import android.app.Application
import androidx.work.Configuration
import com.example.musicshelf.auth.PendingAuthorization
import com.example.musicshelf.auth.TokenStore
import com.example.musicshelf.data.ArtworkCache
import com.example.musicshelf.data.CatalogRepository
import com.example.musicshelf.data.CatalogStore
import com.example.musicshelf.data.SpotifyApi
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/**
 * Manual dependency graph.
 *
 * Everything here is created lazily and shared, which matters more than usual: the widget
 * host, the sync worker and the UI all run in this process and must agree on one
 * [TokenStore] instance, or two of them race to refresh the same token.
 */
class MusicShelfApp : Application(), Configuration.Provider {

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    val tokenStore: TokenStore by lazy { TokenStore(this) }

    val artworkCache: ArtworkCache by lazy { ArtworkCache(this) }

    private val catalogStore: CatalogStore by lazy { CatalogStore(this) }

    private val api: SpotifyApi by lazy { SpotifyApi(httpClient, tokenStore) }

    val repository: CatalogRepository by lazy {
        CatalogRepository(
            api = api,
            catalogStore = catalogStore,
            artworkCache = artworkCache,
            tokenStore = tokenStore,
            httpClient = httpClient
        )
    }

    val spotifyApi: SpotifyApi get() = api

    /**
     * Holds the PKCE verifier between launching the browser and the redirect coming back.
     *
     * In memory only: it is single-use, short-lived, and if the process dies mid-flow the
     * right outcome is to fail the exchange and let the user retry, not to resurrect a
     * stale verifier from disk.
     */
    @Volatile
    private var pendingAuthorization: PendingAuthorization? = null

    fun rememberPendingAuthorization(pending: PendingAuthorization) {
        pendingAuthorization = pending
    }

    fun consumePendingAuthorization(): PendingAuthorization? =
        pendingAuthorization.also { pendingAuthorization = null }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()
}
