package com.dollchestra.aperire.ui.navigation

import android.app.Application
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.model.AppearanceSettings
import com.dollchestra.aperire.ui.MainScreen
import com.dollchestra.aperire.ui.library.BookDetailScreen
import com.dollchestra.aperire.ui.library.BookDetailViewModel
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.reader.ReaderScreen
import com.dollchestra.aperire.ui.reader.ReaderViewModel
import com.dollchestra.aperire.ui.settings.AboutSettingsScreen
import com.dollchestra.aperire.ui.settings.AccountsSettingsScreen
import com.dollchestra.aperire.ui.settings.AccountsSettingsViewModel
import com.dollchestra.aperire.ui.settings.AppearanceSettingsScreen
import com.dollchestra.aperire.ui.settings.AppearanceSettingsViewModel
import com.dollchestra.aperire.ui.settings.BookManagementSettingsScreen
import com.dollchestra.aperire.ui.settings.BookManagementSettingsViewModel
import com.dollchestra.aperire.ui.settings.BookshelfSettingsScreen
import com.dollchestra.aperire.ui.settings.BookshelfSettingsViewModel
import com.dollchestra.aperire.ui.settings.CategoryManagementScreen
import com.dollchestra.aperire.ui.settings.CustomCssEditorScreen
import com.dollchestra.aperire.ui.settings.DataBackupSettingsScreen
import com.dollchestra.aperire.ui.settings.PalettePreviewScreen
import com.dollchestra.aperire.ui.settings.ReaderSettingsScreen

