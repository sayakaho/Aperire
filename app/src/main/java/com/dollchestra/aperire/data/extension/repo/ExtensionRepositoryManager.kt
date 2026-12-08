package com.dollchestra.aperire.data.extension.repo

import android.content.Context
import android.util.Log
import com.dollchestra.aperire.BuildConfig
import com.dollchestra.aperire.data.diagnostics.DiagnosticLogManager
import com.dollchestra.aperire.data.extension.runtime.EncryptedExtensionCookieStore
import com.dollchestra.aperire.data.extension.runtime.ExtensionHtmlBridge
import com.dollchestra.aperire.data.extension.runtime.ExtensionHttpBridge
import com.dollchestra.aperire.data.extension.runtime.ExtensionJsRuntime
import com.dollchestra.aperire.data.extension.runtime.ExtensionKvStorage
import com.dollchestra.aperire.data.extension.runtime.ExtensionScopedCookieJar
import com.dollchestra.aperire.data.extension.runtime.HostRateLimiter
import com.dollchestra.aperire.data.extension.runtime.hasSatisfiedSessionCookies
import com.dollchestra.aperire.data.extension.runtime.parseWebViewDomainCookies
import com.dollchestra.aperire.domain.extension.ExtensionAuthStatus
import com.dollchestra.aperire.domain.extension.ExtensionCapabilities
import com.dollchestra.aperire.domain.extension.ExtensionEngine
import com.dollchestra.aperire.domain.extension.ExtensionManifest
import com.dollchestra.aperire.domain.extension.ExtensionNotFoundException
import com.dollchestra.aperire.domain.extension.ExtensionRepositoryManifest
import com.dollchestra.aperire.domain.extension.FeedRequest
import com.dollchestra.aperire.domain.extension.FilterOptionGroup
import com.dollchestra.aperire.domain.extension.MatchedTarget
import com.dollchestra.aperire.domain.extension.PagedResult
import com.dollchestra.aperire.domain.extension.RemoteAuthorProfile
import com.dollchestra.aperire.domain.extension.RemoteChapterContent
import com.dollchestra.aperire.domain.extension.RemoteTocNode
import com.dollchestra.aperire.domain.extension.RemoteWorkDetail
import com.dollchestra.aperire.domain.extension.RemoteWorkSummary
import com.dollchestra.aperire.domain.extension.ResolvedUrlMatch
import com.dollchestra.aperire.domain.extension.SUPPORTED_EXTENSION_API_VERSION
import com.dollchestra.aperire.domain.extension.SearchRequest
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.OkHttpClient
import okhttp3.Request

data class InstalledExtensionRecord(
    val manifest: ExtensionManifest,
    val isHotUpdated: Boolean,
)

data class OfficialExtensionUpdateResult(
    val updatedExtensionIds: List<String>,
    val checkedCount: Int,
)

