package com.dollchestra.aperire.data.extension.runtime

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities
import org.jsoup.safety.Cleaner
import org.jsoup.safety.Safelist

@Serializable
internal data class HtmlElementSnapshotDto(
    val tag: String,
    val text: String,
    val html: String,
    val outerHtml: String,
    val attrs: Map<String, String>,
)

class ExtensionHtmlBridge {

    private val json = Json { encodeDefaults = true }

    private val chapterSafelist: Safelist = Safelist.none()
        .addTags(
            "p", "br", "hr", "div", "span", "blockquote",
            "h1", "h2", "h3", "h4", "h5", "h6",
            "ruby", "rb", "rt", "rp",
            "em", "strong", "i", "b", "u", "s", "del", "sub", "sup",
            "ul", "ol", "li", "figure", "figcaption", "img", "a",
        )
        .addAttributes(":all", "class", "lang", "xml:lang", "dir")
        .addAttributes("img", "src", "alt", "width", "height")
        .addAttributes("a", "href")
        .addProtocols("img", "src", "http", "https")
        .addProtocols("a", "href", "http", "https")

    private val xhtmlOutputSettings: Document.OutputSettings = Document.OutputSettings()
        .syntax(Document.OutputSettings.Syntax.xml)
        .escapeMode(Entities.EscapeMode.xhtml)
        .prettyPrint(false)

    fun selectAll(html: String, cssSelector: String): String {
        val doc = Jsoup.parse(html)
        val snapshots = doc.select(cssSelector).map(::toSnapshot)
        return json.encodeToString(snapshots)
    }

    fun selectFirst(html: String, cssSelector: String): String {
        val doc = Jsoup.parse(html)
        val el = doc.selectFirst(cssSelector) ?: return "null"
        return json.encodeToString(toSnapshot(el))
    }

    fun cleanChapterHtml(html: String): String {
        val dirty = Jsoup.parseBodyFragment(html)
        val cleaned = Cleaner(chapterSafelist).clean(dirty)
        cleaned.outputSettings(xhtmlOutputSettings)
        return cleaned.body().html().trim()
    }

    private fun toSnapshot(element: Element): HtmlElementSnapshotDto {
        val attrs = LinkedHashMap<String, String>()
        for (attr in element.attributes()) {
            attrs[attr.key] = attr.value
        }
        val tagName = element.tagName()
        // Jsoup stores <script>/<style> bodies as DataNode rather than TextNode, so element.text() is empty.
        val textContent = if (tagName.equals("script", ignoreCase = true) ||
            tagName.equals("style", ignoreCase = true)
        ) {
            element.data()
        } else {
            element.text()
        }
        return HtmlElementSnapshotDto(
            tag = tagName,
            text = textContent,
            html = element.html(),
            outerHtml = element.outerHtml(),
            attrs = attrs,
        )
    }
}
