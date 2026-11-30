package com.dollchestra.aperire.ui.library

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.ReadingDayCluster
import com.dollchestra.aperire.domain.library.buildReadingTimeline
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.domain.stats.StatsPeriod
import com.dollchestra.aperire.domain.stats.calculateReadingStatistics
import com.dollchestra.aperire.domain.stats.stepStatsAnchorDate
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Immutable
data class HistoryUiState(
    val timeline: List<ReadingDayCluster> = emptyList(),
    val statistics: ReadingStatisticsSummary = ReadingStatisticsSummary(),
    val progressMap: Map<Long, ReadingProgress> = emptyMap(),
    val skeuomorphicCover: Boolean = true,
    val showProgressIndicator: Boolean = true,
)

class HistoryViewModel(application: Application) : AndroidViewModel(application) {

    private val bookRepository = AppDataRegistry.bookRepository(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val bookshelfSettingsStore = AppDataRegistry.bookshelfSettingsStore(application)

    private val _statsAnchorDate = MutableStateFlow(LocalDate.now())
    val statsAnchorDate: StateFlow<LocalDate> = _statsAnchorDate.asStateFlow()

    val uiState: StateFlow<HistoryUiState> = combine(
        bookRepository.observeAllBooksIncludingArchived(),
        bookRepository.observeReadingSessions(),
        bookRepository.getAllProgress(),
        bookRepository.observeChapterTitleMap(),
        bookshelfSettingsStore.settingsFlow,
    ) { allBooks, sessions, progressMap, chapterTitles, settings ->
        val booksById = allBooks.associateBy { it.id }
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        HistoryUiState(
            timeline = buildReadingTimeline(
                sessions = sessions,
                booksById = booksById,
                progressMap = progressMap,
                chapterTitles = chapterTitles,
                zone = zone,
            ),
            statistics = calculateReadingStatistics(
                sessions = sessions,
                booksById = booksById,
                progressMap = progressMap,
                nowMillis = now,
                zone = zone,
            ),
            progressMap = progressMap,
            skeuomorphicCover = settings.skeuomorphicCover,
            showProgressIndicator = settings.showProgressIndicator,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_STOP_TIMEOUT_MS),
            initialValue = HistoryUiState(),
        )

    // 独立于时间线构建的带锚点统计流，避免翻阅历史周期时重复计算全量阅读时间线。
    val statsSummary: StateFlow<ReadingStatisticsSummary> = combine(
        combine(
            bookRepository.observeAllBooksIncludingArchived(),
            bookRepository.observeReadingSessions(),
            bookRepository.getAllProgress(),
        ) { allBooks, sessions, progressMap ->
            Triple(allBooks, sessions, progressMap)
        },
        combine(
            categoryRepository.getAllCategories(),
            categoryRepository.observeCategoryBookIdMap(),
        ) { categories, categoryBookIds ->
            categories to categoryBookIds
        },
        _statsAnchorDate,
    ) { (allBooks, sessions, progressMap), (categories, categoryBookIds), anchorDate ->
        val booksById = allBooks.associateBy { it.id }
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        calculateReadingStatistics(
            sessions = sessions,
            booksById = booksById,
            progressMap = progressMap,
            nowMillis = now,
            zone = zone,
            anchorDate = anchorDate,
            categories = categories,
            categoryBookIds = categoryBookIds,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_STOP_TIMEOUT_MS),
            initialValue = ReadingStatisticsSummary(),
        )

    private var timelineWarmupJob: Job? = null
    private var statsWarmupJob: Job? = null

    fun warmupTimeline() {
        if (timelineWarmupJob?.isActive == true) return
        timelineWarmupJob = viewModelScope.launch {
            withTimeoutOrNull(WARMUP_TIMEOUT_MS) {
                uiState.drop(1).first()
            }
        }
    }

    fun warmupStatsSummary() {
        if (statsWarmupJob?.isActive == true) return
        statsWarmupJob = viewModelScope.launch {
            withTimeoutOrNull(WARMUP_TIMEOUT_MS) {
                statsSummary.drop(1).first()
            }
        }
    }

    fun setStatsAnchorDate(date: LocalDate) {
        val today = LocalDate.now()
        _statsAnchorDate.value = date.coerceAtMost(today)
    }

    fun stepStatsPeriod(period: StatsPeriod, delta: Int) {
        val today = LocalDate.now()
        _statsAnchorDate.update { current ->
            stepStatsAnchorDate(
                anchorDate = current,
                period = period,
                delta = delta,
                today = today,
            )
        }
    }

    fun resetStatsAnchorToToday() {
        _statsAnchorDate.value = LocalDate.now()
    }

    fun purgeBook(bookId: Long) {
        viewModelScope.launch {
            bookRepository.purgeBook(bookId)
        }
    }

    private companion object {
        const val SUBSCRIPTION_STOP_TIMEOUT_MS = 5_000L
        const val WARMUP_TIMEOUT_MS = 4_000L
    }
}
