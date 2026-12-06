package com.dollchestra.aperire.ui.library

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.remote.transfer.CloudScannedBook
import com.dollchestra.aperire.data.remote.GoogleAuthResolutionRequiredException
import com.dollchestra.aperire.data.repository.ExistingBookFingerprints
import com.dollchestra.aperire.data.repository.ImportBookRequest
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.BookshelfIndexLocale
import com.dollchestra.aperire.domain.library.BookshelfTextBucketResolver
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.CloudDownloadRequest
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.CloudTransferDirection
import com.dollchestra.aperire.domain.library.CloudTransferSnapshot
import com.dollchestra.aperire.domain.library.CloudTransferStatus
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import com.dollchestra.aperire.domain.library.ImportSourceFilter
import com.dollchestra.aperire.domain.library.bookshelfTextComparator
import com.dollchestra.aperire.domain.library.resolveBookshelfIndexLocale
import com.dollchestra.aperire.domain.system.CloudServiceType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val IMPORT_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

internal fun formatImportDate(epochMillis: Long): String? {
    if (epochMillis <= 0L) return null
    return Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .format(IMPORT_DATE_FORMATTER)
}

@Immutable
data class ImportCandidateBook(
    val uriString: String,
    val name: String,
    val size: Long,
    val isAlreadyInBookshelf: Boolean = false,
    val lastModified: Long = 0L,
    val sourceType: ImportSourceFilter = ImportSourceFilter.Local,
    val cloudSource: CloudImportSource? = null,
    val transferStatus: CloudTransferStatus? = null,
    val transferProgress: Float? = null,
    val displayTitle: String = name.substringBeforeLast('.', name),
    val extension: String = name.substringAfterLast('.', "").uppercase(Locale.US),
    val formattedSize: String = size.formatFileSize(),
    val formattedDate: String? = formatImportDate(lastModified)
) {
    val isInActiveTransfer: Boolean
        get() = transferStatus?.isUnfinished == true

    val isSelectable: Boolean
        get() = !isAlreadyInBookshelf && !isInActiveTransfer
}

@Immutable
data class ImportCandidateGroup(
    val directoryName: String,
    val books: List<ImportCandidateBook>,
    val serviceType: CloudServiceType? = null,
    val selectableUris: Set<String> = books.asSequence()
        .filter { it.isSelectable }
        .map { it.uriString }
        .toSet()
)

@Immutable
sealed interface ImportListLayout {
    val isEmpty: Boolean

    @Immutable
    data class Grouped(
        val manualBooks: List<ImportCandidateBook> = emptyList(),
        val standaloneBooks: List<ImportCandidateBook> = emptyList(),
        val groups: List<ImportCandidateGroup> = emptyList(),
        val manualSelectableUris: Set<String> = manualBooks.asSequence()
            .filter { it.isSelectable }
            .map { it.uriString }
            .toSet(),
        val standaloneSelectableUris: Set<String> = standaloneBooks.asSequence()
            .filter { it.isSelectable }
            .map { it.uriString }
            .toSet()
    ) : ImportListLayout {
        override val isEmpty: Boolean
            get() = manualBooks.isEmpty() && standaloneBooks.isEmpty() && groups.isEmpty()
    }

    @Immutable
    data class Flat(
        val books: List<ImportCandidateBook> = emptyList()
    ) : ImportListLayout {
        override val isEmpty: Boolean
            get() = books.isEmpty()
    }
}

@Immutable
sealed interface ImportWorkspaceStage {
    @Immutable
    data class Scanning(val scannedCount: Int = 0) : ImportWorkspaceStage

    @Immutable
    data class Importing(val processedCount: Int = 0, val totalCount: Int = 0) : ImportWorkspaceStage

    @Immutable
    data object NoDirectories : ImportWorkspaceStage

    @Immutable
    data object Empty : ImportWorkspaceStage

    @Immutable
    data class Ready(val layout: ImportListLayout) : ImportWorkspaceStage
}

@Immutable
data class BookImportUiState(
    val stage: ImportWorkspaceStage = ImportWorkspaceStage.Scanning(),
    val selectedUris: Set<String> = emptySet(),
    val selectedCategoryIds: Set<Long> = emptySet(),
    val allCategories: List<Category> = emptyList(),
    val mgmtSettings: BookManagementSettings = BookManagementSettings.DEFAULT,
    val selectedSourceFilter: ImportSourceFilter = ImportSourceFilter.All,
    val visibleSelectableUris: Set<String> = emptySet(),
    val isCloudScanning: Boolean = false,
    val cloudScanErrors: Map<CloudServiceType, String> = emptyMap(),
    val pendingDriveAuthIntent: PendingIntent? = null,
    val isWebDavConfigured: Boolean = false,
    val isS3Configured: Boolean = false,
    val isGoogleDriveConfigured: Boolean = false,
    val isOneDriveConfigured: Boolean = false,
) {
    val isBusy: Boolean
        get() = stage is ImportWorkspaceStage.Scanning || stage is ImportWorkspaceStage.Importing
    val hasAnyCandidates: Boolean
        get() = (stage as? ImportWorkspaceStage.Ready)?.let { !it.layout.isEmpty } ?: false
    val isAllVisibleSelected: Boolean
        get() = visibleSelectableUris.isNotEmpty() && visibleSelectableUris.all { it in selectedUris }
}

internal sealed interface DirectoryScanInternalStage {
    data class Scanning(val count: Int) : DirectoryScanInternalStage
    data object NoDirectories : DirectoryScanInternalStage
    data object Empty : DirectoryScanInternalStage
    data class Ready(
        val standaloneBooks: List<ImportCandidateBook>,
        val groups: List<ImportCandidateGroup>
    ) : DirectoryScanInternalStage
}

internal data class ScanConfig(
    val scanDirectories: List<String>,
    val excludedDirectories: List<String>,
    val supportedExtensions: Set<String>,
    val minFileSizeKb: Int,
    val cloudScanDirectories: List<CloudScanDirectory> = emptyList()
)

private data class ImportDisplayOptions(
    val groupByDirectory: Boolean,
    val sortBy: ImportSortBy,
    val sortOrder: ImportSortOrder,
    val hideImportedBooks: Boolean,
    val sourceFilter: ImportSourceFilter,
    val indexLocale: BookshelfIndexLocale,
)

internal fun ImportCandidateBook.sortTitleText(): String = displayTitle.ifBlank { name }

