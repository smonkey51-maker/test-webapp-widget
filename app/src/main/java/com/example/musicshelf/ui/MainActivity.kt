package com.example.musicshelf.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.example.musicshelf.MusicShelfApp
import com.example.musicshelf.auth.SpotifyAuth
import com.example.musicshelf.work.CatalogSyncWorker
import kotlinx.coroutines.launch

/**
 * Configuration screen: connect, disconnect, sync.
 *
 * Intentionally thin. The widget is the product; this exists because OAuth needs a
 * foreground activity and users need somewhere to see whether sync is working.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as MusicShelfApp

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SettingsScreen(
                        onConnect = { connect() },
                        onDisconnect = {
                            lifecycleScope.launch {
                                app.repository.disconnect()
                                CatalogSyncWorker.cancelAll(this@MainActivity)
                                toast("Disconnected")
                            }
                        },
                        onSync = {
                            CatalogSyncWorker.enqueueImmediate(this)
                            toast("Sync started")
                        }
                    )
                }
            }
        }
    }

    private fun connect() {
        val app = application as MusicShelfApp
        try {
            val pending = SpotifyAuth.beginAuthorization(this)
            app.rememberPendingAuthorization(pending)
        } catch (error: SpotifyAuth.MissingClientIdException) {
            toast(getString(com.example.musicshelf.R.string.missing_client_id))
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun SettingsScreen(
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSync: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as MusicShelfApp

    var connected by remember { mutableStateOf(false) }
    var albumCount by remember { mutableStateOf(0) }

    // Re-read on every entry: the worker may have synced while this screen was away.
    LaunchedEffect(Unit) {
        connected = app.repository.isConnected()
        albumCount = app.repository.catalog().albums.size
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Music Shelf",
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            text = if (connected) "Connected · $albumCount albums cached" else "Not connected",
            style = MaterialTheme.typography.bodyMedium
        )

        if (connected) {
            Button(onClick = onSync) { Text("Sync now") }
            OutlinedButton(onClick = onDisconnect) { Text("Disconnect") }
        } else {
            Button(onClick = onConnect) { Text("Connect Spotify") }
        }

        Text(
            text = "Add the Music Shelf widget to your home screen at 2x2 or 3x2.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
