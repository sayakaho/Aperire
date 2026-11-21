package com.dollchestra.aperire.data.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.util.Log
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TtsEngine
import com.dollchestra.aperire.domain.reader.TtsEngineListener
import com.dollchestra.aperire.domain.reader.TtsErrorReason
import com.dollchestra.aperire.domain.reader.TtsPlaybackState
import com.dollchestra.aperire.domain.reader.TtsPlaybackStatus
import com.dollchestra.aperire.domain.reader.TtsSegment
import com.dollchestra.aperire.domain.reader.TtsSegmentSplitter
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 全局语音朗读播放控制器（应用级单例 SSOT）。
 *
 * 维护单调递增 [playbackEpoch] 防止跨线程旧语句回调污染新状态，
 * 协调音频焦点、自动跨章续读、定时关闭、进度回写与前台服务生命周期。
 */
class TtsPlaybackController(
    context: Context,
    private val bookRepository: BookRepository,
    private val settingsStore: ReadingSettingsStore,
    private val engine: TtsEngine = SystemTtsEngine(context)
) {

    private val appContext: Context = context.applicationContext
    private val audioManager: AudioManager = appContext.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val commandMutex = Mutex()
    private val playbackEpoch = AtomicLong(0L)

    private val _state = MutableStateFlow(buildInitialState(settingsStore.settingsState.value))
    val state: StateFlow<TtsPlaybackState> = _state.asStateFlow()

    private var activeBook: Book? = null
    private var activeChapters: List<Chapter> = emptyList()
    private var chapterByteOffsets: LongArray = LongArray(0)
    private var totalBookBytes: Long = 1L

    private var hasAudioFocus: Boolean = false
    private var pausedByAudioFocus: Boolean = false
    private var sleepTimerJob: Job? = null
    private var catalogLoaded: Boolean = false

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        scope.launch {
            when (focusChange) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    hasAudioFocus = false
                    pausedByAudioFocus = false
                    if (_state.value.isPlaying) {
                        pauseInternal()
                    }
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    if (_state.value.isPlaying) {
                        pausedByAudioFocus = true
                        pauseInternal(keepAudioFocus = true)
                    }
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    hasAudioFocus = true
                    if (pausedByAudioFocus && _state.value.status == TtsPlaybackStatus.Paused) {
                        pausedByAudioFocus = false
                        resumeInternal()
                    }
                }
            }
        }
    }

    private val audioFocusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        .setAcceptsDelayedFocusGain(false)
        .setOnAudioFocusChangeListener(audioFocusChangeListener)
        .build()

    init {
        engine.setListener(object : TtsEngineListener {
            override fun onStart(utteranceId: String) {
                scope.launch { handleUtteranceStart(utteranceId) }
            }

            override fun onDone(utteranceId: String) {
                scope.launch { handleUtteranceDone(utteranceId) }
            }

            override fun onError(utteranceId: String) {
                scope.launch { handleUtteranceError(utteranceId) }
            }
        })

        scope.launch {
            settingsStore.settingsFlow.collect { settings ->
                _state.update { current ->
                    current.copy(
                        speechRate = settings.ttsSpeechRate,
                        pitch = settings.ttsPitch,
                        autoFollow = settings.ttsAutoFollow,
                        activeEnginePackage = if (current.activeEnginePackage.isEmpty()) {
                            settings.ttsEnginePackage
                        } else {
                            current.activeEnginePackage
                        },
                        activeVoiceId = if (current.activeVoiceId.isEmpty()) {
                            settings.ttsVoiceId
                        } else {
                            current.activeVoiceId
                        }
                    )
                }
            }
        }
    }

    fun ensureCatalogLoaded() {
        if (catalogLoaded) return
        scope.launch {
            commandMutex.withLock {
                if (catalogLoaded) return@withLock
                val preferredEngine = settingsStore.settingsState.value.ttsEnginePackage
                val ok = initializeEngineWithFallback(preferredEngine)
                if (ok) {
                    catalogLoaded = true
                    applyPreferredVoice(settingsStore.settingsState.value.ttsVoiceId)
                    refreshCatalogState()
                }
            }
        }
    }

    fun startReading(
        bookId: Long,
        chapterIndex: Int,
        startBlockIndex: Int = 0,
        startCharOffset: Int = 0
    ) {
        scope.launch {
            commandMutex.withLock {
                startReadingInternal(
                    bookId = bookId,
                    chapterIndex = chapterIndex,
                    startBlockIndex = startBlockIndex,
                    startCharOffset = startCharOffset
                )
            }
        }
    }

    fun togglePlayPause(
        fallbackBookId: Long? = null,
        fallbackChapterIndex: Int = 0,
        fallbackBlockIndex: Int = 0
    ) {
        scope.launch {
            commandMutex.withLock {
                when (_state.value.status) {
                    TtsPlaybackStatus.Playing -> pauseInternal()
                    TtsPlaybackStatus.Paused -> {
                        if (fallbackBookId != null && _state.value.bookId != fallbackBookId) {
                            startReadingInternal(fallbackBookId, fallbackChapterIndex, fallbackBlockIndex, 0)
                        } else {
                            resumeInternal()
                        }
                    }
                    TtsPlaybackStatus.Preparing -> pauseInternal()
                    TtsPlaybackStatus.Idle,
                    TtsPlaybackStatus.Error -> {
                        val targetBookId = fallbackBookId ?: _state.value.bookId ?: return@withLock
                        startReadingInternal(targetBookId, fallbackChapterIndex, fallbackBlockIndex, 0)
                    }
                }
            }
        }
    }

    fun pause() {
        scope.launch {
            commandMutex.withLock {
                pausedByAudioFocus = false
                pauseInternal()
            }
        }
    }

    fun resume() {
        scope.launch {
            commandMutex.withLock {
                pausedByAudioFocus = false
                resumeInternal()
            }
        }
    }

    fun stop() {
        scope.launch {
            commandMutex.withLock {
                stopInternal()
            }
        }
    }

    fun skipNextSentence() {
        scope.launch {
            commandMutex.withLock {
                val current = _state.value
                if (!current.isActive) return@withLock
                val nextIndex = current.currentSegmentIndex + 1
                if (nextIndex < current.segments.size) {
                    jumpToSegmentInCurrentChapter(nextIndex, autoplay = current.isPlaying)
                } else {
                    advanceToAdjacentChapter(direction = 1, autoplay = current.isPlaying)
                }
            }
        }
    }

    fun skipPreviousSentence() {
        scope.launch {
            commandMutex.withLock {
                val current = _state.value
                if (!current.isActive) return@withLock
                val prevIndex = current.currentSegmentIndex - 1
                if (prevIndex >= 0) {
                    jumpToSegmentInCurrentChapter(prevIndex, autoplay = current.isPlaying)
                } else {
                    advanceToAdjacentChapter(direction = -1, autoplay = current.isPlaying)
                }
            }
        }
    }

    fun updateSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(ReadingSettings.MIN_TTS_SPEECH_RATE, ReadingSettings.MAX_TTS_SPEECH_RATE)
        scope.launch {
            commandMutex.withLock {
                _state.update { it.copy(speechRate = clamped) }
                settingsStore.updateTtsSpeechRate(clamped)
                if (_state.value.isPlaying) {
                    speakCurrentSegmentLocked()
                }
            }
        }
    }

    fun updatePitch(pitch: Float) {
        val clamped = pitch.coerceIn(ReadingSettings.MIN_TTS_PITCH, ReadingSettings.MAX_TTS_PITCH)
        scope.launch {
            commandMutex.withLock {
                _state.update { it.copy(pitch = clamped) }
                settingsStore.updateTtsPitch(clamped)
                if (_state.value.isPlaying) {
                    speakCurrentSegmentLocked()
                }
            }
        }
    }

    fun setAutoFollow(enabled: Boolean) {
        scope.launch {
            _state.update { it.copy(autoFollow = enabled) }
            settingsStore.updateTtsAutoFollow(enabled)
        }
    }

    fun selectEngine(enginePackage: String) {
        scope.launch {
            commandMutex.withLock {
                val wasPlaying = _state.value.isPlaying
                playbackEpoch.incrementAndGet()
                engine.stop()

                val ok = initializeEngineWithFallback(enginePackage)
                if (!ok) {
                    _state.update {
                        it.copy(
                            status = TtsPlaybackStatus.Error,
                            errorReason = TtsErrorReason.EngineInitFailed
                        )
                    }
                    return@withLock
                }
                catalogLoaded = true
                settingsStore.updateTtsEnginePackage(enginePackage)
                settingsStore.updateTtsVoiceId("")
                refreshCatalogState()
                if (wasPlaying) {
                    speakCurrentSegmentLocked()
                }
            }
        }
    }

    fun selectVoice(voiceId: String) {
        scope.launch {
            commandMutex.withLock {
                val wasPlaying = _state.value.isPlaying
                if (!catalogLoaded) {
                    val ok = initializeEngineWithFallback(settingsStore.settingsState.value.ttsEnginePackage)
                    if (!ok) return@withLock
                    catalogLoaded = true
                }
                if (engine.selectVoice(voiceId)) {
                    settingsStore.updateTtsVoiceId(voiceId)
                    _state.update { it.copy(activeVoiceId = voiceId) }
                    if (wasPlaying) {
                        speakCurrentSegmentLocked()
                    }
                }
            }
        }
    }

    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        val normalized = minutes.coerceAtLeast(0)
        if (normalized == 0) {
            _state.update { it.copy(sleepTimerMinutes = 0, sleepTimerRemainingSec = 0) }
            return
        }
        val totalSeconds = normalized * SECONDS_PER_MINUTE
        _state.update {
            it.copy(
                sleepTimerMinutes = normalized,
                sleepTimerRemainingSec = totalSeconds
            )
        }
        sleepTimerJob = scope.launch {
            var remaining = totalSeconds
            while (isActive && remaining > 0) {
                delay(1000L)
                if (!_state.value.isActive) {
                    _state.update { it.copy(sleepTimerMinutes = 0, sleepTimerRemainingSec = 0) }
                    return@launch
                }
                if (_state.value.isPlaying) {
                    remaining -= 1
                    _state.update { it.copy(sleepTimerRemainingSec = remaining) }
                }
            }
            if (isActive && remaining <= 0) {
                _state.update { it.copy(sleepTimerMinutes = 0, sleepTimerRemainingSec = 0) }
                pause()
            }
        }
    }

    private suspend fun startReadingInternal(
        bookId: Long,
        chapterIndex: Int,
        startBlockIndex: Int,
        startCharOffset: Int
    ) {
        val epoch = playbackEpoch.incrementAndGet()
        pausedByAudioFocus = false
        engine.stop()

        val book = bookRepository.getBook(bookId)
        val chapters = bookRepository.getChapters(bookId)
        if (book == null || chapters.isEmpty()) {
            _state.update {
                it.copy(
                    status = TtsPlaybackStatus.Error,
                    errorReason = TtsErrorReason.NoReadableContent
                )
            }
            return
        }

        activeBook = book
        activeChapters = chapters
        val (offsets, totalBytes) = ReaderSeekMath.calculateOffsets(chapters)
        chapterByteOffsets = offsets
        totalBookBytes = totalBytes

        val settings = settingsStore.settingsState.value
        _state.update {
            it.copy(
                bookId = book.id,
                bookTitle = book.title,
                chapterIndex = chapterIndex.coerceIn(chapters.indices),
                chapterTitle = chapters.getOrNull(chapterIndex)?.title.orEmpty(),
                status = TtsPlaybackStatus.Preparing,
                errorReason = null,
                speechRate = settings.ttsSpeechRate,
                pitch = settings.ttsPitch,
                autoFollow = settings.ttsAutoFollow
            )
        }
        TtsPlaybackService.startOrUpdate(appContext)

        val engineOk = initializeEngineWithFallback(settings.ttsEnginePackage)
        if (epoch != playbackEpoch.get()) return
        if (!engineOk) {
            abandonAudioFocus()
            _state.update {
                it.copy(
                    status = TtsPlaybackStatus.Error,
                    errorReason = TtsErrorReason.EngineInitFailed
                )
            }
            TtsPlaybackService.stop(appContext)
            return
        }
        catalogLoaded = true
        applyPreferredVoice(settings.ttsVoiceId)
        refreshCatalogState()

        val loaded = findReadableChapter(
            bookId = book.id,
            chapters = chapters,
            startIndex = chapterIndex.coerceIn(chapters.indices),
            direction = 1
        )
        if (epoch != playbackEpoch.get()) return

        if (loaded == null) {
            abandonAudioFocus()
            _state.update {
                it.copy(
                    status = TtsPlaybackStatus.Error,
                    errorReason = TtsErrorReason.NoReadableContent,
                    segments = emptyList(),
                    currentSegmentIndex = 0
                )
            }
            TtsPlaybackService.stop(appContext)
            return
        }

        val initialSegmentIndex = if (loaded.chapterIndex == chapterIndex) {
            TtsSegmentSplitter.findStartSegmentIndex(
                segments = loaded.segments,
                startBlockIndex = startBlockIndex,
                startCharOffset = startCharOffset
            )
        } else {
            0
        }

        _state.update {
            it.copy(
                bookId = book.id,
                bookTitle = book.title,
                chapterIndex = loaded.chapterIndex,
                chapterTitle = chapters.getOrNull(loaded.chapterIndex)?.title.orEmpty(),
                segments = loaded.segments,
                currentSegmentIndex = initialSegmentIndex,
                errorReason = null
            )
        }

        speakCurrentSegmentLocked()
    }

    private suspend fun pauseInternal(keepAudioFocus: Boolean = false) {
        if (!_state.value.isActive) return
        playbackEpoch.incrementAndGet()
        engine.stop()
        if (!keepAudioFocus) {
            abandonAudioFocus()
        }
        _state.update { it.copy(status = TtsPlaybackStatus.Paused, errorReason = null) }
        TtsPlaybackService.startOrUpdate(appContext)
    }

    private suspend fun resumeInternal() {
        val current = _state.value
        if (current.segments.isEmpty() || current.bookId == null) {
            return
        }
        speakCurrentSegmentLocked()
    }

    private suspend fun stopInternal() {
        playbackEpoch.incrementAndGet()
        pausedByAudioFocus = false
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        engine.stop()
        abandonAudioFocus()
        activeBook = null
        activeChapters = emptyList()
        _state.update { current ->
            current.copy(
                bookId = null,
                bookTitle = "",
                chapterIndex = 0,
                chapterTitle = "",
                status = TtsPlaybackStatus.Idle,
                errorReason = null,
                segments = emptyList(),
                currentSegmentIndex = 0,
                sleepTimerMinutes = 0,
                sleepTimerRemainingSec = 0
            )
        }
        TtsPlaybackService.stop(appContext)
    }

    private suspend fun jumpToSegmentInCurrentChapter(segmentIndex: Int, autoplay: Boolean) {
        val current = _state.value
        val clamped = segmentIndex.coerceIn(current.segments.indices)
        playbackEpoch.incrementAndGet()
        engine.stop()
        _state.update { it.copy(currentSegmentIndex = clamped, errorReason = null) }
        persistCurrentSegmentProgress(force = false)
        if (autoplay) {
            speakCurrentSegmentLocked()
        } else {
            TtsPlaybackService.startOrUpdate(appContext)
        }
    }

    private suspend fun advanceToAdjacentChapter(direction: Int, autoplay: Boolean) {
        val book = activeBook ?: return
        val chapters = activeChapters
        if (chapters.isEmpty()) return

        val currentIdx = _state.value.chapterIndex
        val nextStart = currentIdx + direction
        if (nextStart !in chapters.indices) {
            if (direction > 0) {
                stopInternal()
            }
            return
        }

        val epoch = playbackEpoch.incrementAndGet()
        engine.stop()
        _state.update { it.copy(status = TtsPlaybackStatus.Preparing, errorReason = null) }

        val loaded = findReadableChapter(
            bookId = book.id,
            chapters = chapters,
            startIndex = nextStart,
            direction = direction
        )
        if (epoch != playbackEpoch.get()) return

        if (loaded == null) {
            if (direction > 0) {
                stopInternal()
            } else {
                _state.update {
                    it.copy(status = if (autoplay) TtsPlaybackStatus.Playing else TtsPlaybackStatus.Paused)
                }
            }
            return
        }

        val targetSegmentIdx = if (direction < 0) loaded.segments.lastIndex else 0
        _state.update {
            it.copy(
                chapterIndex = loaded.chapterIndex,
                chapterTitle = chapters.getOrNull(loaded.chapterIndex)?.title.orEmpty(),
                segments = loaded.segments,
                currentSegmentIndex = targetSegmentIdx,
                errorReason = null
            )
        }
        persistCurrentSegmentProgress(force = true)

        if (autoplay) {
            speakCurrentSegmentLocked()
        } else {
            _state.update { it.copy(status = TtsPlaybackStatus.Paused) }
            TtsPlaybackService.startOrUpdate(appContext)
        }
    }

    private fun speakCurrentSegmentLocked() {
        val current = _state.value
        val segment = current.currentSegment
        if (segment == null) {
            _state.update { it.copy(status = TtsPlaybackStatus.Idle) }
            TtsPlaybackService.stop(appContext)
            return
        }

        if (!requestAudioFocus()) {
            _state.update { it.copy(status = TtsPlaybackStatus.Paused) }
            return
        }

        val epoch = playbackEpoch.incrementAndGet()
        val utteranceId = encodeUtteranceId(epoch, segment.id)
        val enqueued = engine.speak(
            utteranceId = utteranceId,
            text = segment.text,
            speechRate = current.speechRate,
            pitch = current.pitch
        )
        if (enqueued) {
            _state.update { it.copy(status = TtsPlaybackStatus.Playing, errorReason = null) }
            TtsPlaybackService.startOrUpdate(appContext)
        } else {
            abandonAudioFocus()
            _state.update {
                it.copy(
                    status = TtsPlaybackStatus.Error,
                    errorReason = TtsErrorReason.SynthesisFailed
                )
            }
            TtsPlaybackService.stop(appContext)
        }
    }

    private suspend fun handleUtteranceStart(utteranceId: String) {
        val epoch = parseEpoch(utteranceId) ?: return
        if (epoch != playbackEpoch.get()) return
        persistCurrentSegmentProgress(force = false)
    }

    private suspend fun handleUtteranceDone(utteranceId: String) {
        val epoch = parseEpoch(utteranceId) ?: return
        commandMutex.withLock {
            if (epoch != playbackEpoch.get()) return@withLock
            val current = _state.value
            if (!current.isPlaying) return@withLock

            val nextIndex = current.currentSegmentIndex + 1
            if (nextIndex < current.segments.size) {
                _state.update { it.copy(currentSegmentIndex = nextIndex) }
                speakCurrentSegmentLocked()
            } else {
                advanceToAdjacentChapter(direction = 1, autoplay = true)
            }
        }
    }

    private suspend fun handleUtteranceError(utteranceId: String) {
        val epoch = parseEpoch(utteranceId) ?: return
        commandMutex.withLock {
            if (epoch != playbackEpoch.get()) return@withLock
            abandonAudioFocus()
            _state.update {
                it.copy(
                    status = TtsPlaybackStatus.Error,
                    errorReason = TtsErrorReason.SynthesisFailed
                )
            }
            TtsPlaybackService.stop(appContext)
        }
    }

    private data class LoadedChapterSegments(
        val chapterIndex: Int,
        val segments: List<TtsSegment>
    )

    private suspend fun findReadableChapter(
        bookId: Long,
        chapters: List<Chapter>,
        startIndex: Int,
        direction: Int
    ): LoadedChapterSegments? {
        var idx = startIndex
        while (idx in chapters.indices) {
            val chapter = chapters[idx]
            if (!chapter.isCover) {
                val blocks = try {
                    withContext(Dispatchers.IO) {
                        bookRepository.getChapterBlocks(bookId, idx)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to extract blocks for chapter=$idx", t)
                    emptyList()
                }
                val segments = TtsSegmentSplitter.splitChapterBlocks(idx, blocks)
                if (segments.isNotEmpty()) {
                    return LoadedChapterSegments(idx, segments)
                }
            }
            idx += direction
        }
        return null
    }

    private suspend fun initializeEngineWithFallback(preferredPackage: String): Boolean {
        if (preferredPackage.isNotBlank()) {
            if (engine.initialize(preferredPackage)) return true
            Log.w(TAG, "Preferred TTS engine failed ($preferredPackage), falling back to system default")
        }
        return engine.initialize(null)
    }

    private fun applyPreferredVoice(preferredVoiceId: String) {
        if (preferredVoiceId.isNotBlank()) {
            engine.selectVoice(preferredVoiceId)
        }
    }

    private fun refreshCatalogState() {
        val engines = engine.listEngines()
        val voices = engine.listVoices()
        val activeEngine = engine.activeEnginePackage()
        val activeVoice = engine.activeVoiceId()
        _state.update {
            it.copy(
                availableEngines = engines,
                availableVoices = voices,
                activeEnginePackage = activeEngine,
                activeVoiceId = activeVoice
            )
        }
    }

    private fun persistCurrentSegmentProgress(force: Boolean) {
        val current = _state.value
        val bookId = current.bookId ?: return
        val segment = current.currentSegment ?: return
        val totalSegs = current.segments.size.coerceAtLeast(1)
        val chapterProgress = (current.currentSegmentIndex.toFloat() / totalSegs.toFloat()).coerceIn(0f, 1f)
        val globalPercent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = current.chapterIndex,
            chapterProgress = chapterProgress,
            chapterByteOffsets = chapterByteOffsets,
            totalBytes = totalBookBytes
        )
        scope.launch(Dispatchers.IO) {
            runCatching {
                val existing = bookRepository.getProgress(bookId)
                val advanceRead = existing == null || globalPercent >= existing.readProgressPercent
                val updated = ReadingProgress(
                    bookId = bookId,
                    resumeChapterIndex = current.chapterIndex,
                    resumeCharOffset = segment.blockIndex,
                    resumeChapterProgress = chapterProgress,
                    resumeProgressPercent = globalPercent,
                    readChapterIndex = if (advanceRead) current.chapterIndex else existing.readChapterIndex,
                    readCharOffset = if (advanceRead) segment.blockIndex else existing.readCharOffset,
                    readChapterProgress = if (advanceRead) chapterProgress else existing.readChapterProgress,
                    readProgressPercent = if (advanceRead) globalPercent else existing.readProgressPercent,
                    updatedAt = System.currentTimeMillis()
                )
                bookRepository.saveProgress(updated, force = force)
            }.onFailure { t ->
                Log.w(TAG, "Failed to persist TTS progress", t)
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val granted = audioManager.requestAudioFocus(audioFocusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        hasAudioFocus = granted
        return granted
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        audioManager.abandonAudioFocusRequest(audioFocusRequest)
        hasAudioFocus = false
    }

    private fun encodeUtteranceId(epoch: Long, segmentId: String): String = "$epoch|$segmentId"

    private fun parseEpoch(utteranceId: String): Long? =
        utteranceId.substringBefore('|', "").toLongOrNull()

    private fun buildInitialState(settings: ReadingSettings): TtsPlaybackState =
        TtsPlaybackState(
            speechRate = settings.ttsSpeechRate,
            pitch = settings.ttsPitch,
            autoFollow = settings.ttsAutoFollow,
            activeEnginePackage = settings.ttsEnginePackage,
            activeVoiceId = settings.ttsVoiceId
        )

    private companion object {
        const val TAG = "TtsPlaybackController"
        const val SECONDS_PER_MINUTE = 60
    }
}
