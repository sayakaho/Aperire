package com.dollchestra.aperire.ui.library

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.rounded.AddToDrive
import androidx.compose.material.icons.rounded.AllInbox
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.CloudTransferStatus
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import com.dollchestra.aperire.domain.library.ImportSourceFilter
import kotlin.math.roundToInt
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.category.CategoryEditorSheet
import com.dollchestra.aperire.ui.components.import.CloudDirectoryPickerSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuAction
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuItem
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.EmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.LocalSegmentedListItemShapes
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedShapes
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

private val SECTION_GROUP_GAP = 8.dp
private val IMPORT_LEADING_SLOT_SIZE = 24.dp
private val CANDIDATE_PROGRESS_RING_SIZE = 22.dp
private val CANDIDATE_PROGRESS_STROKE = 2.2.dp
private const val STAGE_FADE_OUT_MS = 110
private val IMPORT_ITEM_FADE_OUT_SPEC = tween<Float>(durationMillis = STAGE_FADE_OUT_MS)
private val BUILTIN_DRIVE_ROOT_LABELS = setOf("我的云端硬盘", "My Drive", "マイドライブ")

internal sealed interface BookImportModal {
    data object None : BookImportModal
    data class Settings(
        val initialTab: BookImportSettingsTab = BookImportSettingsTab.Sort
    ) : BookImportModal
    data object CreateCategory : BookImportModal
    data class PickCloudDirectory(
        val serviceType: CloudServiceType
    ) : BookImportModal
}

private enum class ImportStageKind {
    Scanning,
    Importing,
    NoDirectories,
    Empty,
    Ready
}

private class RetainedStagePayload {
    var scanning: ImportWorkspaceStage.Scanning = ImportWorkspaceStage.Scanning()
    var importing: ImportWorkspaceStage.Importing = ImportWorkspaceStage.Importing()
    var ready: ImportWorkspaceStage.Ready? = null
}

internal fun resolveBookImportModalOnStage(
    current: BookImportModal,
    stage: ImportWorkspaceStage
): BookImportModal = if (stage is ImportWorkspaceStage.Importing) BookImportModal.None else current

internal fun openBookImportModal(
    current: BookImportModal,
    target: BookImportModal,
    stage: ImportWorkspaceStage
): BookImportModal {
    if (stage is ImportWorkspaceStage.Importing) return BookImportModal.None
    if (target == BookImportModal.None) return BookImportModal.None
    return if (current == BookImportModal.None) target else current
}

internal data class ImportFolderHeaderDisplay(
    val title: String,
    val showTrailingSlash: Boolean,
    val parentPath: String?
)

internal fun resolveImportFolderHeaderDisplay(
    rawPath: String,
    isFilePath: Boolean,
    serviceType: CloudServiceType?,
    currentDriveRootLabel: String = ""
): ImportFolderHeaderDisplay {
    if (!isFilePath) {
        return ImportFolderHeaderDisplay(
            title = rawPath,
            showTrailingSlash = false,
            parentPath = null
        )
    }
    val rawSegments = rawPath
        .split('/')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    if (rawSegments.isEmpty()) {
        return ImportFolderHeaderDisplay(
            title = "/",
            showTrailingSlash = false,
            parentPath = null
        )
    }

    val isDriveRootFirst = serviceType == CloudServiceType.GoogleDrive && (
        (currentDriveRootLabel.isNotEmpty() && rawSegments.first() == currentDriveRootLabel) ||
            rawSegments.first() in BUILTIN_DRIVE_ROOT_LABELS
    )

    if (isDriveRootFirst && rawSegments.size == 1) {
        return ImportFolderHeaderDisplay(
            title = rawSegments.first(),
            showTrailingSlash = false,
            parentPath = null
        )
    }

    val effectiveSegments = if (isDriveRootFirst) rawSegments.drop(1) else rawSegments
    val parentPath = if (effectiveSegments.size > 1) {
        effectiveSegments.dropLast(1).joinToString(" / ")
    } else {
        null
    }
    return ImportFolderHeaderDisplay(
        title = effectiveSegments.last(),
        showTrailingSlash = true,
        parentPath = parentPath
    )
}

