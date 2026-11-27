package com.dollchestra.aperire.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.ui.components.category.CategoryEditorSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedColors
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedShapes
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow

private object CategoryManagementDefaults {
    const val DRAG_Z_INDEX = 10f
    const val REST_Z_INDEX = 1f
    const val ELEVATION_THRESHOLD = 0.01f
    const val DRAG_SCALE_MAX = 1.02f
    val FabClearanceHeight = 72.dp
    val RowControlTouchSize = 40.dp
    val RowActionIconSize = 20.dp
}

sealed interface CategoryManagementAction {
    data class AddCategory(
        val name: String,
        val autoRule: CategoryAutoRule? = null
    ) : CategoryManagementAction

    data class UpdateCategory(
        val category: Category,
        val newName: String,
        val autoRule: CategoryAutoRule?
    ) : CategoryManagementAction

    data class DeleteCategory(val category: Category) : CategoryManagementAction
    data class Reorder(val categoryId: Long, val targetAdjacentId: Long, val isAfter: Boolean) : CategoryManagementAction
    data object NavigateBack : CategoryManagementAction
}

private sealed interface CategoryManagementDialog {
    data object Add : CategoryManagementDialog
    data class Edit(val category: Category) : CategoryManagementDialog
    data class Delete(val category: Category) : CategoryManagementDialog
}

