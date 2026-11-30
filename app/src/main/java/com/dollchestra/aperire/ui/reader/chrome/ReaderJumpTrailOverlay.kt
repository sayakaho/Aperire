package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReadingAnchor
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import kotlin.math.roundToInt

private const val MAX_VISIBLE_TICKS = 6
private const val RAIL_VERTICAL_BIAS = 0.24f
private val RAIL_TOUCH_WIDTH = 28.dp
private val RAIL_DOT_SIZE = 4.5.dp
private val RAIL_TICK_HEIGHT = 2.dp
private val RAIL_TICK_SPACING = 6.dp
private val MENU_MIN_WIDTH = 220.dp
private val MENU_MAX_WIDTH = 280.dp
private val MENU_MAX_HEIGHT = 360.dp
private val MENU_CORNER_RADIUS = 20.dp
private val MENU_ITEM_CORNER_RADIUS = 12.dp

/**
 * 右侧外边距竖排点线足迹条与展开式预览菜单。
 *
 * 视觉上仅占用极窄的右侧页边距空间；点击区只消费单击事件，不拦截边缘滑动返回或翻页手势。
 */
@Composable
fun ReaderJumpTrailOverlay(
    railVisible: Boolean,
    menuExpanded: Boolean,
    anchors: List<ReadingAnchor>,
    marginRightDp: Float,
    indicatorColor: Color,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onSelectAnchor: (index: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val railAlignment = BiasAlignment(horizontalBias = 1f, verticalBias = RAIL_VERTICAL_BIAS)

    Box(modifier = modifier.fillMaxSize()) {
        if (menuExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { onDismissMenu() })
                    }
            )
        }

        AnimatedVisibility(
            visible = menuExpanded && anchors.isNotEmpty(),
            enter = scaleIn(
                animationSpec = MotionTokens.bouncyInteractive(),
                initialScale = 0.92f,
                transformOrigin = TransformOrigin(1f, 0.5f)
            ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
            exit = scaleOut(
                animationSpec = MotionTokens.smoothPlacement(),
                targetScale = 0.94f,
                transformOrigin = TransformOrigin(1f, 0.5f)
            ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()),
            modifier = Modifier
                .align(railAlignment)
                .displayCutoutPadding()
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 28.dp, top = 12.dp, bottom = 12.dp)
        ) {
            JumpTrailMenuCard(
                anchors = anchors,
                onSelectAnchor = { index ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectAnchor(index)
                }
            )
        }

        AnimatedVisibility(
            visible = (railVisible || menuExpanded) && anchors.isNotEmpty(),
            enter = slideInHorizontally(
                animationSpec = MotionTokens.smoothPlacement(),
                initialOffsetX = { it }
            ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
            exit = slideOutHorizontally(
                animationSpec = MotionTokens.smoothPlacement(),
                targetOffsetX = { it }
            ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()),
            modifier = Modifier
                .align(railAlignment)
                .displayCutoutPadding()
        ) {
            JumpTrailMarginRail(
                anchorCount = anchors.size,
                marginRightDp = marginRightDp,
                indicatorColor = indicatorColor,
                menuExpanded = menuExpanded,
                onToggleMenu = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleMenu()
                }
            )
        }
    }
}

@Composable
private fun JumpTrailMarginRail(
    anchorCount: Int,
    marginRightDp: Float,
    indicatorColor: Color,
    menuExpanded: Boolean,
    onToggleMenu: () -> Unit
) {
    val railDesc = stringResource(R.string.reader_jump_trail_desc)
    val tickCount = anchorCount.coerceAtMost(MAX_VISIBLE_TICKS)
    val endInset = ((marginRightDp - 8f) / 2f).coerceIn(4f, 12f).dp
    val dotColor by animateColorAsState(
        targetValue = if (menuExpanded) {
            MaterialTheme.colorScheme.primary
        } else {
            indicatorColor.copy(alpha = 0.72f)
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "jumpTrailDotColor"
    )

    Box(
        contentAlignment = Alignment.CenterEnd,
        modifier = Modifier
            .width(RAIL_TOUCH_WIDTH)
            .semantics(mergeDescendants = true) {
                contentDescription = railDesc
                role = Role.Button
                onClick {
                    onToggleMenu()
                    true
                }
            }
            .pointerInput(onToggleMenu) {
                detectTapGestures(onTap = { onToggleMenu() })
            }
            .padding(top = 12.dp, bottom = 12.dp, end = endInset)
    ) {
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(RAIL_TICK_SPACING)
        ) {
            Box(
                modifier = Modifier
                    .size(RAIL_DOT_SIZE)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            repeat(tickCount) { index ->
                val tickWidth = when (index) {
                    0 -> 10.dp
                    1 -> 8.dp
                    else -> 6.dp
                }
                val baseAlpha = when (index) {
                    0 -> 0.58f
                    1 -> 0.44f
                    2 -> 0.36f
                    else -> 0.28f
                }
                val tickColor = if (menuExpanded && index == 0) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                } else {
                    indicatorColor.copy(alpha = if (menuExpanded) (baseAlpha + 0.14f).coerceAtMost(0.85f) else baseAlpha)
                }
                Box(
                    modifier = Modifier
                        .width(tickWidth)
                        .height(RAIL_TICK_HEIGHT)
                        .clip(CircleShape)
                        .background(tickColor)
                )
            }
        }
    }
}

@Composable
private fun JumpTrailMenuCard(
    anchors: List<ReadingAnchor>,
    onSelectAnchor: (index: Int) -> Unit
) {
    val menuShape = RoundedCornerShape(MENU_CORNER_RADIUS)

    Surface(
        shape = menuShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier
            .widthIn(min = MENU_MIN_WIDTH, max = MENU_MAX_WIDTH)
            .heightIn(max = MENU_MAX_HEIGHT)
            .aperireDropShadow(shape = menuShape, level = AperireShadowLevel.Panel)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = stringResource(R.string.reader_jump_trail_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = anchors.size.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))

            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                anchors.forEachIndexed { index, anchor ->
                    JumpTrailMenuItem(
                        anchor = anchor,
                        isMostRecent = index == 0,
                        onClick = { onSelectAnchor(index) }
                    )
                }
            }
        }
    }
}

@Composable
private fun JumpTrailMenuItem(
    anchor: ReadingAnchor,
    isMostRecent: Boolean,
    onClick: () -> Unit
) {
    val hasSnippet = anchor.snippet.isNotBlank()
    val fallbackTitle = anchor.chapterTitle.ifBlank {
        stringResource(R.string.reader_action_jump_back)
    }
    val primaryText = if (hasSnippet) anchor.snippet else fallbackTitle
    val progressLabel = stringResource(
        R.string.reader_jump_trail_progress,
        (anchor.progressPercent.coerceIn(0f, 1f) * 100f).roundToInt()
    )
    val metaText = if (hasSnippet && anchor.chapterTitle.isNotBlank()) {
        "${anchor.chapterTitle} · $progressLabel"
    } else {
        progressLabel
    }

    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MENU_ITEM_CORNER_RADIUS))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(width = 6.dp, height = 6.dp)
                .clip(CircleShape)
                .background(
                    if (isMostRecent) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                )
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = primaryText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = metaText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