internal fun ImportCandidateBook.matchesSourceFilter(filter: ImportSourceFilter): Boolean = when (filter) {
    ImportSourceFilter.All -> true
    else -> sourceType == filter
}

internal fun buildImportCandidateComparator(
    sortBy: ImportSortBy,
    sortOrder: ImportSortOrder,
    indexLocale: BookshelfIndexLocale = resolveBookshelfIndexLocale(),
    bucketResolver: BookshelfTextBucketResolver = androidBookshelfTextBucketResolver(indexLocale),
): Comparator<ImportCandidateBook> {
    val textComparator = bookshelfTextComparator(indexLocale, bucketResolver)
    val descending = sortOrder == ImportSortOrder.Descending
    val directed = Comparator<ImportCandidateBook> { a, b ->
        val primary = when (sortBy) {
            ImportSortBy.Name -> {
                val cmp = textComparator.compare(a.sortTitleText(), b.sortTitleText())
                if (descending) -cmp else cmp
            }
            ImportSortBy.Date -> {
                val aHasDate = a.lastModified > 0L
                val bHasDate = b.lastModified > 0L
                when {
                    !aHasDate && !bHasDate -> 0
                    !aHasDate -> 1
                    !bHasDate -> -1
                    else -> {
                        val cmp = a.lastModified.compareTo(b.lastModified)
                        if (descending) -cmp else cmp
                    }
                }
            }
            ImportSortBy.Size -> {
                val cmp = a.size.compareTo(b.size)
                if (descending) -cmp else cmp
            }
        }
        if (primary != 0) return@Comparator primary
        val titleTie = textComparator.compare(a.sortTitleText(), b.sortTitleText())
        if (titleTie != 0) return@Comparator titleTie
        String.CASE_INSENSITIVE_ORDER.compare(a.name, b.name)
    }
    return compareBy<ImportCandidateBook> { it.isAlreadyInBookshelf }
        .thenBy { it.isInActiveTransfer }
        .then(directed)
}

internal fun importGroupStatusTier(books: List<ImportCandidateBook>): Int = when {
    books.any { it.isSelectable } -> 0
    books.any { it.isInActiveTransfer } -> 1
    else -> 2
}

internal fun isImportGroupAllImported(books: List<ImportCandidateBook>): Boolean =
    books.isNotEmpty() && books.all { it.isAlreadyInBookshelf }

private fun groupRelevantBooks(group: ImportCandidateGroup): List<ImportCandidateBook> {
    val unimported = group.books.filter { !it.isAlreadyInBookshelf }
    return unimported.ifEmpty { group.books }
}

private fun groupSortDate(group: ImportCandidateGroup, descending: Boolean): Long {
    var best = 0L
    for (book in groupRelevantBooks(group)) {
        val ts = book.lastModified
        if (ts <= 0L) continue
        best = when {
            best == 0L -> ts
            descending -> maxOf(best, ts)
            else -> minOf(best, ts)
        }
    }
    return best
}

private fun groupSortSize(group: ImportCandidateGroup): Long {
    var total = 0L
    for (book in groupRelevantBooks(group)) total += book.size
    return total
}

private fun compareDirectedOptionalDate(aDate: Long, bDate: Long, descending: Boolean): Int = when {
    aDate <= 0L && bDate <= 0L -> 0
    aDate <= 0L -> 1
    bDate <= 0L -> -1
    else -> {
        val cmp = aDate.compareTo(bDate)
        if (descending) -cmp else cmp
    }
}

internal fun buildImportGroupComparator(
    sortBy: ImportSortBy,
    sortOrder: ImportSortOrder,
    indexLocale: BookshelfIndexLocale = resolveBookshelfIndexLocale(),
    bucketResolver: BookshelfTextBucketResolver = androidBookshelfTextBucketResolver(indexLocale),
): Comparator<ImportCandidateGroup> {
    val textComparator = bookshelfTextComparator(indexLocale, bucketResolver)
    val descending = sortOrder == ImportSortOrder.Descending

    return Comparator { a, b ->
        val tierCmp = importGroupStatusTier(a.books).compareTo(importGroupStatusTier(b.books))
        if (tierCmp != 0) return@Comparator tierCmp

        val primary = when (sortBy) {
            ImportSortBy.Name -> {
                val cmp = textComparator.compare(a.directoryName, b.directoryName)
                if (descending) -cmp else cmp
            }
            ImportSortBy.Date -> compareDirectedOptionalDate(
                aDate = groupSortDate(a, descending),
                bDate = groupSortDate(b, descending),
                descending = descending,
            )
            ImportSortBy.Size -> {
                val cmp = groupSortSize(a).compareTo(groupSortSize(b))
                if (descending) -cmp else cmp
            }
        }
        if (primary != 0) return@Comparator primary

        val dirTie = textComparator.compare(a.directoryName, b.directoryName)
        if (dirTie != 0) return@Comparator dirTie
        (a.serviceType?.ordinal ?: -1).compareTo(b.serviceType?.ordinal ?: -1)
    }
}

private data class CloudStatusMeta(
    val isCloudScanning: Boolean,
    val cloudScanErrors: Map<CloudServiceType, String>,
    val pendingDriveAuthIntent: PendingIntent?,
    val isWebDavConfigured: Boolean,
    val isS3Configured: Boolean,
    val isGoogleDriveConfigured: Boolean,
    val isOneDriveConfigured: Boolean,
)

private data class ConfiguredCloudServices(
    val isWebDavConfigured: Boolean,
    val isS3Configured: Boolean,
    val isGoogleDriveConfigured: Boolean,
    val isOneDriveConfigured: Boolean,
)

internal data class ResolvedStageWithVisible(
    val stage: ImportWorkspaceStage,
    val visibleSelectableUris: Set<String>,
    val sourceFilter: ImportSourceFilter,
)

internal fun resolveScopedSelectedUris(
    selectedUris: Set<String>,
    visibleSelectableUris: Set<String>,
): Set<String> = if (selectedUris.isEmpty() || visibleSelectableUris.isEmpty()) {
    emptySet()
} else {
    selectedUris intersect visibleSelectableUris
}

private data class CandidateLayoutInput(
    val manualBooks: List<ImportCandidateBook>,
    val directoryStage: DirectoryScanInternalStage
)

internal data class SelectionWorkspaceSnapshot(
    val manualBooks: List<ImportCandidateBook> = emptyList(),
    val directoryStage: DirectoryScanInternalStage = DirectoryScanInternalStage.Scanning(0),
    val selectedUris: Set<String> = emptySet()
)

