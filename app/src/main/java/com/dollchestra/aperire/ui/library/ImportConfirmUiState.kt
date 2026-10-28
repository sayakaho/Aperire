package com.dollchestra.aperire.ui.library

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
 * 导入确认弹窗 UI 状态载体。
 */
data class ImportConfirmUiState(
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    val manualPickedBooks: List<ImportCandidateBook> = emptyList(),
    val standaloneBooks: List<ImportCandidateBook> = emptyList(),
    val groups: List<ImportCandidateGroup> = emptyList(),
    val initialSelectedCategoryIds: Set<Long> = emptySet(),
    val isSingleFileSource: Boolean = false,
    val hasNoDirectories: Boolean = false
)
