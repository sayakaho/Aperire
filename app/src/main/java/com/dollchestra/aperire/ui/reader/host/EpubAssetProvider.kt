package com.dollchestra.aperire.ui.reader.host

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubChapterPipeline
import com.dollchestra.aperire.domain.model.Book
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.model.reader.EpubSliceMapper
import com.dollchestra.aperire.domain.model.reader.InitialReaderConfig
import com.dollchestra.aperire.domain.model.reader.ReaderJson
import com.dollchestra.aperire.domain.model.reader.ReaderSeekMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlin.math.abs

/**
 * Native 与 Web Reader 跨端首屏排版渲染参数载体。
 *
 * @property settings 当前生效的排版偏好设置 [ReadingSettings]
 * @property chapter 当前章节元数据 [Chapter]
 * @property bgHex 当前阅读背景色十六进制字符串（如 "#FFFFFF"）
 * @property fgHex 当前正文文本色十六进制字符串（如 "#000000"）
 * @property isDark 是否处于暗色模式
 * @property initialChapterProgress 入场章内初始阅读进度（0.0f ~ 1.0f）
 * @property initialCharOffset 入场初始字符偏移量
 * @property seekRequestId 入场寻址代际请求 ID
 */
data class EpubRenderParams(
    val settings: ReadingSettings,
    val chapter: Chapter,
    val bgHex: String,
    val fgHex: String,
    val isDark: Boolean = false,
    val initialChapterProgress: Float = 0f,
    val initialCharOffset: Int = 0,
    val seekRequestId: Long = 0L
)

/**
 * EPUB 虚拟域名静态资产解析与网络资源拦截提供器。
 *
 * 承担职责：
 * 1. 虚拟域名路由：解析形如 `https://book-{uuid}.epub.local/` 的本地网络请求；
 * 2. 桥接脚本与样式注入：提供内置 `reader-theme.css`、`reader-bridge.js` 及沙盒自定义 CSS；
 * 3. 章节 HTML 装配：拦截 `.xhtml`/`.html` 请求，调用 [EpubChapterPipeline] 预处理并注入视口 Meta、基础 CSS 变量与 [InitialReaderConfig] 首屏启动配置；
 * 4. 资源归档读取：从 [EpubArchive] 解压图片、字体、音视频等二进制流并包装为带合法 MIME 的 [WebResourceResponse]；
 * 5. 异步预热：支持后台预处理临近章节 HTML 缓存。
 * 边界声明：不直接参与视图渲染，不持有 WebView 控件实例。
 *
 * 属于 UI Host 呈现网关层组件，随 EPUB 阅读会话创建并实现 [AutoCloseable] 接口以释放归档。
 * 具备线程安全保证：[provideAsset] 会在 Chromium 多个并发网络线程被并发调用，解压与流转换使用同步锁与内存 ByteArrayInputStream 隔离。
 *
 * @param context 应用程序或活动上下文
 * @param book 当前阅读的目标书籍领域实体 [Book]
 * @param chaptersProvider 全量章节列表提供者
 * @param paramsProvider 当前排版渲染动态参数提供者
 * @param pipeline 章节 HTML 清洗与装配管道 [EpubChapterPipeline]
 * @param archiveProvider 可选的外部解压归档单例提供函数
 */