private fun extractDirBooks(dirStage: DirectoryScanInternalStage): List<ImportCandidateBook> {
    return (dirStage as? DirectoryScanInternalStage.Ready)?.let { ready ->
        ready.standaloneBooks + ready.groups.flatMap { it.books }
    }.orEmpty()
}

internal data class CloudTransferOverlay(
    val status: CloudTransferStatus,
    val progress: Float?,
)

internal fun buildCloudTransferOverlayMap(snapshot: CloudTransferSnapshot): Map<String, CloudTransferOverlay> {
    if (snapshot.tasks.isEmpty()) return emptyMap()
    val result = HashMap<String, CloudTransferOverlay>(snapshot.tasks.size)
    // 优先级：进行中/暂停 > 已完成 > 失败 > 已取消（同一 URI 存在多条记录时优先反映当前活跃或已入库状态）
    fun priority(status: CloudTransferStatus): Int = when {
        status.isUnfinished -> 4
        status == CloudTransferStatus.Completed -> 3
        status == CloudTransferStatus.Failed -> 2
        else -> 1
    }
    for (task in snapshot.tasks) {
        if (task.direction != CloudTransferDirection.Download) continue
        val uri = task.source?.canonicalUri ?: continue
        val existing = result[uri]
        if (existing == null || priority(task.status) > priority(existing.status)) {
            result[uri] = CloudTransferOverlay(
                status = task.status,
                progress = task.progress
            )
        }
    }
    return result
}

private fun ImportCandidateBook.applyOverlay(overlays: Map<String, CloudTransferOverlay>): ImportCandidateBook {
    if (cloudSource == null) return this
    val overlay = overlays[uriString]
    if (overlay == null) {
        return if (transferStatus == null && transferProgress == null) this
        else copy(transferStatus = null, transferProgress = null)
    }
    return if (overlay.status == CloudTransferStatus.Completed) {
        if (isAlreadyInBookshelf && transferStatus == CloudTransferStatus.Completed && transferProgress == 1f) {
            this
        } else {
            copy(
                isAlreadyInBookshelf = true,
                transferStatus = CloudTransferStatus.Completed,
                transferProgress = 1f
            )
        }
    } else {
        if (transferStatus == overlay.status && transferProgress == overlay.progress) {
            this
        } else {
            copy(
                transferStatus = overlay.status,
                transferProgress = overlay.progress
            )
        }
    }
}

private fun applyOverlaysToList(
    books: List<ImportCandidateBook>,
    overlays: Map<String, CloudTransferOverlay>
): List<ImportCandidateBook> {
    var changed = false
    val mapped = ArrayList<ImportCandidateBook>(books.size)
    for (book in books) {
        val next = book.applyOverlay(overlays)
        if (next !== book) changed = true
        mapped.add(next)
    }
    return if (changed) mapped else books
}

private fun DirectoryScanInternalStage.applyOverlays(
    overlays: Map<String, CloudTransferOverlay>
): DirectoryScanInternalStage = when (this) {
    is DirectoryScanInternalStage.Ready -> {
        val nextStandalone = applyOverlaysToList(standaloneBooks, overlays)
        var groupsChanged = false
        val nextGroups = ArrayList<ImportCandidateGroup>(groups.size)
        for (group in groups) {
            val nextBooks = applyOverlaysToList(group.books, overlays)
            if (nextBooks !== group.books) {
                groupsChanged = true
                nextGroups.add(
                    ImportCandidateGroup(
                        directoryName = group.directoryName,
                        books = nextBooks,
                        serviceType = group.serviceType
                    )
                )
            } else {
                nextGroups.add(group)
            }
        }
        if (nextStandalone === standaloneBooks && !groupsChanged) {
            this
        } else {
            DirectoryScanInternalStage.Ready(
                standaloneBooks = nextStandalone,
                groups = nextGroups
            )
        }
    }
    else -> this
}

internal fun computeAllSelectable(
    manualBooks: List<ImportCandidateBook>,
    dirStage: DirectoryScanInternalStage
): List<ImportCandidateBook> {
    return (manualBooks + extractDirBooks(dirStage))
        .filter { it.isSelectable }
        .distinctBy { it.uriString }
}

internal suspend fun collectGatedScans(
    scanConfigFlow: Flow<ScanConfig>,
    refreshTrigger: Flow<Long>,
    canScanFlow: Flow<Boolean>,
    onScan: suspend (ScanConfig) -> Unit
) {
    combine(
        scanConfigFlow.distinctUntilChanged(),
        refreshTrigger,
        canScanFlow.distinctUntilChanged()
    ) { config, _, canScan ->
        config to canScan
    }.collectLatest { (config, canScan) ->
        if (!canScan) return@collectLatest
        onScan(config)
    }
}

/**
 * Single synchronization boundary for candidate lists and user selection across IO picks and directory scans.
 */
internal class BookImportSelectionCoordinator {
    private val lock = Any()
    private var manualBooks: List<ImportCandidateBook> = emptyList()
    private var directoryStage: DirectoryScanInternalStage = DirectoryScanInternalStage.Scanning(0)
    // Retained separately from directoryStage so an in-flight refresh (`Scanning`) does not drop prior selections.
    private var resolvedDirBooks: List<ImportCandidateBook> = emptyList()
    private var transferOverlays: Map<String, CloudTransferOverlay> = emptyMap()
    private var previousSelectableUris: Set<String> = emptySet()
    private var selectedUris: Set<String> = emptySet()
    private var cachedSelectableBooks: List<ImportCandidateBook> = emptyList()
    private var cachedSelectableUriSet: Set<String> = emptySet()

    private val _snapshot = MutableStateFlow(SelectionWorkspaceSnapshot())
    val snapshot: StateFlow<SelectionWorkspaceSnapshot> = _snapshot.asStateFlow()

    fun appendManualBooks(candidates: List<ImportCandidateBook>) {
        if (candidates.isEmpty()) return
        synchronized(lock) {
            val existingUris = manualBooks.mapTo(HashSet(manualBooks.size)) { it.uriString }
            val newCandidates = candidates
                .distinctBy { it.uriString }
                .filter { it.uriString !in existingUris }
            if (newCandidates.isEmpty()) return
            manualBooks = newCandidates + manualBooks
            reconcileSelectionLocked()
            refreshSelectableCacheLocked()
            publishLocked()
        }
    }

