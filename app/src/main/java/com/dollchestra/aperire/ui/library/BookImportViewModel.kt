package com.dollchestra.aperire.ui.library

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.repository.ImportBookRequest
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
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
    val displayTitle: String = name.substringBeforeLast('.', name),
    val extension: String = name.substringAfterLast('.', "").uppercase(Locale.US),
    val formattedSize: String = size.formatFileSize(),
    val formattedDate: String? = formatImportDate(lastModified)
)

@Immutable
data class ImportCandidateGroup(
    val directoryName: String,
    val books: List<ImportCandidateBook>,
    val selectableUris: Set<String> = books.asSequence()
        .filter { !it.isAlreadyInBookshelf }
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
            .filter { !it.isAlreadyInBookshelf }
            .map { it.uriString }
            .toSet(),
        val standaloneSelectableUris: Set<String> = standaloneBooks.asSequence()
            .filter { !it.isAlreadyInBookshelf }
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
    val allSelectableBooks: List<ImportCandidateBook> = emptyList()
) {
    val isBusy: Boolean
        get() = stage is ImportWorkspaceStage.Scanning || stage is ImportWorkspaceStage.Importing
    val isScanning: Boolean get() = stage is ImportWorkspaceStage.Scanning
    val hasAnyCandidates: Boolean
        get() = (stage as? ImportWorkspaceStage.Ready)?.let { !it.layout.isEmpty } ?: false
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
    val minFileSizeKb: Int
)

private data class ImportDisplayOptions(
    val groupByDirectory: Boolean,
    val sortBy: ImportSortBy,
    val sortOrder: ImportSortOrder,
    val hideImportedBooks: Boolean
)

private data class CandidateLayoutInput(
    val manualBooks: List<ImportCandidateBook>,
    val directoryStage: DirectoryScanInternalStage
)

private data class SelectionMeta(
    val selectedUris: Set<String>,
    val allSelectableBooks: List<ImportCandidateBook>
)

internal data class SelectionWorkspaceSnapshot(
    val manualBooks: List<ImportCandidateBook> = emptyList(),
    val directoryStage: DirectoryScanInternalStage = DirectoryScanInternalStage.Scanning(0),
    val selectedUris: Set<String> = emptySet(),
    val allSelectableBooks: List<ImportCandidateBook> = emptyList()
)

private fun extractDirBooks(dirStage: DirectoryScanInternalStage): List<ImportCandidateBook> {
    return (dirStage as? DirectoryScanInternalStage.Ready)?.let { ready ->
        ready.standaloneBooks + ready.groups.flatMap { it.books }
    }.orEmpty()
}

internal fun computeAllSelectable(
    manualBooks: List<ImportCandidateBook>,
    dirStage: DirectoryScanInternalStage
): List<ImportCandidateBook> {
    return (manualBooks + extractDirBooks(dirStage))
        .filter { !it.isAlreadyInBookshelf }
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
            directoryStage = stage
            resolvedDirBooks = extractDirBooks(stage)
            reconcileSelectionLocked()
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

    fun snapshotSelectedBooks(): List<ImportCandidateBook> = synchronized(lock) {
        cachedSelectableBooks.filter { it.uriString in selectedUris }
    }

    private fun reconcileSelectionLocked() {
        val newSelectableUris = (manualBooks + resolvedDirBooks)
            .asSequence()
            .filter { !it.isAlreadyInBookshelf }
            .map { it.uriString }
            .toSet()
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
            selectedUris = selectedUris,
            allSelectableBooks = cachedSelectableBooks
        )
    }
}

data class PickedFileInfo(
    val uri: Uri,
    val name: String,
    val size: Long,
    val lastModified: Long = 0L
)

