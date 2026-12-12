package com.dollchestra.aperire.domain.reader

/**
 * 单个朗读语句切片，[blockIndex] 与 [startOffset]/[endOffset] 严格对齐 Web Reader 块文本坐标。
 */
data class TtsSegment(
    val id: String,
    val chapterIndex: Int,
    val blockIndex: Int,
    val startOffset: Int,
    val endOffset: Int,
    val text: String
)

data class TtsEngineInfo(
    val packageName: String,
    val label: String
)

data class TtsVoiceInfo(
    val id: String,
    val name: String,
    val localeTag: String,
    val displayName: String,
    val isNetworkRequired: Boolean = false
)

enum class TtsPlaybackStatus {
    Idle,
    Preparing,
    Playing,
    Paused,
    Error
}

enum class TtsErrorReason {
    EngineInitFailed,
    NoReadableContent,
    SynthesisFailed
}

data class TtsHighlightTarget(
    val chapterIndex: Int,
    val blockIndex: Int,
    val startOffset: Int,
    val endOffset: Int
)

/**
 * 全局朗读播放状态的单一真源（SSOT）。
 */
data class TtsPlaybackState(
    val bookId: Long? = null,
    val bookTitle: String = "",
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val status: TtsPlaybackStatus = TtsPlaybackStatus.Idle,
    val errorReason: TtsErrorReason? = null,
    val segments: List<TtsSegment> = emptyList(),
    val currentSegmentIndex: Int = 0,
    val speechRate: Float = ReadingSettings.DEFAULT_TTS_SPEECH_RATE,
    val pitch: Float = ReadingSettings.DEFAULT_TTS_PITCH,
    val autoFollow: Boolean = true,
    val sleepTimerMinutes: Int = 0,
    val sleepTimerRemainingSec: Int = 0,
    val activeEnginePackage: String = "",
    val activeVoiceId: String = "",
    val availableEngines: List<TtsEngineInfo> = emptyList(),
    val availableVoices: List<TtsVoiceInfo> = emptyList()
) {
    val isActive: Boolean
        get() = status == TtsPlaybackStatus.Preparing ||
            status == TtsPlaybackStatus.Playing ||
            status == TtsPlaybackStatus.Paused

    val isPlaying: Boolean
        get() = status == TtsPlaybackStatus.Playing

    val currentSegment: TtsSegment?
        get() = segments.getOrNull(currentSegmentIndex)

    fun highlightTargetFor(targetBookId: Long?): TtsHighlightTarget? {
        if (!isActive || targetBookId == null || bookId != targetBookId) return null
        val segment = currentSegment ?: return null
        return TtsHighlightTarget(
            chapterIndex = segment.chapterIndex,
            blockIndex = segment.blockIndex,
            startOffset = segment.startOffset,
            endOffset = segment.endOffset
        )
    }

    companion object {
        val IDLE = TtsPlaybackState()
    }
}

interface TtsEngineListener {
    fun onStart(utteranceId: String)
    fun onDone(utteranceId: String)
    fun onError(utteranceId: String)
}

/**
 * 语音合成后端引擎抽象契约，屏蔽系统 TextToSpeech 与后续端侧离线模型差异。
 */
interface TtsEngine {
    suspend fun initialize(enginePackage: String? = null): Boolean
    fun speak(utteranceId: String, text: String, speechRate: Float, pitch: Float): Boolean
    fun stop()
    fun shutdown()
    fun listEngines(): List<TtsEngineInfo>
    fun listVoices(): List<TtsVoiceInfo>
    fun selectVoice(voiceId: String): Boolean
    fun activeEnginePackage(): String
    fun activeVoiceId(): String
    fun setListener(listener: TtsEngineListener?)
}

/**
 * 纯 Kotlin 句级文本切分器。
 *
 * 输出切片坐标基于与 Web Reader `buildBlockTextModel` 一致的空白归一化文本，
 * 保证 Native 朗读进度与 WebView 句级高亮严格对齐。
 */
object TtsSegmentSplitter {

    const val MAX_SEGMENT_CHARS = 180
    private const val SOFT_SPLIT_MIN_CHARS = 50

    private val HARD_TERMINATORS = charArrayOf('。', '！', '？', '!', '?', '；', ';', '…')
    private val SOFT_DELIMITERS = charArrayOf('，', ',', '、', '：', ':', '—', '–')
    private val TRAILING_CLOSERS = charArrayOf(
        '”', '’', '」', '』', '）', '》', '】', '〉', '〕', '〗',
        '"', '\'', ')', ']', '}'
    )