    fun markScanningStarted() {
        synchronized(lock) {
            directoryStage = DirectoryScanInternalStage.Scanning(0)
            refreshSelectableCacheLocked()
            publishLocked()
        }
    }

    fun updateScanningProgress(count: Int) {
        synchronized(lock) {
            val current = directoryStage
            if (current is DirectoryScanInternalStage.Scanning && current.count != count) {
                directoryStage = current.copy(count = count)
                publishLocked()
            }
        }
    }

    fun applyDirectoryScanResult(stage: DirectoryScanInternalStage) {
        synchronized(lock) {
            val overlaid = stage.applyOverlays(transferOverlays)
            directoryStage = overlaid
            resolvedDirBooks = extractDirBooks(overlaid)
            reconcileSelectionLocked()
            refreshSelectableCacheLocked()
            publishLocked()
        }
    }

    fun applyTransferOverlays(overlays: Map<String, CloudTransferOverlay>) {
        synchronized(lock) {
            if (overlays == transferOverlays) return
            transferOverlays = overlays
            val updatedStage = directoryStage.applyOverlays(overlays)
            val updatedResolved = applyOverlaysToList(resolvedDirBooks, overlays)
            if (updatedStage === directoryStage && updatedResolved === resolvedDirBooks) return
            directoryStage = updatedStage
            resolvedDirBooks = updatedResolved
            val validSelectableUris = collectSelectableUrisLocked()
            // 队列状态变化时仅剔除进入下载/已入库而不再可选的条目，不主动替用户重勾失败或取消项
            selectedUris = selectedUris intersect validSelectableUris
            previousSelectableUris = validSelectableUris
            refreshSelectableCacheLocked()
            publishLocked()
        }
    }

    fun selectAll() {
        synchronized(lock) {
            if (selectedUris == cachedSelectableUriSet) return
            selectedUris = cachedSelectableUriSet
            publishLocked()
        }
    }

    fun invertSelection() {
        synchronized(lock) {
            selectedUris = cachedSelectableUriSet - selectedUris
            publishLocked()
        }
    }

    fun clearSelection() {
        synchronized(lock) {
            if (selectedUris.isEmpty()) return
            selectedUris = emptySet()
            publishLocked()
        }
    }

    fun toggleSelectAllForVisible(visibleSelectableUris: Set<String>) {
        synchronized(lock) {
            val validVisible = visibleSelectableUris intersect cachedSelectableUriSet
            if (validVisible.isEmpty()) return
            val allVisibleSelected = validVisible.all { it in selectedUris }
            val next = if (allVisibleSelected) {
                selectedUris - validVisible
            } else {
                selectedUris + validVisible
            }
            if (next == selectedUris) return
            selectedUris = next
            publishLocked()
        }
    }

    fun toggleBook(uriString: String, checked: Boolean) {
        synchronized(lock) {
            val next = if (checked && uriString in cachedSelectableUriSet) {
                selectedUris + uriString
            } else {
                selectedUris - uriString
            }
            if (next == selectedUris) return
            selectedUris = next
            publishLocked()
        }
    }

    fun toggleGroup(uris: Set<String>, selectAll: Boolean) {
        synchronized(lock) {
            val next = if (selectAll) {
                selectedUris + (uris intersect cachedSelectableUriSet)
            } else {
                selectedUris - uris
            }
            if (next == selectedUris) return
            selectedUris = next
            publishLocked()
        }
    }

    fun snapshotSelectedBooks(
        sourceFilter: ImportSourceFilter = ImportSourceFilter.All
    ): List<ImportCandidateBook> = synchronized(lock) {
        cachedSelectableBooks.filter { book ->
            book.uriString in selectedUris && book.matchesSourceFilter(sourceFilter)
        }
    }

    private fun collectSelectableUrisLocked(): Set<String> = (manualBooks + resolvedDirBooks)
        .asSequence()
        .filter { it.isSelectable }
        .map { it.uriString }
        .toSet()

    private fun reconcileSelectionLocked() {
        val newSelectableUris = collectSelectableUrisLocked()
        val addedUris = newSelectableUris - previousSelectableUris
        selectedUris = (selectedUris intersect newSelectableUris) + addedUris
        previousSelectableUris = newSelectableUris
    }

    private fun refreshSelectableCacheLocked() {
        cachedSelectableBooks = computeAllSelectable(manualBooks, directoryStage)
        cachedSelectableUriSet = cachedSelectableBooks.mapTo(HashSet(cachedSelectableBooks.size)) { it.uriString }
    }

    private fun publishLocked() {
        _snapshot.value = SelectionWorkspaceSnapshot(
            manualBooks = manualBooks,
            directoryStage = directoryStage,
            selectedUris = selectedUris
        )
    }
}

data class PickedFileInfo(
    val uri: Uri,
    val name: String,
    val size: Long,
    val lastModified: Long = 0L
)

private val FILE_INFO_PROJECTION = arrayOf(
    OpenableColumns.DISPLAY_NAME,
    OpenableColumns.SIZE,
    DocumentsContract.Document.COLUMN_LAST_MODIFIED
)

internal fun getFileInfoFromUri(context: Context, uri: Uri): PickedFileInfo {
    var name = context.getString(R.string.bookshelf_unknown_book)
    var size = 0L
    var lastModified = 0L
    context.contentResolver.query(uri, FILE_INFO_PROJECTION, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex != -1) {
                name = cursor.getString(nameIndex) ?: name
            }
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) {
                size = cursor.getLong(sizeIndex)
            }
            val modifiedIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            if (modifiedIndex != -1 && !cursor.isNull(modifiedIndex)) {
                lastModified = cursor.getLong(modifiedIndex)
            }
        }
    }
    return PickedFileInfo(uri, name, size, lastModified)
}

class BookImportViewModel(application: Application) : AndroidViewModel(application) {

