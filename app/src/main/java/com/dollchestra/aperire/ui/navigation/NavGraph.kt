package com.dollchestra.aperire.ui.navigation

import android.app.Application
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.dollchestra.aperire.domain.model.AppearanceSettings
import com.dollchestra.aperire.ui.MainScreen
import com.dollchestra.aperire.ui.library.BookDetailScreen
import com.dollchestra.aperire.ui.library.BookDetailViewModel
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.motion.subSettingsComposable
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

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AperireNavGraph(
    navController: NavHostController,
    bookshelfViewModel: BookshelfViewModel = viewModel(),
    appearanceSettings: AppearanceSettings = AppearanceSettings()
) {
    val context = LocalContext.current
    val application = context.applicationContext as Application

    SharedTransitionLayout {
        NavHost(
            navController = navController,
            startDestination = BookshelfRoute,
            enterTransition = {
                fadeIn(animationSpec = MotionTokens.smoothPlacement())
            },
            exitTransition = {
                fadeOut(animationSpec = MotionTokens.smoothPlacement())
            },
            popEnterTransition = {
                fadeIn(animationSpec = MotionTokens.smoothPlacement())
            },
            popExitTransition = {
                fadeOut(animationSpec = MotionTokens.smoothPlacement())
            }
        ) {
            composable<BookshelfRoute>(
                popEnterTransition = { androidx.compose.animation.EnterTransition.None }
            ) {
                MainScreen(
                    onOpenBook = { bookId, chapterIndex, isOpeningAsCover ->
                        navController.navigate(ReaderRoute(bookId, chapterIndex, isOpeningAsCover))
                    },
                    onOpenBookDetail = { bookId ->
                        navController.navigate(BookDetailRoute(bookId))
                    },
                    onNavigateToBookManagement = {
                        navController.navigate(BookManagementSettingsRoute)
                    },
                    onNavigateToAppearance = {
                        navController.navigate(AppearanceSettingsRoute)
                    },
                    onNavigateToBookshelfSettings = {
                        navController.navigate(BookshelfSettingsRoute)
                    },
                    onNavigateToDataBackup = {
                        navController.navigate(DataBackupSettingsRoute)
                    },
                    onNavigateToReaderSettings = {
                        navController.navigate(ReaderSettingsRoute)
                    },
                    onNavigateToAbout = {
                        navController.navigate(AboutSettingsRoute)
                    },
                    onNavigateToAccounts = {
                        navController.navigate(AccountsSettingsRoute)
                    },
                    bookshelfViewModel = bookshelfViewModel,
                    appearanceSettings = appearanceSettings,
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this@composable
                )
            }

            composable<ReaderRoute>(
                enterTransition = { androidx.compose.animation.EnterTransition.None },
                exitTransition = { androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(60, easing = androidx.compose.animation.core.FastOutLinearInEasing)) },
                popEnterTransition = { androidx.compose.animation.EnterTransition.None },
                popExitTransition = { androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(60, easing = androidx.compose.animation.core.FastOutLinearInEasing)) }
            ) { backStackEntry ->
                val route = backStackEntry.toRoute<ReaderRoute>()
                val readerViewModel: ReaderViewModel = viewModel(
                    key = "ReaderViewModel_${route.bookId}_${route.initialChapterIndex}",
                    factory = ReaderViewModel.provideFactory(application, route.bookId, route.initialChapterIndex)
                )
                ReaderScreen(
                    viewModel = readerViewModel,
                    initialChapterIndex = route.initialChapterIndex,
                    isOpeningAsCover = route.isOpeningAsCover,
                    onBack = { navController.popBackStack() },
                    onNavigateToBookDetail = { bookId ->
                        navController.navigate(BookDetailRoute(bookId))
                    },
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this@composable
                )
            }

            composable<BookDetailRoute>(
                enterTransition = { fadeIn(animationSpec = MotionTokens.smoothPlacement()) },
                exitTransition = { fadeOut(animationSpec = MotionTokens.smoothPlacement()) },
                popEnterTransition = { fadeIn(animationSpec = MotionTokens.smoothPlacement()) },
                popExitTransition = { fadeOut(animationSpec = MotionTokens.smoothPlacement()) }
            ) { backStackEntry ->
                val route = backStackEntry.toRoute<BookDetailRoute>()
                val detailViewModel: BookDetailViewModel = viewModel(
                    key = "BookDetailViewModel_${route.bookId}",
                    factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                            return BookDetailViewModel(application, route.bookId) as T
                        }
                    }
                )
                BookDetailScreen(
                    viewModel = detailViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenReader = { bookId, chapterIndex ->
                        navController.navigate(ReaderRoute(bookId, chapterIndex))
                    },
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this@composable
                )
            }

            subSettingsComposable<AppearanceSettingsRoute> {
                val appearanceViewModel: AppearanceSettingsViewModel = viewModel(
                    factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                            return AppearanceSettingsViewModel(application) as T
                        }
                    }
                )
                AppearanceSettingsScreen(
                    viewModel = appearanceViewModel,
                    onBack = { navController.popBackStack() },
                    onNavigateToPalettePreview = { navController.navigate(PalettePreviewRoute) }
                )
            }

            subSettingsComposable<PalettePreviewRoute> {
                val appearanceViewModel: AppearanceSettingsViewModel = viewModel(
                    factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                            return AppearanceSettingsViewModel(application) as T
                        }
                    }
                )
                val settings by appearanceViewModel.settings.collectAsState()
                PalettePreviewScreen(
                    settings = settings,
                    onUpdateDarkMode = { mode -> appearanceViewModel.setDarkMode(mode) },
                    onBack = { navController.popBackStack() }
                )
            }

            subSettingsComposable<BookshelfSettingsRoute> {
                val bookshelfSettingsViewModel: BookshelfSettingsViewModel = viewModel(
                    factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                            return BookshelfSettingsViewModel(application) as T
                        }
                    }
                )
                BookshelfSettingsScreen(
                    viewModel = bookshelfSettingsViewModel,
                    onBack = { navController.popBackStack() },
                    onNavigateToCategoryManagement = { navController.navigate(CategoryManagementRoute) }
                )
            }

            subSettingsComposable<CategoryManagementRoute> {
                val bookshelfSettingsViewModel: BookshelfSettingsViewModel = viewModel(
                    factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                            return BookshelfSettingsViewModel(application) as T
                        }
                    }
                )
                CategoryManagementScreen(
                    viewModel = bookshelfSettingsViewModel,
                    onBack = { navController.popBackStack() }
                )
            }

            subSettingsComposable<DataBackupSettingsRoute> {
                DataBackupSettingsScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            subSettingsComposable<BookManagementSettingsRoute> {
                val bookManagementViewModel: BookManagementSettingsViewModel = viewModel(
                    factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                            return BookManagementSettingsViewModel(application) as T
                        }
                    }
                )
                BookManagementSettingsScreen(
                    viewModel = bookManagementViewModel,
                    onBack = { navController.popBackStack() }
                )
            }

            subSettingsComposable<ReaderSettingsRoute> {
                ReaderSettingsScreen(
                    onBack = { navController.popBackStack() },
                    onNavigateToCustomCss = { navController.navigate(CustomCssEditorRoute) }
                )
            }

            subSettingsComposable<CustomCssEditorRoute> {
                CustomCssEditorScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            subSettingsComposable<AboutSettingsRoute> {
                AboutSettingsScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            subSettingsComposable<AccountsSettingsRoute> {
                val accountsViewModel: AccountsSettingsViewModel = viewModel(
                    factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                            return AccountsSettingsViewModel(application) as T
                        }
                    }
                )
                AccountsSettingsScreen(
                    viewModel = accountsViewModel,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
