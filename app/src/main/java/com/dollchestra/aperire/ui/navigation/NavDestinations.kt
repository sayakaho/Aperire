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
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.ui.MainScreen
import com.dollchestra.aperire.ui.library.BookDetailScreen
import com.dollchestra.aperire.ui.library.BookDetailViewModel
import com.dollchestra.aperire.ui.library.BookImportScreen
import com.dollchestra.aperire.ui.library.BookImportViewModel
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.reader.ReaderScreen
import com.dollchestra.aperire.ui.reader.ReaderViewModel
import com.dollchestra.aperire.ui.settings.AboutSettingsScreen
import com.dollchestra.aperire.ui.settings.AccountsSettingsScreen
import com.dollchestra.aperire.ui.settings.LicensesScreen
import com.dollchestra.aperire.ui.settings.AccountsSettingsViewModel
import com.dollchestra.aperire.ui.settings.AppearanceSettingsScreen
import com.dollchestra.aperire.ui.settings.AppearanceSettingsViewModel
import com.dollchestra.aperire.ui.settings.BookManagementSettingsScreen
import com.dollchestra.aperire.ui.settings.BookManagementSettingsViewModel
import com.dollchestra.aperire.ui.settings.BookshelfSettingsScreen
import com.dollchestra.aperire.ui.settings.BookshelfSettingsViewModel
import com.dollchestra.aperire.ui.settings.CategoryManagementScreen
import com.dollchestra.aperire.ui.settings.CustomCssEditorScreen
import com.dollchestra.aperire.ui.settings.PalettePreviewScreen
import com.dollchestra.aperire.ui.settings.ReaderFontSettingsScreen
import com.dollchestra.aperire.ui.settings.ReaderSettingsScreen
import com.dollchestra.aperire.ui.settings.StorageSettingsScreen

/**
 * 渲染常规页面栈（[RegularRoute]）中的单个页面条目。
 *
 * 依托 [AperireNavEntry] 提供的独立 [LocalViewModelStoreOwner] 与默认 [ViewModelProvider.AndroidViewModelFactory]，
 * 所有标准 AndroidViewModel 直接通过 `viewModel()` 实例化并与条目生命周期严格绑定。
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
                        onNavigateToImport = { navigateTo(BookshelfImportRoute) },
                        onNavigateToBookManagement = { navigateTo(BookManagementSettingsRoute) },
                        onNavigateToCategoryManagement = { navigateTo(CategoryManagementRoute) },
                        onNavigateToAppearance = { navigateTo(AppearanceSettingsRoute) },
                        onNavigateToBookshelfSettings = { navigateTo(BookshelfSettingsRoute) },
                        onNavigateToDataBackup = { navigateTo(StorageSettingsRoute) },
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

                BookshelfImportRoute -> {
                    val importViewModel: BookImportViewModel = viewModel()
                    BookImportScreen(
                        viewModel = importViewModel,
                        onBack = popBackStack,
                        onNavigateToSettings = { navigateTo(BookManagementSettingsRoute) }
                    )
                }

                is BookDetailRoute -> {
                    val detailFactory = remember(application, route.bookId) {
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                val bookRepo = AppDataRegistry.bookRepository(application)
                                val initialBook = bookRepo.peekBook(route.bookId)
                                    ?: bookshelfViewModel.books.value.find { it.id == route.bookId }
                                val initialProgress = bookRepo.peekProgress(route.bookId)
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

                StorageSettingsRoute -> {
                    StorageSettingsScreen(onBack = popBackStack)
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
                        onNavigateToFontSettings = { navigateTo(ReaderFontSettingsRoute) },
                    )
                }

                CustomCssEditorRoute -> {
                    CustomCssEditorScreen(onBack = popBackStack)
                }

                ReaderFontSettingsRoute -> {
                    ReaderFontSettingsScreen(onBack = popBackStack)
                }

                AboutSettingsRoute -> {
                    AboutSettingsScreen(
                        onBack = popBackStack,
                        onNavigateToLicenses = { navigateTo(LicensesRoute) },
                    )
                }

                LicensesRoute -> {
                    LicensesScreen(onBack = popBackStack)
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
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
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
                onNavigateToCustomCss = onNavigateToCustomCss,
                onNavigateToFontSettings = onNavigateToFontSettings,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                isParentTransitioning = isParentTransitioning,
                onCoverChapterChanged = onCoverChapterChanged,
            )
        }
    }
}