internal fun getFileInfoFromUri(context: Context, uri: Uri): PickedFileInfo {
    var name = context.getString(R.string.bookshelf_unknown_book)
    var size = 0L
    var lastModified = 0L
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex != -1) {
                name = cursor.getString(nameIndex)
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

    companion object {
        // Aligns initial list reveal with the navigation enter transition so first-frame layout never fights route motion.
        private const val INITIAL_SCAN_DWELL_MS = 280L
    }

    private val bookRepository = AppDataRegistry.bookRepository(application)
    private val bookLibraryService = AppDataRegistry.bookLibraryService(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val bookManagementStore = AppDataRegistry.bookManagementSettingsStore(application)

    val bookshelfBooks: StateFlow<List<Book>> = bookRepository.getAllBooks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val selectionCoordinator = BookImportSelectionCoordinator()
    private val _importingStage = MutableStateFlow<ImportWorkspaceStage.Importing?>(null)
    private val _selectedCategoryIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _refreshTrigger = MutableStateFlow(0L)
    private val isInitialScan = AtomicBoolean(true)

    init {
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
                        minFileSizeKb = settings.minFileSizeKb
                    )
                },
                refreshTrigger = _refreshTrigger,
                canScanFlow = _importingStage.map { it == null },
                onScan = { config -> performScan(config) }
            )
        }
    }

    private val resolvedWorkspaceStage: Flow<ImportWorkspaceStage> = combine(
        selectionCoordinator.snapshot
            .map { CandidateLayoutInput(it.manualBooks, it.directoryStage) }
            .distinctUntilChanged(),
        bookManagementStore.settingsState
            .map {
                ImportDisplayOptions(
                    groupByDirectory = it.importGroupByDirectory,
                    sortBy = it.importSortBy,
                    sortOrder = it.importSortOrder,
                    hideImportedBooks = it.hideImportedBooks
                )
            }
            .distinctUntilChanged()
    ) { input, options ->
        buildWorkspaceStage(input, options)
    }.flowOn(Dispatchers.Default).distinctUntilChanged()

    private val selectionMetaFlow: Flow<SelectionMeta> = selectionCoordinator.snapshot
        .map { SelectionMeta(it.selectedUris, it.allSelectableBooks) }
        .distinctUntilChanged()

    val uiState: StateFlow<BookImportUiState> = combine(
        resolvedWorkspaceStage,
        selectionMetaFlow,
        categoryRepository.getAllCategories(),
        _importingStage,
        bookManagementStore.settingsState,
        _selectedCategoryIds
    ) { values ->
        val workspaceStage = values[0] as ImportWorkspaceStage
        val selectionMeta = values[1] as SelectionMeta
        @Suppress("UNCHECKED_CAST")
        val categories = values[2] as List<Category>
        val importingStage = values[3] as ImportWorkspaceStage.Importing?
        val settings = values[4] as BookManagementSettings
        @Suppress("UNCHECKED_CAST")
        val selectedCategoryIds = values[5] as Set<Long>

        BookImportUiState(
            stage = importingStage ?: workspaceStage,
            selectedUris = selectionMeta.selectedUris,
            selectedCategoryIds = selectedCategoryIds,
            allCategories = categories,
            mgmtSettings = settings,
            allSelectableBooks = selectionMeta.allSelectableBooks
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookImportUiState()
    )

    private fun buildWorkspaceStage(
        input: CandidateLayoutInput,
        options: ImportDisplayOptions
    ): ImportWorkspaceStage {
        return when (val dirStage = input.directoryStage) {
            is DirectoryScanInternalStage.Scanning -> ImportWorkspaceStage.Scanning(dirStage.count)
            else -> {
                val fieldComparator: Comparator<ImportCandidateBook> = when (options.sortBy) {
                    ImportSortBy.Name -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                    ImportSortBy.Date -> compareBy<ImportCandidateBook> { it.lastModified }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                    ImportSortBy.Size -> compareBy<ImportCandidateBook> { it.size }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                }
                val directed = if (options.sortOrder == ImportSortOrder.Descending) {
                    fieldComparator.reversed()
                } else {
                    fieldComparator
                }
                val bookComparator = compareBy<ImportCandidateBook> { it.isAlreadyInBookshelf }.then(directed)

                fun filterAndSort(books: List<ImportCandidateBook>): List<ImportCandidateBook> {
                    val filtered = if (options.hideImportedBooks) {
                        books.filter { !it.isAlreadyInBookshelf }
                    } else {
                        books
                    }
                    return filtered.sortedWith(bookComparator)
                }

                val displayManual = filterAndSort(input.manualBooks)
                val readyStage = dirStage as? DirectoryScanInternalStage.Ready
                val displayStandalone = readyStage?.standaloneBooks?.let { filterAndSort(it) }.orEmpty()
                val displayGroups = readyStage?.groups?.mapNotNull { group ->
                    val sorted = filterAndSort(group.books)
                    if (sorted.isNotEmpty()) {
                        ImportCandidateGroup(directoryName = group.directoryName, books = sorted)
                    } else {
                        null
                    }
                }.orEmpty()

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

                when {
                    !layout.isEmpty -> ImportWorkspaceStage.Ready(layout)
                    dirStage is DirectoryScanInternalStage.NoDirectories && input.manualBooks.isEmpty() ->
                        ImportWorkspaceStage.NoDirectories
                    else -> ImportWorkspaceStage.Empty
                }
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

            val supportedExtensions = bookManagementStore.settingsFlow.first()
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
        _refreshTrigger.update { it + 1 }
    }

    private suspend fun performScan(config: ScanConfig) {
        currentCoroutineContext().ensureActive()
        if (_importingStage.value != null) return

        val applyDwell = isInitialScan.getAndSet(false)
        val startTime = SystemClock.uptimeMillis()

        if (config.scanDirectories.isEmpty()) {
            selectionCoordinator.applyDirectoryScanResult(DirectoryScanInternalStage.NoDirectories)
            return
        }

        selectionCoordinator.markScanningStarted()

        val scanSettings = BookManagementSettings(
            scanDirectories = config.scanDirectories,
            excludedDirectories = config.excludedDirectories,
            supportedExtensions = config.supportedExtensions,
            minFileSizeKb = config.minFileSizeKb
        )

        try {
            val scanJob = currentCoroutineContext()[Job]
            currentCoroutineContext().ensureActive()
            if (_importingStage.value != null) return

            val scanned = try {
                bookLibraryService.scanCandidateFiles(scanSettings) { count, _ ->
                    if (scanJob?.isActive == true && _importingStage.value == null) {
                        selectionCoordinator.updateScanningProgress(count)
                    }
                }
            } catch (_: SecurityException) {
                currentCoroutineContext().ensureActive()
                if (_importingStage.value != null) return
                selectionCoordinator.applyDirectoryScanResult(DirectoryScanInternalStage.NoDirectories)
                return
            } catch (_: StoragePermissionRevokedException) {
                currentCoroutineContext().ensureActive()
                if (_importingStage.value != null) return
                selectionCoordinator.applyDirectoryScanResult(DirectoryScanInternalStage.NoDirectories)
                return
            }

            currentCoroutineContext().ensureActive()
            if (_importingStage.value != null) return

            if (scanned.isEmpty()) {
                awaitInitialDwellIfNeeded(applyDwell, startTime)
                currentCoroutineContext().ensureActive()
                if (_importingStage.value != null) return
                selectionCoordinator.applyDirectoryScanResult(DirectoryScanInternalStage.Empty)
                return
            }

            val existing = bookLibraryService.getExistingBookFingerprints()
            currentCoroutineContext().ensureActive()
            if (_importingStage.value != null) return

            val standaloneBooks = ArrayList<ImportCandidateBook>()
            val groupBuckets = LinkedHashMap<String, MutableList<ImportCandidateBook>>()
            for (file in scanned) {
                val uriString = file.uri.toString()
                val candidate = ImportCandidateBook(
                    uriString = uriString,
                    name = file.name,
                    size = file.size,
                    isAlreadyInBookshelf = existing.matches(uriString, file.name, file.size),
                    lastModified = file.lastModified
                )
                if (file.directoryName.isEmpty()) {
                    standaloneBooks.add(candidate)
                } else {
                    groupBuckets.getOrPut(file.directoryName) { ArrayList() }.add(candidate)
                }
            }

            val groups = groupBuckets.map { (dirName, books) ->
                ImportCandidateGroup(directoryName = dirName, books = books)
            }

            val readyStage = DirectoryScanInternalStage.Ready(
                standaloneBooks = standaloneBooks,
                groups = groups
            )

            awaitInitialDwellIfNeeded(applyDwell, startTime)
            currentCoroutineContext().ensureActive()
            if (_importingStage.value != null) return

            selectionCoordinator.applyDirectoryScanResult(readyStage)
            bookManagementStore.updateLastScanTimestamp(System.currentTimeMillis())
        } catch (e: CancellationException) {
            throw e
        }
    }

    private suspend fun awaitInitialDwellIfNeeded(applyDwell: Boolean, startTime: Long) {
        if (!applyDwell) return
        val remaining = INITIAL_SCAN_DWELL_MS - (SystemClock.uptimeMillis() - startTime)
        if (remaining > 0L) {
            delay(remaining)
        }
    }

    fun selectAll() {
        selectionCoordinator.selectAll()
    }

    fun invertSelection() {
        selectionCoordinator.invertSelection()
    }

    fun clearSelection() {
        selectionCoordinator.clearSelection()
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
        applyToExistingBooks: Boolean = false,
        onCreated: ((Long) -> Unit)? = null
    ) {
        val sanitized = Category.sanitizeName(name)
        if (sanitized.isEmpty()) return
        viewModelScope.launch {
            val saved = categoryRepository.createCategory(
                name = sanitized,
                autoRule = autoRule,
                applyToExistingBooks = applyToExistingBooks
            )
            _selectedCategoryIds.update { it + saved.category.id }
            onCreated?.invoke(saved.category.id)
        }
    }

    fun executeConfirmedImport(onCompleted: () -> Unit) {
        if (_importingStage.value != null) return

        val selectedBooks = selectionCoordinator.snapshotSelectedBooks()
        if (selectedBooks.isEmpty()) return

        val requests = selectedBooks.map {
            ImportBookRequest(
                uri = Uri.parse(it.uriString),
                displayName = it.name,
                knownLastModified = it.lastModified
            )
        }

        val totalCount = requests.size
        val initialStage = ImportWorkspaceStage.Importing(processedCount = 0, totalCount = totalCount)
        if (!_importingStage.compareAndSet(null, initialStage)) return

        val categoryIds = _selectedCategoryIds.value.toList()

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