@Composable
fun BookImportScreen(
    viewModel: BookImportViewModel,
    onBack: () -> Unit,
    onNavigateToSettings: () -> Unit = {},
    onNavigateToAccounts: () -> Unit = {},
    onOpenCloudTransfers: () -> Unit = {}
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()

    val scanDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                viewModel.addScanDirectory(it.toString())
            } catch (_: SecurityException) {}
        }
    }

    val excludedDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                viewModel.addExcludedDirectory(it.toString())
            } catch (_: SecurityException) {}
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.onFilesPicked(uris)
        }
    }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.refreshScan()
        }
    }

    BookImportContent(
        state = state,
        // Subscribe to the full library only while the category rule preview sheet is actually open.
        bookshelfBooksProvider = { viewModel.bookshelfBooks.collectAsState().value },
        onBack = onBack,
        onRefreshScan = viewModel::refreshScan,
        onOpenFilePicker = {
            filePicker.launch(
                arrayOf(
                    "text/plain",
                    "application/epub+zip",
                    "application/x-mobipocket-ebook",
                    "application/vnd.amazon.ebook",
                    "application/octet-stream",
                    "*/*"
                )
            )
        },
        onToggleSelectAll = viewModel::toggleSelectAllVisible,
        onSelectSourceFilter = viewModel::setSourceFilter,
        onToggleBook = viewModel::toggleBook,
        onToggleGroup = viewModel::toggleGroup,
        onToggleCategory = viewModel::toggleCategory,
        onConfirmImport = { viewModel.executeConfirmedImport(onBack) },
        onCreateCategory = { name, autoRule, onCreated ->
            viewModel.createCategoryForImport(
                name = name,
                autoRule = autoRule,
                onCreated = onCreated
            )
        },
        onUpdateImportGroupByDirectory = viewModel::updateImportGroupByDirectory,
        onUpdateImportSortBy = viewModel::updateImportSortBy,
        onUpdateImportSortOrder = viewModel::updateImportSortOrder,
        onUpdateHideImportedBooks = viewModel::updateHideImportedBooks,
        onToggleExtension = viewModel::toggleExtension,
        onMinFileSizeKbChange = viewModel::setMinFileSizeKb,
        onRequestAddScanDirectory = { scanDirLauncher.launch(null) },
        onRemoveScanDirectory = viewModel::removeScanDirectory,
        onAddCloudScanDirectory = viewModel::addCloudScanDirectory,
        onRemoveCloudScanDirectory = viewModel::removeCloudScanDirectory,
        onRequestAddExcludedDirectory = { excludedDirLauncher.launch(null) },
        onRemoveExcludedDirectory = viewModel::removeExcludedDirectory,
        onNavigateToAccounts = onNavigateToAccounts,
        onOpenCloudTransfers = onOpenCloudTransfers,
        onLaunchDriveAuth = {
            state.pendingDriveAuthIntent?.let { pending ->
                driveAuthLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookImportContent(
    state: BookImportUiState,
    modifier: Modifier = Modifier,
    bookshelfBooks: List<Book> = emptyList(),
    bookshelfBooksProvider: @Composable () -> List<Book> = { bookshelfBooks },
    allCategories: List<Category> = state.allCategories,
    mgmtSettings: BookManagementSettings = state.mgmtSettings,
    persistedUris: Set<String> = emptySet(),
    onBack: () -> Unit = {},
    onRefreshScan: () -> Unit = {},
    onOpenFilePicker: () -> Unit = {},
    onToggleSelectAll: () -> Unit = {},
    onSelectSourceFilter: (ImportSourceFilter) -> Unit = {},
    onToggleBook: (String, Boolean) -> Unit = { _, _ -> },
    onToggleGroup: (Set<String>, Boolean) -> Unit = { _, _ -> },
    onToggleCategory: (Long) -> Unit = {},
    onConfirmImport: () -> Unit = {},
    onCreateCategory: (String, CategoryAutoRule?, (Long) -> Unit) -> Unit = { _, _, _ -> },
    onUpdateImportGroupByDirectory: (Boolean) -> Unit = {},
    onUpdateImportSortBy: (ImportSortBy) -> Unit = {},
    onUpdateImportSortOrder: (ImportSortOrder) -> Unit = {},
    onUpdateHideImportedBooks: (Boolean) -> Unit = {},
    onToggleExtension: (String) -> Unit = {},
    onMinFileSizeKbChange: (Int) -> Unit = {},
    onRequestAddScanDirectory: () -> Unit = {},
    onRemoveScanDirectory: (String) -> Unit = {},
    onAddCloudScanDirectory: (CloudScanDirectory) -> Unit = {},
    onRemoveCloudScanDirectory: (String) -> Unit = {},
    onRequestAddExcludedDirectory: () -> Unit = {},
    onRemoveExcludedDirectory: (String) -> Unit = {},
    onNavigateToAccounts: () -> Unit = {},
    onOpenCloudTransfers: () -> Unit = {},
    onLaunchDriveAuth: () -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    var collapsedGroupKeys by remember { mutableStateOf(emptySet<String>()) }
    var activeModal by remember { mutableStateOf<BookImportModal>(BookImportModal.None) }
    val isImporting = state.stage is ImportWorkspaceStage.Importing
    LaunchedEffect(isImporting) {
        if (isImporting) {
            activeModal = BookImportModal.None
        }
    }
    val effectiveModal = resolveBookImportModalOnStage(activeModal, state.stage)

    val retainedPayload = remember { RetainedStagePayload() }
    val stageKind = when (val current = state.stage) {
        is ImportWorkspaceStage.Scanning -> {
            retainedPayload.scanning = current
            ImportStageKind.Scanning
        }
        is ImportWorkspaceStage.Importing -> {
            retainedPayload.importing = current
            ImportStageKind.Importing
        }
        ImportWorkspaceStage.NoDirectories -> ImportStageKind.NoDirectories
        ImportWorkspaceStage.Empty -> ImportStageKind.Empty
        is ImportWorkspaceStage.Ready -> {
            retainedPayload.ready = current
            ImportStageKind.Ready
        }
    }

    AperireScaffold(
        title = stringResource(R.string.bookshelf_import_cd),
        onBack = onBack,
        actions = {
            ImportTopBarActions(
                canSelect = !state.isBusy && state.visibleSelectableUris.isNotEmpty(),
                isAllSelected = !state.isBusy && state.isAllVisibleSelected,
                isBusy = state.isBusy,
                isImporting = isImporting,
                onToggleSelectAll = onToggleSelectAll,
                onRefreshScan = onRefreshScan,
                onOpenSettings = {
                    activeModal = openBookImportModal(
                        current = activeModal,
                        target = BookImportModal.Settings(BookImportSettingsTab.Sort),
                        stage = state.stage
                    )
                }
            )
        },
        bottomBar = {
            ImportBottomBar(
                isImporting = isImporting,
                selectedSourceFilter = state.selectedSourceFilter,
                selectedBookCount = state.selectedUris.size,
                selectedCategoryIds = state.selectedCategoryIds,
                categories = allCategories,
                importEnabled = state.selectedUris.isNotEmpty() && !state.isBusy,
                onSelectSourceFilter = onSelectSourceFilter,
                onToggleCategory = onToggleCategory,
                onAddCategoryClick = {
                    activeModal = openBookImportModal(
                        current = activeModal,
                        target = BookImportModal.CreateCategory,
                        stage = state.stage
                    )
                },
                onConfirmImport = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onConfirmImport()
                }
            )
        },
        modifier = modifier,
    ) { contentPadding ->
        AnimatedContent(
            targetState = stageKind,
            transitionSpec = {
                val enter = if (targetState == ImportStageKind.Ready) {
                    fadeIn(animationSpec = MotionTokens.smoothPlacement()) +
                        slideInVertically(animationSpec = MotionTokens.smoothPlacement()) { it / 20 }
                } else {
                    fadeIn(animationSpec = MotionTokens.smoothPlacement())
                }
                enter.togetherWith(
                    fadeOut(animationSpec = tween(durationMillis = STAGE_FADE_OUT_MS))
                )
            },
            label = "import_stage_transition",
            modifier = Modifier.fillMaxSize()
        ) { targetKind ->
            when (targetKind) {
                ImportStageKind.Scanning -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding)
                    ) {
                        WorkspaceLoadingIndicator(
                            stage = (state.stage as? ImportWorkspaceStage.Scanning) ?: retainedPayload.scanning
                        )
                    }
                }
                ImportStageKind.Importing -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding)
                    ) {
                        WorkspaceLoadingIndicator(
                            stage = (state.stage as? ImportWorkspaceStage.Importing) ?: retainedPayload.importing
                        )
                    }
                }
                ImportStageKind.NoDirectories -> {
                    ImportEmptyStageContainer(
                        contentPadding = contentPadding,
                        title = stringResource(R.string.book_management_scan_dirs_empty),
                        icon = Icons.Default.FolderOff,
                        decoration = EmptyStateDecoration.Stacked,
                        primaryLabel = stringResource(R.string.book_management_add_scan_dir),
                        primaryIcon = Icons.Default.Add,
                        onPrimaryClick = {
                            activeModal = openBookImportModal(
                                current = activeModal,
                                target = BookImportModal.Settings(BookImportSettingsTab.Directories),
                                stage = state.stage
                            )
                        },
                        onOpenFilePicker = onOpenFilePicker
                    )
                }
                ImportStageKind.Empty -> {
                    val isDriveAuthNeeded = state.pendingDriveAuthIntent != null &&
                        (state.selectedSourceFilter == ImportSourceFilter.All ||
                            state.selectedSourceFilter == ImportSourceFilter.GoogleDrive)
                    val emptyPrimaryLabel = when {
                        isDriveAuthNeeded -> stringResource(R.string.cloud_import_drive_auth_action)
                        state.selectedSourceFilter == ImportSourceFilter.WebDAV && !state.isWebDavConfigured ->
                            stringResource(R.string.cloud_import_configure_accounts)
                        state.selectedSourceFilter == ImportSourceFilter.GoogleDrive && !state.isGoogleDriveConfigured ->
                            stringResource(R.string.cloud_import_configure_accounts)
                        state.selectedSourceFilter == ImportSourceFilter.WebDAV &&
                            mgmtSettings.cloudScanDirectories.none { it.serviceType == CloudServiceType.WebDAV } ->
                            stringResource(R.string.cloud_import_add_webdav_dir)
                        state.selectedSourceFilter == ImportSourceFilter.GoogleDrive &&
                            mgmtSettings.cloudScanDirectories.none { it.serviceType == CloudServiceType.GoogleDrive } ->
                            stringResource(R.string.cloud_import_add_drive_dir)
                        else -> stringResource(R.string.bookshelf_import_settings_title)
                    }
                    val emptyPrimaryIcon = when {
                        isDriveAuthNeeded -> Icons.Rounded.LockOpen
                        state.selectedSourceFilter == ImportSourceFilter.WebDAV ||
                            state.selectedSourceFilter == ImportSourceFilter.GoogleDrive -> Icons.Default.Add
                        else -> Icons.Default.Tune
                    }
                    ImportEmptyStageContainer(
                        contentPadding = contentPadding,
                        title = if (isDriveAuthNeeded) {
                            stringResource(R.string.cloud_import_drive_auth_title)
                        } else {
                            stringResource(R.string.bookshelf_import_scan_none)
                        },
                        icon = if (isDriveAuthNeeded) Icons.Rounded.LockOpen else Icons.Default.Search,
                        decoration = EmptyStateDecoration.Radar,
                        primaryLabel = emptyPrimaryLabel,
                        primaryIcon = emptyPrimaryIcon,
                        onPrimaryClick = {
                            when {
                                isDriveAuthNeeded -> onLaunchDriveAuth()
                                state.selectedSourceFilter == ImportSourceFilter.WebDAV && !state.isWebDavConfigured ->
                                    onNavigateToAccounts()
                                state.selectedSourceFilter == ImportSourceFilter.GoogleDrive && !state.isGoogleDriveConfigured ->
                                    onNavigateToAccounts()
                                state.selectedSourceFilter == ImportSourceFilter.WebDAV &&
                                    mgmtSettings.cloudScanDirectories.none { it.serviceType == CloudServiceType.WebDAV } -> {
                                    activeModal = openBookImportModal(
                                        current = activeModal,
                                        target = BookImportModal.PickCloudDirectory(CloudServiceType.WebDAV),
                                        stage = state.stage
                                    )
                                }
                                state.selectedSourceFilter == ImportSourceFilter.GoogleDrive &&
                                    mgmtSettings.cloudScanDirectories.none { it.serviceType == CloudServiceType.GoogleDrive } -> {
                                    activeModal = openBookImportModal(
                                        current = activeModal,
                                        target = BookImportModal.PickCloudDirectory(CloudServiceType.GoogleDrive),
                                        stage = state.stage
                                    )
                                }
                                else -> {
                                    activeModal = openBookImportModal(
                                        current = activeModal,
                                        target = BookImportModal.Settings(BookImportSettingsTab.Filter),
                                        stage = state.stage
                                    )
                                }
                            }
                        },
                        onOpenFilePicker = onOpenFilePicker
                    )
                }
                ImportStageKind.Ready -> {
                    val readyStage = (state.stage as? ImportWorkspaceStage.Ready) ?: retainedPayload.ready
                    if (readyStage != null) {
                        ImportCandidateList(
                            layout = readyStage.layout,
                            selectedUris = state.selectedUris,
                            collapsedGroupKeys = collapsedGroupKeys,
                            filePickerEnabled = !state.isBusy,
                            isCloudScanning = state.isCloudScanning,
                            hasPendingDriveAuth = state.pendingDriveAuthIntent != null,
                            cloudScanErrors = state.cloudScanErrors,
                            contentPadding = contentPadding,
                            onOpenFilePicker = onOpenFilePicker,
                            onLaunchDriveAuth = onLaunchDriveAuth,
                            onToggleExpandGroup = { key ->
                                collapsedGroupKeys = if (key in collapsedGroupKeys) {
                                    collapsedGroupKeys - key
                                } else {
                                    collapsedGroupKeys + key
                                }
                            },
                            onToggleBook = onToggleBook,
                            onToggleGroup = onToggleGroup,
                            onOpenCloudTransfers = onOpenCloudTransfers
                        )
                    }
                }
            }
        }
    }

    when (val modal = effectiveModal) {
        BookImportModal.None -> Unit
        BookImportModal.CreateCategory -> {
            val modalBooks = bookshelfBooksProvider()
            val existingNames = remember(allCategories) { allCategories.map { it.name }.toSet() }
            CategoryEditorSheet(
                books = modalBooks,
                existingCategoryNames = existingNames,
                onDismissRequest = { activeModal = BookImportModal.None },
                onConfirm = { result ->
                    onCreateCategory(result.name, result.autoRule) { _ -> }
                    activeModal = BookImportModal.None
                }
            )
        }
        is BookImportModal.Settings -> {
            val sheetContext = LocalContext.current
            val resolvedPersistedUris = remember(sheetContext, mgmtSettings.scanDirectories, persistedUris) {
                if (persistedUris.isNotEmpty()) {
                    persistedUris
                } else {
                    runCatching {
                        sheetContext.contentResolver.persistedUriPermissions
                            .filter { it.isReadPermission }
                            .map { it.uri.toString() }
                            .toSet()
                    }.getOrNull() ?: emptySet()
                }
            }
            BookImportSettingsBottomSheet(
                settings = mgmtSettings,
                initialTab = modal.initialTab,
                persistedUris = resolvedPersistedUris,
                isWebDavConfigured = state.isWebDavConfigured,
                isGoogleConfigured = state.isGoogleDriveConfigured,
                onImportGroupByDirectoryChange = onUpdateImportGroupByDirectory,
                onImportSortByChange = onUpdateImportSortBy,
                onImportSortOrderChange = onUpdateImportSortOrder,
                onHideImportedBooksChange = onUpdateHideImportedBooks,
                onToggleExtension = onToggleExtension,
                onMinFileSizeKbChange = onMinFileSizeKbChange,
                onRequestAddScanDirectory = onRequestAddScanDirectory,
                onRemoveScanDirectory = onRemoveScanDirectory,
                onRequestAddCloudScanDirectory = { serviceType ->
                    activeModal = BookImportModal.PickCloudDirectory(serviceType)
                },
                onRemoveCloudScanDirectory = onRemoveCloudScanDirectory,
                onNavigateToAccounts = {
                    activeModal = BookImportModal.None
                    onNavigateToAccounts()
                },
                onRequestAddExcludedDirectory = onRequestAddExcludedDirectory,
                onRemoveExcludedDirectory = onRemoveExcludedDirectory,
                onDismissRequest = { activeModal = BookImportModal.None }
            )
        }
        is BookImportModal.PickCloudDirectory -> {
            CloudDirectoryPickerSheet(
                serviceType = modal.serviceType,
                onDirectorySelected = { dir ->
                    onAddCloudScanDirectory(dir)
                    activeModal = BookImportModal.None
                },
                onDismissRequest = { activeModal = BookImportModal.None }
            )
        }
    }
}

