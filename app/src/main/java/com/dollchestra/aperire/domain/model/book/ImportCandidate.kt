package com.dollchestra.aperire.domain.model.book

data class ImportCandidateBook(
    val uriString: String,
    val name: String,
    val size: Long,
    val isAlreadyInBookshelf: Boolean = false
)

data class ImportCandidateGroup(
    val directoryName: String,
    val books: List<ImportCandidateBook>
)

data class ImportConfirmState(
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    val standaloneBooks: List<ImportCandidateBook> = emptyList(),
    val groups: List<ImportCandidateGroup> = emptyList(),
    val initialSelectedCategoryIds: Set<Long> = emptySet(),
    val isSingleFileSource: Boolean = false
)

/**
 * 现有书库的多维防重特征索引集合。
 */
data class ExistingBookFingerprints(
    val sourceUris: Set<String> = emptySet(),
    val fileNamesAndSizes: Set<Pair<String, Long>> = emptySet(),
    val titlesAndSizes: Set<Pair<String, Long>> = emptySet(),
    val hashes: Set<String> = emptySet()
) {
    fun matches(uriString: String?, name: String, size: Long): Boolean {
        if (uriString != null && uriString in sourceUris) return true
        val trimmedName = name.trim()
        if (name to size in fileNamesAndSizes || trimmedName to size in fileNamesAndSizes) return true
        val cleanName = trimmedName.substringBeforeLast('.').lowercase().trim()
        if (cleanName to size in titlesAndSizes) return true
        return false
    }
}
