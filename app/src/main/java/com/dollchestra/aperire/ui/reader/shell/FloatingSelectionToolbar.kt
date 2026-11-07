package com.dollchestra.aperire.ui.reader.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.SelectionAnchorMath
import com.dollchestra.aperire.ui.components.AperireMenuItem
import com.dollchestra.aperire.ui.components.AperirePopoverMenu
import com.dollchestra.aperire.ui.components.PopoverAlignment
import com.dollchestra.aperire.ui.theme.ElevationTokens
import com.dollchestra.aperire.ui.theme.PillShape

/**
 * 选中文本时的瞬态悬浮操作工具栏。
 *
 * 专注于小说阅读场景下的即时动作（查词/翻译、复制、书内搜索、系统分享），
 * 不维护任何持久化状态，随选区释放即刻销毁。
 */
@Composable
fun FloatingSelectionToolbar(
    visible: Boolean,
    position: SelectionAnchorMath.ToolbarPosition,
    onCopy: () -> Unit,
    onSearch: () -> Unit,
    onShare: () -> Unit,
    onWebSearch: () -> Unit,
    onProcessTextAction: (ProcessTextAction) -> Unit,
    onSizeMeasured: ((IntSize) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showMoreMenu by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!visible) {
            showMoreMenu = false
        }
    }

    val context = LocalContext.current
    val processTextActions = remember(context) {
        ProcessTextHelper.queryProcessTextActions(context)
    }

    val primaryAction = processTextActions.firstOrNull()
    val secondaryActions = if (processTextActions.size > 1) processTextActions.drop(1) else emptyList()

    val transformOrigin = when (position.placement) {
        SelectionAnchorMath.VerticalPlacement.ABOVE -> TransformOrigin(0.5f, 1f)
        SelectionAnchorMath.VerticalPlacement.BELOW -> TransformOrigin(0.5f, 0f)
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        ) + scaleIn(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            transformOrigin = transformOrigin,
            initialScale = 0.85f
        ),
        exit = fadeOut(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessHigh
            )
        ) + scaleOut(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessHigh
            ),
            transformOrigin = transformOrigin,
            targetScale = 0.9f
        ),
        modifier = modifier.graphicsLayer {
            translationX = position.x
            translationY = position.y
        }
    ) {
        Surface(
            shape = PillShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = ElevationTokens.FloatingBar.tonal,
            shadowElevation = ElevationTokens.FloatingBar.shadow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            modifier = Modifier.onSizeChanged { onSizeMeasured?.invoke(it) }
        ) {
            Row(
                modifier = Modifier
                    .height(44.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // 1. 复制
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = stringResource(R.string.reader_selection_copy),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // 2. 首选查词/翻译应用快捷方式（若设备上存在）
                if (primaryAction != null) {
                    IconButton(
                        onClick = { onProcessTextAction(primaryAction) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        if (primaryAction.icon != null) {
                            Image(
                                bitmap = primaryAction.icon,
                                contentDescription = primaryAction.label,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Translate,
                                contentDescription = primaryAction.label,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // 3. 书内搜索
                IconButton(
                    onClick = onSearch,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = stringResource(R.string.reader_selection_search),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }

                VerticalDivider(
                    modifier = Modifier
                        .height(16.dp)
                        .padding(horizontal = 2.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                )

                // 4. 更多菜单（展开其他三方查词翻译、网页搜索、系统分享）
                Box {
                    IconButton(
                        onClick = { showMoreMenu = true },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.reader_selection_more),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AperirePopoverMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false },
                        alignment = PopoverAlignment.End,
                        width = 200.dp
                    ) {
                        if (secondaryActions.isNotEmpty()) {
                            secondaryActions.forEach { action ->
                                AperireMenuItem(
                                    text = action.label,
                                    leadingIcon = {
                                        if (action.icon != null) {
                                            Image(
                                                bitmap = action.icon,
                                                contentDescription = null,
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Translate,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        onProcessTextAction(action)
                                    }
                                )
                            }

                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }

                        AperireMenuItem(
                            text = stringResource(R.string.reader_selection_web_search),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Language,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onWebSearch()
                            }
                        )

                        AperireMenuItem(
                            text = stringResource(R.string.reader_selection_share),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onShare()
                            }
                        )
                    }
                }
            }
        }
    }
}