@Composable
private fun ImportTopBarActions(
    canSelect: Boolean,
    isAllSelected: Boolean,
    isBusy: Boolean,
    isImporting: Boolean,
    onToggleSelectAll: () -> Unit,
    onRefreshScan: () -> Unit,
    onOpenSettings: () -> Unit
) {
    IconButton(
        onClick = onToggleSelectAll,
        enabled = canSelect
    ) {
        Icon(
            imageVector = if (isAllSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
            contentDescription = stringResource(
                if (isAllSelected) R.string.book_import_select_none else R.string.book_import_select_all
            ),
            tint = if (isAllSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }

    IconButton(
        onClick = onRefreshScan,
        enabled = !isBusy
    ) {
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = stringResource(R.string.book_import_rescan),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    IconButton(
        onClick = onOpenSettings,
        enabled = !isImporting
    ) {
        Icon(
            imageVector = Icons.Default.Tune,
            contentDescription = stringResource(R.string.bookshelf_import_settings_title),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ImportBottomBar(
    isImporting: Boolean,
    selectedSourceFilter: ImportSourceFilter,
    selectedBookCount: Int,
    selectedCategoryIds: Set<Long>,
    categories: List<Category>,
    importEnabled: Boolean,
    onSelectSourceFilter: (ImportSourceFilter) -> Unit,
    onToggleCategory: (Long) -> Unit,
    onAddCategoryClick: () -> Unit,
    onConfirmImport: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ImportSourceMenuButton(
                selectedSourceFilter = selectedSourceFilter,
                enabled = !isImporting,
                onSelectSourceFilter = onSelectSourceFilter
            )

            ImportSplitButton(
                selectedBookCount = selectedBookCount,
                selectedCategoryCount = selectedCategoryIds.size,
                categories = categories,
                selectedCategoryIds = selectedCategoryIds,
                onToggleCategory = onToggleCategory,
                onAddCategoryClick = onAddCategoryClick,
                onConfirmImport = onConfirmImport,
                enabled = importEnabled
            )
        }
    }
}

@Composable
private fun ImportSourceMenuButton(
    selectedSourceFilter: ImportSourceFilter,
    enabled: Boolean,
    onSelectSourceFilter: (ImportSourceFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val arrowRotation by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "source_filter_arrow_rotation"
    )

    Box(modifier = modifier) {
        TextButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                menuExpanded = !menuExpanded
            },
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = selectedSourceFilter.sourceIcon(),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(selectedSourceFilter.labelRes()),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(2.dp))
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = stringResource(R.string.cloud_import_source_menu_title),
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer {
                        rotationZ = arrowRotation
                        transformOrigin = TransformOrigin.Center
                    }
            )
        }

        AperirePopoverMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            title = stringResource(R.string.cloud_import_source_menu_title),
            alignment = PopoverAlignment.Start,
            width = 220.dp,
            gap = 8.dp,
            maxHeight = 260.dp,
        ) {
            ImportSourceFilter.entries.forEach { option ->
                AperireMenuItem(
                    text = stringResource(option.labelRes()),
                    selected = option == selectedSourceFilter,
                    onClick = {
                        menuExpanded = false
                        onSelectSourceFilter(option)
                    }
                )
            }
        }
    }
}

