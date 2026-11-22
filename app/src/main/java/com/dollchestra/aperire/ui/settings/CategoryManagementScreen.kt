package com.dollchestra.aperire.ui.settings

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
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

sealed interface CategoryManagementAction {
    data class AddCategory(
        val name: String,
        val autoRule: CategoryAutoRule? = null,
        val applyToExistingBooks: Boolean = false
    ) : CategoryManagementAction

    data class UpdateCategory(
        val category: Category,
        val newName: String,
        val autoRule: CategoryAutoRule?,
        val applyToExistingBooks: Boolean = false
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
    onBack: () -> Unit
) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val books by viewModel.books.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.uiEvent.collect { event ->
            when (event) {
                is CategoryUiEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(context.getString(event.messageRes))
                }
                is CategoryUiEvent.ShowAppliedBooksMessage -> {
                    snackbarHostState.showSnackbar(
                        context.resources.getQuantityString(
                            R.plurals.bookshelf_category_rule_applied_toast,
                            event.count,
                            event.count
                        )
                    )
                }
            }
        }
    }

    CategoryManagementContent(
        categories = categories,
        books = books,
        snackbarHostState = snackbarHostState,
        onAction = { action ->
            when (action) {
                CategoryManagementAction.NavigateBack -> onBack()
                is CategoryManagementAction.AddCategory -> viewModel.addCategory(
                    name = action.name,
                    autoRule = action.autoRule,
                    applyToExistingBooks = action.applyToExistingBooks
                )
                is CategoryManagementAction.UpdateCategory -> viewModel.updateCategory(
                    category = action.category,
                    newName = action.newName,
                    autoRule = action.autoRule,
                    applyToExistingBooks = action.applyToExistingBooks
                )
                is CategoryManagementAction.DeleteCategory -> viewModel.deleteCategory(action.category)
                is CategoryManagementAction.Reorder -> viewModel.reorderCategories(action.categoryId, action.targetAdjacentId, action.isAfter)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CategoryManagementContent(
    categories: List<Category>,
    books: List<Book> = emptyList(),
    onAction: (CategoryManagementAction) -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    var displayCategories by remember(categories) { mutableStateOf(categories) }
    var activeDialog by remember { mutableStateOf<CategoryManagementDialog?>(null) }
    var draggedCategoryId by remember { mutableStateOf<Long?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val slotHeightPx = with(density) { 56.dp.toPx() + ListItemDefaults.SegmentedGap.toPx() }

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
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(
                    items = displayCategories,
                    key = { _, category -> category.id }
                ) { index, category ->
                    val isBeingDragged = category.id == draggedCategoryId
                    val dragLift by animateFloatAsState(
                        targetValue = if (isBeingDragged) 1f else 0f,
                        animationSpec = MotionTokens.SmoothPlacementFloat,
                        label = "category_drag_lift"
                    )
                    val shapes = ListItemDefaults.expressiveSegmentedShapes(index = index, count = displayCategories.size)

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                placementSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                            .zIndex(if (isBeingDragged || dragLift > 0.01f) 10f else 1f)
                            .graphicsLayer {
                                if (isBeingDragged) {
                                    translationY = dragOffsetY
                                }
                                val scale = lerp(1f, 1.02f, dragLift)
                                scaleX = scale
                                scaleY = scale
                            }
                            .aperireDropShadow(
                                shape = shapes.shape,
                                level = AperireShadowLevel.Floating,
                                alpha = dragLift
                            )
                    ) {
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
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetY += dragAmount.y
                                    },
                                    onDragEnd = {
                                        val startIdx = displayCategories.indexOfFirst { it.id == category.id }
                                        if (startIdx != -1 && slotHeightPx > 0f) {
                                            val slotDelta = (dragOffsetY / slotHeightPx).roundToInt()
                                            val targetIdx = (startIdx + slotDelta).coerceIn(0, displayCategories.size - 1)
                                            if (targetIdx != startIdx) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                val targetCategory = displayCategories[targetIdx]
                                                val isAfter = targetIdx > startIdx
                                                val updated = displayCategories.toMutableList()
                                                val moved = updated.removeAt(startIdx)
                                                updated.add(targetIdx, moved)
                                                displayCategories = updated
                                                onAction(CategoryManagementAction.Reorder(category.id, targetCategory.id, isAfter))
                                            }
                                        }
                                        draggedCategoryId = null
                                        dragOffsetY = 0f
                                    },
                                    onDragCancel = {
                                        draggedCategoryId = null
                                        dragOffsetY = 0f
                                    }
                                )
                            },
                            onEditClick = {
                                activeDialog = CategoryManagementDialog.Edit(category)
                            },
                            onDeleteClick = {
                                activeDialog = CategoryManagementDialog.Delete(category)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                item(key = "fab_spacer") {
                    Spacer(modifier = Modifier.height(72.dp))
                }
            }
        }
    }

    val existingNames = remember(categories) { categories.map { it.name }.toSet() }
    when (val dialog = activeDialog) {
        CategoryManagementDialog.Add -> {
            CategoryEditorSheet(
                books = books,
                existingCategoryNames = existingNames,
                editingCategory = null,
                onDismissRequest = { activeDialog = null },
                onConfirm = { result ->
                    onAction(
                        CategoryManagementAction.AddCategory(
                            name = result.name,
                            autoRule = result.autoRule,
                            applyToExistingBooks = result.applyToExistingBooks
                        )
                    )
                    activeDialog = null
                }
            )
        }
        is CategoryManagementDialog.Edit -> {
            CategoryEditorSheet(
                books = books,
                existingCategoryNames = existingNames,
                editingCategory = dialog.category,
                onDismissRequest = { activeDialog = null },
                onConfirm = { result ->
                    onAction(
                        CategoryManagementAction.UpdateCategory(
                            category = dialog.category,
                            newName = result.name,
                            autoRule = result.autoRule,
                            applyToExistingBooks = result.applyToExistingBooks
                        )
                    )
                    activeDialog = null
                }
            )
        }
        is CategoryManagementDialog.Delete -> {
            AperireConfirmDialog(
                title = stringResource(R.string.bookshelf_settings_category_delete_title),
                message = stringResource(R.string.bookshelf_settings_category_delete_confirm, dialog.category.name),
                icon = Icons.Default.Delete,
                isDestructive = true,
                confirmText = stringResource(R.string.action_delete),
                onConfirm = {
                    onAction(CategoryManagementAction.DeleteCategory(dialog.category))
                    activeDialog = null
                },
                onDismiss = { activeDialog = null }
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
    modifier: Modifier = Modifier,
    trailingAlpha: Float = 1f,
    handleTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    dragHandleModifier: Modifier = Modifier,
    showActions: Boolean = true,
    onEditClick: () -> Unit = {},
    onDeleteClick: () -> Unit = {}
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
                    .size(40.dp)
                    .then(dragHandleModifier)
            ) {
                Icon(
                    imageVector = Icons.Default.DragHandle,
                    contentDescription = stringResource(R.string.bookshelf_settings_category_drag_handle),
                    tint = handleTint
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
                    enabled = showActions,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(R.string.bookshelf_category_edit_action),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = trailingAlpha),
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onDeleteClick,
                    enabled = showActions,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error.copy(alpha = trailingAlpha),
                        modifier = Modifier.size(20.dp)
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
