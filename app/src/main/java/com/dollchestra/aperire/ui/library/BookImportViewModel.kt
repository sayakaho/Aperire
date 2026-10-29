package com.dollchestra.aperire.ui.library

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.Category
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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
    val isAlreadyInBookshelf: Boolean = false
)

/**
 * 待导入候选书籍目录分组模型。
 */
data class ImportCandidateGroup(
    val directoryName: String,
    val books: List<ImportCandidateBook>
)

/**
 * 目录扫描状态机阶段。
 */
sealed interface DirectoryScanStage {
    data class Scanning(val scannedCount: Int = 0) : DirectoryScanStage
    data object NoDirectories : DirectoryScanStage
    data object Empty : DirectoryScanStage
    data class Ready(
        val standaloneBooks: List<ImportCandidateBook> = emptyList(),
        val groups: List<ImportCandidateGroup> = emptyList()
    ) : DirectoryScanStage
}

/**
 * 书籍导入工作台 UI 状态载体。
 */
data class BookImportUiState(
    val scanStage: DirectoryScanStage = DirectoryScanStage.Scanning(),
    val manualPickedBooks: List<ImportCandidateBook> = emptyList(),
    val initialSelectedCategoryIds: Set<Long> = emptySet(),
    val isSingleFileSource: Boolean = false
) {
    val isScanning: Boolean get() = scanStage is DirectoryScanStage.Scanning

    val standaloneBooks: List<ImportCandidateBook>
        get() = (scanStage as? DirectoryScanStage.Ready)?.standaloneBooks.orEmpty()

    val groups: List<ImportCandidateGroup>
        get() = (scanStage as? DirectoryScanStage.Ready)?.groups.orEmpty()

    val hasAnyCandidates: Boolean
        get() = manualPickedBooks.isNotEmpty() || (scanStage as? DirectoryScanStage.Ready)?.let {
            it.standaloneBooks.isNotEmpty() || it.groups.isNotEmpty()
        } ?: false

    val allSelectableBooks: List<ImportCandidateBook>
        get() = (manualPickedBooks + standaloneBooks + groups.flatMap { it.books })
            .filter { !it.isAlreadyInBookshelf }
}

internal fun getFileInfoFromUri(context: Context, uri: Uri): Triple<Uri, String, Long> {
    var name = context.getString(R.string.bookshelf_unknown_book)
    var size = 0L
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
        }
    }
    return Triple(uri, name, size)
}

/**
 * 书籍导入与目录扫描全屏工作台 ViewModel。
 */
class BookImportViewModel(application: Application) : AndroidViewModel(application) {

    private val bookLibraryService = AppDataRegistry.bookLibraryService(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val bookManagementStore = AppDataRegistry.bookManagementSettingsStore(application)
    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)