private fun ImportSourceFilter.labelRes(): Int = when (this) {
    ImportSourceFilter.All -> R.string.cloud_import_source_all
    ImportSourceFilter.Local -> R.string.cloud_import_source_local
    ImportSourceFilter.WebDAV -> R.string.cloud_import_source_webdav
    ImportSourceFilter.GoogleDrive -> R.string.cloud_import_source_google_drive
}

private fun ImportSourceFilter.sourceIcon() = when (this) {
    ImportSourceFilter.All -> Icons.Rounded.AllInbox
    ImportSourceFilter.Local -> Icons.Rounded.Smartphone
    ImportSourceFilter.WebDAV -> Icons.Rounded.Cloud
    ImportSourceFilter.GoogleDrive -> Icons.Rounded.AddToDrive
}

private fun CloudServiceType.labelRes(): Int = when (this) {
    CloudServiceType.WebDAV -> R.string.cloud_import_source_webdav
    CloudServiceType.GoogleDrive -> R.string.cloud_import_source_google_drive
}

private fun CloudServiceType.sourceIcon() = when (this) {
    CloudServiceType.WebDAV -> Icons.Rounded.Cloud
    CloudServiceType.GoogleDrive -> Icons.Rounded.AddToDrive
}

@Composable
private fun ImportEmptyStageContainer(
    contentPadding: PaddingValues,
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    decoration: EmptyStateDecoration,
    primaryLabel: String,
    primaryIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onPrimaryClick: () -> Unit,
    onOpenFilePicker: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
    ) {
        ExpressiveEmptyState(
            title = title,
            icon = icon,
            decoration = decoration,
            action = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .width(IntrinsicSize.Max)
                        .widthIn(min = 160.dp)
                ) {
                    Button(
                        onClick = onPrimaryClick,
                        shape = PillShape,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = primaryIcon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = primaryLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenFilePicker,
                        shape = PillShape,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.bookshelf_import_from_file_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportCandidateList(
    layout: ImportListLayout,
    selectedUris: Set<String>,
    collapsedGroupKeys: Set<String>,
    filePickerEnabled: Boolean,
    isCloudScanning: Boolean,
    hasPendingDriveAuth: Boolean,
    cloudScanErrors: Map<CloudServiceType, String>,
    contentPadding: PaddingValues,
    onOpenFilePicker: () -> Unit,
    onLaunchDriveAuth: () -> Unit,
    onToggleExpandGroup: (String) -> Unit,
    onToggleBook: (String, Boolean) -> Unit,
    onToggleGroup: (Set<String>, Boolean) -> Unit,
    onOpenCloudTransfers: () -> Unit = {}
) {
    val manualGroupLabel = stringResource(R.string.book_import_files_group)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        item(key = "_import_from_file_button", contentType = "file_picker_button") {
            FilePickerButton(
                onClick = onOpenFilePicker,
                enabled = filePickerEnabled,
                modifier = Modifier.padding(bottom = SECTION_GROUP_GAP)
            )
        }

        if (isCloudScanning) {
            item(key = "_cloud_scanning_banner", contentType = "cloud_status_banner") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = importItemModifier(addBottomGap = true)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.cloud_import_scanning_cloud),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LinearWavyProgressIndicator(
                            wavelength = 24.dp,
                            waveSpeed = 12.dp,
                            amplitude = 0.8f,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        if (hasPendingDriveAuth) {
            item(key = "_drive_auth_banner", contentType = "cloud_status_banner") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = importItemModifier(addBottomGap = true)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.cloud_import_drive_auth_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = onLaunchDriveAuth,
                            shape = PillShape
                        ) {
                            Text(text = stringResource(R.string.cloud_import_drive_auth_action))
                        }
                    }
                }
            }
        }

        if (cloudScanErrors.isNotEmpty()) {
            item(key = "_cloud_error_banner", contentType = "cloud_status_banner") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    modifier = importItemModifier(addBottomGap = true)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.cloud_import_scan_partial_error),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        when (layout) {
            is ImportListLayout.Grouped -> {
                val hasStandaloneSection = layout.standaloneBooks.isNotEmpty()
                val hasFolderGroups = layout.groups.isNotEmpty()

                if (layout.manualBooks.isNotEmpty()) {
                    importFolderSection(
                        sectionKey = "_manual",
                        folderName = manualGroupLabel,
                        books = layout.manualBooks,
                        selectableUris = layout.manualSelectableUris,
                        isFilePath = false,
                        isExpanded = "_manual" !in collapsedGroupKeys,
                        addSectionBottomGap = hasStandaloneSection || hasFolderGroups,
                        selectedUris = selectedUris,
                        onToggleExpand = { onToggleExpandGroup("_manual") },
                        onToggleBook = onToggleBook,
                        onToggleAllInGroup = onToggleGroup,
                        onOpenCloudTransfers = onOpenCloudTransfers
                    )
                }

                if (hasStandaloneSection) {
                    if (hasFolderGroups) {
                        importFolderSection(
                            sectionKey = "/",
                            folderName = "/",
                            books = layout.standaloneBooks,
                            selectableUris = layout.standaloneSelectableUris,
                            isFilePath = true,
                            isExpanded = "/" !in collapsedGroupKeys,
                            addSectionBottomGap = true,
                            selectedUris = selectedUris,
                            onToggleExpand = { onToggleExpandGroup("/") },
                            onToggleBook = onToggleBook,
                            onToggleAllInGroup = onToggleGroup,
                            onOpenCloudTransfers = onOpenCloudTransfers
                        )
                    } else {
                        itemsIndexed(
                            items = layout.standaloneBooks,
                            key = { _, book -> book.uriString },
                            contentType = { _, _ -> "import_candidate_book" }
                        ) { index, book ->
                            BookCandidateListItem(
                                book = book,
                                isChecked = book.uriString in selectedUris,
                                shapes = ListItemDefaults.expressiveSegmentedShapes(
                                    index = index,
                                    count = layout.standaloneBooks.size
                                ),
                                onToggle = { checked -> onToggleBook(book.uriString, checked) },
                                onOpenCloudTransfers = onOpenCloudTransfers,
                                modifier = importItemModifier()
                            )
                        }
                    }
                }

                layout.groups.forEachIndexed { groupIdx, group ->
                    val isLastGroup = groupIdx == layout.groups.lastIndex
                    val sectionKey = group.serviceType?.let { "${it.name}:${group.directoryName}" } ?: group.directoryName
                    importFolderSection(
                        sectionKey = sectionKey,
                        folderName = group.directoryName,
                        books = group.books,
                        selectableUris = group.selectableUris,
                        isFilePath = true,
                        serviceType = group.serviceType,
                        isExpanded = sectionKey !in collapsedGroupKeys,
                        addSectionBottomGap = !isLastGroup,
                        selectedUris = selectedUris,
                        onToggleExpand = { onToggleExpandGroup(sectionKey) },
                        onToggleBook = onToggleBook,
                        onToggleAllInGroup = onToggleGroup,
                        onOpenCloudTransfers = onOpenCloudTransfers
                    )
                }
            }
            is ImportListLayout.Flat -> {
                itemsIndexed(
                    items = layout.books,
                    key = { _, book -> book.uriString },
                    contentType = { _, _ -> "import_candidate_book" }
                ) { index, book ->
                    BookCandidateListItem(
                        book = book,
                        isChecked = book.uriString in selectedUris,
                        shapes = ListItemDefaults.expressiveSegmentedShapes(
                            index = index,
                            count = layout.books.size
                        ),
                        onToggle = { checked -> onToggleBook(book.uriString, checked) },
                        onOpenCloudTransfers = onOpenCloudTransfers,
                        modifier = importItemModifier()
                    )
                }
            }
        }
    }
}

