package com.kelolakelas.app.core.cache

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

interface LocalCacheStore {
    suspend fun get(key: String): String?
    suspend fun put(key: String, value: String)
    suspend fun remove(key: String)
    suspend fun clearAll()
}

class InMemoryLocalCacheStore : LocalCacheStore {
    private val map = ConcurrentHashMap<String, String>()
    override suspend fun get(key: String): String? = map[key]
    override suspend fun put(key: String, value: String) {
        map[key] = value
    }
    override suspend fun remove(key: String) {
        map.remove(key)
    }
    override suspend fun clearAll() {
        map.clear()
    }
}

class FileLocalCacheStore(baseDir: File) : LocalCacheStore {
    private val cacheDir = File(baseDir, "kelolakelas_cache").apply { mkdirs() }

    private fun fileFor(key: String): File {
        val safe = key.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(cacheDir, "$safe.json")
    }

    override suspend fun get(key: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val file = fileFor(key)
            if (file.exists()) file.readText(Charsets.UTF_8) else null
        }.getOrNull()
    }

    override suspend fun put(key: String, value: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                cacheDir.mkdirs()
                fileFor(key).writeText(value, Charsets.UTF_8)
            }
        }
    }

    override suspend fun remove(key: String) {
        withContext(Dispatchers.IO) {
            runCatching { fileFor(key).delete() }
        }
    }

    override suspend fun clearAll() {
        withContext(Dispatchers.IO) {
            runCatching { cacheDir.listFiles()?.forEach { it.delete() } }
        }
    }
}