class EpubAssetProvider(
    private val context: Context,
    private val book: Book,
    private val chaptersProvider: () -> List<Chapter>,
    private val paramsProvider: () -> EpubRenderParams,
    private val pipeline: EpubChapterPipeline = EpubChapterPipeline(),
    private val archiveProvider: (() -> EpubArchive?)? = null
) : AutoCloseable {
    private var internalArchive: EpubArchive? = null
    private val archiveLock = Any()

    val virtualDomain: String = getVirtualDomain(book.bookUuid)

    private fun resolveArchive(): EpubArchive? {
        if (archiveProvider != null) {
            return archiveProvider.invoke()
        }
        return internalArchive ?: synchronized(archiveLock) {
            internalArchive ?: runCatching {
                EpubArchive.open(context, book.fileUri)
            }.getOrNull().also { internalArchive = it }
        }
    }

    /**
     * 清空章节清洗与排版管道的内存缓存。
     */
    fun clearCache() {
        pipeline.clearCache()
    }

    /**
     * 在后台 IO 协程中以中心章节为圆心由近及远异步预热全书章节 HTML 内存缓存。
     *
     * 预热完成的章节在后续 WebView 发起网络请求时将直接命中内存字节流，消除磁盘读取延迟。
     *
     * @param scope 承载预热任务的协程作用域
     * @param centerChapterIndex 优先预热的中心辐射章节索引（默认 0）
     * @return 预热协程任务句柄 [Job]
     */
    fun preloadChaptersAsync(
        scope: CoroutineScope,
        centerChapterIndex: Int = 0
    ): Job {
        return scope.launch(Dispatchers.IO) {
            val archive = resolveArchive() ?: return@launch
            val chapters = chaptersProvider()
            if (chapters.isEmpty()) return@launch

            val sortedIndices = chapters.indices.sortedBy { abs(it - centerChapterIndex) }
            for (idx in sortedIndices) {
                if (!isActive) break
                val ch = chapters[idx]
                val path = ch.primaryResourcePath ?: ch.resourcePath ?: continue
                try {
                    pipeline.processChapterHtml(archive, book.id, path, chapters)
                } catch (_: Exception) {
                    // 容错忽略格式异常章节，继续预热其他章节
                }
            }
        }
    }

    override fun close() {
        clearCache()
        synchronized(archiveLock) {
            internalArchive?.close()
            internalArchive = null
        }
    }

    /**
     * 根据请求的绝对 URL 解析并分发拦截资源响应。
     *
     * 识别虚拟域名匹配规则，分流处理内置样式/脚本、章节 XHTML 动态装配以及包内图片字体等静态二进制资源。
     *
     * @param url WebView 发起的请求 URL
     * @return 包含对应资源字节流与 HTTP 响应头的 [WebResourceResponse]；若非当前书籍虚拟域名请求则返回 null
     */
    fun provideAsset(url: String?): WebResourceResponse? {
        val reqUrl = url ?: return null
        if (!reqUrl.startsWith(virtualDomain, ignoreCase = true)) return null

        val rawRelPath = reqUrl.substring(virtualDomain.length).substringBefore('?').substringBefore('#')
        val relPath = Uri.decode(rawRelPath) ?: rawRelPath

        // 1. 拦截内置样式与脚本 (开发与运行态实时响应最新 assets 变更，自定义 CSS 维持实时无缓存)
        if (relPath == "__aperire_theme.css") {
            val cssStream = readAssetStream(context, "reader/reader-theme.css")
            val response = WebResourceResponse("text/css", "UTF-8", cssStream)
            response.responseHeaders = mapOf(
                "Cache-Control" to "no-cache, no-store, must-revalidate",
                "Access-Control-Allow-Origin" to "*"
            )
            return response
        }
        if (relPath == "__aperire_custom.css") {
            val customFile = context.filesDir.resolve("custom_reader.css")
            val stream = if (customFile.exists()) {
                ByteArrayInputStream(customFile.inputStream().use { it.readBytes() })
            } else {
                ByteArrayInputStream(ByteArray(0))
            }
            val response = WebResourceResponse("text/css", "UTF-8", stream)
            response.responseHeaders = mapOf(
                "Cache-Control" to "no-cache, no-store, must-revalidate",
                "Access-Control-Allow-Origin" to "*"
            )
            return response
        }
        if (relPath == "__aperire_bridge.js") {
            val jsStream = readAssetStream(context, "reader/reader-bridge.js")
            val response = WebResourceResponse("application/javascript", "UTF-8", jsStream)
            response.responseHeaders = mapOf(
                "Cache-Control" to "no-cache, no-store, must-revalidate",
                "Access-Control-Allow-Origin" to "*"
            )
            return response
        }

        val archive = resolveArchive() ?: return createNotFoundResponse()
        val targetPath = EpubArchive.normalizePath(relPath)

        // 2. 如果是章节 HTML，以 text/html 格式返回预装配渲染外壳与桥接脚本的完整流
        if (targetPath.endsWith(".xhtml", ignoreCase = true) ||
            targetPath.endsWith(".html", ignoreCase = true) ||
            targetPath.endsWith(".htm", ignoreCase = true)
        ) {
            if (!archive.hasEntry(targetPath)) return createNotFoundResponse()
            val cleanHtml = pipeline.processChapterHtml(
                archive = archive,
                bookId = book.id,
                targetPath = targetPath,
                chapters = chaptersProvider()
            )

            val params = paramsProvider()
            val currentSettings = params.settings
            val currentChapter = params.chapter
            val bgHex = params.bgHex
            val fgHex = params.fgHex
            val isDark = params.isDark
            val currentInitialChapterProgress = params.initialChapterProgress
            val currentInitialCharOffset = params.initialCharOffset

            val customFile = context.filesDir.resolve("custom_reader.css")
            val customCssLink = if (customFile.exists() && customFile.length() > 0) {
                """<link rel="stylesheet" type="text/css" href="${virtualDomain}__aperire_custom.css"/>"""
            } else {
                ""
            }

            val baseThemeInjection = """
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"/>
                <style id="mr-initial-theme">
                    :root {
                        --reader-bg: $bgHex !important;
                        --reader-fg: $fgHex !important;
                        --reader-font-size: ${currentSettings.fontSizeSp}px !important;
                        --reader-line-height: ${currentSettings.lineHeightMultiplier} !important;
                        --reader-padding-top: 0px !important;
                        --reader-padding-bottom: 0px !important;
                        --reader-padding-left: 0px !important;
                        --reader-padding-right: 0px !important;
                    }
                    html, body {
                        background-color: $bgHex !important;
                        color: $fgHex !important;
                    }
                </style>
                <link rel="stylesheet" type="text/css" href="${virtualDomain}__aperire_theme.css"/>
            """.trimIndent()

            val chapterUrls = chaptersProvider().map { ch ->
                val res = ch.primaryResourcePath ?: ch.resourcePath
                if (res != null) "$virtualDomain${res.substringBefore('#')}" else null
            }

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
                requestId = params.seekRequestId
            )

            val initialConfigJson = ReaderJson.encodeToString<InitialReaderConfig>(initialConfig)
                .replace("<", "\\u003C")

            val tailInjection = """
                $customCssLink
                <script id="mr-initial-config">window.__INITIAL_CONFIG__ = $initialConfigJson;</script>
                <script src="${virtualDomain}__aperire_bridge.js"></script>
            """.trimIndent()

            var modifiedHtml = cleanHtml
            val headRegex = Regex("<head\\b[^>]*>", RegexOption.IGNORE_CASE)
            val headMatch = headRegex.find(modifiedHtml)
            if (headMatch != null) {
                val headClose = headMatch.range.last
                modifiedHtml = modifiedHtml.substring(0, headClose + 1) + "\n" + baseThemeInjection + "\n" + modifiedHtml.substring(headClose + 1)
            }

            val headEnd = modifiedHtml.indexOf("</head>", ignoreCase = true)
            if (headEnd != -1) {
                modifiedHtml = modifiedHtml.substring(0, headEnd) + "\n" + tailInjection + "\n" + modifiedHtml.substring(headEnd)
            } else if (headMatch == null) {
                modifiedHtml = baseThemeInjection + "\n" + tailInjection + "\n" + modifiedHtml
            }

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

        // 3. 其他静态资源 (CSS, 图片, 字体, 媒体)：采用 ByteArrayInputStream 杜绝多线程读取 ZipFile 的流冲突
        if (archive.hasEntry(targetPath)) {
            val mimeType = getMimeType(targetPath)
            val bytes = archive.readBytes(targetPath)
            val encoding = if (mimeType.startsWith("text/")) "UTF-8" else null
            val response = WebResourceResponse(mimeType, encoding, ByteArrayInputStream(bytes))
            response.setStatusCodeAndReasonPhrase(200, "OK")
            response.responseHeaders = mapOf(
                "Content-Length" to bytes.size.toString(),
                "Access-Control-Allow-Origin" to "*",
                "Cache-Control" to "max-age=86400, immutable"
            )
            return response
        }

        return createNotFoundResponse()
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
        /**
         * 基于书籍全局唯一 UUID 计算其专有的虚拟域名前缀。
         *
         * @param bookUuid 图书全局唯一标识 UUID
         * @return 格式为 `https://book-{uuid}.epub.local/` 的虚拟域名协议头
         */
        fun getVirtualDomain(bookUuid: String): String {
            return "https://book-${bookUuid.lowercase()}.epub.local/"
        }

        /**
         * 从应用内部资产目录读取指定路径的文件字节流。
         *
         * @param context 应用程序上下文
         * @param assetPath 相对于 `assets/` 根目录的文件路径
         * @return 包含完整内存数据的 [InputStream]
         */
        fun readAssetStream(context: Context, assetPath: String): InputStream {
            val bytes = context.assets.open(assetPath).use { it.readBytes() }
            return ByteArrayInputStream(bytes)
        }

        /**
         * 根据资源文件后缀名匹配标准 HTTP Content-Type MIME 类型。
         *
         * @param path 目标资源文件路径或文件名
         * @return 匹配的 MIME 字符串（如 "image/jpeg"、"text/css"、"text/html" 等）
         */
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
