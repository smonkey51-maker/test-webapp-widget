package com.example.musicshelf.data

import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Persists the album catalog as a single JSON file.
 *
 * A file rather than DataStore or Room because the access pattern is
 * "replace everything on sync, read everything on render" — there is no partial
 * query to optimise for, and the widget's read must be cheap and synchronous-ish.
 */
class CatalogStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "catalog.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val writeMutex = Mutex()

    @Volatile
    private var cached: Catalog? = null

    suspend fun read(): Catalog = withContext(Dispatchers.IO) {
        cached?.let { return@withContext it }
        val loaded = runCatching {
            if (!file.exists()) Catalog() else json.decodeFromString<Catalog>(file.readText())
        }.getOrDefault(Catalog())
        cached = loaded
        loaded
    }

    suspend fun write(catalog: Catalog) = writeMutex.withLock {
        withContext(Dispatchers.IO) {
            // Write-then-rename so a crash mid-write cannot leave truncated JSON behind.
            val temporary = File(file.parentFile, "${file.name}.tmp")
            temporary.writeText(json.encodeToString(Catalog.serializer(), catalog))
            temporary.renameTo(file)
            cached = catalog
        }
    }

    suspend fun clear() = write(Catalog())
}
