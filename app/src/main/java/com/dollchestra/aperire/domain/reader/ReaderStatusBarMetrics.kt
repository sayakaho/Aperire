package com.dollchestra.aperire.domain.reader

/**
 * 阅读界面顶部与底部状态栏的业务度量数据快照 (SSOT 只读纯计算模型)。
 */
data class ReaderStatusBarMetrics(
    val chapterTitle: String,
    val chapterNumber: Int,
    val totalChapters: Int,
    val currentPage: Int,
    val totalPages: Int,
    val progressPercent: Float,
    val chapterProgress: Float = 0f,
    val currentStandardPage: Int,
    val totalStandardPages: Int
) {
    companion object
}
