package com.dollchestra.aperire.ui.reader.canvas

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.ui.reader.ReaderUiState

/**
 * 阅读器画布统一状态与交互动作聚合容器（State Holder）。
 *
 * 聚合阅读器跨格式核心渲染状态、外部资源解析器与用户交互回调，
 * 消除格式画布内部多层级散装参数逐层透传（Prop Drilling）。
 *
 * 作为不可变数据载体标记为 [@Immutable]，确保 Compose 重组跳过优化生效。
 *
 * @property uiState 当前阅读器屏幕主 UI 状态快照 [ReaderUiState]
 * @property settings 当前生效的排版偏好设置 [ReadingSettings]
 * @property showControls 当前外部控制镀铬件是否处于展开可见状态
 * @property onResolveArchive 获取当前电子书归档解压句柄的提供方函数
 * @property onResolveCoverBitmap 异步解码当前图书封面位图的回调
 * @property onToggleControls 唤起或隐藏控制界面的回调
 * @property onImageLongPress 长按插图唤起大图查看器的回调
 * @property onPrevChapter 切换至上一章节的回调
 * @property onNextChapter 切换至下一章节的回调
 * @property onChapterIndexChanged 章节索引发生连续滚动变更时的上报回调
 * @property onSelectChapter 点击目录或超链接指定章节索引时的切换回调
 * @property onProgressUpdate 阅读进度发生变更时的上报持久化回调
 * @property onToggleBookmark 切换指定字符偏移量书签状态的挂起函数
 * @property onToggleAutoTurn 切换自动翻页开关的回调
 * @property onCycleTheme 循环切换阅读主题的回调
 * @property onPageProgressChanged 当前章节内分页页码度量变更时的上报回调
 * @property onNavigationAck 寻址完成时的代际确认握手回调
 * @property onBack 返回上一级页面的导航回调
 */
@Immutable
data class ReaderCanvasState(
    val uiState: ReaderUiState,
    val settings: ReadingSettings,
    val showControls: Boolean,
    val onResolveArchive: (() -> EpubArchive?)? = null,
    val onResolveCoverBitmap: (suspend (reqWidth: Int, reqHeight: Int) -> Bitmap?)? = null,
    val onToggleControls: () -> Unit,
    val onImageLongPress: ((url: String, alt: String?, width: Int, height: Int) -> Unit)? = null,
    val onPrevChapter: () -> Unit,
    val onNextChapter: () -> Unit,
    val onChapterIndexChanged: ((Int) -> Unit)? = null,
    val onSelectChapter: ((Int) -> Unit)? = null,
    val onProgressUpdate: (chapterIndex: Int, charOffset: Int, chapterProgress: Float) -> Unit,
    val onToggleBookmark: (suspend (Int) -> Boolean)? = null,
    val onToggleAutoTurn: (() -> Unit)? = null,
    val onCycleTheme: (() -> Unit)? = null,
    val onPageProgressChanged: ((currentPage: Int, totalPages: Int) -> Unit)? = null,
    val onNavigationAck: ((requestId: Long, chapterIndex: Int) -> Unit)? = null,
    val onBack: (() -> Unit)? = null
)