    val roomCategories: StateFlow<List<Category>> = categoryRepository.getAllCategories().stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val bookManagementSettings: StateFlow<BookManagementSettings> = bookManagementStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookManagementSettings.DEFAULT
    )

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _uiState = MutableStateFlow(BookImportUiState())
    val uiState: StateFlow<BookImportUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null

    /**
     * 准备从系统文件选择器导入所选文件列表。
     */
    fun prepareImportFromFiles(items: List<Triple<Uri, String, Long>>) {
        if (items.isEmpty()) return
        items.forEach { (uri, _, _) ->
            if (uri.scheme == "content") {
                try {
                    getApplication<Application>().contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {}
            }
        }
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val existing = bookLibraryService.getExistingBookFingerprints()
                val candidateBooks = items.map { (uri, name, size) ->
                    val isExisting = existing.matches(uri.toString(), name, size)
                    ImportCandidateBook(
                        uriString = uri.toString(),
                        name = name,
                        size = size,
                        isAlreadyInBookshelf = isExisting
                    )
                }

                val currentUiState = _uiState.value
                val existingUris = currentUiState.manualPickedBooks.map { it.uriString }.toSet()
                val newCandidates = candidateBooks.filter { it.uriString !in existingUris }
                _uiState.value = currentUiState.copy(
                    manualPickedBooks = newCandidates + currentUiState.manualPickedBooks
                )
            } finally {
                _isImporting.value = false
            }
        }
    }

    /**
     * 准备从配置目录扫描并构建候选书籍列表。
     */
    fun prepareImportFromDirectory(
        onPermissionRevoked: () -> Unit = {}
    ) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val currentActiveCat = settingsStore.selectedCategoryFlow.first()
            val initialCatIds = mutableSetOf<Long>()
            if (currentActiveCat is BookshelfCategory.Custom) {
                val matchingCat = roomCategories.value.firstOrNull { it.name == currentActiveCat.name }
                if (matchingCat != null) {
                    initialCatIds.add(matchingCat.id)
                }
            }

            val currentManualPicked = _uiState.value.manualPickedBooks
            val mgmtSettings = bookManagementStore.settingsFlow.first()
            if (mgmtSettings.scanDirectories.isEmpty()) {
                _uiState.value = BookImportUiState(
                    scanStage = DirectoryScanStage.NoDirectories,
                    manualPickedBooks = currentManualPicked,
                    initialSelectedCategoryIds = initialCatIds
                )
                return@launch
            }

            _uiState.value = BookImportUiState(
                scanStage = DirectoryScanStage.Scanning(0),
                manualPickedBooks = currentManualPicked,
                initialSelectedCategoryIds = initialCatIds
            )

            try {
                val scanned = try {
                    bookLibraryService.scanCandidateFiles(mgmtSettings) { count, _ ->
                        _uiState.update { current ->
                            val currentStage = current.scanStage
                            if (currentStage is DirectoryScanStage.Scanning) {
                                current.copy(scanStage = currentStage.copy(scannedCount = count))
                            } else {
                                current.copy(scanStage = DirectoryScanStage.Scanning(count))
                            }
                        }
                    }
                } catch (e: SecurityException) {
                    _uiState.value = BookImportUiState(
                        scanStage = DirectoryScanStage.NoDirectories,
                        manualPickedBooks = currentManualPicked,
                        initialSelectedCategoryIds = initialCatIds
                    )
                    onPermissionRevoked()
                    return@launch
                }

                if (scanned.isEmpty()) {
                    _uiState.value = BookImportUiState(
                        scanStage = DirectoryScanStage.Empty,
                        manualPickedBooks = currentManualPicked,
                        initialSelectedCategoryIds = initialCatIds
                    )
                    return@launch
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
                        isAlreadyInBookshelf = isExisting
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
                            isAlreadyInBookshelf = isExisting
                        )
                    }
                    ImportCandidateGroup(directoryName = dirName, books = books)
                }

                _uiState.value = BookImportUiState(
                    scanStage = DirectoryScanStage.Ready(
                        standaloneBooks = standaloneBooks,
                        groups = groups
                    ),
                    manualPickedBooks = currentManualPicked,
                    initialSelectedCategoryIds = initialCatIds,
                    isSingleFileSource = false
                )
                bookManagementStore.updateLastScanTimestamp(System.currentTimeMillis())
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    /**
     * 为待导入书籍快捷新建分类并回调新分类 ID。
     */
    fun createCategoryForImport(name: String, onCreated: (Long) -> Unit) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val category = categoryRepository.getOrCreateCategory(trimmed)
            settingsStore.addCategory(trimmed)
            onCreated(category.id)
        }
    }

    /**
     * 确认导入选中的书籍与分类。
     */
    fun executeConfirmedImport(
        selectedBooks: List<Pair<Uri, String>>,
        categoryIds: List<Long>,
        onCompleted: (Int) -> Unit
    ) {
        if (selectedBooks.isEmpty()) return
        selectedBooks.forEach { (uri, _) ->
            if (uri.scheme == "content") {
                try {
                    getApplication<Application>().contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {}
            }
        }
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val importedIds = bookLibraryService.importBooksWithCategories(selectedBooks, categoryIds, isReference = true)
                onCompleted(importedIds.size)
            } finally {
                _isImporting.value = false
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        scanJob?.cancel()
        scanJob = null
    }
}
