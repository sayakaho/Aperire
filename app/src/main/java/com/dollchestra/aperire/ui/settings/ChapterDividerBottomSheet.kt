package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.caverock.androidsvg.RenderOptions
import com.caverock.androidsvg.SVG
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.CustomChapterDividerItem
import com.dollchestra.aperire.ui.theme.SheetShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterDividerBottomSheet(
    selectedDividerId: String,
    customDividers: List<CustomChapterDividerItem>,
    onSelectDividerId: (String) -> Unit,
    onAddCustomDivider: (String) -> Unit,
    onDeleteCustomDivider: (String) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val waveSvg = remember(context) {
        com.dollchestra.aperire.data.parser.epub.ChapterDividers.getWaveSvg(context)
    }
    var svgInput by remember { mutableStateOf("") }
    val isValidSvg = remember(svgInput) {
        val trimmed = svgInput.trim()
        trimmed.contains("<svg", ignoreCase = true) && trimmed.contains("</svg>", ignoreCase = true)
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            // 标题
            Text(
                text = stringResource(R.string.reader_settings_chapter_divider),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                // 1. 无分割线选项卡片
                item(key = "divider_none") {
                    DividerNoneCard(
                        isSelected = selectedDividerId == "none",
                        onClick = { onSelectDividerId("none") }
                    )
                }

                // 2. 内置波纹分割线卡片
                item(key = "divider_wave") {
                    DividerSvgCard(
                        svgContent = waveSvg,
                        isSelected = selectedDividerId == "wave",
                        onSelect = { onSelectDividerId("wave") },
                        onDelete = null
                    )
                }

                // 3. 用户自定义卡片列表
                items(customDividers, key = { it.id }) { item ->
                    DividerSvgCard(
                        svgContent = item.svg,
                        isSelected = selectedDividerId == item.id,
                        onSelect = { onSelectDividerId(item.id) },
                        onDelete = { onDeleteCustomDivider(item.id) }
                    )
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )

            // 底部：添加自定义 SVG 输入区（保存时自动清洗为类似 Android Studio Drawable 前景资产）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.reader_settings_chapter_divider_add_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = svgInput,
                        onValueChange = { svgInput = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.reader_settings_chapter_divider_input_placeholder),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )

                    Button(
                        onClick = {
                            if (isValidSvg) {
                                onAddCustomDivider(svgInput.trim())
                                svgInput = ""
                            }
                        },
                        enabled = isValidSvg,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.reader_settings_chapter_divider_add_button),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.reader_settings_chapter_divider_add_button))
                    }
                }
            }
        }
    }
}

/**
 * 无分割线卡片
 */
@Composable
private fun DividerNoneCard(
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Block,
                    contentDescription = null,
                    tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.reader_settings_chapter_divider_none),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
            }

            if (isSelected) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 单个 SVG 分割线预览卡片
 */
@Composable
private fun DividerSvgCard(
    svgContent: String,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // SVG 画布渲染
            SvgPreview(
                svgContent = svgContent,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 40.dp, vertical = 6.dp)
            )

            // 透明触摸截取层：点击整个卡片触发选择
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClick = onSelect)
            )

            // 选中标记
            if (isSelected) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 12.dp)
                        .size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // 删除按钮（仅自定义卡片提供）
            if (onDelete != null) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = stringResource(R.string.reader_settings_chapter_divider_delete),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * 原生 Picture / Canvas 极速直出渲染器：
 * 1. 使用 AndroidSVG 将 SVG 文本直接解析并录制为原生 android.graphics.Picture
 * 2. 彻底抛弃 WebView 与多进程，在 Compose 硬件加速 Canvas 上以原生 Picture 绘制
 * 3. 动态注入当前主题的前景色与背景色 CSS 变量，确保与暗黑模式无缝融合
 */
@Composable
private fun SvgPreview(
    svgContent: String,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val inkColorHex = if (isDark) "#E2E2E6" else "#2D241E"
    val bgColorHex = if (isDark) "#1E1F22" else "#FAF8F5"

    val picture = remember(svgContent, isDark) {
        runCatching {
            val svg = SVG.getFromString(svgContent)
            val css = """
                :root, svg {
                    color: $inkColorHex;
                    --divider-ink: $inkColorHex;
                    --divider-bg: $bgColorHex;
                }
            """.trimIndent()
            val options = RenderOptions.create().css(css)
            val viewBox = svg.documentViewBox
            val docW = if (svg.documentWidth > 0) svg.documentWidth else viewBox?.width() ?: 1040f
            val docH = if (svg.documentHeight > 0) svg.documentHeight else viewBox?.height() ?: 32f
            svg.renderToPicture(docW.toInt().coerceAtLeast(1), docH.toInt().coerceAtLeast(1), options)
        }.getOrNull()
    }

    if (picture != null) {
        Canvas(modifier = modifier) {
            val picW = picture.width.toFloat().takeIf { it > 0 } ?: size.width
            val picH = picture.height.toFloat().takeIf { it > 0 } ?: size.height
            val scale = minOf(size.width / picW, size.height / picH)
            val dx = (size.width - picW * scale) / 2f
            val dy = (size.height - picH * scale) / 2f

            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.save()
                canvas.nativeCanvas.translate(dx, dy)
                canvas.nativeCanvas.scale(scale, scale)
                canvas.nativeCanvas.drawPicture(picture)
                canvas.nativeCanvas.restore()
            }
        }
    }
}