    private val bookRepository = AppDataRegistry.bookRepository(application)
    private val bookLibraryService = AppDataRegistry.bookLibraryService(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val bookManagementStore = AppDataRegistry.bookManagementSettingsStore(application)
    private val webDavConfigStore = AppDataRegistry.webDavConfigStore(application)
    private val s3ConfigStore = AppDataRegistry.s3ConfigStore(application)
    private val googleAccountStore = AppDataRegistry.googleAccountStore(application)
    private val oneDriveAccountStore = AppDataRegistry.oneDriveAccountStore(application)
    private val cloudDirectoryScanner = AppDataRegistry.cloudDirectoryScanner(application)
    private val cloudTransferManager = AppDataRegistry.cloudTransferManager(application)

    val bookshelfBooks: StateFlow<List<Book>> = bookRepository.getAllBooks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val selectionCoordinator = BookImportSelectionCoordinator()
    private val _importingStage = MutableStateFlow<ImportWorkspaceStage.Importing?>(null)
    private val _selectedCategoryIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _selectedSourceFilter = MutableStateFlow(ImportSourceFilter.All)
    private val _indexLocale = MutableStateFlow(resolveBookshelfIndexLocale())
    private val _isCloudScanning = MutableStateFlow(false)
    private val _cloudScanErrors = MutableStateFlow<Map<CloudServiceType, String>>(emptyMap())
    private val _pendingDriveAuthIntent = MutableStateFlow<PendingIntent?>(null)
    private val _refreshTrigger = MutableStateFlow(0L)
    private val forceCloudRefreshPending = AtomicBoolean(false)

    init {
        selectionCoordinator.applyTransferOverlays(
            buildCloudTransferOverlayMap(cloudTransferManager.snapshot.value)
        )

        viewModelScope.launch {
            cloudTransferManager.snapshot
                .map(::buildCloudTransferOverlayMap)
                .distinctUntilChanged()
                .collect { overlays ->
                    selectionCoordinator.applyTransferOverlays(overlays)
                }
        }

        viewModelScope.launch {
            val activeCategoryId = categoryRepository.getSelectedCategoryId()
            if (activeCategoryId != null) {
                _selectedCategoryIds.update { current ->
                    if (current.isEmpty()) setOf(activeCategoryId) else current
                }
            }
        }

        viewModelScope.launch {
            collectGatedScans(
                scanConfigFlow = bookManagementStore.settingsState.map { settings ->
                    ScanConfig(
                        scanDirectories = settings.scanDirectories,
                        excludedDirectories = settings.excludedDirectories,
                        supportedExtensions = settings.supportedExtensions,
                        minFileSizeKb = settings.minFileSizeKb,
                        cloudScanDirectories = settings.cloudScanDirectories
                    )
                },
                refreshTrigger = _refreshTrigger,
                canScanFlow = _importingStage.map { it == null },
                onScan = { config ->
                    val forceCloudRefresh = forceCloudRefreshPending.getAndSet(false)
                    performScan(config, forceCloudRefresh = forceCloudRefresh)
                }
            )
        }
    }

    private val resolvedWorkspaceStage: Flow<ResolvedStageWithVisible> = combine(
        selectionCoordinator.snapshot
            .map { CandidateLayoutInput(it.manualBooks, it.directoryStage) }
            .distinctUntilChanged(),
        combine(
            bookManagementStore.settingsState,
            _selectedSourceFilter,
            _indexLocale,
        ) { settings, sourceFilter, indexLocale ->
            ImportDisplayOptions(
                groupByDirectory = settings.importGroupByDirectory,
                sortBy = settings.importSortBy,
                sortOrder = settings.importSortOrder,
                hideImportedBooks = settings.hideImportedBooks,
                sourceFilter = sourceFilter,
                indexLocale = indexLocale,
            )
        }.distinctUntilChanged()
    ) { input, options ->
        buildWorkspaceStage(input, options)
    }.flowOn(Dispatchers.Default).distinctUntilChanged()

    private val selectedUrisFlow: Flow<Set<String>> = selectionCoordinator.snapshot
        .map { it.selectedUris }
        .distinctUntilChanged()

    private val configuredCloudServicesFlow: Flow<ConfiguredCloudServices> = combine(
        webDavConfigStore.configFlow.map { it.isValid }.distinctUntilChanged(),
        s3ConfigStore.configFlow.map { it.isValid }.distinctUntilChanged(),
        googleAccountStore.profileFlow.map { it.isConfigured }.distinctUntilChanged(),
        oneDriveAccountStore.profileFlow.map { it.isConfigured }.distinctUntilChanged(),
    ) { webDav, s3, google, oneDrive ->
        ConfiguredCloudServices(
            isWebDavConfigured = webDav,
            isS3Configured = s3,
            isGoogleDriveConfigured = google,
            isOneDriveConfigured = oneDrive,
        )
    }.distinctUntilChanged()

    private val cloudStatusMetaFlow: Flow<CloudStatusMeta> = combine(
        _isCloudScanning,
        _cloudScanErrors,
        _pendingDriveAuthIntent,
        configuredCloudServicesFlow,
    ) { isCloudScanning, errors, pendingAuth, configured ->
        CloudStatusMeta(
            isCloudScanning = isCloudScanning,
            cloudScanErrors = errors,
            pendingDriveAuthIntent = pendingAuth,
            isWebDavConfigured = configured.isWebDavConfigured,
            isS3Configured = configured.isS3Configured,
            isGoogleDriveConfigured = configured.isGoogleDriveConfigured,
            isOneDriveConfigured = configured.isOneDriveConfigured,
        )
    }.distinctUntilChanged()

    private val workspaceCoreFlow = combine(
        resolvedWorkspaceStage,
        selectedUrisFlow,
        _importingStage,
        bookManagementStore.settingsState,
    ) { resolved, selectedUris, importingStage, settings ->
        BookImportUiState(
            stage = importingStage ?: resolved.stage,
            selectedUris = resolveScopedSelectedUris(selectedUris, resolved.visibleSelectableUris),
            mgmtSettings = settings,
            selectedSourceFilter = resolved.sourceFilter,
            visibleSelectableUris = resolved.visibleSelectableUris,
        )
    }

    val uiState: StateFlow<BookImportUiState> = combine(
        workspaceCoreFlow,
        categoryRepository.getAllCategories(),
        _selectedCategoryIds,
        cloudStatusMetaFlow
    ) { core, categories, selectedCategoryIds, cloudMeta ->
        core.copy(
            selectedCategoryIds = selectedCategoryIds,
            allCategories = categories,
            isCloudScanning = cloudMeta.isCloudScanning,
            cloudScanErrors = cloudMeta.cloudScanErrors,
            pendingDriveAuthIntent = cloudMeta.pendingDriveAuthIntent,
            isWebDavConfigured = cloudMeta.isWebDavConfigured,
            isS3Configured = cloudMeta.isS3Configured,
            isGoogleDriveConfigured = cloudMeta.isGoogleDriveConfigured,
            isOneDriveConfigured = cloudMeta.isOneDriveConfigured,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookImportUiState()
    )

    private fun buildWorkspaceStage(
        input: CandidateLayoutInput,
        options: ImportDisplayOptions
    ): ResolvedStageWithVisible {
        return when (val dirStage = input.directoryStage) {
            is DirectoryScanInternalStage.Scanning -> ResolvedStageWithVisible(
                stage = ImportWorkspaceStage.Scanning(dirStage.count),
                visibleSelectableUris = emptySet(),
                sourceFilter = options.sourceFilter,
            )
            else -> {
                val bucketResolver = androidBookshelfTextBucketResolver(options.indexLocale)
                val bookComparator = buildImportCandidateComparator(
                    sortBy = options.sortBy,
                    sortOrder = options.sortOrder,
                    indexLocale = options.indexLocale,
                    bucketResolver = bucketResolver,
                )
                val groupComparator = buildImportGroupComparator(
                    sortBy = options.sortBy,
                    sortOrder = options.sortOrder,
                    indexLocale = options.indexLocale,
                    bucketResolver = bucketResolver,
                )

                fun filterAndSort(books: List<ImportCandidateBook>): List<ImportCandidateBook> {
                    val filtered = books.filter { book ->
                        book.matchesSourceFilter(options.sourceFilter) &&
                            (!options.hideImportedBooks || !book.isAlreadyInBookshelf)
                    }
                    return filtered.sortedWith(bookComparator)
                }

                val displayManual = filterAndSort(input.manualBooks)
                val readyStage = dirStage as? DirectoryScanInternalStage.Ready
                val displayStandalone = readyStage?.standaloneBooks?.let { filterAndSort(it) }.orEmpty()
                val displayGroups = readyStage?.groups?.mapNotNull { group ->
                    val sorted = filterAndSort(group.books)
                    if (sorted.isNotEmpty()) {
                        ImportCandidateGroup(
                            directoryName = group.directoryName,
                            books = sorted,
                            serviceType = group.serviceType
                        )
                    } else {
                        null
                    }
                }?.sortedWith(groupComparator).orEmpty()

                val layout = if (options.groupByDirectory) {
                    ImportListLayout.Grouped(
                        manualBooks = displayManual,
                        standaloneBooks = displayStandalone,
                        groups = displayGroups
                    )
                } else {
                    val allRaw = input.manualBooks +
                        (readyStage?.let { it.standaloneBooks + it.groups.flatMap { g -> g.books } }.orEmpty())
                    ImportListLayout.Flat(books = filterAndSort(allRaw))
                }

                val visibleSelectableUris = when (layout) {
                    is ImportListLayout.Grouped -> buildSet {
                        addAll(layout.manualSelectableUris)
                        addAll(layout.standaloneSelectableUris)
                        layout.groups.forEach { addAll(it.selectableUris) }
                    }
                    is ImportListLayout.Flat -> layout.books.asSequence()
                        .filter { it.isSelectable }
                        .map { it.uriString }
                        .toSet()
                }

                val stage = when {
                    !layout.isEmpty -> ImportWorkspaceStage.Ready(layout)
                    dirStage is DirectoryScanInternalStage.NoDirectories && input.manualBooks.isEmpty() ->
                        ImportWorkspaceStage.NoDirectories
                    else -> ImportWorkspaceStage.Empty
                }
                ResolvedStageWithVisible(
                    stage = stage,
                    visibleSelectableUris = visibleSelectableUris,
                    sourceFilter = options.sourceFilter,
                )
            }
        }
    }

    fun onFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            uris.forEach { uri ->
                if (uri.scheme == "content") {
                    try {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (_: SecurityException) {}
                }
            }

            val supportedExtensions = bookManagementStore.settingsState.value
                .supportedExtensions.map { it.lowercase() }.toSet()

            val validFiles = uris.mapNotNull { uri ->
                val info = getFileInfoFromUri(context, uri)
                val ext = info.name.substringAfterLast('.', "").lowercase()
                if (ext in supportedExtensions) info else null
            }
            if (validFiles.isEmpty()) return@launch

            val existing = bookLibraryService.getExistingBookFingerprints()
            val candidateBooks = validFiles.map { item ->
                val isExisting = existing.matches(item.uri.toString(), item.name, item.size)
                ImportCandidateBook(
                    uriString = item.uri.toString(),
                    name = item.name,
                    size = item.size,
                    isAlreadyInBookshelf = isExisting,
                    lastModified = item.lastModified
                )
            }

            selectionCoordinator.appendManualBooks(candidateBooks)
        }
    }

    fun refreshScan() {
        forceCloudRefreshPending.set(true)
        _refreshTrigger.update { it + 1 }
    }

    private fun buildCloudGroups(
        books: List<CloudScannedBook>,
        existing: ExistingBookFingerprints,
    ): List<ImportCandidateGroup> {
        val cloudGroupBuckets = LinkedHashMap<Pair<CloudServiceType, String>, MutableList<ImportCandidateBook>>()
        for (book in books) {
            val canonicalUri = book.source.canonicalUri
            val sourceFilter = when (book.source.serviceType) {
                CloudServiceType.WebDAV -> ImportSourceFilter.WebDAV
                CloudServiceType.S3 -> ImportSourceFilter.S3
                CloudServiceType.GoogleDrive -> ImportSourceFilter.GoogleDrive
                CloudServiceType.OneDrive -> ImportSourceFilter.OneDrive
            }
            val candidate = ImportCandidateBook(
                uriString = canonicalUri,
                name = book.name,
                size = book.size,
                isAlreadyInBookshelf = existing.matches(canonicalUri, book.name, book.size),
                lastModified = book.lastModifiedMillis,
                sourceType = sourceFilter,
                cloudSource = book.source
            )
            val groupKey = book.source.serviceType to book.directoryDisplayName
            cloudGroupBuckets.getOrPut(groupKey) { ArrayList() }.add(candidate)
        }
        return cloudGroupBuckets.map { (key, groupBooks) ->
            ImportCandidateGroup(
                directoryName = key.second,
                books = groupBooks,
                serviceType = key.first
            )
        }
    }

    private suspend fun publishDirectoryResultIfActive(
        standaloneBooks: List<ImportCandidateBook>,
        groups: List<ImportCandidateGroup>,
        noDirectoriesOnEmpty: Boolean = false
    ) {
        currentCoroutineContext().ensureActive()
        if (_importingStage.value != null) return
        val stage = when {
            standaloneBooks.isNotEmpty() || groups.isNotEmpty() -> DirectoryScanInternalStage.Ready(
                standaloneBooks = standaloneBooks,
                groups = groups
            )
            noDirectoriesOnEmpty -> DirectoryScanInternalStage.NoDirectories
            else -> DirectoryScanInternalStage.Empty
        }
        selectionCoordinator.applyDirectoryScanResult(stage)
    }

    private suspend fun performScan(
        config: ScanConfig,
        forceCloudRefresh: Boolean = false
    ) {
        currentCoroutineContext().ensureActive()
        if (_importingStage.value != null) return

        val hasLocalDirs = config.scanDirectories.isNotEmpty()
        val hasCloudDirs = config.cloudScanDirectories.isNotEmpty()

        _cloudScanErrors.value = emptyMap()
        _pendingDriveAuthIntent.value = null
        _isCloudScanning.value = false

        if (!hasLocalDirs && !hasCloudDirs) {
            selectionCoordinator.applyDirectoryScanResult(DirectoryScanInternalStage.NoDirectories)
            return
        }

        val cloudCacheLookup = if (hasCloudDirs) {
            cloudDirectoryScanner.readCachedScanState(
                directories = config.cloudScanDirectories,
                supportedExtensions = config.supportedExtensions,
                minFileSizeKb = config.minFileSizeKb
            )
        } else {
            null
        }
        val canShowInstantCloudCache = cloudCacheLookup != null && cloudCacheLookup.hasAnyCached

        if (!canShowInstantCloudCache) {
            selectionCoordinator.markScanningStarted()
        }

        val scanSettings = BookManagementSettings(
            scanDirectories = config.scanDirectories,
            excludedDirectories = config.excludedDirectories,
            supportedExtensions = config.supportedExtensions,
            minFileSizeKb = config.minFileSizeKb
        )

        var localStandaloneBooks: List<ImportCandidateBook> = emptyList()
        var localGroups: List<ImportCandidateGroup> = emptyList()
        var localHadRevokedPermission = false

        try {
            val scanJob = currentCoroutineContext()[Job]
            currentCoroutineContext().ensureActive()
            if (_importingStage.value != null) return

            val existing = bookLibraryService.getExistingBookFingerprints()
            currentCoroutineContext().ensureActive()
            if (_importingStage.value != null) return

            if (hasLocalDirs) {
                val scanned = try {
                    bookLibraryService.scanCandidateFiles(scanSettings) { count, _ ->
                        if (scanJob?.isActive == true && _importingStage.value == null && !canShowInstantCloudCache) {
                            selectionCoordinator.updateScanningProgress(count)
                        }
                    }
                } catch (_: SecurityException) {
                    localHadRevokedPermission = true
                    emptyList()
                } catch (_: StoragePermissionRevokedException) {
                    localHadRevokedPermission = true
                    emptyList()
                }

                currentCoroutineContext().ensureActive()
                if (_importingStage.value != null) return

                val standalone = ArrayList<ImportCandidateBook>()
                val groupBuckets = LinkedHashMap<String, MutableList<ImportCandidateBook>>()
                for (file in scanned) {
                    val uriString = file.uri.toString()
                    val candidate = ImportCandidateBook(
                        uriString = uriString,
                        name = file.name,
                        size = file.size,
                        isAlreadyInBookshelf = existing.matches(uriString, file.name, file.size),
                        lastModified = file.lastModified,
                        sourceType = ImportSourceFilter.Local
                    )
                    if (file.directoryName.isEmpty()) {
                        standalone.add(candidate)
                    } else {
                        groupBuckets.getOrPut(file.directoryName) { ArrayList() }.add(candidate)
                    }
                }
                localStandaloneBooks = standalone
                localGroups = groupBuckets.map { (dirName, books) ->
                    ImportCandidateGroup(directoryName = dirName, books = books)
                }

                if (!hasCloudDirs) {
                    publishDirectoryResultIfActive(
                        standaloneBooks = localStandaloneBooks,
                        groups = localGroups,
                        noDirectoriesOnEmpty = localHadRevokedPermission
                    )
                    return
                }
            }

            if (hasCloudDirs) {
                val cachedCloudGroups = cloudCacheLookup?.let {
                    if (it.hasAnyCached) buildCloudGroups(it.cachedBooks, existing) else emptyList()
                }.orEmpty()
                val immediateGroups = localGroups + cachedCloudGroups

                // Fresh 命中（5 分钟内且非手动刷新）：直接 0ms 复用缓存，不发网络请求
                if (!forceCloudRefresh && cloudCacheLookup != null && cloudCacheLookup.hasAllFresh) {
                    publishDirectoryResultIfActive(
                        standaloneBooks = localStandaloneBooks,
                        groups = immediateGroups
                    )
                    return
                }

                // SWR 或本地结果先行铺开，再后台刷新云端过期/新增目录
                if (localStandaloneBooks.isNotEmpty() || immediateGroups.isNotEmpty()) {
                    publishDirectoryResultIfActive(
                        standaloneBooks = localStandaloneBooks,
                        groups = immediateGroups
                    )
                }

                _isCloudScanning.value = true
                try {
                    val baseCount = localStandaloneBooks.size + immediateGroups.sumOf { it.books.size }
                    val streamPartialToUi = cachedCloudGroups.isEmpty()
                    val report = cloudDirectoryScanner.scanBoundDirectories(
                        directories = config.cloudScanDirectories,
                        supportedExtensions = config.supportedExtensions,
                        minFileSizeKb = config.minFileSizeKb,
                        forceRefresh = forceCloudRefresh,
                        onProgress = { cloudCount ->
                            if (scanJob?.isActive == true && _importingStage.value == null && baseCount == 0) {
                                selectionCoordinator.updateScanningProgress(cloudCount)
                            }
                        },
                        onPartialBooks = if (streamPartialToUi) {
                            { partialCloudBooks ->
                                if (scanJob?.isActive == true && _importingStage.value == null) {
                                    val partialGroups = localGroups + buildCloudGroups(partialCloudBooks, existing)
                                    if (localStandaloneBooks.isNotEmpty() || partialGroups.isNotEmpty()) {
                                        selectionCoordinator.applyDirectoryScanResult(
                                            DirectoryScanInternalStage.Ready(
                                                standaloneBooks = localStandaloneBooks,
                                                groups = partialGroups
                                            )
                                        )
                                    }
                                }
                            }
                        } else {
                            null
                        }
                    )

                    currentCoroutineContext().ensureActive()
                    if (_importingStage.value != null) return

                    val errorMessages = mutableMapOf<CloudServiceType, String>()
                    var driveResolution: PendingIntent? = null
                    for ((service, error) in report.errorsByService) {
                        if (service == CloudServiceType.GoogleDrive && error is GoogleAuthResolutionRequiredException) {
                            driveResolution = error.pendingIntent
                        } else {
                            errorMessages[service] = error.message ?: error.javaClass.simpleName
                        }
                    }
                    _pendingDriveAuthIntent.value = driveResolution
                    _cloudScanErrors.value = errorMessages

                    val freshCloudGroups = if (report.books.isNotEmpty()) {
                        buildCloudGroups(report.books, bookLibraryService.getExistingBookFingerprints())
                    } else {
                        emptyList()
                    }
                    publishDirectoryResultIfActive(
                        standaloneBooks = localStandaloneBooks,
                        groups = localGroups + freshCloudGroups
                    )
                } finally {
                    _isCloudScanning.value = false
                }
            }
        } catch (e: CancellationException) {
            _isCloudScanning.value = false
            throw e
        }
    }

    fun setSourceFilter(filter: ImportSourceFilter) {
        _selectedSourceFilter.value = filter
    }

    fun updateIndexLocale(indexLocale: BookshelfIndexLocale) {
        _indexLocale.value = indexLocale
    }

    fun toggleSelectAllVisible() {
        selectionCoordinator.toggleSelectAllForVisible(uiState.value.visibleSelectableUris)
    }

    fun toggleBook(uriString: String, checked: Boolean) {
        selectionCoordinator.toggleBook(uriString, checked)
    }

    fun toggleGroup(uris: Set<String>, selectAll: Boolean) {
        selectionCoordinator.toggleGroup(uris, selectAll)
    }

    fun toggleCategory(categoryId: Long) {
        _selectedCategoryIds.update { current ->
            if (categoryId in current) current - categoryId else current + categoryId
        }
    }

    fun createCategoryForImport(
        name: String,
        autoRule: CategoryAutoRule? = null,
        onCreated: ((Long) -> Unit)? = null
    ) {
        val sanitized = Category.sanitizeName(name)
        if (sanitized.isEmpty()) return
        viewModelScope.launch {
            val saved = categoryRepository.createCategory(
                name = sanitized,
                autoRule = autoRule
            )
            _selectedCategoryIds.update { it + saved.id }
            onCreated?.invoke(saved.id)
        }
    }

    fun executeConfirmedImport(onCompleted: () -> Unit) {
        if (_importingStage.value != null) return

        val selectedBooks = selectionCoordinator.snapshotSelectedBooks(_selectedSourceFilter.value)
        if (selectedBooks.isEmpty()) return

        val categoryIds = _selectedCategoryIds.value.toList()
        val (cloudBooks, localBooks) = selectedBooks.partition { it.cloudSource != null }

        if (cloudBooks.isNotEmpty()) {
            val cloudRequests = cloudBooks.mapNotNull { candidate ->
                val source = candidate.cloudSource ?: return@mapNotNull null
                CloudDownloadRequest(
                    fileName = candidate.name,
                    displayTitle = candidate.displayTitle,
                    source = source,
                    fileSize = candidate.size,
                    targetCategoryIds = categoryIds,
                )
            }
            cloudTransferManager.enqueueDownloads(cloudRequests)
        }

        if (localBooks.isEmpty()) {
            onCompleted()
            return
        }

        val requests = localBooks.map {
            ImportBookRequest(
                uri = it.uriString.toUri(),
                displayName = it.name,
                knownLastModified = it.lastModified
            )
        }

        val totalCount = requests.size
        val initialStage = ImportWorkspaceStage.Importing(processedCount = 0, totalCount = totalCount)
        if (!_importingStage.compareAndSet(null, initialStage)) return

        viewModelScope.launch {
            try {
                bookLibraryService.importBooksBatch(
                    requests = requests,
                    categoryIds = categoryIds,
                    isReference = true
                ) { processed, total ->
                    _importingStage.value = ImportWorkspaceStage.Importing(
                        processedCount = processed,
                        totalCount = total
                    )
                }
                // Keep terminal Importing(total, total) state latched while the screen pops out so exit motion
                // never triggers a rescan or flashes the candidate list back onto screen.
                _importingStage.value = ImportWorkspaceStage.Importing(
                    processedCount = totalCount,
                    totalCount = totalCount
                )
                onCompleted()
            } catch (ce: CancellationException) {
                _importingStage.value = null
                throw ce
            } catch (t: Throwable) {
                _importingStage.value = null
                throw t
            }
        }
    }

    fun updateImportGroupByDirectory(enabled: Boolean) {
        viewModelScope.launch {
            bookManagementStore.updateImportGroupByDirectory(enabled)
        }
    }

    fun updateImportSortBy(sortBy: ImportSortBy) {
        viewModelScope.launch {
            bookManagementStore.updateImportSortBy(sortBy)
        }
    }

    fun updateImportSortOrder(order: ImportSortOrder) {
        viewModelScope.launch {
            bookManagementStore.updateImportSortOrder(order)
        }
    }

    fun updateHideImportedBooks(enabled: Boolean) {
        viewModelScope.launch {
            bookManagementStore.updateHideImportedBooks(enabled)
        }
    }

    fun addScanDirectory(path: String) {
        viewModelScope.launch {
            bookManagementStore.addScanDirectory(path)
        }
    }

    fun removeScanDirectory(path: String) {
        viewModelScope.launch {
            bookManagementStore.removeScanDirectory(path)
        }
    }

    fun addCloudScanDirectory(directory: CloudScanDirectory) {
        viewModelScope.launch {
            bookManagementStore.addCloudScanDirectory(directory)
        }
    }

    fun removeCloudScanDirectory(directoryId: String) {
        viewModelScope.launch {
            bookManagementStore.removeCloudScanDirectory(directoryId)
        }
    }

    fun addExcludedDirectory(path: String) {
        viewModelScope.launch {
            bookManagementStore.addExcludedDirectory(path)
        }
    }

    fun removeExcludedDirectory(path: String) {
        viewModelScope.launch {
            bookManagementStore.removeExcludedDirectory(path)
        }
    }

    fun toggleExtension(ext: String) {
        viewModelScope.launch {
            bookManagementStore.toggleSupportedExtension(ext)
        }
    }

    fun setMinFileSizeKb(sizeKb: Int) {
        viewModelScope.launch {
            bookManagementStore.updateMinFileSizeKb(sizeKb)
        }
    }
}
