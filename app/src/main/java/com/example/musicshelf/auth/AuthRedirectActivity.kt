package com.example.musicshelf.auth

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.example.musicshelf.MusicShelfApp
import com.example.musicshelf.ui.MainActivity
import com.example.musicshelf.work.CatalogSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Landing point for the `musicshelf://auth` redirect.
 *
 * Finishes immediately in every path — this is a handoff, not a screen.
 */
class AuthRedirectActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as MusicShelfApp
        val data = intent?.data
        val pending = app.consumePendingAuthorization()

        val error = data?.getQueryParameter("error")
        val code = data?.getQueryParameter("code")
        val state = data?.getQueryParameter("state")

        when {
            error != null -> finishWith("Spotify authorization failed: $error")

            code == null || pending == null -> finishWith("Authorization response was incomplete")

            // Guards against a redirect this app did not initiate.
            state != pending.state -> finishWith("Authorization state mismatch")

            else -> exchange(app, code, pending.verifier)
        }
    }

    private fun exchange(app: MusicShelfApp, code: String, verifier: String) {
        CoroutineScope(Dispatchers.IO).launch {
            val message = try {
                val tokens = SpotifyAuth.exchangeCode(app.httpClient, code, verifier)
                app.tokenStore.save(tokens)
                CatalogSyncWorker.enqueueImmediate(app)
                CatalogSyncWorker.schedulePeriodic(app)
                "Spotify connected"
            } catch (error: Exception) {
                "Could not complete sign-in: ${error.message}"
            }
            withContext(Dispatchers.Main) { finishWith(message) }
        }
    }

    private fun finishWith(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
        finish()
    }
}