private fun LazyItemScope.importItemModifier(
    addBottomGap: Boolean = false
): Modifier = Modifier
    .fillMaxWidth()
    .animateItem(
        fadeInSpec = MotionTokens.SmoothPlacementFloat,
        placementSpec = MotionTokens.SmoothPlacementIntOffset,
        fadeOutSpec = IMPORT_ITEM_FADE_OUT_SPEC
    )
    .then(
        if (addBottomGap) Modifier.padding(bottom = SECTION_GROUP_GAP)
        else Modifier
    )

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.importFolderSection(
    sectionKey: String,
    folderName: String,
    books: List<ImportCandidateBook>,
    selectableUris: Set<String>,
    isFilePath: Boolean,
    isExpanded: Boolean,
    addSectionBottomGap: Boolean,
    selectedUris: Set<String>,
    onToggleExpand: () -> Unit,
    onToggleBook: (String, Boolean) -> Unit,
    onToggleAllInGroup: (Set<String>, Boolean) -> Unit,
    serviceType: CloudServiceType? = null,
    onOpenCloudTransfers: () -> Unit = {}
) {
    item(key = "hdr_$sectionKey", contentType = "import_group_header") {
        val selectedCount = remember(selectedUris, selectableUris) {
            var count = 0
            for (uri in selectableUris) {
                if (uri in selectedUris) count++
            }
            count
        }
        ImportFolderHeaderItem(
            folderName = folderName,
            totalBookCount = books.size,
            selectableCount = selectableUris.size,
            selectedCount = selectedCount,
            isFilePath = isFilePath,
            serviceType = serviceType,
            isExpanded = isExpanded,
            onToggleExpand = onToggleExpand,
            onToggleAll = { selectAll -> onToggleAllInGroup(selectableUris, selectAll) },
            modifier = importItemModifier(addBottomGap = !isExpanded && addSectionBottomGap)
        )
    }

    if (isExpanded) {
        val totalSectionCount = 1 + books.size
        itemsIndexed(
            items = books,
            key = { _, book -> "${sectionKey}_${book.uriString}" },
            contentType = { _, _ -> "import_candidate_book" }
        ) { subIndex, book ->
            val isLast = subIndex == books.lastIndex
            BookCandidateListItem(
                book = book,
                isChecked = book.uriString in selectedUris,
                shapes = ListItemDefaults.expressiveSegmentedShapes(
                    index = subIndex + 1,
                    count = totalSectionCount
                ),
                onToggle = { checked -> onToggleBook(book.uriString, checked) },
                onOpenCloudTransfers = onOpenCloudTransfers,
                modifier = importItemModifier(addBottomGap = isLast && addSectionBottomGap)
            )
        }
    }
}

