package com.dollchestra.aperire.data.parser.epub

import android.content.Context
import com.dollchestra.aperire.domain.model.ChapterDividerPolicy
import com.dollchestra.aperire.domain.model.CustomChapterDividerItem

/**
 * 章节分割线物理资产装载器
 *
 * 专职负责内置 SVG 分割线（如 wave 水墨波纹）从 Android Assets 的物理读取与内存缓存，
 * 将分割线选择与回退策略委托至领域层 [ChapterDividerPolicy]。
 */
object ChapterDividers {
    const val NONE = ChapterDividerPolicy.NONE
    const val WAVE = ChapterDividerPolicy.WAVE

    @Volatile
    private var cachedWaveSvg: String? = null

    /**
     * 读取并缓存内置的 wave 水墨波纹 SVG 资产
     */
    fun getWaveSvg(context: Context): String {
        return cachedWaveSvg ?: synchronized(this) {
            cachedWaveSvg ?: runCatching {
                context.assets.open("reader/chapter-divider-wave.svg").bufferedReader().use { it.readText() }
            }.getOrDefault("").also { cachedWaveSvg = it }
        }
    }

    /**
     * 根据设置解析最终生效的 SVG，策略由领域层驱动，物理资产按需供给
     */
    fun resolveDividerSvg(
        context: Context,
        selectedDividerId: String,
        customDividers: List<CustomChapterDividerItem>
    ): String {
        return ChapterDividerPolicy.resolveSvg(
            selectedDividerId = selectedDividerId,
            customDividers = customDividers,
            defaultSvgSupplier = { getWaveSvg(context) }
        )
    }
}
