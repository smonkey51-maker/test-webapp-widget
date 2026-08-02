package com.example.musicshelf.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Disk cache for album artwork, sized for what a RemoteViews widget can actually carry.
 *
 * Why the aggressive downscaling: a widget's layout crosses a Binder transaction to the
 * launcher process, and the whole payload has to fit a hard ~1 MB limit. Bitmaps are the
 * only thing in a Glance tree big enough to matter, so the budget is spent deliberately:
 *
 *   2x2, one cover   @ 320px, RGB_565 -> 320*320*2 = 205 KB
 *   3x2, three covers @ 176px, RGB_565 -> 176*176*2 * 3 = 186 KB
 *
 * Both sit comfortably under the limit with room for the rest of the tree. ARGB_8888
 * would double each figure; album art has no alpha, so RGB_565 costs nothing visually
 * and buys the entire safety margin.
 */
class ArtworkCache(context: Context) {

    private val directory = File(context.applicationContext.cacheDir, "artwork").apply { mkdirs() }

    /** Downloads and stores artwork at both sizes. Existing files are left alone. */
    suspend fun cache(client: OkHttpClient, album: Album) = withContext(Dispatchers.IO) {
        val url = album.artworkUrl ?: return@withContext
        if (fileFor(album.id, Size.LARGE).exists() && fileFor(album.id, Size.SMALL).exists()) {
            return@withContext
        }

        val bytes = runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) null else response.body?.bytes()
            }
        }.getOrNull() ?: return@withContext

        Size.entries.forEach { size ->
            decodeScaled(bytes, size.pixels)?.let { bitmap ->
                writeBitmap(bitmap, fileFor(album.id, size))
                bitmap.recycle()
            }
        }
    }

    suspend fun load(albumId: String, size: Size): Bitmap? = withContext(Dispatchers.IO) {
        val file = fileFor(albumId, size)
        if (!file.exists()) return@withContext null
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, options) }.getOrNull()
    }

    /** Drops artwork for albums no longer in the catalog. */
    suspend fun retainOnly(albumIds: Set<String>) = withContext(Dispatchers.IO) {
        directory.listFiles()?.forEach { file ->
            val id = file.name.substringBeforeLast('@', missingDelimiterValue = "")
            if (id.isNotEmpty() && id !in albumIds) file.delete()
        }
    }

    private fun fileFor(albumId: String, size: Size) =
        File(directory, "${albumId}@${size.pixels}.jpg")

    /**
     * Two-pass decode: [BitmapFactory.Options.inJustDecodeBounds] reads the header only,
     * so the full-size bitmap is never allocated. Spotify's 640px originals would be
     * 1.6 MB each at ARGB_8888 — enough to OOM a widget update on a low-memory device.
     */
    private fun decodeScaled(bytes: ByteArray, targetPixels: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, targetPixels)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null

        // inSampleSize only halves, so the result is >= target. Scale the rest of the way.
        if (decoded.width <= targetPixels) return decoded
        return Bitmap.createScaledBitmap(decoded, targetPixels, targetPixels, true)
            .also { if (it !== decoded) decoded.recycle() }
    }

    private fun sampleSizeFor(sourceWidth: Int, targetPixels: Int): Int {
        var sample = 1
        while (sourceWidth / (sample * 2) >= targetPixels) sample *= 2
        return sample
    }

    private fun writeBitmap(bitmap: Bitmap, file: File) {
        runCatching {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }
    }

    enum class Size(val pixels: Int) {
        /** Single cover on the 2x2 layout. */
        LARGE(320),

        /** One of three covers on the 3x2 layout. */
        SMALL(176)
    }
}
