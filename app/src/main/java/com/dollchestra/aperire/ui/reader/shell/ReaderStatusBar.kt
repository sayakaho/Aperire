package com.dollchestra.aperire.ui.reader.shell

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ChapterTitleVariant
import com.dollchestra.aperire.domain.reader.ProgressVariant
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.StatusBarComponent
import com.dollchestra.aperire.domain.reader.TimeBatteryVariant
import com.dollchestra.aperire.ui.reader.ReaderStatusBarMetrics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.reader.LocalReadingColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt


private data class SystemBarState(
    val time: String,
    val batteryLevel: Int,
    val isCharging: Boolean
)

internal data class BatteryState(
    val level: Int,
    val isCharging: Boolean
)

internal fun parseBatteryState(intent: Intent?): BatteryState {
    if (intent == null) return BatteryState(level = 100, isCharging = false)
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    val batteryLevel = if (level >= 0 && scale > 0) {
        (level * 100f / scale).roundToInt().coerceIn(0, 100)
    } else {
        100
    }
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
    return BatteryState(level = batteryLevel, isCharging = isCharging)
}

/**
 * 阅读器原生 Compose 页面版芯与页眉页脚骨架遮罩层。
 *
 * 承担职责：
 * 1. 物理安全区隔离：外层自动规避屏幕摄像头挖孔安全区（[displayCutoutPadding]）；
 * 2. 边距与槽位布局：依据 [ReadingSettings.pagePaddingTopDp] 与 [ReadingSettings.pagePaddingBottomDp]
 *    在顶部与底部占用页眉和页脚渲染区，承载章节标题、阅读进度与时间电量等插槽组件；
 * 3. 内部版芯承载：中间区域扣除左右页边距后留出内部版芯空间供 [content] 铺满；
 * 4. 动画淡入淡出：呼出外部菜单时仅对页眉页脚做透明度淡出，保持版芯物理占位高度恒定以杜绝排版重排。
 */
@Composable
fun ReaderStatusBarOverlay(
    visible: Boolean,
    metrics: ReaderStatusBarMetrics,
    settings: ReadingSettings,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val context = LocalContext.current
    val readingColors = LocalReadingColors.current

    // 系统时钟（基于 ACTION_TIME_TICK 广播，仅当状态栏可见时注册监听）
    var currentTime by remember { mutableStateOf(getFormattedTime()) }

    DisposableEffect(visible, context) {
        if (!visible) return@DisposableEffect onDispose {}

        currentTime = getFormattedTime()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_TIME_TICK) {
                    currentTime = getFormattedTime()
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_TIME_TICK)
        context.registerReceiver(receiver, filter)
        onDispose {
            context.unregisterReceiver(receiver)
        }
    }

    // 系统电量广播监听（首帧同步读取 stickyIntent 完整状态，仅当状态栏可见时注册监听）
    val initialBatteryState = remember(context) {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val stickyIntent = context.registerReceiver(null, filter)
        parseBatteryState(stickyIntent)
    }
    var batteryLevel by remember { mutableIntStateOf(initialBatteryState.level) }
    var isCharging by remember { mutableStateOf(initialBatteryState.isCharging) }

    DisposableEffect(visible, context) {
        if (!visible) return@DisposableEffect onDispose {}

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                    val state = parseBatteryState(intent)
                    batteryLevel = state.level
                    isCharging = state.isCharging
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val stickyIntent = context.registerReceiver(receiver, filter)
        if (stickyIntent != null) {
            val state = parseBatteryState(stickyIntent)
            batteryLevel = state.level
            isCharging = state.isCharging
        }
        onDispose {
            context.unregisterReceiver(receiver)
        }
    }

    val alpha = if (settings.statusBarDimmed) 0.55f else 0.88f
    val contentColor = readingColors.onBackground.copy(alpha = alpha)

    ReaderStatusBarContent(
        visible = visible,
        metrics = metrics,
        settings = settings,
        time = currentTime,
        batteryLevel = batteryLevel,
        isCharging = isCharging,
        contentColor = contentColor,
        modifier = modifier,
        content = content
    )
}