class ExtensionRepositoryManager(
    context: Context,
    private val httpClient: OkHttpClient,
) : ExtensionEngine {

    companion object {
        private const val TAG = "ExtensionRepoManager"
        private const val BUNDLED_ASSET_DIR = "extensions"
        private const val OVERRIDE_DIR = "extensions/overrides"
        private const val KV_DIR = "extensions/kv"
        private const val MANIFEST_FILENAME = "manifest.json"
    }

    private val appContext = context.applicationContext
    private val overrideDir = File(appContext.filesDir, OVERRIDE_DIR)
    private val kvDir = File(appContext.filesDir, KV_DIR)

    val cookieStore = EncryptedExtensionCookieStore(appContext)
    private val sharedRateLimiter = HostRateLimiter()
    private val htmlBridge = ExtensionHtmlBridge()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val runtimes = ConcurrentHashMap<String, ExtensionJsRuntime>()
    private val cookieJars = ConcurrentHashMap<String, ExtensionScopedCookieJar>()
    private val httpBridges = ConcurrentHashMap<String, ExtensionHttpBridge>()
    private val capabilityCache = ConcurrentHashMap<String, ExtensionCapabilities>()
    private val filterOptionsCache = ConcurrentHashMap<String, List<FilterOptionGroup>>()
    private val authSyncMutexes = ConcurrentHashMap<String, Mutex>()

    private val _installedExtensions = MutableStateFlow<List<InstalledExtensionRecord>>(emptyList())
    val installedExtensions: StateFlow<List<InstalledExtensionRecord>> = _installedExtensions.asStateFlow()

    init {
        refreshInstalledList()
    }

    fun listInstalledExtensions(): List<InstalledExtensionRecord> {
        val current = _installedExtensions.value
        if (current.isNotEmpty()) return current
        return refreshInstalledList()
    }

    fun refreshInstalledList(): List<InstalledExtensionRecord> {
        val merged = LinkedHashMap<String, InstalledExtensionRecord>()
        for (manifest in loadBundledManifests()) {
            if (manifest.apiVersion == SUPPORTED_EXTENSION_API_VERSION) {
                merged[manifest.id] = InstalledExtensionRecord(manifest = manifest, isHotUpdated = false)
            }
        }
        for (manifest in loadOverrideManifests().filter { it.apiVersion == SUPPORTED_EXTENSION_API_VERSION }) {
            val existing = merged[manifest.id]
            if (isValidOverrideScript(manifest) &&
                (existing == null || compareExtensionVersions(manifest.version, existing.manifest.version) >= 0)
            ) {
                merged[manifest.id] = InstalledExtensionRecord(manifest = manifest, isHotUpdated = true)
            }
        }
        val list = merged.values.toList()
        _installedExtensions.value = list
        return list
    }

    fun invalidateCookies(extensionId: String) {
        cookieJars[extensionId]?.invalidateCache()
    }

    fun clearCookies(extensionId: String) {
        cookieStore.clearCookies(extensionId)
        cookieJars[extensionId]?.invalidateCache()
    }

    fun httpBridgeFor(extensionId: String): ExtensionHttpBridge {
        val record = findRecord(extensionId)
        return httpBridges.computeIfAbsent(extensionId) {
            val jar = cookieJars.computeIfAbsent(extensionId) {
                ExtensionScopedCookieJar(extensionId, cookieStore)
            }
            ExtensionHttpBridge(
                extensionId = extensionId,
                allowedDomains = record.manifest.domains.toSet(),
                baseClient = httpClient,
                cookieJar = jar,
                rateLimiter = sharedRateLimiter,
            )
        }
    }

    suspend fun checkAndInstallOfficialUpdates(
        repoBaseUrl: String = defaultOfficialRepoBaseUrl(),
    ): OfficialExtensionUpdateResult = withContext(Dispatchers.IO) {
        val base = repoBaseUrl.trimEnd('/')
        val manifestReq = Request.Builder().url("$base/$MANIFEST_FILENAME").get().build()
        val remoteManifest = httpClient.newCall(manifestReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("Official extension manifest HTTP ${resp.code}")
            }
            val raw = resp.body.string()
            json.decodeFromString<ExtensionRepositoryManifest>(raw)
        }

        val currentById = refreshInstalledList().associateBy { it.manifest.id }
        val updatedIds = mutableListOf<String>()
        overrideDir.mkdirs()

        val updatedOverrides = loadOverrideManifests().associateBy { it.id }.toMutableMap()

        val pendingUpdates = remoteManifest.extensions.filter { remote ->
            remote.apiVersion == SUPPORTED_EXTENSION_API_VERSION &&
                isRemoteUpdateAvailable(remote, currentById[remote.id]?.manifest)
        }
        for (remote in pendingUpdates) {
            val entry = remote.entry.ifBlank { "${remote.id}.js" }
            val scriptReq = Request.Builder().url("$base/$entry").get().build()
            val scriptBytes = httpClient.newCall(scriptReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("Extension script '${remote.id}' HTTP ${resp.code}")
                }
                resp.body.bytes()
            }

            if (remote.sha256.isNotBlank()) {
                val actualHash = sha256Hex(scriptBytes)
                if (!actualHash.equals(remote.sha256, ignoreCase = true)) {
                    throw IOException("SHA-256 mismatch for extension '${remote.id}'")
                }
            }

            val targetFile = overrideScriptFile(remote.id)
            val tmpFile = File(overrideDir, "${targetFile.name}.tmp")
            tmpFile.writeBytes(scriptBytes)
            if (!tmpFile.renameTo(targetFile)) {
                targetFile.writeBytes(scriptBytes)
                tmpFile.delete()
            }

            updatedOverrides[remote.id] = remote
            updatedIds.add(remote.id)
            reloadRuntime(remote.id)
        }

        if (updatedIds.isNotEmpty()) {
            val savedManifest = ExtensionRepositoryManifest(
                schemaVersion = remoteManifest.schemaVersion,
                extensions = updatedOverrides.values.toList(),
            )
            File(overrideDir, MANIFEST_FILENAME).writeText(json.encodeToString(savedManifest))
            refreshInstalledList()
        }

        OfficialExtensionUpdateResult(
            updatedExtensionIds = updatedIds,
            checkedCount = remoteManifest.extensions.size,
        )
    }

    override suspend fun getManifest(extensionId: String): ExtensionManifest =
        findRecord(extensionId).manifest

    override suspend fun getCapabilities(extensionId: String): ExtensionCapabilities {
        capabilityCache[extensionId]?.let { return it }
        return runtimeFor(extensionId)
            .dispatch("capabilities", "{}", ExtensionCapabilities.serializer())
            .also { capabilityCache[extensionId] = it }
    }

    override suspend fun getFilterOptions(
        extensionId: String,
        scope: String,
        fieldKey: String,
    ): List<FilterOptionGroup> {
        val cacheKey = "$extensionId::$scope::$fieldKey"
        filterOptionsCache[cacheKey]?.let { return it }
        val payload = """{"scope":${json.encodeToString(scope)},"fieldKey":${json.encodeToString(fieldKey)}}"""
        return runtimeFor(extensionId)
            .dispatch("getFilterOptions", payload, ListSerializer(FilterOptionGroup.serializer()))
            .also { groups ->
                if (groups.isNotEmpty()) {
                    filterOptionsCache[cacheKey] = groups
                }
            }
    }

    override suspend fun matchUrl(url: String): ResolvedUrlMatch? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        val payload = json.encodeToString(mapOf("url" to trimmed))
        for (record in listInstalledExtensions()) {
            val matched = runtimeFor(record.manifest.id).dispatch(
                method = "matchUrl",
                payloadJson = payload,
                deserializer = MatchedTarget.serializer().nullable,
            )
            if (matched != null) {
                return ResolvedUrlMatch(extensionId = record.manifest.id, target = matched)
            }
        }
        return null
    }

    override suspend fun getFeed(
        extensionId: String,
        request: FeedRequest,
    ): PagedResult<RemoteWorkSummary> = runtimeFor(extensionId).dispatch(
        method = "getFeed",
        payloadJson = json.encodeToString(request),
        deserializer = PagedResult.serializer(RemoteWorkSummary.serializer()),
    )

    override suspend fun search(
        extensionId: String,
        request: SearchRequest,
    ): PagedResult<RemoteWorkSummary> = runtimeFor(extensionId).dispatch(
        method = "search",
        payloadJson = json.encodeToString(request),
        deserializer = PagedResult.serializer(RemoteWorkSummary.serializer()),
    )

    override suspend fun getAuthor(
        extensionId: String,
        authorId: String,
        page: Int,
    ): RemoteAuthorProfile {
        val payload = """{"authorId":${json.encodeToString(authorId)},"page":$page}"""
        return runtimeFor(extensionId).dispatch(
            method = "getAuthor",
            payloadJson = payload,
            deserializer = RemoteAuthorProfile.serializer(),
        )
    }

    override suspend fun getWorkDetail(
        extensionId: String,
        workId: String,
    ): RemoteWorkDetail {
        val payload = """{"workId":${json.encodeToString(workId)}}"""
        return runtimeFor(extensionId).dispatch(
            method = "getWorkDetail",
            payloadJson = payload,
            deserializer = RemoteWorkDetail.serializer(),
        )
    }

    override suspend fun getToc(
        extensionId: String,
        workId: String,
    ): List<RemoteTocNode> {
        val payload = """{"workId":${json.encodeToString(workId)}}"""
        return runtimeFor(extensionId).dispatch(
            method = "getToc",
            payloadJson = payload,
            deserializer = ListSerializer(RemoteTocNode.serializer()),
        )
    }

    override suspend fun getChapterContent(
        extensionId: String,
        workId: String,
        chapterId: String,
    ): RemoteChapterContent {
        val payload = """{"workId":${json.encodeToString(workId)},"chapterId":${json.encodeToString(chapterId)}}"""
        return runtimeFor(extensionId).dispatch(
            method = "getChapterContent",
            payloadJson = payload,
            deserializer = RemoteChapterContent.serializer(),
        )
    }

    override suspend fun checkAuthStatus(extensionId: String): ExtensionAuthStatus {
        val authSpec = getCapabilities(extensionId).auth
            ?: return ExtensionAuthStatus(isLoggedIn = false)
        val mutex = authSyncMutexes.computeIfAbsent(extensionId) { Mutex() }
        return mutex.withLock {
            val storedCookies = withContext(Dispatchers.IO) { cookieStore.loadCookies(extensionId) }
            if (!hasSatisfiedSessionCookies(storedCookies, authSpec)) {
                return@withLock ExtensionAuthStatus(isLoggedIn = false)
            }
            dispatchCheckAuthStatus(extensionId)
        }
    }

    suspend fun verifyAndSyncCookies(
        extensionId: String,
        domainCookies: Map<String, String>,
    ): ExtensionAuthStatus {
        val authSpec = getCapabilities(extensionId).auth
            ?: return ExtensionAuthStatus(isLoggedIn = false)
        if (domainCookies.isEmpty()) {
            return ExtensionAuthStatus(isLoggedIn = false)
        }
        val mutex = authSyncMutexes.computeIfAbsent(extensionId) { Mutex() }
        return mutex.withLock {
            val candidateCookies = parseWebViewDomainCookies(domainCookies)
            if (!hasSatisfiedSessionCookies(candidateCookies, authSpec)) {
                return@withLock ExtensionAuthStatus(isLoggedIn = false)
            }
            val previousCookies = withContext(Dispatchers.IO) {
                cookieStore.loadCookies(extensionId).also {
                    cookieStore.replaceDomainCookies(extensionId, domainCookies)
                    invalidateCookies(extensionId)
                }
            }
            val verificationResult = runCatching { dispatchCheckAuthStatus(extensionId) }
            val verified = verificationResult.getOrElse { error ->
                withContext(Dispatchers.IO) { restoreCookiesLocked(extensionId, previousCookies) }
                throw error
            }
            if (!verified.isLoggedIn) {
                withContext(Dispatchers.IO) { restoreCookiesLocked(extensionId, previousCookies) }
            }
            verified
        }
    }

    private suspend fun dispatchCheckAuthStatus(extensionId: String): ExtensionAuthStatus =
        runtimeFor(extensionId).dispatch(
            method = "checkAuthStatus",
            payloadJson = "{}",
            deserializer = ExtensionAuthStatus.serializer(),
        )

    private fun restoreCookiesLocked(extensionId: String, previousCookies: List<Cookie>) {
        if (previousCookies.isEmpty()) {
            cookieStore.clearCookies(extensionId)
        } else {
            cookieStore.saveCookies(extensionId, previousCookies)
        }
        invalidateCookies(extensionId)
    }

    override suspend fun getUserCollection(
        extensionId: String,
        collectionId: String,
        page: Int,
    ): PagedResult<RemoteWorkSummary> {
        val payload = """{"collectionId":${json.encodeToString(collectionId)},"page":$page}"""
        return runtimeFor(extensionId).dispatch(
            method = "getUserCollection",
            payloadJson = payload,
            deserializer = PagedResult.serializer(RemoteWorkSummary.serializer()),
        )
    }

    private suspend fun runtimeFor(extensionId: String): ExtensionJsRuntime {
        runtimes[extensionId]?.let { return it }
        val record = findRecord(extensionId)
        val scriptSource = withContext(Dispatchers.IO) { loadScriptSource(record) }
        val runtime = ExtensionJsRuntime(
            manifest = record.manifest,
            scriptSource = scriptSource,
            httpBridge = httpBridgeFor(extensionId),
            htmlBridge = htmlBridge,
            storage = FileExtensionKvStorage(kvDir, extensionId),
            onLog = { level, message ->
                val androidLevel = when (level.lowercase()) {
                    "error" -> Log.ERROR
                    "warn" -> Log.WARN
                    "debug" -> Log.DEBUG
                    else -> Log.INFO
                }
                Log.println(androidLevel, "Ext:$extensionId", message)
                DiagnosticLogManager.record(androidLevel, "Ext:$extensionId", message)
            },
        )
        val existing = runtimes.putIfAbsent(extensionId, runtime)
        if (existing != null) {
            runtime.close()
            return existing
        }
        return runtime
    }

    private fun reloadRuntime(extensionId: String) {
        runtimes.remove(extensionId)?.close()
        httpBridges.remove(extensionId)
        capabilityCache.remove(extensionId)
        val prefix = "$extensionId::"
        filterOptionsCache.keys.removeIf { it.startsWith(prefix) }
    }

    private fun findRecord(extensionId: String): InstalledExtensionRecord =
        listInstalledExtensions().firstOrNull { it.manifest.id == extensionId }
            ?: throw ExtensionNotFoundException(extensionId)

    private fun loadScriptSource(record: InstalledExtensionRecord): String {
        if (record.isHotUpdated) {
            val file = overrideScriptFile(record.manifest.id)
            if (file.isFile) return file.readText()
        }
        val entry = record.manifest.entry.ifBlank { "${record.manifest.id}.js" }
        return appContext.assets.open("$BUNDLED_ASSET_DIR/$entry").bufferedReader().use { it.readText() }
    }

    private fun loadBundledManifests(): List<ExtensionManifest> = runCatching {
        val raw = appContext.assets.open("$BUNDLED_ASSET_DIR/$MANIFEST_FILENAME")
            .bufferedReader()
            .use { it.readText() }
        json.decodeFromString<ExtensionRepositoryManifest>(raw).extensions
    }.onFailure {
        Log.w(TAG, "Failed to load bundled extension manifest", it)
    }.getOrDefault(emptyList())

    private fun loadOverrideManifests(): List<ExtensionManifest> {
        val file = File(overrideDir, MANIFEST_FILENAME)
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<ExtensionRepositoryManifest>(file.readText()).extensions
        }.onFailure {
            Log.w(TAG, "Failed to load override extension manifest", it)
        }.getOrDefault(emptyList())
    }

    private fun isValidOverrideScript(manifest: ExtensionManifest): Boolean {
        val scriptFile = overrideScriptFile(manifest.id)
        if (!scriptFile.isFile) return false
        if (manifest.sha256.isNotBlank() &&
            !sha256Hex(scriptFile.readBytes()).equals(manifest.sha256, ignoreCase = true)
        ) {
            Log.w(TAG, "Ignoring corrupted override script for ${manifest.id}")
            return false
        }
        return true
    }

    private fun isRemoteUpdateAvailable(remote: ExtensionManifest, local: ExtensionManifest?): Boolean {
        if (local == null) return true
        val cmp = compareExtensionVersions(remote.version, local.version)
        return cmp > 0 || (cmp == 0 && remote.sha256.isNotBlank() && !remote.sha256.equals(local.sha256, ignoreCase = true))
    }

    private fun overrideScriptFile(extensionId: String): File {
        val safe = extensionId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(overrideDir, "$safe.js")
    }

    private fun defaultOfficialRepoBaseUrl(): String =
        "https://raw.githubusercontent.com/${BuildConfig.UPDATE_GITHUB_REPO}/main/extensions/dist"
}

internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02x".format(it) }

internal fun compareExtensionVersions(a: String, b: String): Int {
    val partsA = a.split('.').map { it.toIntOrNull() ?: 0 }
    val partsB = b.split('.').map { it.toIntOrNull() ?: 0 }
    val maxLen = maxOf(partsA.size, partsB.size)
    for (i in 0 until maxLen) {
        val va = partsA.getOrElse(i) { 0 }
        val vb = partsB.getOrElse(i) { 0 }
        if (va != vb) return va.compareTo(vb)
    }
    return 0
}

private class FileExtensionKvStorage(
    private val baseDir: File,
    extensionId: String,
) : ExtensionKvStorage {
    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(baseDir, "${extensionId.replace(Regex("[^a-zA-Z0-9._-]"), "_")}.json")
    private val lock = Any()
    private var cache: MutableMap<String, String>? = null

    override fun get(key: String): String? = synchronized(lock) {
        ensureLoadedLocked()[key]
    }

    override fun set(key: String, value: String?) = synchronized(lock) {
        val map = ensureLoadedLocked()
        if (value == null) map.remove(key) else map[key] = value
        baseDir.mkdirs()
        file.writeText(json.encodeToString(map))
    }

    private fun ensureLoadedLocked(): MutableMap<String, String> {
        cache?.let { return it }
        val loaded = if (file.isFile) {
            runCatching { json.decodeFromString<Map<String, String>>(file.readText()).toMutableMap() }
                .getOrDefault(mutableMapOf())
        } else {
            mutableMapOf()
        }
        cache = loaded
        return loaded
    }
}
