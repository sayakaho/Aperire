package com.dollchestra.aperire.domain.reader

import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.library.sliceSessionByLocalDay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * 预计剩余阅读时间（分钟）。`null` 表示缺少有效字数/章节度量无法估算；`0` 表示不足 1 分钟。
 */
data class RemainingReadingMinutes(
    val chapterMinutes: Int? = null,
    val bookMinutes: Int? = null
)

/**
 * 阅读计时器的只读快照：将实时推进与 Room 今日已落库时长解耦，
 * 使状态栏仅按分钟粒度就地计算而无需 ViewModel 周期性推送全屏重组。
 */
data class ReadingTimerSnapshot(
    val activeSessionStartedAtMs: Long? = null,
    val pausedSessionDurationMs: Long = 0L,
    val todayCompletedDurationMs: Long = 0L,
    val todayEpochDay: Long = Long.MIN_VALUE
) {
    fun resolveSessionDurationMs(nowMs: Long): Long = when {
        activeSessionStartedAtMs != null -> (nowMs - activeSessionStartedAtMs).coerceAtLeast(0L)
        else -> pausedSessionDurationMs.coerceAtLeast(0L)
    }

    fun resolveTodayDurationMs(nowMs: Long, zone: ZoneId): Long {
        val currentDate = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val todayStartMs = currentDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val completedMs = if (todayEpochDay == Long.MIN_VALUE || todayEpochDay == currentDate.toEpochDay()) {
            todayCompletedDurationMs.coerceAtLeast(0L)
        } else {
            0L
        }

        val activeTodayMs = when {
            activeSessionStartedAtMs != null -> {
                val effectiveStart = maxOf(activeSessionStartedAtMs, todayStartMs)
                (nowMs - effectiveStart).coerceAtLeast(0L)
            }
            else -> if (todayEpochDay == Long.MIN_VALUE || todayEpochDay == currentDate.toEpochDay()) {
                pausedSessionDurationMs.coerceAtLeast(0L)
            } else {
                0L
            }
        }
        return (completedMs + activeTodayMs).coerceAtLeast(0L)
    }
}

/**
 * 面向阅读器页眉页脚的纯计算工具集：阅读速度 EMA 平滑追踪、剩余时间估算与今日时长汇总。
 */
object ReaderStatusBarMath {

    const val DEFAULT_CJK_WORDS_PER_MINUTE: Float = 450f
    const val DEFAULT_LATIN_WORDS_PER_MINUTE: Float = 250f
    const val DEFAULT_MIXED_WORDS_PER_MINUTE: Float = 320f

    private const val MIN_CLAMPED_WPM: Float = 120f
    private const val MAX_CLAMPED_WPM: Float = 1200f
    private const val MIN_RAW_SAMPLE_WPM: Double = 60.0
    private const val MAX_RAW_SAMPLE_WPM: Double = 1800.0
    private const val MIN_PACE_SAMPLE_MS: Long = 3_000L
    private const val MAX_PACE_SAMPLE_MS: Long = 180_000L
    private const val MIN_PACE_SAMPLE_WORDS: Double = 20.0
    private const val PACE_EMA_ALPHA: Float = 0.25f

    private const val FALLBACK_BYTES_PER_WORD: Long = 3L
    private const val SECONDS_PER_MINUTE: Double = 60.0
    private const val MINUTE_MS: Long = 60_000L
    private const val COMPLETION_EPSILON: Double = 1e-4

    fun resolveBaselineWordsPerMinute(
        language: String?,
        bookTitle: String?,
        isVertical: Boolean = false
    ): Float {
        if (isVertical) return DEFAULT_CJK_WORDS_PER_MINUTE
        val normalizedLang = language?.trim()?.lowercase().orEmpty()
        if (normalizedLang.isNotEmpty()) {
            return when {
                normalizedLang.startsWith("zh") ||
                    normalizedLang.startsWith("ja") ||
                    normalizedLang.startsWith("ko") -> DEFAULT_CJK_WORDS_PER_MINUTE
                else -> DEFAULT_LATIN_WORDS_PER_MINUTE
            }
        }
        if (!bookTitle.isNullOrBlank() && containsCjkScript(bookTitle)) {
            return DEFAULT_CJK_WORDS_PER_MINUTE
        }
        return DEFAULT_MIXED_WORDS_PER_MINUTE
    }

    /**
     * 估算当前书籍总词素数；优先使用导入期统计的 [bookWordCount]，缺失时回退字节数粗估。
     */
    fun resolveEffectiveTotalWords(bookWordCount: Long, totalBytes: Long): Long {
        if (bookWordCount > 0L) return bookWordCount
        if (totalBytes > 1L) return (totalBytes / FALLBACK_BYTES_PER_WORD).coerceAtLeast(1L)
        return 0L
    }

