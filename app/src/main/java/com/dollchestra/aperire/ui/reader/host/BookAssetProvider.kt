package com.dollchestra.aperire.ui.reader.host

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.webkit.WebResourceResponse
import androidx.collection.LruCache
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubChapterPipeline
import com.dollchestra.aperire.data.parser.txt.TxtParser
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.EpubSliceMapper
import com.dollchestra.aperire.domain.reader.InitialReaderConfig
import com.dollchestra.aperire.domain.reader.ReaderJson
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.reader.ReadingSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import java.nio.channels.FileChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

data class BookRenderParams(
    val settings: ReadingSettings,
    val chapter: Chapter,
    val bgHex: String,
    val fgHex: String,
    val isDark: Boolean = false,
    val initialChapterProgress: Float = 0f,
    val initialCharOffset: Int = 0,
    val seekRequestId: Long = 0L
)

class BookAssetProvider(
    private val context: Context,
    private val book: Book,
    private val chaptersProvider: () -> List<Chapter>,
    private val paramsProvider: () -> BookRenderParams,
    private val pipeline: EpubChapterPipeline = EpubChapterPipeline(),
    private val archiveFactory: (() -> EpubArchive)? = null,
    private val txtChannelFactory: (() -> FileChannel)? = null
) : AutoCloseable {
    private val isClosed = AtomicBoolean(false)

    private var internalArchive: EpubArchive? = null
    private val archiveLock = Any()

    private var txtPfd: ParcelFileDescriptor? = null
    private var txtChannel: FileChannel? = null
    private val txtLock = Any()
    private val txtChapterCache = LruCache<Int, String>(64)

    val closed: Boolean
        get() = isClosed.get()

    internal fun hasOpenArchive(): Boolean = synchronized(archiveLock) { internalArchive != null }

    internal fun hasOpenTxtChannel(): Boolean = synchronized(txtLock) { txtChannel != null || txtPfd != null }

    private val cachedThemeCssBytes: ByteArray
        get() = ReaderAssetCache.getThemeCssBytes(context)
    private val cachedBridgeJsBytes: ByteArray
        get() = ReaderAssetCache.getBridgeJsBytes(context)
    private val customCssFile by lazy { context.filesDir.resolve(CUSTOM_CSS_FILE_NAME) }

    private val hasCustomCss: Boolean
        get() = customCssFile.let { it.exists() && it.length() > 0 }

    val virtualDomain: String = getVirtualDomain(book.bookUuid)

    private var cachedChapterUrls: List<String?>? = null
    private var cachedChapterUrlsSource: List<Chapter>? = null

    private fun resolveChapterUrls(): List<String?> {
        val chapters = chaptersProvider()
        if (cachedChapterUrls != null && cachedChapterUrlsSource === chapters) {
            return cachedChapterUrls!!
        }
        val urls = chapters.map { ch ->
            val res = ch.primaryResourcePath
            "$virtualDomain${res.removePrefix("/").substringBefore('#')}"
        }
        cachedChapterUrls = urls
        cachedChapterUrlsSource = chapters
        return urls
    }

    private fun resolveArchive(): EpubArchive? {
        if (isClosed.get()) return null
        return synchronized(archiveLock) {
            if (isClosed.get()) {
                null
            } else {
                internalArchive ?: run {
                    val opened = runCatching {
                        archiveFactory?.invoke() ?: EpubArchive.open(context, book.fileUri)
                    }.getOrNull()
                    if (opened == null) {
                        null
                    } else if (isClosed.get()) {
                        // 关闭请求在打开窗口期到达时立即销毁句柄，禁止挂载到成员字段造成泄漏
                        runCatching { opened.close() }
                        null
                    } else {
                        internalArchive = opened
                        opened
                    }
                }
            }
        }
    }

    private fun resolveTxtChannel(): FileChannel? {
        if (isClosed.get()) return null
        return synchronized(txtLock) {
            if (isClosed.get()) {
                null
            } else {
                txtChannel ?: run {
                    var openedPfd: ParcelFileDescriptor? = null
                    var openedChannel: FileChannel? = null
                    val result = runCatching {
                        if (txtChannelFactory != null) {
                            openedChannel = txtChannelFactory.invoke()
                        } else {
                            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
                            if (sandboxFile != null && sandboxFile.exists()) {
                                openedChannel = FileInputStream(sandboxFile).channel
                            } else {
                                val pfd = BookStorageHelper.openFileDescriptor(context, book.fileUri)
                                openedPfd = pfd
                                openedChannel = FileInputStream(pfd.fileDescriptor).channel
                            }
                        }
                        openedChannel
                    }.getOrNull()

                    if (result == null || isClosed.get()) {
                        runCatching { openedChannel?.close() }
                        runCatching { openedPfd?.close() }
                        null
                    } else {
                        txtPfd = openedPfd
                        txtChannel = result
                        result
                    }
                }
            }
        }
    }

    fun clearCache() {
        pipeline.clearCache()
        synchronized(txtLock) {
            txtChapterCache.evictAll()
        }
    }

    fun preloadChaptersAsync(
        scope: CoroutineScope,
        centerChapterIndex: Int = 0,
        onHarvestComplete: ((illustrations: List<BookIllustration>, totalWordCount: Long) -> Unit)? = null
    ): Job {
        return scope.launch(Dispatchers.IO) {
            if (!isActive || isClosed.get()) return@launch
            val chapters = chaptersProvider()
            if (chapters.isEmpty()) return@launch

            if (book.format.equals("epub", ignoreCase = true)) {
                val archive = resolveArchive() ?: return@launch
                val sortedIndices = chapters.indices.sortedBy { abs(it - centerChapterIndex) }
                val chapterIllustrations = ConcurrentHashMap<Int, List<BookIllustration>>()
                val chapterWordCounts = ConcurrentHashMap<Int, Long>()

                for (idx in sortedIndices) {
                    if (!isActive || isClosed.get()) break
                    val ch = chapters[idx]
                    val path = ch.primaryResourcePath
                    try {
                        val (_, harvest) = pipeline.processAndHarvestChapter(archive, book.id, path, chapters, resolvedChapter = ch)
                        chapterIllustrations[idx] = harvest.illustrations
                        chapterWordCounts[idx] = harvest.wordCount
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }

                if (isActive && !isClosed.get() && onHarvestComplete != null) {
                    val orderedChapterIllustrations = chapters.indices.map { chapterIllustrations[it].orEmpty() }
                    val allIllustrations = EpubChapterPipeline.aggregateBookIllustrations(
                        chapterIllustrations = orderedChapterIllustrations,
                        coverPath = book.coverPath
                    )
                    val totalWords = chapterWordCounts.values.sum()
                    onHarvestComplete(allIllustrations, totalWords)
                }
            } else if (book.format.equals("txt", ignoreCase = true)) {
                val channel = resolveTxtChannel() ?: return@launch
                val sortedIndices = chapters.indices.sortedBy { abs(it - centerChapterIndex) }
                for (idx in sortedIndices) {
                    if (!isActive || isClosed.get()) break
                    val ch = chapters[idx]
                    val isCached = synchronized(txtLock) { txtChapterCache.get(ch.index) != null }
                    if (!isCached) {
                        try {
                            val html = TxtParser.loadChapterHtml(channel, book.charset, ch)
                            synchronized(txtLock) {
                                if (!isClosed.get()) {
                                    txtChapterCache.put(ch.index, html)
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                        }
                    }
                }
                if (isActive && !isClosed.get() && onHarvestComplete != null) {
                    onHarvestComplete(emptyList(), book.wordCount)
                }
            }
        }
    }

    override fun close() {
        isClosed.set(true)
        synchronized(archiveLock) {
            runCatching { internalArchive?.close() }
            internalArchive = null
        }
        synchronized(txtLock) {
            runCatching { txtChannel?.close() }
            txtChannel = null
            runCatching { txtPfd?.close() }
            txtPfd = null
            txtChapterCache.evictAll()
        }
        pipeline.clearCache()
    }

    fun provideAsset(
        url: String?,
        isForMainFrame: Boolean = true,
        requestHeaders: Map<String, String>? = null
    ): WebResourceResponse? {
        val reqUrl = url ?: return null
        if (!reqUrl.startsWith(virtualDomain, ignoreCase = true)) return null
        // 关闭态对虚拟域名必须本地拦截返回 404，返回 null 会让 Chromium 尝试公网 DNS/HTTPS 解析
        if (isClosed.get()) return createNotFoundResponse()

        val rawRelPath = reqUrl.substring(virtualDomain.length).substringBefore('?').substringBefore('#')
        val relPath = Uri.decode(rawRelPath) ?: rawRelPath

        if (relPath == "__aperire_theme.css") {
            val response = WebResourceResponse("text/css", "UTF-8", ByteArrayInputStream(cachedThemeCssBytes))
            response.responseHeaders = mapOf(
                "Cache-Control" to "no-cache, no-store, must-revalidate",
                "Access-Control-Allow-Origin" to "*"
            )
            return response
        }
        if (relPath == "__aperire_bridge.js") {
            val response = WebResourceResponse("application/javascript", "UTF-8", ByteArrayInputStream(cachedBridgeJsBytes))
            response.responseHeaders = mapOf(
                "Cache-Control" to "no-cache, no-store, must-revalidate",
                "Access-Control-Allow-Origin" to "*"
            )
            return response
        }
        if (relPath.startsWith("__aperire_fonts/")) {
            val fontFileName = relPath.substringAfter("__aperire_fonts/")
            val fontFile = context.filesDir.resolve("fonts").resolve(fontFileName)
            if (fontFile.exists() && fontFile.isFile) {
                val mimeType = when {
                    fontFileName.endsWith(".otf", ignoreCase = true) -> "font/otf"
                    fontFileName.endsWith(".woff2", ignoreCase = true) -> "font/woff2"
                    fontFileName.endsWith(".woff", ignoreCase = true) -> "font/woff"
                    else -> "font/ttf"
                }
                val response = WebResourceResponse(mimeType, null, fontFile.inputStream())
                response.responseHeaders = mapOf(
                    "Access-Control-Allow-Origin" to "*",
                    "Cache-Control" to "max-age=86400, immutable"
                )
                return response
            }
            return createNotFoundResponse()
        }

        val targetPath = ReaderPathMath.normalizePath(relPath)

        if (book.format.equals("epub", ignoreCase = true)) {
            val archive = resolveArchive() ?: return createNotFoundResponse()

            if (targetPath.endsWith(".xhtml", ignoreCase = true) ||
                targetPath.endsWith(".html", ignoreCase = true) ||
                targetPath.endsWith(".htm", ignoreCase = true)
            ) {
                if (!archive.hasEntry(targetPath)) return createNotFoundResponse()
                val cleanHtml = try {
                    pipeline.processChapterHtml(
                        archive = archive,
                        bookId = book.id,
                        targetPath = targetPath,
                        chapters = chaptersProvider()
                    )
                } catch (e: Exception) {
                    if (isClosed.get()) return createNotFoundResponse()
                    throw e
                }
                if (isClosed.get()) return createNotFoundResponse()
                return buildHtmlResponse(cleanHtml, isForMainFrame)
            }

            if (archive.hasEntry(targetPath)) {
                val mimeType = getMimeType(targetPath)
                val bytes = try {
                    archive.readBytes(targetPath)
                } catch (e: Exception) {
                    if (isClosed.get()) return createNotFoundResponse()
                    throw e
                }
                if (isClosed.get()) return createNotFoundResponse()
                val rangeHeader = requestHeaders?.entries?.firstOrNull { it.key.equals("Range", ignoreCase = true) }?.value
                if (rangeHeader != null && rangeHeader.startsWith("bytes=") && bytes.isNotEmpty()) {
                    val rangeValue = rangeHeader.removePrefix("bytes=").trim()
                    val parts = rangeValue.split('-')
                    val start = parts.getOrNull(0)?.toLongOrNull() ?: 0L
                    val end = parts.getOrNull(1)?.toLongOrNull() ?: (bytes.size - 1L)
                    val safeStart = start.coerceIn(0L, bytes.size - 1L).toInt()
                    val safeEnd = end.coerceIn(safeStart.toLong(), bytes.size - 1L).toInt()
                    val chunkLen = safeEnd - safeStart + 1
                    val chunk = ByteArrayInputStream(bytes, safeStart, chunkLen)
                    val response = WebResourceResponse(mimeType, null, chunk)
                    response.setStatusCodeAndReasonPhrase(206, "Partial Content")
                    response.responseHeaders = mapOf(
                        "Content-Range" to "bytes $safeStart-$safeEnd/${bytes.size}",
                        "Content-Length" to chunkLen.toString(),
                        "Accept-Ranges" to "bytes",
                        "Access-Control-Allow-Origin" to "*",
                        "Cache-Control" to "max-age=86400, immutable"
                    )
                    return response
                }
                val encoding = if (mimeType.startsWith("text/")) "UTF-8" else null
                val response = WebResourceResponse(mimeType, encoding, ByteArrayInputStream(bytes))
                response.setStatusCodeAndReasonPhrase(200, "OK")
                response.responseHeaders = mapOf(
                    "Content-Length" to bytes.size.toString(),
                    "Accept-Ranges" to "bytes",
                    "Access-Control-Allow-Origin" to "*",
                    "Cache-Control" to "max-age=86400, immutable"
                )
                return response
            }

            return createNotFoundResponse()
        }

        if (book.format.equals("txt", ignoreCase = true)) {
            if (!targetPath.endsWith(".html", ignoreCase = true) && !targetPath.endsWith(".htm", ignoreCase = true)) {
                return createNotFoundResponse()
            }
            val chapters = chaptersProvider()
            val matchedChapter = chapters.find { ch ->
                ch.primaryResourcePath.equals(targetPath, ignoreCase = true) ||
                    "chapter_${ch.index}.html".equals(targetPath, ignoreCase = true)
            } ?: targetPath.removePrefix("chapter_").removeSuffix(".html").toIntOrNull()?.let { idx ->
                chapters.find { it.index == idx }
            } ?: return createNotFoundResponse()

            val channel = resolveTxtChannel() ?: return createNotFoundResponse()
            val cleanHtml = synchronized(txtLock) {
                if (isClosed.get()) null else txtChapterCache.get(matchedChapter.index)
            } ?: run {
                if (isClosed.get()) return createNotFoundResponse()
                val decoded = runCatching {
                    TxtParser.loadChapterHtml(channel, book.charset, matchedChapter)
                }.getOrNull() ?: return createNotFoundResponse()
                synchronized(txtLock) {
                    if (!isClosed.get()) {
                        txtChapterCache.put(matchedChapter.index, decoded)
                    }
                }
                decoded
            }
            if (isClosed.get()) return createNotFoundResponse()
            return buildHtmlResponse(cleanHtml, isForMainFrame)
        }

        return createNotFoundResponse()
    }

    private fun buildHtmlResponse(cleanHtml: String, isForMainFrame: Boolean): WebResourceResponse {
        if (!isForMainFrame) {
            val htmlBytes = cleanHtml.toByteArray(Charsets.UTF_8)
            val response = WebResourceResponse("text/html", "UTF-8", ByteArrayInputStream(htmlBytes))
            response.setStatusCodeAndReasonPhrase(200, "OK")
            response.responseHeaders = mapOf(
                "Content-Length" to htmlBytes.size.toString(),
                "Access-Control-Allow-Origin" to "*",
                "Cache-Control" to "no-cache"
            )
            return response
        }

        val params = paramsProvider()
        val currentSettings = params.settings
        val currentChapter = params.chapter
        val bgHex = params.bgHex
        val fgHex = params.fgHex
        val isDark = params.isDark
        val currentInitialChapterProgress = params.initialChapterProgress
        val currentInitialCharOffset = params.initialCharOffset

        val customCssStyle = """<style id="mr-custom-css">${if (hasCustomCss) customCssFile.readText() else ""}</style>"""

        val darkModeClassScript = if (isDark) {
            """<script>document.documentElement.classList.add('dark-mode');</script>"""
        } else {
            ""
        }

        val customFontFaceRules = if (currentSettings.customFonts.isNotEmpty()) {
            val rules = currentSettings.customFonts.joinToString("\n") { font ->
                val formatStr = when {
                    font.fileName.endsWith(".otf", ignoreCase = true) -> "opentype"
                    font.fileName.endsWith(".woff2", ignoreCase = true) -> "woff2"
                    font.fileName.endsWith(".woff", ignoreCase = true) -> "woff"
                    else -> "truetype"
                }
                val weightDesc = if (font.isVariable) {
                    "font-weight: ${font.minWeight} ${font.maxWeight};"
                } else {
                    "font-weight: ${font.nativeWeight};"
                }
                """
                @font-face {
                    font-family: '${font.id}';
                    src: url('${virtualDomain}__aperire_fonts/${font.fileName}') format('$formatStr');
                    font-display: swap;
                    $weightDesc
                }
                """.trimIndent()
            }
            "<style id=\"mr-custom-fonts\">\n$rules\n</style>"
        } else {
            "<style id=\"mr-custom-fonts\"></style>"
        }

        val baseThemeInjection = """
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"/>
            $darkModeClassScript
            $customFontFaceRules
            <style id="mr-initial-theme">
                :root {
                    --reader-bg: $bgHex !important;
                    --reader-fg: $fgHex !important;
                    --reader-font-size: ${currentSettings.fontSizeSp}px !important;
                    --reader-line-height: ${currentSettings.lineHeightMultiplier} !important;
                    --reader-para-spacing: ${currentSettings.paragraphSpacingDp}px !important;
                    --reader-padding-top: 0px !important;
                    --reader-padding-bottom: 0px !important;
                    --reader-padding-left: 0px !important;
                    --reader-padding-right: 0px !important;
                    --reader-img-brightness: ${if (isDark) "0.82" else "1.0"} !important;
                }
                html, body {
                    background-color: $bgHex !important;
                    color: $fgHex !important;
                }
            </style>
            <link rel="stylesheet" type="text/css" href="${virtualDomain}__aperire_theme.css"/>
        """.trimIndent()

        val chapterUrls = resolveChapterUrls()

        val initialConfig = EpubSliceMapper.createInitialReaderConfig(
            chapterIndex = currentChapter.index,
            initialProgress = currentInitialChapterProgress,
            initialCharOffset = currentInitialCharOffset,
            settings = currentSettings,
            bgHex = bgHex,
            fgHex = fgHex,
            isDark = isDark,
            scrollOverlapPx = currentSettings.scrollOverlapDp,
            totalChapters = chaptersProvider().size,
            minChapterIndex = ReaderSeekMath.resolveMinChapterIndex(chaptersProvider()),
            chapterUrls = chapterUrls,
            requestId = params.seekRequestId,
            virtualDomain = virtualDomain
        )

        val initialConfigJson = ReaderJson.encodeToString<InitialReaderConfig>(initialConfig)
            .replace("<", "\\u003C")

        val tailInjection = """
            $customCssStyle
            <script id="mr-initial-config">window.__INITIAL_CONFIG__ = $initialConfigJson;</script>
            <script src="${virtualDomain}__aperire_bridge.js"></script>
        """.trimIndent()

        val modifiedHtml = injectShellAndConfig(cleanHtml, baseThemeInjection, tailInjection)
        val htmlBytes = modifiedHtml.toByteArray(Charsets.UTF_8)
        val response = WebResourceResponse("text/html", "UTF-8", ByteArrayInputStream(htmlBytes))
        response.setStatusCodeAndReasonPhrase(200, "OK")
        response.responseHeaders = mapOf(
            "Content-Length" to htmlBytes.size.toString(),
            "Access-Control-Allow-Origin" to "*",
            "Cache-Control" to "no-cache"
        )
        return response
    }

    private fun createNotFoundResponse(): WebResourceResponse {
        val response = WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
        response.setStatusCodeAndReasonPhrase(404, "Not Found")
        response.responseHeaders = mapOf(
            "Access-Control-Allow-Origin" to "*",
            "Cache-Control" to "no-cache"
        )
        return response
    }

    companion object {
        private const val CUSTOM_CSS_FILE_NAME = "custom_reader.css"
        private val EMPTY_BYTES = ByteArray(0)

        fun injectShellAndConfig(
            cleanHtml: String,
            baseThemeInjection: String,
            tailInjection: String
        ): String {
            val searchLimit = minOf(cleanHtml.length, 8192)
            var headStart = -1
            for (i in 0 until searchLimit - 5) {
                if (cleanHtml[i] == '<' &&
                    (cleanHtml[i + 1] == 'h' || cleanHtml[i + 1] == 'H') &&
                    (cleanHtml[i + 2] == 'e' || cleanHtml[i + 2] == 'E') &&
                    (cleanHtml[i + 3] == 'a' || cleanHtml[i + 3] == 'A') &&
                    (cleanHtml[i + 4] == 'd' || cleanHtml[i + 4] == 'D')
                ) {
                    val next = cleanHtml.getOrNull(i + 5)
                    if (next == null || next == '>' || next.isWhitespace()) {
                        headStart = i
                        break
                    }
                }
            }

            val headOpenInsertPos = if (headStart != -1) {
                val gt = cleanHtml.indexOf('>', headStart)
                if (gt != -1) gt + 1 else -1
            } else {
                -1
            }

            val headEndPos = if (headOpenInsertPos != -1) {
                cleanHtml.indexOf("</head>", headOpenInsertPos, ignoreCase = true)
            } else {
                -1
            }

            val totalCapacity = cleanHtml.length + baseThemeInjection.length + tailInjection.length + 64
            val sb = java.lang.StringBuilder(totalCapacity)

            if (headOpenInsertPos != -1 && headEndPos != -1) {
                sb.append(cleanHtml, 0, headOpenInsertPos)
                sb.append('\n').append(baseThemeInjection).append('\n')
                sb.append(cleanHtml, headOpenInsertPos, headEndPos)
                sb.append('\n').append(tailInjection).append('\n')
                sb.append(cleanHtml, headEndPos, cleanHtml.length)
            } else if (headOpenInsertPos != -1) {
                sb.append(cleanHtml, 0, headOpenInsertPos)
                sb.append('\n').append(baseThemeInjection).append('\n').append(tailInjection).append('\n')
                sb.append(cleanHtml, headOpenInsertPos, cleanHtml.length)
            } else {
                sb.append(baseThemeInjection).append('\n').append(tailInjection).append('\n')
                sb.append(cleanHtml)
            }

            return sb.toString()
        }

        fun getVirtualDomain(bookUuid: String): String {
            return "https://book-${bookUuid.lowercase()}.epub.local/"
        }

        fun readAssetBytes(context: Context, assetPath: String): ByteArray {
            return context.assets.open(assetPath).use { it.readBytes() }
        }

        fun getMimeType(path: String): String {
            return when (path.substringAfterLast('.', "").lowercase()) {
                "css" -> "text/css"
                "js" -> "application/javascript"
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "gif" -> "image/gif"
                "webp" -> "image/webp"
                "svg" -> "image/svg+xml"
                "avif" -> "image/avif"
                "bmp" -> "image/bmp"
                "ico" -> "image/x-icon"
                "xhtml", "html", "htm" -> "text/html"
                "otf" -> "font/otf"
                "ttf" -> "font/ttf"
                "woff" -> "font/woff"
                "woff2" -> "font/woff2"
                "eot" -> "application/vnd.ms-fontobject"
                "sfnt" -> "font/sfnt"
                "mp3" -> "audio/mpeg"
                "m4a" -> "audio/mp4"
                "mp4" -> "video/mp4"
                else -> "application/octet-stream"
            }
        }
    }
}
