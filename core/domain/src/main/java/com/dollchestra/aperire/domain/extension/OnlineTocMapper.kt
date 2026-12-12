package com.dollchestra.aperire.domain.extension

import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.TocNode

object OnlineTocMapper {

    const val DEFAULT_ESTIMATED_CHAPTER_CHARS = 2_500L
    private val NON_DIGIT_REGEX = Regex("[^0-9]")
    private val EP_PATH_ID_REGEX = Regex("""(?:^|/)ep_([^/]+)\.xhtml$""", RegexOption.IGNORE_CASE)

    data class BuiltOnlineToc(
        val chapters: List<Chapter>,
        val tocTree: List<TocNode>,
        val totalEstimatedChars: Long,
    )

    data class RemappedOnlineToc(
        val built: BuiltOnlineToc,
        val remappedProgress: ReadingProgress?,
        val remappedBookmarks: List<Bookmark>,
        val progressChanged: Boolean,
        val bookmarksChanged: Boolean,
    )

    fun canonicalOriginUri(extensionId: String, workId: String): String =
        "ext://$extensionId/work/$workId"

    fun chapterResourcePath(chapterId: String): String {
        val safe = chapterId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return "Text/ep_$safe.xhtml"
    }

    fun extractRemoteChapterId(chapter: Chapter): String? {
        chapter.remoteChapterId?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val primary = chapter.primaryResourcePath
        return EP_PATH_ID_REGEX.find(primary)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    fun resolveWritingLayoutHints(hint: WritingModeHint): Pair<String?, String?> = when (hint) {
        WritingModeHint.VerticalRl -> "vertical-rl" to "rtl"
        WritingModeHint.HorizontalTb -> "horizontal-tb" to "ltr"
        WritingModeHint.Auto -> null to null
    }

    fun parseWordCountFromMetrics(metrics: List<SemanticMetric>): Long? {
        val raw = metrics.firstOrNull { it.icon == SemanticIcon.Words }?.value ?: return null
        val digits = raw.replace(NON_DIGIT_REGEX, "")
        return digits.toLongOrNull()?.takeIf { it > 0L }
    }

    fun buildChaptersAndToc(
        bookId: Long,
        tocNodes: List<RemoteTocNode>,
        preservedCharCountsByRemoteId: Map<String, Long> = emptyMap(),
    ): BuiltOnlineToc {
        val episodes = tocNodes.filter { !it.isGroup }
        val chapters = episodes.mapIndexed { index, ep ->
            val preserved = preservedCharCountsByRemoteId[ep.id]?.takeIf { it > 0L }
            val resolvedChars = preserved
                ?: ep.wordCount?.takeIf { it > 0L }
                ?: DEFAULT_ESTIMATED_CHAPTER_CHARS
            Chapter(
                bookId = bookId,
                index = index,
                title = ep.title,
                startByteOffset = 0L,
                byteLength = 0L,
                resourcePath = chapterResourcePath(ep.id),
                charCount = resolvedChars,
                anchorId = null,
                remoteChapterId = ep.id,
            )
        }
        val tocTree = buildTocTree(episodes)
        val totalEstimatedChars = chapters.sumOf { it.charCount }
        return BuiltOnlineToc(
            chapters = chapters,
            tocTree = tocTree,
            totalEstimatedChars = totalEstimatedChars,
        )
    }

    /**
     * 连载目录刷新时，优先按远端章节稳定 ID 重映射阅读进度与书签的章节索引；
     * 若原章节已被作者删除，则钳位至原相对邻近章节，避免进度归零或越界。
     */
    fun remapPositions(
        bookId: Long,
        oldChapters: List<Chapter>,
        newTocNodes: List<RemoteTocNode>,
        oldProgress: ReadingProgress?,
        oldBookmarks: List<Bookmark>,
        preservedCharCountsByRemoteId: Map<String, Long> = emptyMap(),
    ): RemappedOnlineToc {
        val mergedPreserved = collectPreservedCharCounts(oldChapters, preservedCharCountsByRemoteId)
        val built = buildChaptersAndToc(
            bookId = bookId,
            tocNodes = newTocNodes,
            preservedCharCountsByRemoteId = mergedPreserved,
        )
        val newChapters = built.chapters
        if (newChapters.isEmpty()) {
            return RemappedOnlineToc(
                built = built,
                remappedProgress = oldProgress,
                remappedBookmarks = oldBookmarks,
                progressChanged = false,
                bookmarksChanged = false,
            )
        }

        val indexResolver = buildChapterIndexResolver(oldChapters, newChapters)
        val (remappedProgress, progressChanged) = remapReadingProgress(oldProgress, newChapters, indexResolver)
        val (remappedBookmarks, bookmarksChanged) = remapBookmarks(oldBookmarks, newChapters, indexResolver)

        return RemappedOnlineToc(
            built = built,
            remappedProgress = remappedProgress,
            remappedBookmarks = remappedBookmarks,
            progressChanged = progressChanged,
            bookmarksChanged = bookmarksChanged,
        )
    }

    private fun collectPreservedCharCounts(
        oldChapters: List<Chapter>,
        preservedCharCountsByRemoteId: Map<String, Long>,
    ): Map<String, Long> {
        val merged = HashMap<String, Long>(oldChapters.size + preservedCharCountsByRemoteId.size)
        for (old in oldChapters) {
            val id = extractRemoteChapterId(old) ?: continue
            if (old.charCount > 0L && old.charCount != DEFAULT_ESTIMATED_CHAPTER_CHARS) {
                merged[id] = old.charCount
            }
        }
        merged.putAll(preservedCharCountsByRemoteId)
        return merged
    }

    private fun buildChapterIndexResolver(
        oldChapters: List<Chapter>,
        newChapters: List<Chapter>,
    ): (Int) -> Int {
        val newIndexByRemoteId = HashMap<String, Int>(newChapters.size)
        val newIndexByTitle = HashMap<String, Int>(newChapters.size)
        for (chapter in newChapters) {
            chapter.remoteChapterId?.let { newIndexByRemoteId[it] = chapter.index }
            if (chapter.title.isNotBlank()) {
                newIndexByTitle.putIfAbsent(chapter.title, chapter.index)
            }
        }
        val oldChapterByIndex = oldChapters.associateBy { it.index }
        return { oldIndex ->
            val oldChapter = oldChapterByIndex[oldIndex]
            val byId = oldChapter?.let(::extractRemoteChapterId)?.let(newIndexByRemoteId::get)
            val byTitle = oldChapter?.title?.takeIf { it.isNotBlank() }?.let(newIndexByTitle::get)
            byId ?: byTitle ?: oldIndex.coerceIn(0, newChapters.lastIndex)
        }
    }

    private fun remapReadingProgress(
        oldProgress: ReadingProgress?,
        newChapters: List<Chapter>,
        resolveIndex: (Int) -> Int,
    ): Pair<ReadingProgress?, Boolean> {
        val progress = oldProgress ?: return null to false
        val newResumeIndex = resolveIndex(progress.resumeChapterIndex)
        val newReadIndex = resolveIndex(progress.readChapterIndex)
        val resumePercent = computeWeightedProgress(
            chapters = newChapters,
            chapterIndex = newResumeIndex,
            chapterProgress = progress.resumeChapterProgress,
        )
        val readPercent = maxOf(
            resumePercent,
            computeWeightedProgress(
                chapters = newChapters,
                chapterIndex = newReadIndex,
                chapterProgress = progress.readChapterProgress,
            ),
        )
        val updated = progress.copy(
            resumeChapterIndex = newResumeIndex,
            resumeProgressPercent = resumePercent,
            readChapterIndex = newReadIndex,
            readProgressPercent = readPercent,
        )
        val changed = updated.resumeChapterIndex != progress.resumeChapterIndex ||
            updated.readChapterIndex != progress.readChapterIndex ||
            kotlin.math.abs(updated.resumeProgressPercent - progress.resumeProgressPercent) > 0.0001f ||
            kotlin.math.abs(updated.readProgressPercent - progress.readProgressPercent) > 0.0001f
        return updated to changed
    }

    private fun remapBookmarks(
        oldBookmarks: List<Bookmark>,
        newChapters: List<Chapter>,
        resolveIndex: (Int) -> Int,
    ): Pair<List<Bookmark>, Boolean> {
        var changed = false
        val remapped = oldBookmarks.map { bookmark ->
            val mappedIndex = resolveIndex(bookmark.chapterIndex)
            val mappedTitle = newChapters.getOrNull(mappedIndex)?.title ?: bookmark.chapterTitle
            if (mappedIndex != bookmark.chapterIndex || mappedTitle != bookmark.chapterTitle) {
                changed = true
                bookmark.copy(chapterIndex = mappedIndex, chapterTitle = mappedTitle)
            } else {
                bookmark
            }
        }
        return remapped to changed
    }

    private fun buildTocTree(episodes: List<RemoteTocNode>): List<TocNode> {
        if (episodes.isEmpty()) return emptyList()
        val hasAnyGroup = episodes.any { !it.groupTitle.isNullOrBlank() }
        if (!hasAnyGroup) {
            return episodes.mapIndexed { idx, ep ->
                TocNode(
                    id = "ep_${ep.id}",
                    title = ep.title,
                    level = 0,
                    targetChapterIndex = idx,
                )
            }
        }

        val roots = ArrayList<TocNode>()
        var currentGroupKey: String? = null
        var currentGroupTitle: String? = null
        var currentChildren = ArrayList<TocNode>()
        var groupCounter = 0

        fun flushGroup() {
            val title = currentGroupTitle ?: return
            roots.add(
                TocNode(
                    id = "grp_${groupCounter++}",
                    title = title,
                    level = 0,
                    targetChapterIndex = null,
                    children = currentChildren.toList(),
                )
            )
            currentGroupKey = null
            currentGroupTitle = null
            currentChildren = ArrayList()
        }

        episodes.forEachIndexed { idx, ep ->
            val groupTitle = ep.groupTitle?.trim()?.takeIf { it.isNotEmpty() }
            val groupKey = groupTitle?.let { "${ep.groupId.orEmpty()}|$it" }
            if (groupKey == null) {
                flushGroup()
                roots.add(
                    TocNode(
                        id = "ep_${ep.id}",
                        title = ep.title,
                        level = 0,
                        targetChapterIndex = idx,
                    )
                )
            } else {
                if (groupKey != currentGroupKey) {
                    flushGroup()
                    currentGroupKey = groupKey
                    currentGroupTitle = groupTitle
                }
                currentChildren.add(
                    TocNode(
                        id = "ep_${ep.id}",
                        title = ep.title,
                        level = 1,
                        targetChapterIndex = idx,
                    )
                )
            }
        }
        flushGroup()
        return roots
    }

    private fun computeWeightedProgress(
        chapters: List<Chapter>,
        chapterIndex: Int,
        chapterProgress: Float,
    ): Float {
        if (chapters.isEmpty()) return 0f
        val clampedIdx = chapterIndex.coerceIn(0, chapters.lastIndex)
        val clampedProgress = chapterProgress.coerceIn(0f, 1f)
        val totalWeight = chapters.sumOf { it.charCount.coerceAtLeast(1L) }.toDouble()
        if (totalWeight <= 0.0) {
            return ((clampedIdx + clampedProgress) / chapters.size.toFloat()).coerceIn(0f, 1f)
        }
        var prefix = 0L
        for (i in 0 until clampedIdx) {
            prefix += chapters[i].charCount.coerceAtLeast(1L)
        }
        val currentWeight = chapters[clampedIdx].charCount.coerceAtLeast(1L)
        return ((prefix + currentWeight * clampedProgress) / totalWeight).toFloat().coerceIn(0f, 1f)
    }
}
