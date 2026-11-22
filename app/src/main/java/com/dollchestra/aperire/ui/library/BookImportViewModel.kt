package com.dollchestra.aperire.ui.library

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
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
import kotlinx.coroutines.withContext

/**
 * 待导入候选书籍文件描述模型。
 */
data class ImportCandidateBook(
    val uriString: String,
    val name: String,
    val size: Long,
    val isAlreadyInBookshelf: Boolean = false,
    val lastModified: Long = 0L
)

/**
 * 待导入候选书籍目录分组模型。
 */
data class ImportCandidateGroup(
    val directoryName: String,
    val books: List<ImportCandidateBook>
)

/**
 * 导入列表呈现布局形态。
 */
sealed interface ImportListLayout {
    val isEmpty: Boolean

    data class Grouped(
        val manualBooks: List<ImportCandidateBook> = emptyList(),
        val standaloneBooks: List<ImportCandidateBook> = emptyList(),
        val groups: List<ImportCandidateGroup> = emptyList()
    ) : ImportListLayout {
        override val isEmpty: Boolean
            get() = manualBooks.isEmpty() && standaloneBooks.isEmpty() && groups.isEmpty()
    }

    data class Flat(
        val books: List<ImportCandidateBook> = emptyList()
    ) : ImportListLayout {
        override val isEmpty: Boolean
            get() = books.isEmpty()
    }
}

/**
 * 书籍导入工作台阶段状态机。
 */
sealed interface ImportWorkspaceStage {
    data class Scanning(val scannedCount: Int = 0) : ImportWorkspaceStage
    data class Importing(val processedCount: Int = 0, val totalCount: Int = 0) : ImportWorkspaceStage
    data object NoDirectories : ImportWorkspaceStage
    data object Empty : ImportWorkspaceStage
    data class Ready(val layout: ImportListLayout) : ImportWorkspaceStage
}