@Composable
internal fun ReaderStatusBarContent(
    visible: Boolean,
    metrics: ReaderStatusBarMetrics,
    settings: ReadingSettings,
    time: String,
    batteryLevel: Int,
    isCharging: Boolean,
    contentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val systemState = SystemBarState(
        time = time,
        batteryLevel = batteryLevel,
        isCharging = isCharging
    )

    val fontSize = settings.statusBarFontSizeSp.sp
    val statusBarAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "reader_status_bar_alpha"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .displayCutoutPadding()
    ) {
        // 顶部页眉行 (Native 上页边距区 + 页眉槽位，高度严格由 pagePaddingTopDp 控制)
        ReaderStatusBarRow(
            leftComponent = settings.headerLeftComponent,
            centerComponent = settings.headerCenterComponent,
            rightComponent = settings.headerRightComponent,
            metrics = metrics,
            settings = settings,
            contentColor = contentColor,
            fontSize = fontSize,
            time = time,
            batteryLevel = batteryLevel,
            isCharging = isCharging,
            modifier = Modifier
                .fillMaxWidth()
                .height(settings.pagePaddingTopDp.dp)
                .padding(
                    start = settings.pagePaddingLeftDp.dp + STATUS_BAR_CORNER_SAFETY_PADDING,
                    end = settings.pagePaddingRightDp.dp + STATUS_BAR_CORNER_SAFETY_PADDING
                )
                .graphicsLayer { this.alpha = statusBarAlpha }
        )

        // 中央正文版芯容器 (扣除左右页边距后，内部画布直接铺满)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(
                    start = settings.pagePaddingLeftDp.dp,
                    end = settings.pagePaddingRightDp.dp
                )
        ) {
            content()
        }

        // 底部页脚行 (Native 下页边距区 + 页脚槽位，高度严格由 pagePaddingBottomDp 控制)
        ReaderStatusBarRow(
            leftComponent = settings.footerLeftComponent,
            centerComponent = settings.footerCenterComponent,
            rightComponent = settings.footerRightComponent,
            metrics = metrics,
            settings = settings,
            contentColor = contentColor,
            fontSize = fontSize,
            time = time,
            batteryLevel = batteryLevel,
            isCharging = isCharging,
            modifier = Modifier
                .fillMaxWidth()
                .height(settings.pagePaddingBottomDp.dp)
                .padding(
                    start = settings.pagePaddingLeftDp.dp + STATUS_BAR_CORNER_SAFETY_PADDING,
                    end = settings.pagePaddingRightDp.dp + STATUS_BAR_CORNER_SAFETY_PADDING
                )
                .graphicsLayer { this.alpha = statusBarAlpha }
        )
    }
}

/**
 * 通用状态栏行组件，供阅读器主界面状态栏遮罩与设置页仿真阅读画布统一复用。
 */
@Composable
fun ReaderStatusBarRow(
    leftComponent: StatusBarComponent?,
    centerComponent: StatusBarComponent?,
    rightComponent: StatusBarComponent?,
    metrics: ReaderStatusBarMetrics,
    settings: ReadingSettings,
    contentColor: Color,
    modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = settings.statusBarFontSizeSp.sp,
    time: String = remember { getFormattedTime() },
    batteryLevel: Int = 85,
    isCharging: Boolean = false
) {
    val systemState = SystemBarState(
        time = time,
        batteryLevel = batteryLevel,
        isCharging = isCharging
    )
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StatusBarRowContent(
            leftComponent = leftComponent,
            centerComponent = centerComponent,
            rightComponent = rightComponent,
            metrics = metrics,
            systemState = systemState,
            settings = settings,
            contentColor = contentColor,
            fontSize = fontSize
        )
    }
}

// 现代全面屏圆角与边角防裁切安全间距
private val STATUS_BAR_CORNER_SAFETY_PADDING = 10.dp

/**
 * 状态栏行内容布局：
 * 1. 严格遵守槽位语义：左靠左 (Start)、中居中 (Center)、右靠右 (End)；
 * 2. 时间电量、章节进度的容器宽度严格由内部内容撑起 (wrapContentWidth)；
 * 3. 章节标题存在时以 weight(1f) 占据整行剩余弹性空间，文字过长时自然省略号；
 * 4. 空槽位完全不占空间。
 */
