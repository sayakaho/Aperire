package com.dollchestra.aperire.ui.components.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogConfirmButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogDismissButton
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

private val CategoryRowShape = RoundedCornerShape(10.dp)

@Composable
fun CategoryAssignmentDialog(
    allCategories: List<Category>,
    assignedCategories: List<Category>,
    onDismissRequest: () -> Unit,
    onCreateCategory: () -> Unit,
    onConfirm: (List<Long>) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedIds by remember {
        mutableStateOf(assignedCategories.map { it.id }.toSet())
    }
    var knownIds by remember {
        mutableStateOf(allCategories.map { it.id }.toSet())
    }
    var knownAssignedIds by remember {
        mutableStateOf(assignedCategories.map { it.id }.toSet())
    }

    // Automatically pre-select newly created categories or asynchronously loaded assignments without overwriting user edits.
    LaunchedEffect(allCategories, assignedCategories) {
        val currentIds = allCategories.map { it.id }.toSet()
        val newlyAddedCategories = currentIds - knownIds
        val currentAssigned = assignedCategories.map { it.id }.toSet()
        val newlyAssigned = currentAssigned - knownAssignedIds
        if (newlyAddedCategories.isNotEmpty() || newlyAssigned.isNotEmpty()) {
            selectedIds = selectedIds + newlyAddedCategories + newlyAssigned
            knownIds = currentIds
            knownAssignedIds = currentAssigned
        }
    }

    AperireDialog(
        title = stringResource(R.string.bookshelf_set_category_title),
        icon = Icons.Default.Category,
        onDismissRequest = onDismissRequest,
        confirmButton = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(
                    onClick = onCreateCategory,
                    shape = PillShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.book_detail_category_create),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                AperireDialogDismissButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismissRequest,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                )

                Spacer(modifier = Modifier.width(4.dp))

                AperireDialogConfirmButton(
                    text = stringResource(R.string.action_confirm),
                    onClick = { onConfirm(selectedIds.toList()) },
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                )
            }
        },
        modifier = modifier
    ) {
        if (allCategories.isEmpty()) {
            Text(
                text = stringResource(R.string.bookshelf_no_custom_categories),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                allCategories.forEach { category ->
                    val isChecked = category.id in selectedIds
                    CategorySelectionRow(
                        name = category.name,
                        checked = isChecked,
                        onToggle = { checked ->
                            selectedIds = if (checked) {
                                selectedIds + category.id
                            } else {
                                selectedIds - category.id
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CategorySelectionRow(
    name: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Surface(
        onClick = { onToggle(!checked) },
        shape = CategoryRowShape,
        color = if (checked) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        } else {
            Color.Transparent
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = onToggle
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
