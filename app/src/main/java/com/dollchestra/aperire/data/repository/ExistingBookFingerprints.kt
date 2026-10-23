package com.dollchestra.aperire.data.repository

/**
 * 现有书库的多维防重特征索引集合，专供扫描与导入管道进行快速秒级去重。
 */
data class ExistingBookFingerprints(
    val sourceUris: Set<String> = emptySet(),
    val fileNamesAndSizes: Set<Pair<String, Long>> = emptySet(),
    val titlesAndSizes: Set<Pair<String, Long>> = emptySet(),
    val hashes: Set<String> = emptySet()
) {
    /**
     * 判断指定文件是否与库中已有书籍发生特征碰撞。
     */
    fun matches(uriString: String?, name: String, size: Long): Boolean {
        if (uriString != null && uriString in sourceUris) return true
        val trimmedName = name.trim()
        if (name to size in fileNamesAndSizes || trimmedName to size in fileNamesAndSizes) return true
        val cleanName = trimmedName.substringBeforeLast('.').lowercase().trim()
        if (cleanName to size in titlesAndSizes) return true
        return false
    }
}
