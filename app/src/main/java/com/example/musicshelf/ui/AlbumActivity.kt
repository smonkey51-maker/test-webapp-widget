package com.example.musicshelf.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity

/**
 * Landing target for a cover tap.
 *
 * Hands off to the Spotify app when it is installed, otherwise to the web player. This is
 * a pass-through rather than a screen: playback belongs to Spotify, and reimplementing an
 * album view here would duplicate it badly.
 */
class AlbumActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val albumUri = intent.getStringExtra(EXTRA_ALBUM_URI)
        val albumId = intent.getStringExtra(EXTRA_ALBUM_ID)

        when {
            albumUri != null && openInSpotifyApp(albumUri) -> Unit
            albumId != null -> openInBrowser(albumId)
            else -> Toast.makeText(this, "Album unavailable", Toast.LENGTH_SHORT).show()
        }

        finish()
    }

    private fun openInSpotifyApp(albumUri: String): Boolean = try {
        startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(albumUri))
                .setPackage(SPOTIFY_PACKAGE)
        )
        true
    } catch (error: ActivityNotFoundException) {
        false
    }

    private fun openInBrowser(albumId: String) {
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/album/$albumId"))
            )
        } catch (error: ActivityNotFoundException) {
            Toast.makeText(this, "No app can open this album", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val EXTRA_ALBUM_ID = "album_id"
        const val EXTRA_ALBUM_URI = "album_uri"
        private const val SPOTIFY_PACKAGE = "com.spotify.music"
    }
}
