package com.dollchestra.aperire.data.extension.runtime

import android.content.Context
import android.util.Log
import com.dollchestra.aperire.data.preferences.CryptoEngine
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

interface ExtensionSettingsAccessor {
    fun get(key: String): String?
    fun getAll(): Map<String, String>
}

class InMemoryExtensionSettingsAccessor(
    initial: Map<String, String> = emptyMap(),
) : ExtensionSettingsAccessor {
    private val map = LinkedHashMap(initial)

    override fun get(key: String): String? = synchronized(map) { map[key] }

    override fun getAll(): Map<String, String> = synchronized(map) { LinkedHashMap(map) }

    fun update(updates: Map<String, String?>): List<String> = synchronized(map) {
        val changed = ArrayList<String>()
        for ((key, value) in updates) {
            val prev = map[key]
            if (value == null) {
                if (prev != null) {
                    map.remove(key)
                    changed.add(key)
                }
            } else if (prev != value) {
                map[key] = value
                changed.add(key)
            }
        }
        changed
    }
}

interface ExtensionSettingsPersistence {
    fun loadAll(extensionId: String): Map<String, String>
    fun saveUpdates(extensionId: String, updates: Map<String, String?>): List<String>
    fun clear(extensionId: String)
}

class EncryptedExtensionSettingsStore(context: Context) : ExtensionSettingsPersistence {

    companion object {
        private const val TAG = "ExtensionSettingsStore"
        private const val SETTINGS_DIR = "extensions/settings"
    }

    private val dir = File(context.applicationContext.filesDir, SETTINGS_DIR)
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, Map<String, String>>()
    private val lock = Any()

    override fun loadAll(extensionId: String): Map<String, String> {
        cache[extensionId]?.let { return it }
        return synchronized(lock) {
            cache[extensionId]?.let { return it }
            val loaded = readFromDiskLocked(extensionId)
            cache[extensionId] = loaded
            loaded
        }
    }

    override fun saveUpdates(extensionId: String, updates: Map<String, String?>): List<String> {
        if (updates.isEmpty()) return emptyList()
        return synchronized(lock) {
            val current = LinkedHashMap(cache[extensionId] ?: readFromDiskLocked(extensionId))
            val changed = ArrayList<String>()
            for ((key, value) in updates) {
                val prev = current[key]
                if (value == null) {
                    if (prev != null) {
                        current.remove(key)
                        changed.add(key)
                    }
                } else if (prev != value) {
                    current[key] = value
                    changed.add(key)
                }
            }
            if (changed.isEmpty()) return emptyList()
            val snapshot = LinkedHashMap(current)
            writeToDiskLocked(extensionId, snapshot)
            cache[extensionId] = snapshot
            changed
        }
    }

    override fun clear(extensionId: String) {
        synchronized(lock) {
            cache.remove(extensionId)
            settingsFile(extensionId).delete()
        }
    }

    fun accessorFor(extensionId: String): ExtensionSettingsAccessor = object : ExtensionSettingsAccessor {
        override fun get(key: String): String? = loadAll(extensionId)[key]
        override fun getAll(): Map<String, String> = loadAll(extensionId)
    }

    private fun readFromDiskLocked(extensionId: String): Map<String, String> {
        val file = settingsFile(extensionId)
        if (!file.isFile) return emptyMap()
        val encrypted = runCatching { file.readText() }.getOrNull().orEmpty()
        if (encrypted.isBlank()) return emptyMap()
        val decrypted = CryptoEngine.decryptOrNull(encrypted) ?: return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, String>>(decrypted)
        }.onFailure {
            Log.w(TAG, "Failed to parse stored settings for $extensionId", it)
        }.getOrDefault(emptyMap())
    }

    private fun writeToDiskLocked(extensionId: String, values: Map<String, String>) {
        val file = settingsFile(extensionId)
        if (values.isEmpty()) {
            file.delete()
            return
        }
        dir.mkdirs()
        val encrypted = CryptoEngine.encrypt(json.encodeToString(values))
        val tmp = File(dir, "${file.name}.tmp")
        tmp.writeText(encrypted)
        if (!tmp.renameTo(file)) {
            file.writeText(encrypted)
            tmp.delete()
        }
    }

    private fun settingsFile(extensionId: String): File {
        val safeName = extensionId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(dir, "$safeName.enc")
    }
}
