package com.dollchestra.aperire.ui.settings

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.GroupAliasRule
import com.dollchestra.aperire.domain.library.GroupAliasScope
import com.dollchestra.aperire.domain.library.countBooksMatchingAliasRule
import com.dollchestra.aperire.ui.components.library.GroupAliasEditorSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.DirectionalSwitchContent
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedColors
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedShapes
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

sealed interface GroupAliasManagementAction {
    data class SaveRule(val rule: GroupAliasRule) : GroupAliasManagementAction
    data class DeleteRule(val ruleId: String) : GroupAliasManagementAction
    data object NavigateBack : GroupAliasManagementAction
}

private sealed interface GroupAliasDialog {
    data object Add : GroupAliasDialog
    data class Edit(val rule: GroupAliasRule) : GroupAliasDialog
    data class Delete(val rule: GroupAliasRule) : GroupAliasDialog
}

@Composable
fun GroupAliasManagementScreen(
    viewModel: GroupAliasManagementViewModel,
    onBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val books by viewModel.books.collectAsStateWithLifecycle()

    GroupAliasManagementContent(
        settings = settings,
        books = books,
        onAction = { action ->
            when (action) {
                GroupAliasManagementAction.NavigateBack -> onBack()
                is GroupAliasManagementAction.SaveRule -> viewModel.saveRule(action.rule)
                is GroupAliasManagementAction.DeleteRule -> viewModel.deleteRule(action.ruleId)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GroupAliasManagementContent(
    settings: BookshelfSettings,
    books: List<Book>,
    onAction: (GroupAliasManagementAction) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedScope by remember { mutableStateOf(GroupAliasScope.Author) }
    var activeDialog by remember { mutableStateOf<GroupAliasDialog?>(null) }

    AperireScaffold(
        title = stringResource(R.string.bookshelf_settings_group_aliases),
        onBack = { onAction(GroupAliasManagementAction.NavigateBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { activeDialog = GroupAliasDialog.Add },
                icon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.bookshelf_alias_add_action)
                    )
                },
                text = { Text(stringResource(R.string.bookshelf_alias_add_action)) }
            )
        },
        modifier = modifier
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            ButtonGroup(
                items = GroupAliasScope.entries,
                selectedItem = selectedScope,
                onItemSelected = { selectedScope = it },
                variant = ButtonGroupVariant.Connected,
                itemIcon = { scope ->
                    when (scope) {
                        GroupAliasScope.Author -> Icons.Default.Person
                        GroupAliasScope.Series -> Icons.AutoMirrored.Filled.LibraryBooks
                    }
                },
                itemLabel = { scope ->
                    stringResource(
                        when (scope) {
                            GroupAliasScope.Author -> R.string.bookshelf_group_by_author
                            GroupAliasScope.Series -> R.string.bookshelf_group_by_series
                        }
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            )

            DirectionalSwitchContent(
                targetState = selectedScope,
                orderedItems = GroupAliasScope.entries,
                label = "group_alias_scope_switch",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { scope ->
                val scopedRules = remember(settings.groupAliasRules, scope) {
                    settings.groupAliasRules.filter { it.scope == scope }
                }

                if (scopedRules.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp)
                    ) {
                        ExpressiveEmptyState(
                            icon = Icons.Default.Merge,
                            title = stringResource(R.string.bookshelf_alias_empty_title),
                            description = stringResource(R.string.bookshelf_alias_empty_desc)
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(
                            items = scopedRules,
                            key = { _, rule -> rule.id }
                        ) { index, rule ->
                            val matchedCount = remember(rule, books, settings.mergeCjkVariants) {
                                countBooksMatchingAliasRule(rule, books, settings.mergeCjkVariants)
                            }
                            val shapes = ListItemDefaults.expressiveSegmentedShapes(
                                index = index,
                                count = scopedRules.size
                            )
                            val aliasSummary = rule.aliases.joinToString(" · ")
                            val countLabel = pluralStringResource(
                                R.plurals.bookshelf_alias_matched_count_short,
                                matchedCount,
                                matchedCount
                            )

                            SegmentedListItem(
                                onClick = { activeDialog = GroupAliasDialog.Edit(rule) },
                                shapes = shapes,
                                colors = ListItemDefaults.expressiveSegmentedColors(),
                                content = {
                                    Text(
                                        text = rule.canonicalName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        text = "$aliasSummary · $countLabel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { activeDialog = GroupAliasDialog.Edit(rule) }) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = stringResource(R.string.bookshelf_alias_edit_title)
                                            )
                                        }
                                        IconButton(onClick = { activeDialog = GroupAliasDialog.Delete(rule) }) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = stringResource(R.string.action_delete),
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(
                                        placementSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                            )
                        }
                    }
                }
            }
        }
    }

    when (val dialog = activeDialog) {
        null -> Unit
        GroupAliasDialog.Add -> {
            GroupAliasEditorSheet(
                scope = selectedScope,
                books = books,
                existingRules = settings.groupAliasRules,
                mergeCjkVariants = settings.mergeCjkVariants,
                editingRule = null,
                onDismissRequest = { activeDialog = null },
                onConfirm = { rule ->
                    onAction(GroupAliasManagementAction.SaveRule(rule))
                    activeDialog = null
                }
            )
        }
        is GroupAliasDialog.Edit -> {
            GroupAliasEditorSheet(
                scope = dialog.rule.scope,
                books = books,
                existingRules = settings.groupAliasRules,
                mergeCjkVariants = settings.mergeCjkVariants,
                editingRule = dialog.rule,
                onDismissRequest = { activeDialog = null },
                onConfirm = { rule ->
                    onAction(GroupAliasManagementAction.SaveRule(rule))
                    activeDialog = null
                }
            )
        }
        is GroupAliasDialog.Delete -> {
            AperireConfirmDialog(
                title = stringResource(R.string.bookshelf_alias_delete_title),
                message = stringResource(R.string.bookshelf_alias_delete_confirm, dialog.rule.canonicalName),
                icon = Icons.Default.Delete,
                isDestructive = true,
                confirmText = stringResource(R.string.action_delete),
                onConfirm = {
                    onAction(GroupAliasManagementAction.DeleteRule(dialog.rule.id))
                    activeDialog = null
                },
                onDismiss = { activeDialog = null }
            )
        }
    }
}

@Preview(name = "Group Alias Management Preview", showBackground = true)
@Composable
private fun GroupAliasManagementPreview() {
    AperireTheme {
        GroupAliasManagementContent(
            settings = BookshelfSettings(
                groupAliasRules = listOf(
                    GroupAliasRule(
                        id = "1",
                        scope = GroupAliasScope.Author,
                        canonicalName = "晓夏目",
                        aliases = listOf("暁なつめ", "Natsume Akatsuki")
                    )
                )
            ),
            books = emptyList(),
            onAction = {}
        )
    }
}