    fun estimateRemainingMinutes(
        bookWordCount: Long,
        totalBytes: Long,
        chapterByteOffsets: LongArray,
        currentChapterIndex: Int,
        currentChapterCharCount: Long,
        currentChapterProgress: Float,
        currentProgressPercent: Float,
        currentPage: Int,
        totalPages: Int,
        wordsPerMinute: Float
    ): RemainingReadingMinutes {
        val safeWpm = wordsPerMinute.takeIf { it.isFinite() && it > 0f }
            ?.coerceIn(MIN_CLAMPED_WPM, MAX_CLAMPED_WPM)
            ?: DEFAULT_MIXED_WORDS_PER_MINUTE

        val effectiveTotalWords = resolveEffectiveTotalWords(bookWordCount, totalBytes)
        val clampedGlobalProgress = currentProgressPercent.sanitizeFraction()
        val bookMinutes = if (effectiveTotalWords > 0L) {
            val remainingBookWords = effectiveTotalWords.toDouble() * (1.0 - clampedGlobalProgress)
            wordsToRemainingMinutes(remainingBookWords, safeWpm)
        } else {
            null
        }

        val effectiveChapterWords = resolveEffectiveChapterWords(
            bookWordCount = bookWordCount,
            currentChapterCharCount = currentChapterCharCount,
            chapterByteOffsets = chapterByteOffsets,
            currentChapterIndex = currentChapterIndex,
            totalBytes = totalBytes,
            effectiveTotalWords = effectiveTotalWords
        )

        val chapterRemainingFraction = resolveChapterRemainingFraction(
            currentChapterProgress = currentChapterProgress,
            currentPage = currentPage,
            totalPages = totalPages
        )

        val chapterMinutes = if (effectiveChapterWords > 0.0) {
            wordsToRemainingMinutes(effectiveChapterWords * chapterRemainingFraction, safeWpm)
        } else {
            null
        }

        return RemainingReadingMinutes(
            chapterMinutes = chapterMinutes,
            bookMinutes = bookMinutes
        )
    }

    /**
     * 汇总 [today] 本地自然日内已完成会话的总阅读时长，与统计页共用 [sliceSessionByLocalDay] 跨日切分规则。
     */
    fun calculateTodayCompletedDurationMs(
        sessions: List<ReadingSession>,
        today: LocalDate,
        zone: ZoneId
    ): Long {
        if (sessions.isEmpty()) return 0L
        val targetEpochDay = today.toEpochDay()
        var totalMs = 0L
        for (session in sessions) {
            val slices = sliceSessionByLocalDay(session, zone)
            for (slice in slices) {
                if (slice.epochDay == targetEpochDay) {
                    totalMs += slice.durationMs
                }
            }
        }
        return totalMs
    }

    /**
     * 将毫秒时长转换为状态栏分钟数；不足 1 分钟返回 `0`（由 UI 渲染 `< 1 分钟`）。
     */
    fun durationMsToElapsedMinutes(durationMs: Long): Int {
        if (durationMs < MINUTE_MS) return 0
        return (durationMs / MINUTE_MS).toInt()
    }

    private fun resolveEffectiveChapterWords(
        bookWordCount: Long,
        currentChapterCharCount: Long,
        chapterByteOffsets: LongArray,
        currentChapterIndex: Int,
        totalBytes: Long,
        effectiveTotalWords: Long
    ): Double {
        if (currentChapterCharCount > 0L) return currentChapterCharCount.toDouble()
        if (bookWordCount > 0L) return 0.0
        if (effectiveTotalWords > 0L && totalBytes > 0L && currentChapterIndex in 0 until chapterByteOffsets.size - 1) {
            val chapterWeight = (chapterByteOffsets[currentChapterIndex + 1] - chapterByteOffsets[currentChapterIndex])
                .coerceAtLeast(0L)
            if (chapterWeight > 0L) {
                return effectiveTotalWords.toDouble() * (chapterWeight.toDouble() / totalBytes.toDouble())
            }
        }
        return 0.0
    }

    private fun resolveChapterRemainingFraction(
        currentChapterProgress: Float,
        currentPage: Int,
        totalPages: Int
    ): Double {
        if (totalPages > 0) {
            val remainingPages = (totalPages - currentPage).coerceIn(0, totalPages)
            if (remainingPages == 0) return 0.0
            return remainingPages.toDouble() / totalPages.toDouble()
        }
        return (1.0 - currentChapterProgress.sanitizeFraction()).coerceIn(0.0, 1.0)
    }

