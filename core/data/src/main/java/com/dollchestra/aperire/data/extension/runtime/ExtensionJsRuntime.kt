package com.dollchestra.aperire.data.extension.runtime

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.define
import com.dollchestra.aperire.domain.extension.ExtensionAuthRequiredException
import com.dollchestra.aperire.domain.extension.ExtensionException
import com.dollchestra.aperire.domain.extension.ExtensionManifest
import com.dollchestra.aperire.domain.extension.ExtensionRuntimeException
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

interface ExtensionKvStorage {
    fun get(key: String): String?
    fun set(key: String, value: String?)
}

class InMemoryExtensionKvStorage : ExtensionKvStorage {
    private val map = LinkedHashMap<String, String>()
    override fun get(key: String): String? = synchronized(map) { map[key] }
    override fun set(key: String, value: String?) {
        synchronized(map) {
            if (value == null) map.remove(key) else map[key] = value
        }
    }
}

class ExtensionJsRuntime(
    val manifest: ExtensionManifest,
    private val scriptSource: String,
    private val httpBridge: ExtensionHttpBridge,
    private val htmlBridge: ExtensionHtmlBridge = ExtensionHtmlBridge(),
    private val storage: ExtensionKvStorage = InMemoryExtensionKvStorage(),
    private val settings: ExtensionSettingsAccessor = InMemoryExtensionSettingsAccessor(),
    private val onLog: (level: String, message: String) -> Unit = { _, _ -> },
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val executionTimeoutMs: Long = DEFAULT_EXECUTION_TIMEOUT_MS,
) : Closeable {

    companion object {
        const val DEFAULT_EXECUTION_TIMEOUT_MS = 30_000L
        private const val BRIDGE_NAME = "__aperireBridge"
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = false
    }

    private class PendingDispatch(
        val deferred: CompletableDeferred<String> = CompletableDeferred(),
    ) {
        val inFlightFetchJobs: MutableSet<Job> = ConcurrentHashMap.newKeySet()
        @Volatile
        var lastBridgeError: Throwable? = null

        fun cancelAll() {
            inFlightFetchJobs.forEach { it.cancel() }
            inFlightFetchJobs.clear()
            deferred.cancel()
        }
    }

    private val mutex = Mutex()
    private val pendingCalls = ConcurrentHashMap<String, PendingDispatch>()
    private val nextCallId = AtomicLong(0L)
    @Volatile
    private var activeCallId: String? = null
    private var quickJs: QuickJs? = null
    private var closed = false

    suspend fun <T> dispatch(
        method: String,
        payloadJson: String = "{}",
        deserializer: DeserializationStrategy<T>,
    ): T {
        val raw = dispatchRaw(method, payloadJson)
        return try {
            json.decodeFromString(deserializer, raw)
        } catch (e: SerializationException) {
            val msg = "Extension '${manifest.id}' returned invalid payload for '$method': ${e.message}"
            onLog("error", msg)
            throw ExtensionRuntimeException(msg, e)
        } catch (e: IllegalArgumentException) {
            val msg = "Extension '${manifest.id}' returned invalid payload for '$method': ${e.message}"
            onLog("error", msg)
            throw ExtensionRuntimeException(msg, e)
        }
    }

    suspend fun dispatchRaw(method: String, payloadJson: String = "{}"): String =
        withContext(dispatcher) {
            mutex.withLock {
                check(!closed) { "ExtensionJsRuntime for '${manifest.id}' is already closed" }
                val engine = ensureEngineLocked()
                val callId = nextCallId.incrementAndGet().toString()
                val encodedCallId = json.encodeToString(callId)
                val encodedMethod = json.encodeToString(method)
                val encodedPayload = json.encodeToString(payloadJson)
                val pending = PendingDispatch()
                pendingCalls[callId] = pending
                activeCallId = callId
                try {
                    runCatching {
                        withTimeout(executionTimeoutMs) {
                            // QuickJs.evaluate() stringifies unresolved/fulfilled Promise objects when called as a script;
                            // resolve the async dispatch via host callbacks so both sync and async bridge calls return cleanly.
                            engine.evaluate<Any?>(
                                """
                                (function() {
                                  try {
                                    Promise.resolve(globalThis.__aperireDispatch($encodedMethod, $encodedPayload)).then(
                                      function(res) { globalThis.$BRIDGE_NAME.__onResult($encodedCallId, res == null ? "null" : String(res)); },
                                      function(err) { globalThis.$BRIDGE_NAME.__onError($encodedCallId, err && err.message ? String(err.message) : String(err)); }
                                    );
                                  } catch (err) {
                                    globalThis.$BRIDGE_NAME.__onError($encodedCallId, err && err.message ? String(err.message) : String(err));
                                  }
                                })();
                                """.trimIndent()
                            )
                            pending.deferred.await()
                        }
                    }.getOrElse { error ->
                        val mapped = mapDispatchError(method, error)
                        if (mapped !is CancellationException && mapped !is ExtensionAuthRequiredException) {
                            onLog("error", mapped.message ?: mapped.toString())
                        }
                        throw mapped
                    }
                } finally {
                    if (activeCallId == callId) {
                        activeCallId = null
                    }
                    pendingCalls.remove(callId)?.cancelAll()
                }
            }
        }

    private fun mapDispatchError(method: String, error: Throwable): Throwable = when {
        error is CancellationException -> error
        error is ExtensionException -> error
        error is IOException -> error
        error.message?.contains("AUTH_REQUIRED") == true -> ExtensionAuthRequiredException(manifest.id)
        else -> ExtensionRuntimeException(
            "Extension '${manifest.id}' failed in '$method': ${error.message}",
            error,
        )
    }

    private suspend fun ensureEngineLocked(): QuickJs {
        quickJs?.let { return it }
        val engine = QuickJs.create(dispatcher)
        val initResult = runCatching {
            bindHostBridge(engine)
            withTimeout(executionTimeoutMs) {
                engine.evaluate<Any?>(scriptSource)
            }
        }
        initResult.onFailure { error ->
            engine.close()
            if (error is CancellationException) throw error
            val msg = "Failed to initialize extension '${manifest.id}': ${error.message}"
            onLog("error", msg)
            throw ExtensionRuntimeException(msg, error)
        }
        quickJs = engine
        return engine
    }

    private fun bindHostBridge(engine: QuickJs) {
        engine.define(BRIDGE_NAME) {
            asyncFunction("fetch") { args ->
                val requestJson = requireNotNull(args.firstOrNull()) {
                    "Missing requestJson argument"
                }.toString()
                val ownerPending = activeCallId?.let { pendingCalls[it] }
                val fetchJob = currentCoroutineContext()[Job]
                if (ownerPending != null && fetchJob != null) {
                    ownerPending.inFlightFetchJobs.add(fetchJob)
                }
                try {
                    runCatching { httpBridge.fetchJson(requestJson) }
                        .onSuccess { ownerPending?.lastBridgeError = null }
                        .onFailure { error ->
                            if (error !is CancellationException) {
                                ownerPending?.lastBridgeError = error
                            }
                        }
                        .getOrThrow()
                } finally {
                    if (ownerPending != null && fetchJob != null) {
                        ownerPending.inFlightFetchJobs.remove(fetchJob)
                    }
                }
            }
            function("__onResult") { args ->
                val callId = args.getOrNull(0)?.toString() ?: return@function
                val payload = args.getOrNull(1)?.toString() ?: "null"
                pendingCalls.remove(callId)?.deferred?.complete(payload)
            }
            function("__onError") { args ->
                val callId = args.getOrNull(0)?.toString() ?: return@function
                val message = args.getOrNull(1)?.toString().orEmpty().ifBlank { "Unknown JS error" }
                val pending = pendingCalls.remove(callId) ?: return@function
                val bridged = pending.lastBridgeError
                val error = when {
                    message.contains("AUTH_REQUIRED") -> ExtensionAuthRequiredException(manifest.id)
                    bridged is ExtensionException || bridged is IOException -> bridged
                    else -> ExtensionRuntimeException("Extension '${manifest.id}' failed: $message")
                }
                pending.deferred.completeExceptionally(error)
            }
            function("htmlSelectAll") { args ->
                val html = args.getOrNull(0)?.toString().orEmpty()
                val selector = args.getOrNull(1)?.toString().orEmpty()
                htmlBridge.selectAll(html, selector)
            }
            function("htmlSelectFirst") { args ->
                val html = args.getOrNull(0)?.toString().orEmpty()
                val selector = args.getOrNull(1)?.toString().orEmpty()
                htmlBridge.selectFirst(html, selector)
            }
            function("htmlCleanChapter") { args ->
                val html = args.getOrNull(0)?.toString().orEmpty()
                htmlBridge.cleanChapterHtml(html)
            }
            function("storageGet") { args ->
                val key = args.getOrNull(0)?.toString().orEmpty()
                storage.get(key)
            }
            function("storageSet") { args ->
                val key = args.getOrNull(0)?.toString().orEmpty()
                val value = args.getOrNull(1)?.toString()
                storage.set(key, value)
            }
            function("getSetting") { args ->
                val key = args.getOrNull(0)?.toString().orEmpty()
                settings.get(key)
            }
            function("getSettings") {
                json.encodeToString(settings.getAll())
            }
            function("log") { args ->
                val level = args.getOrNull(0)?.toString() ?: "info"
                val message = args.getOrNull(1)?.toString().orEmpty()
                onLog(level, message)
            }
        }
    }

    override fun close() {
        closed = true
        activeCallId = null
        pendingCalls.values.forEach { it.cancelAll() }
        pendingCalls.clear()
        quickJs?.close()
        quickJs = null
    }
}
