package com.example.musicshelf.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.ActionCallback
import com.example.musicshelf.MusicShelfApp

/**
 * Steps the browse cursor one album in either direction.
 *
 * This is the whole "browsing" interaction. It runs in the app's process (the launcher
 * only fires the PendingIntent), so it can touch DataStore and then ask Glance to
 * recompose that one widget instance.
 */
class BrowseAction : ActionCallback {

    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val forward = parameters[FORWARD] ?: return
        val app = context.applicationContext as MusicShelfApp
        val albumCount = app.repository.catalog().albums.size
        if (albumCount == 0) return

        WidgetState.step(context, glanceId, forward, albumCount)

        // Only this instance recomposes — a second widget keeps its own position.
        MusicShelfWidget().update(context, glanceId)
    }

    companion object {
        private val FORWARD = ActionParameters.Key<Boolean>("forward")

        fun parameters(forward: Boolean) = actionParametersOf(FORWARD to forward)
    }
}
