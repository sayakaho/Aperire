package com.dollchestra.aperire.ui.reader.chrome

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.Headphones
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.SelectionAnchorMath
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuItem
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow

@Composable
fun ReaderSelectionToolbar(
    visible: Boolean,
    position: SelectionAnchorMath.ToolbarPosition,
    onCopy: () -> Unit,
    onReadAloud: () -> Unit,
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

    val density = LocalDensity.current
    val shadowLevel = AperireShadowLevel.Floating
    val bleedHorizontalPx = with(density) { shadowLevel.bleedHorizontal.toPx() }
    val bleedTopPx = with(density) { shadowLevel.bleedTop.toPx() }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = MotionTokens.smoothPlacement()) + scaleIn(
            animationSpec = MotionTokens.bouncyInteractive(),
            transformOrigin = transformOrigin,
            initialScale = 0.85f
        ),
        exit = fadeOut(animationSpec = MotionTokens.smoothPlacement()) + scaleOut(
            animationSpec = MotionTokens.smoothPlacement(),
            transformOrigin = transformOrigin,
            targetScale = 0.9f
        ),
        modifier = modifier.graphicsLayer {
            translationX = position.x - bleedHorizontalPx
            translationY = position.y - bleedTopPx
        }
    ) {
        Box(modifier = Modifier.padding(shadowLevel.bleedInsets)) {
            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .aperireDropShadow(shape = PillShape, level = shadowLevel)
                    .onSizeChanged { onSizeMeasured?.invoke(it) }
            ) {
            Row(
                modifier = Modifier
                    .height(44.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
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

                IconButton(
                    onClick = onReadAloud,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = stringResource(R.string.reader_selection_read_aloud),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }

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
}

data class ProcessTextAction(
    val id: String,
    val label: String,
    val icon: ImageBitmap?,
    val component: ComponentName
)

object ProcessTextHelper {

    fun queryProcessTextActions(context: Context): List<ProcessTextAction> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
        val resolvedList = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        val selfPackage = context.packageName

        return resolvedList.mapNotNull { info ->
            val activityInfo = info.activityInfo ?: return@mapNotNull null
            if (activityInfo.packageName == selfPackage) return@mapNotNull null

            val label = info.loadLabel(pm).toString().takeIf { it.isNotBlank() }
                ?: activityInfo.name.substringAfterLast('.')
            val iconBitmap = runCatching {
                info.loadIcon(pm)?.toBitmap(48, 48)?.asImageBitmap()
            }.getOrNull()

            ProcessTextAction(
                id = "${activityInfo.packageName}/${activityInfo.name}",
                label = label,
                icon = iconBitmap,
                component = ComponentName(activityInfo.packageName, activityInfo.name)
            )
        }
    }

    fun executeProcessText(context: Context, text: String, component: ComponentName) {
        runCatching {
            val intent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_PROCESS_TEXT, text)
                putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                this.component = component
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }
    }

    fun executeWebSearch(context: Context, text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                putExtra(SearchManager.QUERY, text)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }
    }

    fun executeShare(context: Context, text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_TEXT, text)
                type = "text/plain"
            }
            val chooser = Intent.createChooser(intent, null).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(chooser)
        }
    }
}
