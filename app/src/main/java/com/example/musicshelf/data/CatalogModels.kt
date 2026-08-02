package com.example.musicshelf.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One album as the widget needs it — deliberately small, this gets read on every render. */
@Serializable
data class Album(
    val id: String,
    val name: String,
    val artist: String,
    /** Remote artwork URL, kept so the cache can refetch after eviction. */
    val artworkUrl: String?,
    /** `spotify:album:...`, used to hand off to the Spotify app. */
    val uri: String
)

@Serializable
data class Catalog(
    val albums: List<Album> = emptyList(),
    val syncedAtMillis: Long = 0L
) {
    val isEmpty: Boolean get() = albums.isEmpty()
}

// --- Spotify Web API wire format (only the fields we read) ---

@Serializable
internal data class SavedAlbumsPage(
    val items: List<SavedAlbumItem> = emptyList(),
    val next: String? = null
)

@Serializable
internal data class SavedAlbumItem(
    val album: SpotifyAlbum
)

@Serializable
internal data class SpotifyAlbum(
    val id: String,
    val name: String,
    val uri: String,
    val artists: List<SpotifyArtist> = emptyList(),
    val images: List<SpotifyImage> = emptyList()
) {
    fun toAlbum(): Album = Album(
        id = id,
        name = name,
        artist = artists.joinToString(", ") { it.name }.ifEmpty { "Unknown artist" },
        // Spotify returns images widest-first. The widget never needs more than ~320px,
        // so take the smallest that still clears that, else the smallest available.
        artworkUrl = (images.lastOrNull { it.width != null && it.width >= 300 }
            ?: images.lastOrNull())?.url,
        uri = uri
    )
}

@Serializable
internal data class SpotifyArtist(val name: String)

@Serializable
internal data class SpotifyImage(
    val url: String,
    val width: Int? = null,
    @SerialName("height") val height: Int? = null
)

@Serializable
internal data class UserProfile(
    @SerialName("display_name") val displayName: String? = null
)
