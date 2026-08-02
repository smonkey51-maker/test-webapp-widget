package com.example.musicshelf.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.musicshelf.MusicShelfApp
import com.example.musicshelf.data.SpotifyApi
import com.example.musicshelf.widget.MusicShelfWidget
import java.util.concurrent.TimeUnit

/**
 * Refreshes the catalog in the background.
 *
 * A widget cannot do network work itself: `provideGlance` runs on a tight budget in
 * response to the launcher, and a network round trip there means a blank widget for
 * seconds or an ANR-adjacent stall. So sync happens here and the widget only ever
 * reads local state.
 */
class CatalogSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as MusicShelfApp
        if (!app.repository.isConnected()) return Result.success()

        val outcome = app.repository.sync()

        return outcome.fold(
            onSuccess = {
                // Tell every placed widget to recompose against the new catalog.
                MusicShelfWidget.updateAll(applicationContext)
                Result.success()
            },
            onFailure = { error ->
                when {
                    // Token gone for good — retrying will not help, the user must reconnect.
                    error is SpotifyApi.NotConnectedException -> Result.success()
                    // 429/5xx are worth another pass with WorkManager's backoff.
                    error is SpotifyApi.ApiException && error.statusCode < 500 &&
                        error.statusCode != 429 -> Result.failure()
                    else -> Result.retry()
                }
            }
        )
    }

    companion object {
        private const val PERIODIC_WORK = "catalog-sync-periodic"
        private const val IMMEDIATE_WORK = "catalog-sync-now"

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<CatalogSyncWorker>(6, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK,
                // KEEP so re-running the app does not reset the interval each launch.
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun enqueueImmediate(context: Context) {
            val request = OneTimeWorkRequestBuilder<CatalogSyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancelAll(context: Context) {
            WorkManager.getInstance(context).apply {
                cancelUniqueWork(PERIODIC_WORK)
                cancelUniqueWork(IMMEDIATE_WORK)
            }
        }
    }
}
