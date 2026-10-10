package com.dollchestra.aperire.domain.model

/**
 * 章节分割线纯领域匹配策略 (SSOT)
 *
 * 统一收拢阅读器章节分割线的类型判定与自定义回退策略。
 * 保持 100% 纯 Kotlin，零 Android Framework 依赖，物理 I/O 通过函数式 Supplier 隔离。
 */
object ChapterDividerPolicy {
    const val NONE = "none"
    const val WAVE = "wave"

    /**
     * 根据选择的分割线 ID 与用户自定义列表解析 SVG 字符串。
     *
     * @param selectedDividerId 当前选中的分割线 ID ("none", "wave", 自定义 UUID 等)
     * @param customDividers 用户自建的自定义分割线列表
     * @param defaultSvgSupplier 默认内置分割线 (如 wave 水墨波纹) 的文本提供函数，用于隔离物理 Assets I/O
     * @return 最终生效的 SVG 字符串内容，或 "none"
     */
    fun resolveSvg(
        selectedDividerId: String,
        customDividers: List<CustomChapterDividerItem>,
        defaultSvgSupplier: () -> String
    ): String {
        return when (selectedDividerId) {
            NONE -> NONE
            WAVE -> defaultSvgSupplier()
            else -> customDividers.find { it.id == selectedDividerId }?.svg ?: defaultSvgSupplier()
        }
    }
}
