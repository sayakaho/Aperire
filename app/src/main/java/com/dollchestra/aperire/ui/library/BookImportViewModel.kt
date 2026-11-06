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
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
    data object Importing : ImportWorkspaceStage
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
    val allSelectableBooks: List<ImportCandidateBook> = emptyList(),
    val isImporting: Boolean = false
) {
    val isBusy: Boolean get() = stage is ImportWorkspaceStage.Scanning || stage is ImportWorkspaceStage.Importing || isImporting
    val isScanning: Boolean get() = stage is ImportWorkspaceStage.Scanning
    val hasAnyCandidates: Boolean
        get() = (stage as? ImportWorkspaceStage.Ready)?.let { !it.layout.isEmpty } ?: false
}

private sealed interface DirectoryScanInternalStage {
    data class Scanning(val count: Int) : DirectoryScanInternalStage
    data object NoDirectories : DirectoryScanInternalStage
    data object Empty : DirectoryScanInternalStage
    data class Ready(
        val standaloneBooks: List<ImportCandidateBook>,
        val groups: List<ImportCandidateGroup>
    ) : DirectoryScanInternalStage
}

private data class RawWorkspaceState(
    val manualBooks: List<ImportCandidateBook>,
    val dirStage: DirectoryScanInternalStage,
    val settings: BookManagementSettings
)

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

private data class ScanConfig(
    val scanDirectories: List<String>,
    val excludedDirectories: List<String>,
    val supportedExtensions: Set<String>,
    val minFileSizeKb: Int
)

/**
 * 书籍导入与目录扫描全屏工作台 ViewModel。
 */
class BookImportViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val MIN_SCAN_DWELL_MS = 450L
    }

    private val bookLibraryService = AppDataRegistry.bookLibraryService(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val bookManagementStore = AppDataRegistry.bookManagementSettingsStore(application)
    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)

    private val _manualBooks = MutableStateFlow<List<ImportCandidateBook>>(emptyList())
    private val _directoryScanStage = MutableStateFlow<DirectoryScanInternalStage>(DirectoryScanInternalStage.Scanning(0))
    private val _isImporting = MutableStateFlow(false)
    private val _selectedUris = MutableStateFlow<Set<String>>(emptySet())
    private val _selectedCategoryIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _refreshTrigger = MutableStateFlow(0L)

    private var previousSelectableUris = emptySet<String>()

    init {
        viewModelScope.launch {
            val currentActiveCat = settingsStore.selectedCategoryFlow.first()
            if (currentActiveCat is BookshelfCategory.Custom) {
                val matchingCat = categoryRepository.getAllCategories().first().firstOrNull { it.name == currentActiveCat.name }
                if (matchingCat != null) {
                    _selectedCategoryIds.update { current ->
                        if (current.isEmpty()) setOf(matchingCat.id) else current
                    }
                }
            }
        }

        viewModelScope.launch {
            combine(
                bookManagementStore.settingsFlow.map { settings ->
                    ScanConfig(
                        scanDirectories = settings.scanDirectories,
                        excludedDirectories = settings.excludedDirectories,
                        supportedExtensions = settings.supportedExtensions,
                        minFileSizeKb = settings.minFileSizeKb
                    )
                }.distinctUntilChanged(),
                _refreshTrigger
            ) { config, _ -> config }
                .collectLatest {
                    performScan()
                }
        }
    }

    private val rawWorkspaceState = combine(
        _manualBooks,
        _directoryScanStage,
        bookManagementStore.settingsFlow
    ) { manualBooks, dirStage, settings ->
        RawWorkspaceState(manualBooks, dirStage, settings)
    }

    val uiState: StateFlow<BookImportUiState> = combine(
        rawWorkspaceState,
        categoryRepository.getAllCategories(),
        _isImporting,
        _selectedUris,
        _selectedCategoryIds
    ) { raw, categories, isImporting, selectedUris, selectedCategoryIds ->
        buildUiState(raw, categories, isImporting, selectedUris, selectedCategoryIds)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookImportUiState()
    )

    private fun buildUiState(
        raw: RawWorkspaceState,
        categories: List<Category>,
        isImporting: Boolean,
        selectedUris: Set<String>,
        selectedCategoryIds: Set<Long>
    ): BookImportUiState {
        val allSelectable = computeAllSelectable(raw.manualBooks, raw.dirStage)

        if (isImporting) {
            return BookImportUiState(
                stage = ImportWorkspaceStage.Importing,
                selectedUris = selectedUris,
                selectedCategoryIds = selectedCategoryIds,
                allCategories = categories,
                mgmtSettings = raw.settings,
                allSelectableBooks = allSelectable,
                isImporting = true
            )
        }

        when (val dirStage = raw.dirStage) {
            is DirectoryScanInternalStage.Scanning -> {
                return BookImportUiState(
                    stage = ImportWorkspaceStage.Scanning(dirStage.count),
                    selectedUris = selectedUris,
                    selectedCategoryIds = selectedCategoryIds,
                    allCategories = categories,
                    mgmtSettings = raw.settings,
                    allSelectableBooks = allSelectable,
                    isImporting = false
                )
            }
            else -> {
                val settings = raw.settings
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

                val displayManual = filterAndSort(raw.manualBooks)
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
                    val allRaw = raw.manualBooks +
                        (readyStage?.let { it.standaloneBooks + it.groups.flatMap { g -> g.books } }.orEmpty())
                    ImportListLayout.Flat(books = filterAndSort(allRaw))
                }

                val stage = when {
                    !layout.isEmpty -> ImportWorkspaceStage.Ready(layout)
                    dirStage is DirectoryScanInternalStage.NoDirectories && raw.manualBooks.isEmpty() -> ImportWorkspaceStage.NoDirectories
                    else -> ImportWorkspaceStage.Empty
                }

                return BookImportUiState(
                    stage = stage,
                    selectedUris = selectedUris,
                    selectedCategoryIds = selectedCategoryIds,
                    allCategories = categories,
                    mgmtSettings = raw.settings,
                    allSelectableBooks = allSelectable,
                    isImporting = false
                )
            }
        }
    }

    private fun computeAllSelectable(
        manualBooks: List<ImportCandidateBook>,
        dirStage: DirectoryScanInternalStage
    ): List<ImportCandidateBook> {
        val dirBooks = (dirStage as? DirectoryScanInternalStage.Ready)?.let { ready ->
            ready.standaloneBooks + ready.groups.flatMap { it.books }
        }.orEmpty()
        return (manualBooks + dirBooks).filter { !it.isAlreadyInBookshelf }
    }

    private fun updateCandidateSelection(selectableBooks: List<ImportCandidateBook>) {
        val newSelectableUris = selectableBooks.map { it.uriString }.toSet()
        val addedUris = newSelectableUris - previousSelectableUris
        _selectedUris.update { current ->
            (current intersect newSelectableUris) + addedUris
        }
        previousSelectableUris = newSelectableUris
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

            _manualBooks.update { current ->
                val existingUris = current.map { it.uriString }.toSet()
                val newCandidates = candidateBooks.filter { it.uriString !in existingUris }
                newCandidates + current
            }
            updateCandidateSelection(computeAllSelectable(_manualBooks.value, _directoryScanStage.value))
        }
    }

    /**
     * 触发重新扫描配置目录。
     */
    fun refreshScan() {
        _refreshTrigger.update { it + 1 }
    }

    private suspend fun performScan() {
        val startTime = SystemClock.uptimeMillis()
        val mgmtSettings = bookManagementStore.settingsFlow.first()
        if (mgmtSettings.scanDirectories.isEmpty()) {
            _directoryScanStage.value = DirectoryScanInternalStage.NoDirectories
            updateCandidateSelection(computeAllSelectable(_manualBooks.value, DirectoryScanInternalStage.NoDirectories))
            return
        }

        _directoryScanStage.value = DirectoryScanInternalStage.Scanning(0)

        try {
            val scanned = try {
                bookLibraryService.scanCandidateFiles(mgmtSettings) { count, _ ->
                    _directoryScanStage.update { current ->
                        if (current is DirectoryScanInternalStage.Scanning) {
                            current.copy(count = count)
                        } else {
                            DirectoryScanInternalStage.Scanning(count)
                        }
                    }
                }
            } catch (e: SecurityException) {
                _directoryScanStage.value = DirectoryScanInternalStage.NoDirectories
                updateCandidateSelection(computeAllSelectable(_manualBooks.value, DirectoryScanInternalStage.NoDirectories))
                return
            }

            if (scanned.isEmpty()) {
                val elapsed = SystemClock.uptimeMillis() - startTime
                val remaining = MIN_SCAN_DWELL_MS - elapsed
                if (remaining > 0L) {
                    delay(remaining)
                }
                _directoryScanStage.value = DirectoryScanInternalStage.Empty
                updateCandidateSelection(computeAllSelectable(_manualBooks.value, DirectoryScanInternalStage.Empty))
                return
            }

            val existing = bookLibraryService.getExistingBookFingerprints()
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

            _directoryScanStage.value = readyStage
            updateCandidateSelection(computeAllSelectable(_manualBooks.value, readyStage))
            bookManagementStore.updateLastScanTimestamp(System.currentTimeMillis())
        } catch (e: CancellationException) {
            throw e
        }
    }

    fun selectAll() {
        _selectedUris.value = uiState.value.allSelectableBooks.map { it.uriString }.toSet()
    }

    fun invertSelection() {
        val allUris = uiState.value.allSelectableBooks.map { it.uriString }.toSet()
        _selectedUris.update { current -> allUris - current }
    }

    fun clearSelection() {
        _selectedUris.value = emptySet()
    }

    fun toggleBook(uriString: String, checked: Boolean) {
        _selectedUris.update { current ->
            if (checked) current + uriString else current - uriString
        }
    }

    fun toggleGroup(uris: Set<String>, selectAll: Boolean) {
        _selectedUris.update { current ->
            if (selectAll) current + uris else current - uris
        }
    }

    fun toggleCategory(categoryId: Long) {
        _selectedCategoryIds.update { current ->
            if (categoryId in current) current - categoryId else current + categoryId
        }
    }

    /**
     * 为待导入书籍快捷新建分类并追加至已选分类集合。
     */
    fun createCategoryForImport(name: String, onCreated: ((Long) -> Unit)? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val category = categoryRepository.getOrCreateCategory(trimmed)
            settingsStore.addCategory(trimmed)
            _selectedCategoryIds.update { it + category.id }
            onCreated?.invoke(category.id)
        }
    }

    /**
     * 确认导入选中的书籍与分类。
     */
    fun executeConfirmedImport(onCompleted: () -> Unit) {
        val state = uiState.value
        if (state.selectedUris.isEmpty() || _isImporting.value) return

        val toImport: List<Pair<Uri, String>> = state.allSelectableBooks
            .filter { it.uriString in state.selectedUris }
            .map { Uri.parse(it.uriString) to it.name }
        if (toImport.isEmpty()) return

        val categoryIds = state.selectedCategoryIds.toList()

        viewModelScope.launch(Dispatchers.IO) {
            _isImporting.value = true
            try {
                toImport.forEach { (uri, _) ->
                    if (uri.scheme == "content") {
                        try {
                            getApplication<Application>().contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        } catch (_: SecurityException) {}
                    }
                }
                bookLibraryService.importBooksWithCategories(toImport, categoryIds, isReference = true)
                onCompleted()
            } finally {
                _isImporting.value = false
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
