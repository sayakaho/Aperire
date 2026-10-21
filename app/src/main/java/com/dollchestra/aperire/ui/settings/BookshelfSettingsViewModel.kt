package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.datastore.BookshelfSettingsStore
import com.dollchestra.aperire.data.repository.RepositoryProvider
import com.dollchestra.aperire.domain.model.BookshelfSettings
import com.dollchestra.aperire.domain.model.BookshelfViewMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 书架视图与行为设置页面的 ViewModel。
 *
 * 职责与业务边界：
 * - 响应式管理书架呈现模式（网格/列表）、纯图模式、直达阅读模式、拟物封面开关与卡片阴影；
 * - 管理书架网格列数、双行书名、分类书籍数量胶囊与下拉刷新三级管道开关；
 * - 负责自定义分类的重命名、删除、排序位移与新建；
 * - 不负责图书的物理解析或数据库直接读写（由 Data 层相应仓储负责）。
 *
 * 生命周期与托管约束：
 * - 依附于 [BookshelfSettingsRoute] 或 [CategoryManagementRoute] 页面条目导航栈托管。
 *
 * 并发与线程安全模型：
 * - 在 `viewModelScope` 中调度写盘协程，Room 事务与 DataStore 修改并发安全。
 */
class BookshelfSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val categoryRepository = RepositoryProvider.categoryRepository(application)
    private val settingsStore = RepositoryProvider.bookshelfSettingsStore(application)

    val settings: StateFlow<BookshelfSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BookshelfSettings()
    )

    /**
     * 更新书架视图呈现模式（网格 / 列表）。
     *
     * @param mode 视图模式枚举 [BookshelfViewMode]
     */
    fun setViewMode(mode: BookshelfViewMode) {
        viewModelScope.launch {
            settingsStore.updateViewMode(mode)
        }
    }

    /**
     * 更新网格模式下是否仅展示纯书封。
     *
     * @param coverOnly 是否仅展示封面
     */
    fun setCoverOnly(coverOnly: Boolean) {
        viewModelScope.launch {
            settingsStore.updateCoverOnly(coverOnly)
        }
    }

    /**
     * 更新轻触书籍卡片是否直接进入阅读器（为 false 时进入书籍详情页）。
     *
     * @param enabled 是否开启直达阅读
     */
    fun setDirectReading(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateDirectReading(enabled)
        }
    }

    /**
     * 更新是否启用文库本文学拟物光影与书芯纸叠截面。
     *
     * @param enabled 是否启用
     */
    fun setSkeuomorphicCover(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateSkeuomorphicCover(enabled)
        }
    }

    /**
     * 更新列表模式下是否展示阅读进度条。
     *
     * @param enabled 是否展示
     */
    fun setShowProgressIndicator(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateShowProgressIndicator(enabled)
        }
    }

    /**
     * 更新列表模式下是否展示卡片立体阴影。
     *
     * @param enabled 是否展示
     */
    fun setShowCardShadow(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateShowCardShadow(enabled)
        }
    }

    /**
     * 更新网格模式下列数布局。
     *
     * @param columns 列数（2~8）
     */
    fun setGridColumns(columns: Int) {
        viewModelScope.launch {
            settingsStore.updateGridColumns(columns)
        }
    }

    /**
     * 更新网格模式下书名是否最多允许折为两行展示。
     *
     * @param enabled 是否允许两行
     */
    fun setTwoLineTitle(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateTwoLineTitle(enabled)
        }
    }

    /**
     * 更新分类胶囊上是否展示书籍数量统计。
     *
     * @param showCount 是否展示数量
     */
    fun setShowCategoryCount(showCount: Boolean) {
        viewModelScope.launch {
            settingsStore.updateShowCategoryCount(showCount)
        }
    }

    /**
     * 更新书架下拉刷新时是否自动执行目录增量扫描。
     *
     * @param enabled 是否自动增量扫描
     */
    fun setRefreshAutoScan(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateRefreshAutoScan(enabled)
        }
    }

    /**
     * 更新书架下拉刷新时是否自动同步云端阅读快照。
     *
     * @param enabled 是否自动云端同步
     */
    fun setRefreshCloudSync(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateRefreshCloudSync(enabled)
        }
    }

    /**
     * 重命名自定义分类并原子同步更新数据库与 DataStore。
     *
     * @param oldName 旧分类名称
     * @param newName 新分类名称
     */
    fun renameCategory(oldName: String, newName: String) {
        viewModelScope.launch {
            categoryRepository.renameCategory(oldName, newName)
            settingsStore.renameCategory(oldName, newName)
        }
    }

    /**
     * 删除指定自定义分类并清理关联交叉引用。
     *
     * @param categoryName 待删除分类名称
     */
    fun deleteCategory(categoryName: String) {
        viewModelScope.launch {
            categoryRepository.deleteCategoryByName(categoryName)
            settingsStore.deleteCategory(categoryName)
        }
    }

    /**
     * 调整自定义分类的显示顺序。
     *
     * @param fromIndex 原始索引
     * @param toIndex 目标索引
     */
    fun moveCategory(fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            settingsStore.moveCategory(fromIndex, toIndex)
        }
    }

    /**
     * 新增一个自定义分类并同步持久化至数据库与 DataStore。
     *
     * @param categoryName 待新增分类名称
     */
    fun addCategory(categoryName: String) {
        val trimmed = categoryName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            categoryRepository.getOrCreateCategory(trimmed)
            settingsStore.addCategory(trimmed)
        }
    }
}