@Composable
private fun FilePickerButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = PillShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primary
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        enabled = enabled
    ) {
        Icon(
            imageVector = Icons.Default.FileOpen,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.bookshelf_import_from_file_title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WorkspaceLoadingIndicator(
    stage: ImportWorkspaceStage,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp)
    ) {
        ContainedLoadingIndicator()

        Spacer(modifier = Modifier.height(20.dp))

        val titleText = when (stage) {
            is ImportWorkspaceStage.Scanning -> stringResource(R.string.bookshelf_sync_scanning)
            is ImportWorkspaceStage.Importing -> stringResource(R.string.bookshelf_sync_importing)
            else -> ""
        }

        Text(
            text = titleText,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )

        val showCountPill = when (stage) {
            is ImportWorkspaceStage.Scanning -> stage.scannedCount > 0
            is ImportWorkspaceStage.Importing -> stage.totalCount > 0
            else -> false
        }

        AnimatedVisibility(
            visible = showCountPill,
            enter = fadeIn(animationSpec = MotionTokens.smoothPlacement()) +
                scaleIn(
                    initialScale = 0.8f,
                    animationSpec = MotionTokens.bouncyInteractive()
                ),
            exit = fadeOut(animationSpec = MotionTokens.smoothPlacement()) +
                scaleOut(
                    targetScale = 0.8f,
                    animationSpec = MotionTokens.smoothPlacement()
                )
        ) {
            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(top = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    when (stage) {
                        is ImportWorkspaceStage.Scanning -> {
                            val token = "\u0000"
                            val formatted = pluralStringResource(
                                R.plurals.bookshelf_sync_scanned_count,
                                stage.scannedCount,
                                token
                            )
                            val parts = formatted.split(token, limit = 2)
                            val prefix = parts.getOrNull(0).orEmpty()
                            val suffix = parts.getOrNull(1).orEmpty()
                            if (prefix.isNotEmpty()) {
                                Text(
                                    text = prefix,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            NumberTickerText(
                                count = stage.scannedCount,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                label = "workspace_scanning_number_ticker"
                            )
                            if (suffix.isNotEmpty()) {
                                Text(
                                    text = suffix,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        is ImportWorkspaceStage.Importing -> {
                            NumberTickerText(
                                count = stage.processedCount,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                label = "workspace_importing_number_ticker"
                            )
                            Text(
                                text = " / ${stage.totalCount}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportFolderHeaderItem(
    folderName: String,
    totalBookCount: Int,
    selectableCount: Int,
    selectedCount: Int,
    isFilePath: Boolean,
    serviceType: CloudServiceType?,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleAll: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val toggleState = when {
        selectableCount == 0 -> ToggleableState.Off
        selectedCount == selectableCount -> ToggleableState.On
        selectedCount > 0 -> ToggleableState.Indeterminate
        else -> ToggleableState.Off
    }

    val arrowRotationState = animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "folder_arrow_rotation"
    )

    val morphProgressState = animateFloatAsState(
        targetValue = if (isExpanded && totalBookCount > 0) 0f else 1f,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioNoBouncy
        ),
        label = "folder_bottom_corner_morph"
    )

    val defaultShapes = ListItemDefaults.shapes()
    val baseHeaderShapes = remember(defaultShapes) {
        defaultShapes.copy(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = 4.dp,
                bottomEnd = 4.dp
            )
        )
    }

    val driveRootLabel = stringResource(R.string.cloud_import_drive_root)
    val serviceLabel = serviceType?.let { stringResource(it.labelRes()) }
    val headerDisplay = remember(folderName, isFilePath, serviceType, driveRootLabel) {
        resolveImportFolderHeaderDisplay(
            rawPath = folderName,
            isFilePath = isFilePath,
            serviceType = serviceType,
            currentDriveRootLabel = driveRootLabel
        )
    }

    val slashColor = MaterialTheme.colorScheme.outline
    val titleAnnotated = remember(headerDisplay, slashColor) {
        buildAnnotatedString {
            if (headerDisplay.title == "/") {
                withStyle(SpanStyle(color = slashColor, fontWeight = FontWeight.Normal)) {
                    append("/")
                }
            } else {
                append(headerDisplay.title)
                if (headerDisplay.showTrailingSlash) {
                    withStyle(SpanStyle(color = slashColor, fontWeight = FontWeight.Normal)) {
                        append("/")
                    }
                }
            }
        }
    }

    val canToggle = selectableCount > 0
    val toggleFolder = { onToggleAll(toggleState != ToggleableState.On) }
    val subtitleText = headerDisplay.parentPath ?: serviceLabel

    ExpressiveSegmentedListItem(
        onClick = onToggleExpand,
        onLongClick = if (canToggle) toggleFolder else null,
        shapes = baseHeaderShapes,
        leadingContent = {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides IMPORT_LEADING_SLOT_SIZE) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(IMPORT_LEADING_SLOT_SIZE)
                ) {
                    TriStateCheckbox(
                        state = toggleState,
                        onClick = toggleFolder,
                        enabled = canToggle
                    )
                }
            }
        },
        content = {
            Text(
                text = titleAnnotated,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = if (serviceType != null || subtitleText != null) {
            {
                ImportFolderSubtitle(
                    serviceType = serviceType,
                    serviceLabel = serviceLabel,
                    subtitleText = subtitleText,
                    describeServiceIcon = headerDisplay.parentPath != null
                )
            }
        } else {
            null
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ImportFolderCountBadge(
                    toggleState = toggleState,
                    selectedCount = selectedCount,
                    totalBookCount = totalBookCount
                )

                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = arrowRotationState.value }
                )
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val bottomRadius = lerp(4.dp.toPx(), 16.dp.toPx(), morphProgressState.value)
                val topRadius = 16.dp.toPx()
                shape = RoundedCornerShape(
                    topStart = topRadius,
                    topEnd = topRadius,
                    bottomStart = bottomRadius,
                    bottomEnd = bottomRadius
                )
                clip = true
            }
    )
}

@Composable
private fun ImportFolderSubtitle(
    serviceType: CloudServiceType?,
    serviceLabel: String?,
    subtitleText: String?,
    describeServiceIcon: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (serviceType != null) {
            Icon(
                imageVector = serviceType.sourceIcon(),
                contentDescription = if (describeServiceIcon) serviceLabel else null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
        }
        if (!subtitleText.isNullOrEmpty()) {
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.StartEllipsis
            )
        }
    }
}

@Composable
private fun ImportFolderCountBadge(
    toggleState: ToggleableState,
    selectedCount: Int,
    totalBookCount: Int
) {
    Surface(
        shape = PillShape,
        color = when (toggleState) {
            ToggleableState.On -> MaterialTheme.colorScheme.primaryContainer
            ToggleableState.Indeterminate -> MaterialTheme.colorScheme.tertiaryContainer
            ToggleableState.Off -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        contentColor = when (toggleState) {
            ToggleableState.On -> MaterialTheme.colorScheme.onPrimaryContainer
            ToggleableState.Indeterminate -> MaterialTheme.colorScheme.onTertiaryContainer
            ToggleableState.Off -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    ) {
        Text(
            text = when (toggleState) {
                ToggleableState.On -> stringResource(R.string.book_import_badge_all, totalBookCount)
                ToggleableState.Indeterminate -> stringResource(R.string.book_import_badge_selected, selectedCount, totalBookCount)
                ToggleableState.Off -> pluralStringResource(R.plurals.book_import_badge_count, totalBookCount, totalBookCount)
            },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BookCandidateListItem(
    book: ImportCandidateBook,
    isChecked: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onOpenCloudTransfers: () -> Unit = {},
    shapes: ListItemShapes = LocalSegmentedListItemShapes.current ?: ListItemDefaults.shapes()
) {
    val isAlreadyExists = book.isAlreadyInBookshelf
    val isInActiveTransfer = book.isInActiveTransfer
    val isFailedTransfer = !isAlreadyExists && book.transferStatus == CloudTransferStatus.Failed

    val titleColor = if (isAlreadyExists) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val extContainerColor = if (isAlreadyExists) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val extContentColor = if (isAlreadyExists) {
        MaterialTheme.colorScheme.outline
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }
    val sizeContainerColor = if (isAlreadyExists) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val sizeContentColor = if (isAlreadyExists) {
        MaterialTheme.colorScheme.outline
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val dateColor = if (isAlreadyExists) {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    } else {
        MaterialTheme.colorScheme.outline
    }

    ExpressiveSegmentedListItem(
        onClick = when {
            isInActiveTransfer -> onOpenCloudTransfers
            book.isSelectable -> {
                { onToggle(!isChecked) }
            }
            else -> null
        },
        shapes = shapes,
        leadingContent = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(IMPORT_LEADING_SLOT_SIZE)
            ) {
                if (isInActiveTransfer) {
                    val density = LocalDensity.current
                    val strokePx = with(density) { CANDIDATE_PROGRESS_STROKE.toPx() }
                    val ringStroke = remember(strokePx) {
                        Stroke(width = strokePx, cap = StrokeCap.Round)
                    }
                    when (book.transferStatus) {
                        CloudTransferStatus.Downloading -> {
                            val p = book.transferProgress
                            if (p != null) {
                                val animP by animateFloatAsState(
                                    targetValue = p.coerceIn(0f, 1f),
                                    animationSpec = MotionTokens.SmoothPlacementFloat,
                                    label = "candidate_transfer_progress"
                                )
                                CircularWavyProgressIndicator(
                                    progress = { animP },
                                    stroke = ringStroke,
                                    trackStroke = ringStroke,
                                    wavelength = 9.dp,
                                    waveSpeed = 3.5.dp,
                                    amplitude = { prog -> if (prog <= 0.01f || prog >= 0.99f) 0f else 0.35f },
                                    modifier = Modifier.size(CANDIDATE_PROGRESS_RING_SIZE)
                                )
                            } else {
                                CircularWavyProgressIndicator(
                                    stroke = ringStroke,
                                    trackStroke = ringStroke,
                                    wavelength = 9.dp,
                                    waveSpeed = 3.5.dp,
                                    amplitude = 0.35f,
                                    modifier = Modifier.size(CANDIDATE_PROGRESS_RING_SIZE)
                                )
                            }
                        }
                        CloudTransferStatus.Importing -> {
                            CircularWavyProgressIndicator(
                                stroke = ringStroke,
                                trackStroke = ringStroke,
                                wavelength = 9.dp,
                                waveSpeed = 3.5.dp,
                                amplitude = 0.35f,
                                modifier = Modifier.size(CANDIDATE_PROGRESS_RING_SIZE)
                            )
                        }
                        CloudTransferStatus.Paused -> {
                            val pausedProgress = (book.transferProgress ?: 0f).coerceIn(0f, 1f)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(CANDIDATE_PROGRESS_RING_SIZE)
                            ) {
                                CircularWavyProgressIndicator(
                                    progress = { pausedProgress },
                                    color = MaterialTheme.colorScheme.secondary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    stroke = ringStroke,
                                    trackStroke = ringStroke,
                                    wavelength = 9.dp,
                                    waveSpeed = 3.5.dp,
                                    amplitude = { 0f },
                                    modifier = Modifier.size(CANDIDATE_PROGRESS_RING_SIZE)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = stringResource(R.string.cloud_transfers_status_paused),
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                        else -> {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = stringResource(R.string.cloud_transfers_status_queued_download),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                } else {
                    Checkbox(
                        checked = if (!book.isSelectable) false else isChecked,
                        onCheckedChange = null,
                        enabled = book.isSelectable
                    )
                }
            }
        },
        trailingContent = if (isInActiveTransfer) {
            {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.cloud_transfers_title),
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else null,
        supportingContent = null,
        content = {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                Text(
                    text = book.displayTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = titleColor
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        shape = PillShape,
                        color = extContainerColor
                    ) {
                        Text(
                            text = book.extension,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = extContentColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        shape = PillShape,
                        color = sizeContainerColor
                    ) {
                        Text(
                            text = book.formattedSize,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = sizeContentColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    if (isInActiveTransfer) {
                        val badgeLabel = when (book.transferStatus) {
                            CloudTransferStatus.Downloading -> {
                                val pct = book.transferProgress?.let { (it * 100f).roundToInt().coerceIn(0, 100) }
                                if (pct != null) {
                                    stringResource(R.string.cloud_import_badge_downloading_pct, pct)
                                } else {
                                    stringResource(R.string.cloud_transfers_status_downloading)
                                }
                            }
                            CloudTransferStatus.Importing -> stringResource(R.string.cloud_transfers_status_importing)
                            CloudTransferStatus.Paused -> {
                                val pct = book.transferProgress?.let { (it * 100f).roundToInt().coerceIn(0, 100) }
                                if (pct != null) {
                                    stringResource(R.string.cloud_import_badge_paused_pct, pct)
                                } else {
                                    stringResource(R.string.cloud_transfers_status_paused)
                                }
                            }
                            else -> stringResource(R.string.cloud_transfers_status_queued_download)
                        }
                        val badgeContainer = when (book.transferStatus) {
                            CloudTransferStatus.Downloading,
                            CloudTransferStatus.Importing -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.secondaryContainer
                        }
                        val badgeContent = when (book.transferStatus) {
                            CloudTransferStatus.Downloading,
                            CloudTransferStatus.Importing -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        }
                        Surface(
                            shape = PillShape,
                            color = badgeContainer
                        ) {
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeContent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    } else if (isFailedTransfer) {
                        Surface(
                            shape = PillShape,
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = stringResource(R.string.cloud_transfers_status_download_failed),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    } else {
                        book.cloudSource?.let { cloud ->
                            Surface(
                                shape = PillShape,
                                color = if (isAlreadyExists) {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                }
                            ) {
                                Text(
                                    text = when (cloud.serviceType) {
                                        CloudServiceType.WebDAV -> stringResource(R.string.cloud_import_source_webdav)
                                        CloudServiceType.GoogleDrive -> stringResource(R.string.cloud_import_source_google_drive)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isAlreadyExists) {
                                        MaterialTheme.colorScheme.outline
                                    } else {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    if (book.formattedDate != null) {
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = book.formattedDate,
                            style = MaterialTheme.typography.labelSmall,
                            color = dateColor
                        )
                    }
                }
            }
        },
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun NumberTickerText(
    count: Int,
    style: TextStyle,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.SemiBold,
    label: String = "number_ticker"
) {
    AnimatedContent(
        targetState = count,
        contentAlignment = Alignment.Center,
        modifier = modifier,
        transitionSpec = {
            if (targetState > initialState) {
                (slideInVertically(animationSpec = MotionTokens.smoothPlacement()) { it } +
                    fadeIn(animationSpec = MotionTokens.smoothPlacement()))
                    .togetherWith(
                        slideOutVertically(animationSpec = MotionTokens.smoothPlacement()) { -it } +
                            fadeOut(animationSpec = MotionTokens.smoothPlacement())
                    )
            } else {
                (slideInVertically(animationSpec = MotionTokens.smoothPlacement()) { -it } +
                    fadeIn(animationSpec = MotionTokens.smoothPlacement()))
                    .togetherWith(
                        slideOutVertically(animationSpec = MotionTokens.smoothPlacement()) { it } +
                            fadeOut(animationSpec = MotionTokens.smoothPlacement())
                    )
            }
        },
        label = label
    ) { value ->
        Text(
            text = "$value",
            style = style,
            fontWeight = fontWeight,
            maxLines = 1,
            softWrap = false
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportSplitButton(
    selectedBookCount: Int,
    selectedCategoryCount: Int,
    categories: List<Category>,
    selectedCategoryIds: Set<Long>,
    onToggleCategory: (Long) -> Unit,
    onAddCategoryClick: () -> Unit,
    onConfirmImport: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    val arrowRotation by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "split_arrow_rotation"
    )

    SplitButtonLayout(
        modifier = modifier,
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = onConfirmImport,
                enabled = enabled
            ) {
                Text(
                    text = stringResource(R.string.book_import_action_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(modifier = Modifier.width(4.dp))
                NumberTickerText(
                    count = selectedBookCount,
                    style = MaterialTheme.typography.labelLarge,
                    label = "split_confirm_number_ticker"
                )
            }
        },
        trailingButton = {
            SplitButtonDefaults.TrailingButton(
                checked = menuExpanded,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    menuExpanded = !menuExpanded
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.book_import_category_section),
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer {
                                rotationZ = arrowRotation
                                transformOrigin = TransformOrigin.Center
                            }
                    )

                    AnimatedVisibility(
                        visible = selectedCategoryCount > 0,
                        enter = expandHorizontally(
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow,
                                dampingRatio = Spring.DampingRatioNoBouncy
                            ),
                            expandFrom = Alignment.Start
                        ) + fadeIn(
                            animationSpec = tween(durationMillis = 120, easing = LinearOutSlowInEasing)
                        ) + scaleIn(
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow,
                                dampingRatio = Spring.DampingRatioLowBouncy
                            ),
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        ),
                        exit = shrinkHorizontally(
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow,
                                dampingRatio = Spring.DampingRatioNoBouncy
                            ),
                            shrinkTowards = Alignment.Start
                        ) + fadeOut(
                            animationSpec = tween(durationMillis = 90, easing = FastOutLinearInEasing)
                        ) + scaleOut(
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow,
                                dampingRatio = Spring.DampingRatioNoBouncy
                            ),
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        )
                    ) {
                        val pillContainerColor = if (menuExpanded) {
                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.25f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                        val pillContentColor = if (menuExpanded) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                        Surface(
                            shape = PillShape,
                            color = pillContainerColor,
                            contentColor = pillContentColor,
                            modifier = Modifier.padding(start = 4.dp)
                        ) {
                            NumberTickerText(
                                count = selectedCategoryCount,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                label = "category_count_ticker"
                            )
                        }
                    }
                }
            }

            CategorySelectionPopover(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                categories = categories,
                selectedCategoryIds = selectedCategoryIds,
                onToggleCategory = onToggleCategory,
                onAddCategoryClick = onAddCategoryClick
            )
        }
    )
}

@Composable
private fun CategorySelectionPopover(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    categories: List<Category>,
    selectedCategoryIds: Set<Long>,
    onToggleCategory: (Long) -> Unit,
    onAddCategoryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AperirePopoverMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.book_import_category_section),
        alignment = PopoverAlignment.End,
        width = 260.dp,
        gap = 8.dp,
        maxHeight = 240.dp,
        footer = {
            AperireMenuAction(
                text = stringResource(R.string.bookshelf_category_add),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null
                    )
                },
                onClick = {
                    onDismissRequest()
                    onAddCategoryClick()
                }
            )
        },
        modifier = modifier
    ) {
        if (categories.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.bookshelf_settings_category_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        } else {
            categories.forEach { category ->
                val isSelected = category.id in selectedCategoryIds
                AperireMenuItem(
                    text = category.name,
                    selected = isSelected,
                    onClick = { onToggleCategory(category.id) }
                )
            }
        }
    }
}

@Preview(name = "Book Import Screen - Ready (Light)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BookImportScreenPreview() {
    AperireTheme {
        val categories = listOf(
            Category(id = 1L, name = "科幻"),
            Category(id = 2L, name = "轻小说"),
            Category(id = 3L, name = "文学")
        )
        val settings = BookManagementSettings(importGroupByDirectory = true)
        val candidates = listOf(
            ImportCandidateBook(
                uriString = "content://media/external/file/1",
                name = "百年孤独.txt",
                size = 820 * 1024L
            ),
            ImportCandidateBook(
                uriString = "content://media/external/file/2",
                name = "银河铁道之夜.epub",
                size = 1024 * 1024L
            ),
            ImportCandidateBook(
                uriString = "content://media/external/file/3",
                name = "刀剑神域 01.epub",
                size = 2048 * 1024L
            ),
            ImportCandidateBook(
                uriString = "content://media/external/file/4",
                name = "关于我转生变成史莱姆这档事 01.epub",
                size = 3072 * 1024L,
                isAlreadyInBookshelf = true
            )
        )

        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.Ready(
                    layout = ImportListLayout.Grouped(
                        standaloneBooks = candidates.take(2),
                        groups = listOf(
                            ImportCandidateGroup(
                                directoryName = "轻小说",
                                books = candidates.drop(2)
                            )
                        )
                    )
                ),
                selectedCategoryIds = setOf(1L),
                selectedUris = setOf("content://media/external/file/1"),
                allCategories = categories,
                mgmtSettings = settings,
                allSelectableBooks = candidates.filter { !it.isAlreadyInBookshelf }
            ),
            allCategories = categories,
            mgmtSettings = settings
        )
    }
}

@Preview(name = "Book Import Screen - Dark", showBackground = true, widthDp = 390, heightDp = 844, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun BookImportScreenDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        val categories = listOf(
            Category(id = 1L, name = "科幻"),
            Category(id = 2L, name = "轻小说")
        )
        val settings = BookManagementSettings(importGroupByDirectory = true)
        val candidates = listOf(
            ImportCandidateBook(
                uriString = "content://media/external/file/1",
                name = "百年孤独.txt",
                size = 820 * 1024L
            ),
            ImportCandidateBook(
                uriString = "content://media/external/file/3",
                name = "刀剑神域 01.epub",
                size = 2048 * 1024L
            )
        )

        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.Ready(
                    layout = ImportListLayout.Grouped(
                        standaloneBooks = candidates.take(1),
                        groups = listOf(
                            ImportCandidateGroup(
                                directoryName = "轻小说",
                                books = candidates.drop(1)
                            )
                        )
                    )
                ),
                selectedCategoryIds = setOf(1L),
                selectedUris = setOf("content://media/external/file/1"),
                allCategories = categories,
                mgmtSettings = settings,
                allSelectableBooks = candidates
            ),
            allCategories = categories,
            mgmtSettings = settings
        )
    }
}

@Preview(name = "Book Import Screen - Scanning", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BookImportScreenScanningPreview() {
    AperireTheme {
        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.Scanning(scannedCount = 42),
                allCategories = emptyList(),
                mgmtSettings = BookManagementSettings()
            )
        )
    }
}

@Preview(name = "Book Import Screen - No Directories", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BookImportScreenNoDirectoriesPreview() {
    AperireTheme {
        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.NoDirectories,
                allCategories = emptyList(),
                mgmtSettings = BookManagementSettings()
            )
        )
    }
}

@Preview(name = "Book Import Screen - Empty", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BookImportScreenEmptyPreview() {
    AperireTheme {
        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.Empty,
                allCategories = emptyList(),
                mgmtSettings = BookManagementSettings()
            )
        )
    }
}
