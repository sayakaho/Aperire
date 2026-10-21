package com.dollchestra.aperire.domain.model.reader

/**
 * 阅读界面顶部与底部状态栏的业务度量数据快照 (SSOT 只读纯计算模型)。
 *
 * 聚合了当前章节信息、离散排版页码、全书全局进度与出版规范标准折算页码。
 *
 * @property chapterTitle 当前阅读章节标题
 * @property chapterNumber 当前章节的显示序号（从 1 起始）
 * @property totalChapters 全书总章节数量
 * @property currentPage 当前排版视口在章节内的物理页码（从 1 起始）
 * @property totalPages 当前章节在当前排版参数下的总物理页数
 * @property progressPercent 全书全局绝对进度百分比 [0f, 1f]
 * @property chapterProgress 当前章节内的相对归一化进度 [0f, 1f]
 * @property currentStandardPage 依据出版规范字数折算出的当前标准页码
 * @property totalStandardPages 依据出版规范字数折算出的全书总标准页码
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
    /**
     * 伴生对象，作为 UI 层与外部格式转换扩展函数（例如从 UiState 映射构造度量）的挂载锚点。
     */
    companion object
}
