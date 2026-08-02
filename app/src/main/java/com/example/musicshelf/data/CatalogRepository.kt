package com.example.musicshelf.data

import com.example.musicshelf.auth.TokenStore
import okhttp3.OkHttpClient

/**
 * Owns the "refresh the catalog" operation.
 *
 * Deliberately the only place that writes catalog + artwork together, so the widget can
 * assume that any album in the store either has cached artwork or never had any.
 */
class CatalogRepository(
    private val api: SpotifyApi,
    private val catalogStore: CatalogStore,
    private val artworkCache: ArtworkCache,
    private val tokenStore: TokenStore,
    private val httpClient: OkHttpClient
) {

    suspend fun catalog(): Catalog = catalogStore.read()

    fun isConnected(): Boolean = tokenStore.isConnected()

    /**
     * Pulls saved albums and caches their artwork.
     *
     * Artwork is fetched after the catalog is written so a slow or partly failing image
     * fetch still leaves the widget with a usable, current album list.
     */
    suspend fun sync(): Result<Catalog> = runCatching {
        val albums = api.fetchSavedAlbums()
        val catalog = Catalog(albums = albums, syncedAtMillis = System.currentTimeMillis())
        catalogStore.write(catalog)

        albums.forEach { album -> artworkCache.cache(httpClient, album) }
        artworkCache.retainOnly(albums.map { it.id }.toSet())

        catalog
    }

    suspend fun disconnect() {
        tokenStore.clear()
        catalogStore.clear()
        artworkCache.retainOnly(emptySet())
    }
}