@Composable
private fun RowScope.StatusBarRowContent(
    leftComponent: StatusBarComponent?,
    centerComponent: StatusBarComponent?,
    rightComponent: StatusBarComponent?,
    metrics: ReaderStatusBarMetrics,
    systemState: SystemBarState,
    settings: ReadingSettings,
    contentColor: Color,
    fontSize: androidx.compose.ui.unit.TextUnit
) {
    val hasChapterTitle = leftComponent == StatusBarComponent.ChapterTitle ||
        centerComponent == StatusBarComponent.ChapterTitle ||
        rightComponent == StatusBarComponent.ChapterTitle

    @Composable
    fun RenderBox(
        component: StatusBarComponent?,
        slotAlignment: Alignment,
        textAlign: TextAlign,
        modifier: Modifier
    ) {
        if (component == null) return
        Box(
            modifier = modifier,
            contentAlignment = slotAlignment
        ) {
            RenderSlotComponent(
                component = component,
                metrics = metrics,
                systemState = systemState,
                settings = settings,
                contentColor = contentColor,
                fontSize = fontSize,
                textAlign = textAlign
            )
        }
    }

    if (hasChapterTitle) {
        // 有章节标题时：标题用 weight(1f) 弹性吸收全部剩余空间，时间电量和进度严格 wrapContentWidth
        RenderBox(
            component = leftComponent,
            slotAlignment = Alignment.CenterStart,
            textAlign = TextAlign.Start,
            modifier = if (leftComponent == StatusBarComponent.ChapterTitle) Modifier.weight(1f) else Modifier.wrapContentWidth()
        )
        RenderBox(
            component = centerComponent,
            slotAlignment = Alignment.Center,
            textAlign = TextAlign.Center,
            modifier = if (centerComponent == StatusBarComponent.ChapterTitle) Modifier.weight(1f) else Modifier.wrapContentWidth()
        )
        RenderBox(
            component = rightComponent,
            slotAlignment = Alignment.CenterEnd,
            textAlign = TextAlign.End,
            modifier = if (rightComponent == StatusBarComponent.ChapterTitle) Modifier.weight(1f) else Modifier.wrapContentWidth()
        )
    } else {
        // 无章节标题时：所有非空组件的容器宽度严格由内容撑起 (wrapContentWidth)，中间通过弹性 Spacer 推开
        if (leftComponent != null) {
            RenderBox(
                component = leftComponent,
                slotAlignment = Alignment.CenterStart,
                textAlign = TextAlign.Start,
                modifier = Modifier.wrapContentWidth()
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        if (centerComponent != null) {
            RenderBox(
                component = centerComponent,
                slotAlignment = Alignment.Center,
                textAlign = TextAlign.Center,
                modifier = Modifier.wrapContentWidth()
            )
            Spacer(modifier = Modifier.weight(1f))
        }
        if (rightComponent != null) {
            RenderBox(
                component = rightComponent,
                slotAlignment = Alignment.CenterEnd,
                textAlign = TextAlign.End,
                modifier = Modifier.wrapContentWidth()
            )
        }
    }
}

/**
 * 槽位单项渲染器
 */
@Composable
private fun RenderSlotComponent(
    component: StatusBarComponent?,
    metrics: ReaderStatusBarMetrics,
    systemState: SystemBarState,
    settings: ReadingSettings,
    contentColor: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    textAlign: TextAlign
) {
    if (component == null) return

    when (component) {
        StatusBarComponent.ChapterTitle -> {
            val titleText = when (settings.chapterTitleVariant) {
                ChapterTitleVariant.TitleOnly -> metrics.chapterTitle
                ChapterTitleVariant.TitleAndChapterPages -> {
                    if (metrics.totalPages > 0) {
                        "${metrics.chapterTitle} · ${metrics.currentPage}/${metrics.totalPages}"
                    } else {
                        metrics.chapterTitle
                    }
                }
            }
            Text(
                text = titleText,
                color = contentColor,
                fontSize = fontSize,
                fontWeight = FontWeight.Normal,
                textAlign = textAlign,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
        StatusBarComponent.ReadingProgress -> {
            val pct = (metrics.progressPercent * 100).coerceIn(0f, 100f)
            val progressText = when (settings.progressVariant) {
                ProgressVariant.TotalPercentage -> String.format(Locale.getDefault(), "%.1f%%", pct)
                ProgressVariant.TotalChapters -> stringResource(R.string.status_bar_progress_chapters_val, metrics.chapterNumber, metrics.totalChapters)
                ProgressVariant.StandardPages -> stringResource(R.string.status_bar_progress_standard_pages_val, metrics.currentStandardPage, metrics.totalStandardPages)
            }
            Text(
                text = progressText,
                color = contentColor,
                fontSize = fontSize,
                fontWeight = FontWeight.Normal,
                textAlign = textAlign,
                maxLines = 1
            )
        }
        StatusBarComponent.TimeAndBattery -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                when (settings.timeBatteryVariant) {
                    TimeBatteryVariant.TimeAndIcon -> {
                        Text(text = systemState.time, color = contentColor, fontSize = fontSize, maxLines = 1)
                        MicroBatteryIcon(level = systemState.batteryLevel, isCharging = systemState.isCharging, color = contentColor)
                    }
                    TimeBatteryVariant.TimeAndPercentage -> {
                        Text(text = "${systemState.time} ${systemState.batteryLevel}%", color = contentColor, fontSize = fontSize, maxLines = 1)
                    }
                    TimeBatteryVariant.TimeAndIconAndPercentage -> {
                        Text(text = systemState.time, color = contentColor, fontSize = fontSize, maxLines = 1)
                        MicroBatteryIcon(level = systemState.batteryLevel, isCharging = systemState.isCharging, color = contentColor)
                        Text(text = "${systemState.batteryLevel}%", color = contentColor, fontSize = fontSize, maxLines = 1)
                    }
                    TimeBatteryVariant.TimeOnly -> {
                        Text(text = systemState.time, color = contentColor, fontSize = fontSize, maxLines = 1)
                    }
                    TimeBatteryVariant.IconOnly -> {
                        MicroBatteryIcon(level = systemState.batteryLevel, isCharging = systemState.isCharging, color = contentColor)
                    }
                    TimeBatteryVariant.PercentageOnly -> {
                        Text(text = "${systemState.batteryLevel}%", color = contentColor, fontSize = fontSize, maxLines = 1)
                    }
                }
            }
        }
    }
}


/**
 * 状态栏原生微缩电池图符组件。
 */
@Composable
internal fun MicroBatteryIcon(
    level: Int,
    isCharging: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(width = 18.dp, height = 9.dp)) {
        val strokeWidthPx = 1.dp.toPx()
        val cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
        val bodyWidth = size.width - 2.5.dp.toPx()
        val bodyHeight = size.height

        // 电池外壳
        drawRoundRect(
            color = color,
            topLeft = Offset(0f, 0f),
            size = Size(bodyWidth, bodyHeight),
            cornerRadius = cornerRadius,
            style = Stroke(width = strokeWidthPx)
        )

        // 正极触点凸起
        val capWidth = 1.5.dp.toPx()
        val capHeight = bodyHeight * 0.45f
        val capTop = (bodyHeight - capHeight) / 2f
        drawRoundRect(
            color = color,
            topLeft = Offset(bodyWidth + 0.5.dp.toPx(), capTop),
            size = Size(capWidth, capHeight),
            cornerRadius = CornerRadius(0.8.dp.toPx(), 0.8.dp.toPx())
        )

        // 内部填充电量
        val fillPadding = 1.5.dp.toPx()
        val maxFillWidth = (bodyWidth - fillPadding * 2f).coerceAtLeast(0f)
        val fillWidth = (maxFillWidth * (level / 100f)).coerceIn(0f, maxFillWidth)
        val fillHeight = (bodyHeight - fillPadding * 2f).coerceAtLeast(0f)

        if (fillWidth > 0f && fillHeight > 0f) {
            drawRoundRect(
                color = color,
                topLeft = Offset(fillPadding, fillPadding),
                size = Size(fillWidth, fillHeight),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
        }
    }
}

internal fun getFormattedTime(): String {
    val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
    return formatter.format(Date())
}

@Preview(showBackground = true)
@Composable
private fun ReaderStatusBarOverlayPreview() {
    AperireTheme {
        ReaderStatusBarContent(
            visible = true,
            metrics = ReaderStatusBarMetrics(
                chapterTitle = "第一章 初始之地",
                chapterNumber = 1,
                totalChapters = 20,
                currentPage = 3,
                totalPages = 12,
                progressPercent = 0.15f,
                currentStandardPage = 45,
                totalStandardPages = 300
            ),
            settings = ReadingSettings(),
            time = "14:30",
            batteryLevel = 85,
            isCharging = false,
            contentColor = Color.DarkGray
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "正文阅读版芯区域")
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MicroBatteryIconPreview() {
    AperireTheme {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MicroBatteryIcon(level = 100, isCharging = false, color = Color.Black)
            MicroBatteryIcon(level = 50, isCharging = false, color = Color.Black)
            MicroBatteryIcon(level = 15, isCharging = true, color = Color.Black)
        }
    }
}