/**
 * 渲染常规页面栈（[RegularRoute]）中的单个页面条目。
 *
 * 依托 [AperireNavEntry] 提供的独立 [LocalViewModelStoreOwner] 与默认 [ViewModelProvider.AndroidViewModelFactory]，
 * 所有标准 AndroidViewModel 直接通过 `viewModel()` 实例化并与条目生命周期严格绑定。
 *
 * @param entry 当前待渲染的常规页面栈路由条目
 * @param saveableStateHolder 用于持久化组件瞬时状态的 [SaveableStateHolder]
 * @param application 全局 [Application] 实例
 * @param bookshelfViewModel 全局书架状态 [BookshelfViewModel]
 * @param appearanceSettings 全局外观偏好与主题配置 [AppearanceSettings]
 * @param isMainScreenTopActive 当前书架主屏幕是否处于顶层可交互激活状态
 * @param navigateTo 前往指定目标路由的全局跳转调度函数
 * @param popBackStack 弹出栈顶页面的回退调度函数
 * @param sharedTransitionScope 全局共享元素转场作用域 [SharedTransitionScope]
 * @param coverAnimatedVisibilityScope 封面模式下的动画可见性作用域 [AnimatedVisibilityScope]
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun RenderRegularDestination(
    entry: AperireNavEntry<RegularRoute>,
    saveableStateHolder: SaveableStateHolder,
    application: Application,
    bookshelfViewModel: BookshelfViewModel,
    appearanceSettings: AppearanceSettings,
    isMainScreenTopActive: Boolean,
    navigateTo: (AperireRoute) -> Unit,
    popBackStack: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    coverAnimatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    CompositionLocalProvider(LocalViewModelStoreOwner provides entry) {
        saveableStateHolder.SaveableStateProvider(key = entry.key) {
            when (val route = entry.route) {
                BookshelfRoute -> {
                    MainScreen(
                        onOpenBook = { bookId, chapterIndex, isOpeningAsCover ->
                            navigateTo(ReaderRoute(bookId, chapterIndex, isOpeningAsCover))
                        },
                        onOpenBookDetail = { bookId ->
                            navigateTo(BookDetailRoute(bookId))
                        },
                        onNavigateToBookManagement = { navigateTo(BookManagementSettingsRoute) },
                        onNavigateToAppearance = { navigateTo(AppearanceSettingsRoute) },
                        onNavigateToBookshelfSettings = { navigateTo(BookshelfSettingsRoute) },
                        onNavigateToDataBackup = { navigateTo(DataBackupSettingsRoute) },
                        onNavigateToReaderSettings = { navigateTo(ReaderSettingsRoute) },
                        onNavigateToAbout = { navigateTo(AboutSettingsRoute) },
                        onNavigateToAccounts = { navigateTo(AccountsSettingsRoute) },
                        bookshelfViewModel = bookshelfViewModel,
                        appearanceSettings = appearanceSettings,
                        isTopActive = isMainScreenTopActive,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = coverAnimatedVisibilityScope,
                    )
                }

                is BookDetailRoute -> {
                    val detailFactory = remember(application, route.bookId) {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                val initialBook = BookRepository.getCachedBook(route.bookId)
                                    ?: bookshelfViewModel.books.value.find { it.id == route.bookId }
                                val initialProgress = BookRepository.getCachedProgress(route.bookId)
                                    ?: bookshelfViewModel.readingProgressMap.value[route.bookId]
                                return BookDetailViewModel(
                                    application = application,
                                    bookId = route.bookId,
                                    initialBook = initialBook,
                                    initialProgress = initialProgress,
                                ) as T
                            }
                        }
                    }
                    val detailViewModel: BookDetailViewModel = viewModel(
                        key = "BookDetailViewModel_${route.bookId}",
                        factory = detailFactory,
                    )
                    BookDetailScreen(
                        viewModel = detailViewModel,
                        onBack = popBackStack,
                        onOpenReader = { bookId, chapterIndex ->
                            navigateTo(ReaderRoute(bookId, chapterIndex))
                        },
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = coverAnimatedVisibilityScope,
                    )
                }

                AppearanceSettingsRoute -> {
                    val appearanceViewModel: AppearanceSettingsViewModel = viewModel()
                    AppearanceSettingsScreen(
                        viewModel = appearanceViewModel,
                        onBack = popBackStack,
                        onNavigateToPalettePreview = { navigateTo(PalettePreviewRoute) },
                    )
                }

                PalettePreviewRoute -> {
                    val appearanceViewModel: AppearanceSettingsViewModel = viewModel()
                    val settings by appearanceViewModel.settings.collectAsState()
                    PalettePreviewScreen(
                        settings = settings,
                        onUpdateDarkMode = { mode -> appearanceViewModel.setDarkMode(mode) },
                        onBack = popBackStack,
                    )
                }

                BookshelfSettingsRoute -> {
                    val bookshelfSettingsViewModel: BookshelfSettingsViewModel = viewModel()
                    BookshelfSettingsScreen(
                        viewModel = bookshelfSettingsViewModel,
                        onBack = popBackStack,
                        onNavigateToCategoryManagement = { navigateTo(CategoryManagementRoute) },
                    )
                }

                CategoryManagementRoute -> {
                    val bookshelfSettingsViewModel: BookshelfSettingsViewModel = viewModel()
                    CategoryManagementScreen(
                        viewModel = bookshelfSettingsViewModel,
                        onBack = popBackStack,
                    )
                }

                DataBackupSettingsRoute -> {
                    DataBackupSettingsScreen(onBack = popBackStack)
                }

                BookManagementSettingsRoute -> {
                    val bookManagementViewModel: BookManagementSettingsViewModel = viewModel()
                    BookManagementSettingsScreen(
                        viewModel = bookManagementViewModel,
                        onBack = popBackStack,
                    )
                }

                ReaderSettingsRoute -> {
                    ReaderSettingsScreen(
                        onBack = popBackStack,
                        onNavigateToCustomCss = { navigateTo(CustomCssEditorRoute) },
                    )
                }

                CustomCssEditorRoute -> {
                    CustomCssEditorScreen(onBack = popBackStack)
                }

                AboutSettingsRoute -> {
                    AboutSettingsScreen(onBack = popBackStack)
                }

                AccountsSettingsRoute -> {
                    val accountsViewModel: AccountsSettingsViewModel = viewModel()
                    AccountsSettingsScreen(
                        viewModel = accountsViewModel,
                        onBack = popBackStack,
                    )
                }
            }
        }
    }
}

/**
 * 渲染独立全屏阅读器舞台（[ReaderRoute]）条目。
 *
 * 依托 [AperireNavEntry] 构建隔离的 ViewModel 作用域，并注入专属于当前书籍与初始章节的 [ReaderViewModel]。
 *
 * @param readerEntry 当前待渲染的阅读器路由条目
 * @param saveableStateHolder 用于持久化组件瞬时状态的 [SaveableStateHolder]
 * @param application 全局 [Application] 实例
 * @param isParentTransitioning 父舞台容器是否正处于进退场转场动画进行时
 * @param onBack 关闭阅读器并回退上一级的回调函数
 * @param onNavigateToBookDetail 挂起阅读器并进入书籍详情页面的导航回调
 * @param onCoverChapterChanged 阅读器内部翻阅触发封面章节切换时的状态同步回调
 * @param sharedTransitionScope 全局共享元素转场作用域 [SharedTransitionScope]
 * @param animatedVisibilityScope 阅读器舞台的动画可见性作用域 [AnimatedVisibilityScope]
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun RenderReaderDestination(
    readerEntry: AperireNavEntry<ReaderRoute>,
    saveableStateHolder: SaveableStateHolder,
    application: Application,
    isParentTransitioning: Boolean,
    onBack: () -> Unit,
    onNavigateToBookDetail: (Long) -> Unit,
    onCoverChapterChanged: (Boolean) -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    CompositionLocalProvider(LocalViewModelStoreOwner provides readerEntry) {
        saveableStateHolder.SaveableStateProvider(key = readerEntry.key) {
            val route = readerEntry.route
            val readerFactory = remember(application, route.bookId, route.initialChapterIndex) {
                ReaderViewModel.provideFactory(
                    application,
                    route.bookId,
                    route.initialChapterIndex,
                )
            }
            val readerViewModel: ReaderViewModel = viewModel(
                key = "ReaderViewModel_${route.bookId}_${route.initialChapterIndex}",
                factory = readerFactory,
            )
            ReaderScreen(
                viewModel = readerViewModel,
                initialChapterIndex = route.initialChapterIndex,
                isOpeningAsCover = route.isOpeningAsCover,
                onBack = onBack,
                onNavigateToBookDetail = onNavigateToBookDetail,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                isParentTransitioning = isParentTransitioning,
                onCoverChapterChanged = onCoverChapterChanged,
            )
        }
    }
}