    private fun wordsToRemainingMinutes(remainingWords: Double, wordsPerMinute: Float): Int {
        if (remainingWords <= COMPLETION_EPSILON) return 0
        val remainingSeconds = (remainingWords / wordsPerMinute.toDouble()) * SECONDS_PER_MINUTE
        if (remainingSeconds < SECONDS_PER_MINUTE) return 0
        return ((remainingSeconds + SECONDS_PER_MINUTE / 2.0) / SECONDS_PER_MINUTE)
            .toInt()
            .coerceAtLeast(1)
    }

    private fun Float.sanitizeFraction(): Double =
        if (isFinite()) coerceIn(0f, 1f).toDouble() else 0.0

    private fun containsCjkScript(text: CharSequence): Boolean {
        for (i in 0 until text.length) {
            if (isCjkCodeUnit(text[i].code)) return true
        }
        return false
    }

    private fun isCjkCodeUnit(code: Int): Boolean = when (code) {
        in 0x3040..0x30FF,
        in 0x3400..0x4DBF,
        in 0x4E00..0x9FFF,
        in 0xAC00..0xD7AF -> true
        else -> false
    }

    /**
     * 书籍内渐进式阅读速度追踪器：仅采集连续正向翻页样本并用 EMA 阻尼平滑，
     * 过滤目录跳转、拖拽进度条与长时放置，防止状态栏剩余时间来回跳变。
     */
    class ReadingPaceTracker(initialWordsPerMinute: Float = DEFAULT_MIXED_WORDS_PER_MINUTE) {

        var wordsPerMinute: Float = initialWordsPerMinute.coerceIn(MIN_CLAMPED_WPM, MAX_CLAMPED_WPM)
            private set

        private var anchorTimeMs: Long? = null
        private var anchorProgress: Float? = null

        fun reset(baselineWordsPerMinute: Float) {
            wordsPerMinute = baselineWordsPerMinute.coerceIn(MIN_CLAMPED_WPM, MAX_CLAMPED_WPM)
            anchorTimeMs = null
            anchorProgress = null
        }

        fun resetAnchor(nowMs: Long? = null, progressPercent: Float? = null) {
            anchorTimeMs = nowMs
            anchorProgress = progressPercent?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
        }

        fun recordProgress(
            nowMs: Long,
            totalWords: Long,
            progressPercent: Float
        ): Float {
            if (!progressPercent.isFinite() || totalWords <= 0L) return wordsPerMinute
            val clampedProgress = progressPercent.coerceIn(0f, 1f)
            val prevTime = anchorTimeMs
            val prevProgress = anchorProgress

            if (prevTime == null || prevProgress == null) {
                anchorTimeMs = nowMs
                anchorProgress = clampedProgress
                return wordsPerMinute
            }

            val deltaMs = nowMs - prevTime
            val deltaProgress = (clampedProgress - prevProgress).toDouble()
            if (deltaMs <= 0L) return wordsPerMinute

            // 回翻或长时停顿仅重新锚定，不污染既有语速估计
            if (deltaProgress < 0.0 || deltaMs > MAX_PACE_SAMPLE_MS) {
                anchorTimeMs = nowMs
                anchorProgress = clampedProgress
                return wordsPerMinute
            }

            val deltaWords = deltaProgress * totalWords.toDouble()
            if (deltaMs < MIN_PACE_SAMPLE_MS || deltaWords < MIN_PACE_SAMPLE_WORDS) {
                // 等待积累足够样本，但避免极短时间内微小位移反复重置锚点
                if (abs(deltaProgress) <= COMPLETION_EPSILON && deltaMs > MIN_PACE_SAMPLE_MS) {
                    anchorTimeMs = nowMs
                }
                return wordsPerMinute
            }

            val sampleWpm = deltaWords / (deltaMs.toDouble() / MINUTE_MS.toDouble())
            anchorTimeMs = nowMs
            anchorProgress = clampedProgress

            if (sampleWpm in MIN_RAW_SAMPLE_WPM..MAX_RAW_SAMPLE_WPM) {
                val clampedSample = sampleWpm.toFloat().coerceIn(MIN_CLAMPED_WPM, MAX_CLAMPED_WPM)
                wordsPerMinute = (wordsPerMinute * (1f - PACE_EMA_ALPHA) + clampedSample * PACE_EMA_ALPHA)
                    .coerceIn(MIN_CLAMPED_WPM, MAX_CLAMPED_WPM)
            }
            return wordsPerMinute
        }
    }
}