    fun normalizeBlockText(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        var pendingSpace = false
        for (ch in raw) {
            if (ch.isWhitespace()) {
                if (sb.isNotEmpty()) {
                    pendingSpace = true
                }
            } else {
                if (pendingSpace) {
                    sb.append(' ')
                    pendingSpace = false
                }
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun splitChapterBlocks(
        chapterIndex: Int,
        blocks: List<String>
    ): List<TtsSegment> {
        if (blocks.isEmpty()) return emptyList()
        val result = ArrayList<TtsSegment>(blocks.size * 2)
        for (blockIndex in blocks.indices) {
            val normalized = normalizeBlockText(blocks[blockIndex])
            if (normalized.isEmpty()) continue
            splitNormalizedBlock(
                chapterIndex = chapterIndex,
                blockIndex = blockIndex,
                normalized = normalized,
                out = result
            )
        }
        return result
    }

    fun findStartSegmentIndex(
        segments: List<TtsSegment>,
        startBlockIndex: Int,
        startCharOffset: Int = 0
    ): Int {
        if (segments.isEmpty()) return 0
        if (startBlockIndex <= 0 && startCharOffset <= 0) return 0
        val idx = segments.indexOfFirst { seg ->
            seg.blockIndex > startBlockIndex ||
                (seg.blockIndex == startBlockIndex && seg.endOffset > startCharOffset)
        }
        return if (idx >= 0) idx else segments.lastIndex
    }

    private fun splitNormalizedBlock(
        chapterIndex: Int,
        blockIndex: Int,
        normalized: String,
        out: MutableList<TtsSegment>
    ) {
        val len = normalized.length
        var segStart = 0
        var segmentInBlock = 0

        fun emitSlice(rawStart: Int, rawEnd: Int) {
            var start = rawStart
            var end = rawEnd
            while (start < end && normalized[start].isWhitespace()) start++
            while (end > start && normalized[end - 1].isWhitespace()) end--
            if (start >= end) return
            val slice = normalized.substring(start, end)
            if (!hasSpeakableContent(slice)) return
            out.add(
                TtsSegment(
                    id = "$chapterIndex:$blockIndex:$segmentInBlock",
                    chapterIndex = chapterIndex,
                    blockIndex = blockIndex,
                    startOffset = start,
                    endOffset = end,
                    text = slice
                )
            )
            segmentInBlock++
        }

        fun emitLongRange(rangeStart: Int, rangeEnd: Int) {
            var cursor = rangeStart
            while (rangeEnd - cursor > MAX_SEGMENT_CHARS) {
                val windowEnd = cursor + MAX_SEGMENT_CHARS
                var splitAt = -1
                for (i in windowEnd - 1 downTo cursor + SOFT_SPLIT_MIN_CHARS) {
                    if (normalized[i] in SOFT_DELIMITERS) {
                        splitAt = advancePastClosers(normalized, i + 1, rangeEnd)
                        break
                    }
                }
                if (splitAt <= cursor) {
                    for (i in windowEnd - 1 downTo cursor + SOFT_SPLIT_MIN_CHARS) {
                        if (normalized[i] == ' ') {
                            splitAt = i + 1
                            break
                        }
                    }
                }
                if (splitAt <= cursor) {
                    splitAt = windowEnd
                }
                emitSlice(cursor, splitAt)
                cursor = splitAt
            }
            if (cursor < rangeEnd) {
                emitSlice(cursor, rangeEnd)
            }
        }

        var i = 0
        while (i < len) {
            val ch = normalized[i]
            val isSentenceEnd = ch in HARD_TERMINATORS ||
                (ch == '.' && isLatinSentencePeriod(normalized, i))
            if (isSentenceEnd) {
                var end = i + 1
                while (end < len && (normalized[end] in HARD_TERMINATORS || normalized[end] == '.')) {
                    end++
                }
                end = advancePastClosers(normalized, end, len)
                emitLongRange(segStart, end)
                segStart = end
                i = end
            } else {
                i++
            }
        }
        if (segStart < len) {
            emitLongRange(segStart, len)
        }
    }

    private fun isLatinSentencePeriod(text: String, index: Int): Boolean {
        val nextIndex = index + 1
        if (nextIndex >= text.length) {
            return index > 0 && !text[index - 1].isDigit()
        }
        val next = text[nextIndex]
        if (next.isDigit()) return false
        if (index > 0 && text[index - 1].isDigit() && next.isDigit()) return false
        return next.isWhitespace() || next in TRAILING_CLOSERS
    }

    private fun advancePastClosers(text: String, start: Int, limit: Int): Int {
        var pos = start
        while (pos < limit && text[pos] in TRAILING_CLOSERS) {
            pos++
        }
        return pos
    }

    private fun hasSpeakableContent(text: String): Boolean {
        for (ch in text) {
            if (ch.isLetterOrDigit()) return true
        }
        return false
    }
}