@Composable
fun CategoryManagementScreen(
    viewModel: CategoryManagementViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentResources by rememberUpdatedState(LocalResources.current)

    LaunchedEffect(viewModel) {
        viewModel.uiEvent.collect { event ->
            when (event) {
                is CategoryUiEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(currentResources.getString(event.messageRes))
                }
            }
        }
    }

    CategoryManagementContent(
        categories = categories,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        booksProvider = { viewModel.books.collectAsStateWithLifecycle().value },
        readingProgressProvider = { viewModel.readingProgressMap.collectAsStateWithLifecycle().value },
        onAction = { action ->
            when (action) {
                CategoryManagementAction.NavigateBack -> onBack()
                is CategoryManagementAction.AddCategory -> viewModel.addCategory(
                    name = action.name,
                    autoRule = action.autoRule
                )
                is CategoryManagementAction.UpdateCategory -> viewModel.updateCategory(
                    category = action.category,
                    newName = action.newName,
                    autoRule = action.autoRule
                )
                is CategoryManagementAction.DeleteCategory -> viewModel.deleteCategory(action.category)
                is CategoryManagementAction.Reorder -> viewModel.reorderCategories(action.categoryId, action.targetAdjacentId, action.isAfter)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CategoryManagementContent(
    categories: List<Category>,
    onAction: (CategoryManagementAction) -> Unit,
    modifier: Modifier = Modifier,
    booksProvider: @Composable () -> List<Book> = { emptyList() },
    readingProgressProvider: @Composable () -> Map<Long, ReadingProgress> = { emptyMap() },
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    var displayCategories by remember { mutableStateOf(categories) }
    var activeDialog by remember { mutableStateOf<CategoryManagementDialog?>(null) }
    var draggedCategoryId by remember { mutableStateOf<Long?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var didReorderInDrag by remember { mutableStateOf(false) }

    val latestCategories by rememberUpdatedState(categories)
    val latestOnAction by rememberUpdatedState(onAction)

    LaunchedEffect(categories) {
        if (draggedCategoryId == null) {
            displayCategories = categories
        }
    }

    AperireScaffold(
        title = stringResource(R.string.bookshelf_settings_manage_categories),
        onBack = { onAction(CategoryManagementAction.NavigateBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { activeDialog = CategoryManagementDialog.Add },
                icon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.bookshelf_category_add)
                    )
                },
                text = {
                    Text(text = stringResource(R.string.bookshelf_category_add))
                }
            )
        }
    ) { contentPadding ->
        if (displayCategories.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
            ) {
                ExpressiveEmptyState(
                    icon = Icons.Default.Category,
                    title = stringResource(R.string.bookshelf_settings_category_empty)
                )
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(
                    items = displayCategories,
                    key = { _, category -> category.id }
                ) { index, category ->
                    val isBeingDragged = category.id == draggedCategoryId
                    val dragLiftState = animateFloatAsState(
                        targetValue = if (isBeingDragged) 1f else 0f,
                        animationSpec = MotionTokens.SmoothPlacementFloat,
                        label = "category_drag_lift"
                    )
                    val isElevated by remember(isBeingDragged) {
                        derivedStateOf {
                            isBeingDragged || dragLiftState.value > CategoryManagementDefaults.ELEVATION_THRESHOLD
                        }
                    }
                    val shapes = ListItemDefaults.expressiveSegmentedShapes(
                        index = index,
                        count = displayCategories.size
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(placementSpec = MotionTokens.ItemReorderPlacement)
                            .zIndex(
                                if (isElevated) {
                                    CategoryManagementDefaults.DRAG_Z_INDEX
                                } else {
                                    CategoryManagementDefaults.REST_Z_INDEX
                                }
                            )
                            .graphicsLayer {
                                if (isBeingDragged) {
                                    translationY = dragOffsetY
                                }
                                val scale = lerp(1f, CategoryManagementDefaults.DRAG_SCALE_MAX, dragLiftState.value)
                                scaleX = scale
                                scaleY = scale
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer { alpha = dragLiftState.value }
                                .aperireDropShadow(
                                    shape = shapes.shape,
                                    level = AperireShadowLevel.Floating,
                                    alpha = 1f
                                )
                        )

                        CategoryItemRow(
                            category = category,
                            shapes = shapes,
                            colors = ListItemDefaults.expressiveSegmentedColors(),
                            dragHandleModifier = Modifier.pointerInput(category.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        draggedCategoryId = category.id
                                        dragOffsetY = 0f
                                        didReorderInDrag = false
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetY += dragAmount.y
                                        val visibleItems = listState.layoutInfo.visibleItemsInfo
                                        val currentIdx = displayCategories.indexOfFirst { it.id == category.id }
                                        val currentInfo = visibleItems.firstOrNull { it.key == category.id }
                                        if (currentIdx == -1 || currentInfo == null) return@detectDragGesturesAfterLongPress

                                        val draggedCenter = currentInfo.offset + currentInfo.size / 2f + dragOffsetY
                                        val targetInfo = visibleItems.firstOrNull { info ->
                                            val keyId = info.key as? Long ?: return@firstOrNull false
                                            keyId != category.id &&
                                                draggedCenter in info.offset.toFloat()..(info.offset + info.size).toFloat()
                                        }
                                        if (targetInfo != null) {
                                            val targetId = targetInfo.key as Long
                                            val targetIdx = displayCategories.indexOfFirst { it.id == targetId }
                                            if (targetIdx != -1 && targetIdx != currentIdx) {
                                                val updated = displayCategories.toMutableList()
                                                val moved = updated.removeAt(currentIdx)
                                                updated.add(targetIdx, moved)
                                                displayCategories = updated
                                                dragOffsetY -= (targetInfo.offset - currentInfo.offset).toFloat()
                                                didReorderInDrag = true
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        if (didReorderInDrag) {
                                            val finalIdx = displayCategories.indexOfFirst { it.id == category.id }
                                            if (finalIdx > 0) {
                                                latestOnAction(
                                                    CategoryManagementAction.Reorder(
                                                        categoryId = category.id,
                                                        targetAdjacentId = displayCategories[finalIdx - 1].id,
                                                        isAfter = true
                                                    )
                                                )
                                            } else if (finalIdx == 0 && displayCategories.size > 1) {
                                                latestOnAction(
                                                    CategoryManagementAction.Reorder(
                                                        categoryId = category.id,
                                                        targetAdjacentId = displayCategories[1].id,
                                                        isAfter = false
                                                    )
                                                )
                                            }
                                        }
                                        draggedCategoryId = null
                                        dragOffsetY = 0f
                                        didReorderInDrag = false
                                    },
                                    onDragCancel = {
                                        displayCategories = latestCategories
                                        draggedCategoryId = null
                                        dragOffsetY = 0f
                                        didReorderInDrag = false
                                    }
                                )
                            },
                            onEditClick = { activeDialog = CategoryManagementDialog.Edit(category) },
                            onDeleteClick = { activeDialog = CategoryManagementDialog.Delete(category) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                item(key = "fab_spacer") {
                    Spacer(modifier = Modifier.height(CategoryManagementDefaults.FabClearanceHeight))
                }
            }
        }
    }

    CategoryManagementDialogHost(
        activeDialog = activeDialog,
        existingNames = remember(categories) { categories.map { it.name }.toSet() },
        booksProvider = booksProvider,
        readingProgressProvider = readingProgressProvider,
        onAction = onAction,
        onDismiss = { activeDialog = null }
    )
}

@Composable
private fun CategoryManagementDialogHost(
    activeDialog: CategoryManagementDialog?,
    existingNames: Set<String>,
    booksProvider: @Composable () -> List<Book>,
    readingProgressProvider: @Composable () -> Map<Long, ReadingProgress>,
    onAction: (CategoryManagementAction) -> Unit,
    onDismiss: () -> Unit,
) {
    when (activeDialog) {
        CategoryManagementDialog.Add -> {
            CategoryEditorSheet(
                books = booksProvider(),
                existingCategoryNames = existingNames,
                readingProgressMap = readingProgressProvider(),
                editingCategory = null,
                onDismissRequest = onDismiss,
                onConfirm = { result ->
                    onAction(
                        CategoryManagementAction.AddCategory(
                            name = result.name,
                            autoRule = result.autoRule
                        )
                    )
                    onDismiss()
                }
            )
        }
        is CategoryManagementDialog.Edit -> {
            CategoryEditorSheet(
                books = booksProvider(),
                existingCategoryNames = existingNames,
                readingProgressMap = readingProgressProvider(),
                editingCategory = activeDialog.category,
                onDismissRequest = onDismiss,
                onConfirm = { result ->
                    onAction(
                        CategoryManagementAction.UpdateCategory(
                            category = activeDialog.category,
                            newName = result.name,
                            autoRule = result.autoRule
                        )
                    )
                    onDismiss()
                }
            )
        }
        is CategoryManagementDialog.Delete -> {
            AperireConfirmDialog(
                title = stringResource(R.string.bookshelf_settings_category_delete_title),
                message = stringResource(R.string.bookshelf_settings_category_delete_confirm, activeDialog.category.name),
                icon = Icons.Default.Delete,
                isDestructive = true,
                confirmText = stringResource(R.string.action_delete),
                onConfirm = {
                    onAction(CategoryManagementAction.DeleteCategory(activeDialog.category))
                    onDismiss()
                },
                onDismiss = onDismiss
            )
        }
        null -> Unit
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CategoryItemRow(
    category: Category,
    shapes: ListItemShapes,
    colors: ListItemColors,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
    dragHandleModifier: Modifier = Modifier,
) {
    val activeConditionCount = category.autoRule?.takeIf { it.isActive }?.effectiveConditions?.size ?: 0
    SegmentedListItem(
        shapes = shapes,
        verticalAlignment = Alignment.CenterVertically,
        colors = colors,
        leadingContent = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(CategoryManagementDefaults.RowControlTouchSize)
                    .then(dragHandleModifier)
            ) {
                Icon(
                    imageVector = Icons.Default.DragHandle,
                    contentDescription = stringResource(R.string.bookshelf_settings_category_drag_handle),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        content = {
            Text(
                text = category.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
        },
        supportingContent = if (activeConditionCount > 0) {
            {
                Text(
                    text = pluralStringResource(
                        R.plurals.bookshelf_category_rule_summary,
                        activeConditionCount,
                        activeConditionCount
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        } else {
            null
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onEditClick,
                    modifier = Modifier.size(CategoryManagementDefaults.RowControlTouchSize)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(R.string.bookshelf_category_edit_action),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(CategoryManagementDefaults.RowActionIconSize)
                    )
                }
                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier.size(CategoryManagementDefaults.RowControlTouchSize)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(CategoryManagementDefaults.RowActionIconSize)
                    )
                }
            }
        },
        modifier = modifier
    )
}

@Preview(name = "Category Management Preview", showBackground = true)
@Composable
private fun CategoryManagementContentPreview() {
    AperireTheme {
        CategoryManagementContent(
            categories = listOf(
                Category(id = 1, name = "科幻"),
                Category(id = 2, name = "悬疑"),
                Category(id = 3, name = "轻小说")
            ),
            onAction = {}
        )
    }
}
