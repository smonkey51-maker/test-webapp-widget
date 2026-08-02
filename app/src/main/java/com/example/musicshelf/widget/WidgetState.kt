package com.example.musicshelf.widget

import android.content.Context
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition

/**
 * The browse cursor, stored per widget instance.
 *
 * Per instance rather than globally on purpose: two Music Shelf widgets on the same home
 * screen should be able to sit on different albums. Glance keys its state by [GlanceId],
 * which gives that for free.
 */
object WidgetState {

    private val CURSOR = intPreferencesKey("cursor")

    suspend fun readCursor(context: Context, id: GlanceId): Int =
        getAppWidgetState(context, PreferencesGlanceStateDefinition, id)[CURSOR] ?: 0

    /** Moves the cursor and returns the clamped result. */
    suspend fun step(context: Context, id: GlanceId, forward: Boolean, albumCount: Int): Int {
        var updated = 0
        updateAppWidgetState(context, id) { preferences ->
            val current = preferences[CURSOR] ?: 0
            updated = (current + if (forward) 1 else -1)
                .coerceIn(0, (albumCount - 1).coerceAtLeast(0))
            preferences[CURSOR] = updated
        }
        return updated
    }

    suspend fun reset(context: Context, id: GlanceId) {
        updateAppWidgetState(context, id) { it[CURSOR] = 0 }
    }
}
