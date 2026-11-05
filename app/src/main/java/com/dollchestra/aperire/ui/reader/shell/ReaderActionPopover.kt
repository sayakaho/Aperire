package com.dollchestra.aperire.ui.reader.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.components.AperirePopoverMenu
import com.dollchestra.aperire.ui.components.PopoverAlignment
import com.dollchestra.aperire.ui.components.PopoverDirection

/**
 * 阅读器次要功能悬浮气泡面板 (ReaderActionPopover)。
 *
 * 遵循 MD3 Expressive 悬浮工具栏规范 (Floating Toolbar Overflow)：
 * 1. 宿主直接锚定在底部 FloatingDock 胶囊上，自适应向上展开；
 * 2. 开启 [matchAnchorWidth] 保证面板宽度与底栏胶囊 100% 像素级对齐；
 * 3. 纯粹 2 列精致磁贴网格展示所有二级动作（大图标 + 文本 + 激活态高亮）。
 */
@Composable
fun ReaderActionPopover(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    overflowActions: List<DockActionItem>,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    AperirePopoverMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        direction = PopoverDirection.Above,
        alignment = PopoverAlignment.Center,
        matchAnchorWidth = true,
        gap = 10.dp,
        maxHeight = 360.dp,
        modifier = modifier
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            val chunked = overflowActions.chunked(2)
            chunked.forEach { rowActions ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    rowActions.forEach { action ->
                        PopoverActionCard(
                            action = action,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDismissRequest()
                                when (action) {
                                    is DockActionItem.SheetLauncher -> action.onClick()
                                    is DockActionItem.ToggleShortcut -> action.onToggle()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (rowActions.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PopoverActionCard(
    action: DockActionItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = when (action) {
        is DockActionItem.SheetLauncher -> action.isSheetOpen
        is DockActionItem.ToggleShortcut -> action.isActive
    }

    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
    }

    val contentColor = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
        ) {
            Icon(
                imageVector = action.displayIcon(),
                contentDescription = action.contentDescription,
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = action.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