/**
 * 书籍导入工作台 UI 状态载体。
 */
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

    private val _snapshot = MutableStateFlow(SelectionWorkspaceSnapshot())
    val snapshot: StateFlow<SelectionWorkspaceSnapshot> = _snapshot.asStateFlow()

    fun appendManualBooks(candidates: List<ImportCandidateBook>) {
        if (candidates.isEmpty()) return
        synchronized(lock) {
            val existingUris = manualBooks.map { it.uriString }.toSet()
            val newCandidates = candidates
                .distinctBy { it.uriString }
                .filter { it.uriString !in existingUris }
            if (newCandidates.isEmpty()) return
            manualBooks = newCandidates + manualBooks
            reconcileSelectionLocked()
            publishLocked()
        }
    }

    fun markScanningStarted() {
        synchronized(lock) {
            directoryStage = DirectoryScanInternalStage.Scanning(0)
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
            publishLocked()
        }
    }

    fun selectAll() {
        synchronized(lock) {
            selectedUris = computeSelectableBooksLocked()
                .map { it.uriString }
                .toSet()
            publishLocked()
        }
    }

    fun invertSelection() {
        synchronized(lock) {
            val allUris = computeSelectableBooksLocked()
                .map { it.uriString }
                .toSet()
            selectedUris = allUris - selectedUris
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
            val selectableUris = computeSelectableBooksLocked()
                .map { it.uriString }
                .toSet()
            selectedUris = if (checked && uriString in selectableUris) {
                selectedUris + uriString
            } else {
                selectedUris - uriString
            }
            publishLocked()
        }
    }

    fun toggleGroup(uris: Set<String>, selectAll: Boolean) {
        synchronized(lock) {
            val selectableUris = computeSelectableBooksLocked()
                .map { it.uriString }
                .toSet()
            selectedUris = if (selectAll) {
                selectedUris + (uris intersect selectableUris)
            } else {
                selectedUris - uris
            }
            publishLocked()
        }
    }

    fun snapshotSelectedBooks(): List<ImportCandidateBook> = synchronized(lock) {
        computeSelectableBooksLocked().filter { it.uriString in selectedUris }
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

    private fun computeSelectableBooksLocked(): List<ImportCandidateBook> {
        return computeAllSelectable(manualBooks, directoryStage)
    }

    private fun publishLocked() {
        _snapshot.value = SelectionWorkspaceSnapshot(
            manualBooks = manualBooks,
            directoryStage = directoryStage,
            selectedUris = selectedUris,
            allSelectableBooks = computeSelectableBooksLocked()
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

/**
 * 书籍导入与目录扫描全屏工作台 ViewModel。
 */
class BookImportViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val MIN_SCAN_DWELL_MS = 450L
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
                onScan = { performScan() }
            )
        }
    }

    val uiState: StateFlow<BookImportUiState> = combine(
        selectionCoordinator.snapshot,
        categoryRepository.getAllCategories(),
        _importingStage,
        bookManagementStore.settingsState,
        _selectedCategoryIds
    ) { selection, categories, importingStage, settings, selectedCategoryIds ->
        buildUiState(selection, categories, importingStage, settings, selectedCategoryIds)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookImportUiState()
    )

    private fun buildUiState(
        selection: SelectionWorkspaceSnapshot,
        categories: List<Category>,
        importingStage: ImportWorkspaceStage.Importing?,
        settings: BookManagementSettings,
        selectedCategoryIds: Set<Long>
    ): BookImportUiState {
        if (importingStage != null) {
            return BookImportUiState(
                stage = importingStage,
                selectedUris = selection.selectedUris,
                selectedCategoryIds = selectedCategoryIds,
                allCategories = categories,
                mgmtSettings = settings,
                allSelectableBooks = selection.allSelectableBooks
            )
        }

        when (val dirStage = selection.directoryStage) {
            is DirectoryScanInternalStage.Scanning -> {
                return BookImportUiState(
                    stage = ImportWorkspaceStage.Scanning(dirStage.count),
                    selectedUris = selection.selectedUris,
                    selectedCategoryIds = selectedCategoryIds,
                    allCategories = categories,
                    mgmtSettings = settings,
                    allSelectableBooks = selection.allSelectableBooks
                )
            }
            else -> {
                val fieldComparator: Comparator<ImportCandidateBook> = when (settings.importSortBy) {
                    ImportSortBy.Name -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                    ImportSortBy.Date -> compareBy<ImportCandidateBook> { it.lastModified }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                    ImportSortBy.Size -> compareBy<ImportCandidateBook> { it.size }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                }
                val directed = if (settings.importSortOrder == ImportSortOrder.Descending) {
                    fieldComparator.reversed()
                } else {
                    fieldComparator
                }
                val bookComparator = compareBy<ImportCandidateBook> { it.isAlreadyInBookshelf }.then(directed)

                fun filterAndSort(books: List<ImportCandidateBook>): List<ImportCandidateBook> {
                    val filtered = if (settings.hideImportedBooks) {
                        books.filter { !it.isAlreadyInBookshelf }
                    } else {
                        books
                    }
                    return filtered.sortedWith(bookComparator)
                }

                val displayManual = filterAndSort(selection.manualBooks)
                val readyStage = dirStage as? DirectoryScanInternalStage.Ready
                val displayStandalone = readyStage?.standaloneBooks?.let { filterAndSort(it) }.orEmpty()
                val displayGroups = readyStage?.groups?.mapNotNull { group ->
                    val sorted = filterAndSort(group.books)
                    if (sorted.isNotEmpty()) group.copy(books = sorted) else null
                }.orEmpty()

                val layout = if (settings.importGroupByDirectory) {
                    ImportListLayout.Grouped(
                        manualBooks = displayManual,
                        standaloneBooks = displayStandalone,
                        groups = displayGroups
                    )
                } else {
                    val allRaw = selection.manualBooks +
                        (readyStage?.let { it.standaloneBooks + it.groups.flatMap { g -> g.books } }.orEmpty())
                    ImportListLayout.Flat(books = filterAndSort(allRaw))
                }

                val stage = when {
                    !layout.isEmpty -> ImportWorkspaceStage.Ready(layout)
                    dirStage is DirectoryScanInternalStage.NoDirectories && selection.manualBooks.isEmpty() -> ImportWorkspaceStage.NoDirectories
                    else -> ImportWorkspaceStage.Empty
                }

                return BookImportUiState(
                    stage = stage,
                    selectedUris = selection.selectedUris,
                    selectedCategoryIds = selectedCategoryIds,
                    allCategories = categories,
                    mgmtSettings = settings,
                    allSelectableBooks = selection.allSelectableBooks
                )
            }
        }
    }

    /**
     * 异步解析并载入从系统文件选择器返回的 URI 列表。
     */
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

    /**
     * 触发重新扫描配置目录。
     */
    fun refreshScan() {
        _refreshTrigger.update { it + 1 }
    }

    private suspend fun performScan() {
        currentCoroutineContext().ensureActive()
        if (_importingStage.value != null) return

        val startTime = SystemClock.uptimeMillis()
        val mgmtSettings = bookManagementStore.settingsFlow.first()
        currentCoroutineContext().ensureActive()
        if (_importingStage.value != null) return

        if (mgmtSettings.scanDirectories.isEmpty()) {
            selectionCoordinator.applyDirectoryScanResult(DirectoryScanInternalStage.NoDirectories)
            return
        }

        selectionCoordinator.markScanningStarted()

        try {
            val scanJob = currentCoroutineContext()[Job]
            currentCoroutineContext().ensureActive()
            if (_importingStage.value != null) return

            val scanned = try {
                bookLibraryService.scanCandidateFiles(mgmtSettings) { count, _ ->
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
                val elapsed = SystemClock.uptimeMillis() - startTime
                val remaining = MIN_SCAN_DWELL_MS - elapsed
                if (remaining > 0L) {
                    delay(remaining)
                }
                currentCoroutineContext().ensureActive()
                if (_importingStage.value != null) return
                selectionCoordinator.applyDirectoryScanResult(DirectoryScanInternalStage.Empty)
                return
            }

            val existing = bookLibraryService.getExistingBookFingerprints()
            currentCoroutineContext().ensureActive()
            if (_importingStage.value != null) return

            val standaloneFiles = scanned.filter { it.directoryName.isEmpty() }
            val subfolderFiles = scanned.filter { it.directoryName.isNotEmpty() }

            val standaloneBooks = standaloneFiles.map { file ->
                val isExisting = existing.matches(file.uri.toString(), file.name, file.size)
                ImportCandidateBook(
                    uriString = file.uri.toString(),
                    name = file.name,
                    size = file.size,
                    isAlreadyInBookshelf = isExisting,
                    lastModified = file.lastModified
                )
            }

            val groupsMap = subfolderFiles.groupBy { it.directoryName }
            val groups = groupsMap.map { (dirName, files) ->
                val books = files.map { file ->
                    val isExisting = existing.matches(file.uri.toString(), file.name, file.size)
                    ImportCandidateBook(
                        uriString = file.uri.toString(),
                        name = file.name,
                        size = file.size,
                        isAlreadyInBookshelf = isExisting,
                        lastModified = file.lastModified
                    )
                }
                ImportCandidateGroup(directoryName = dirName, books = books)
            }

            val readyStage = DirectoryScanInternalStage.Ready(
                standaloneBooks = standaloneBooks,
                groups = groups
            )

            val elapsed = SystemClock.uptimeMillis() - startTime
            val remaining = MIN_SCAN_DWELL_MS - elapsed
            if (remaining > 0L) {
                delay(remaining)
            }
            currentCoroutineContext().ensureActive()
            if (_importingStage.value != null) return

            selectionCoordinator.applyDirectoryScanResult(readyStage)
            bookManagementStore.updateLastScanTimestamp(System.currentTimeMillis())
        } catch (e: CancellationException) {
            throw e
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

    /**
     * 确认导入选中的书籍与分类。
     */
    fun executeConfirmedImport(onCompleted: () -> Unit) {
        if (_importingStage.value != null) return

        val selectedBooks = selectionCoordinator.snapshotSelectedBooks()
        if (selectedBooks.isEmpty()) return

        val toImport: List<Pair<Uri, String>> = selectedBooks.map {
            Uri.parse(it.uriString) to it.name
        }

        val totalCount = toImport.size
        val initialStage = ImportWorkspaceStage.Importing(processedCount = 0, totalCount = totalCount)
        if (!_importingStage.compareAndSet(null, initialStage)) return

        val categoryIds = _selectedCategoryIds.value.toList()

        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    toImport.forEachIndexed { index, item ->
                        val uri = item.first
                        if (uri.scheme == "content") {
                            try {
                                getApplication<Application>().contentResolver.takePersistableUriPermission(
                                    uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                                )
                            } catch (_: SecurityException) {}
                        }
                        bookLibraryService.importBooksWithCategories(
                            items = listOf(item),
                            categoryIds = categoryIds,
                            isReference = true
                        )
                        _importingStage.value = ImportWorkspaceStage.Importing(
                            processedCount = index + 1,
                            totalCount = totalCount
                        )
                    }
                }
                onCompleted()
            } finally {
                _importingStage.value = null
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
