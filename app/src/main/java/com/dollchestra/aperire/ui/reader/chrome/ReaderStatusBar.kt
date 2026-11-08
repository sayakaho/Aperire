package com.dollchestra.aperire.ui.reader.chrome

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.Color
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
import com.dollchestra.aperire.ui.components.readersettings.LocalReadingColors
import com.dollchestra.aperire.ui.components.readersettings.MicroBatteryIcon
import com.dollchestra.aperire.ui.components.readersettings.getFormattedTime
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 阅读状态栏插槽数据模型。
 */
data class ReaderStatusBarMetrics(
    val chapterTitle: String,
    val chapterNumber: Int,
    val totalChapters: Int,
    val currentPage: Int,
    val totalPages: Int,
    val progressPercent: Float,
    val chapterProgress: Float = 0f,
    val currentStandardPage: Int,
    val totalStandardPages: Int
) {
    companion object
}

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
 * 通用状态栏行组件，专供阅读器主界面状态栏遮罩渲染。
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
