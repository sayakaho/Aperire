package com.dollchestra.aperire.ui.components.stats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.domain.stats.StatsPeriod
import com.dollchestra.aperire.domain.stats.canStepStatsForward
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuItem
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.PopoverDirection
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape
import com.dollchestra.aperire.ui.designsystem.theme.currentJavaLocale
import com.dollchestra.aperire.ui.designsystem.theme.rememberDateFormatter
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle as JavaTextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

// region 1. 底部周期选择器入口

private const val YEAR_GRID_COLUMNS = 2
private const val MIN_VISIBLE_YEAR_SPAN = 4
private const val MIN_MONTH_POPOVER_SPAN = 24L
private const val CALENDAR_FIXED_WEEK_ROWS = 6

private object StatsDatePickerDefaults {
    val DayCellHeight = 44.dp
    val DayCircleSize = 34.dp
    val WeekRowHeight = 46.dp
    val MonthCardCorner = 18.dp
    val YearTileHeight = 64.dp
    val TileCorner = 16.dp
    val ActivityDotSize = 4.dp
    val MonthMenuWidth = 204.dp
    val MonthMenuMaxHeight = 280.dp
}

private enum class CalendarSelectionMode {
    Day,
    Week,
    Month,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StatsDatePickerSheet(
    selectedPeriod: StatsPeriod,
    anchorDate: LocalDate,
    today: LocalDate,
    summary: ReadingStatisticsSummary,
    periodAccent: ExpressiveAccentPair,
    onSelectDate: (LocalDate) -> Unit,
    onJumpToCurrent: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val isHistorical = remember(anchorDate, selectedPeriod, today) {
        canStepStatsForward(anchorDate, selectedPeriod, today)
    }

    val titleRes = when (selectedPeriod) {
        StatsPeriod.Day -> R.string.stats_date_picker_title_day
        StatsPeriod.Week -> R.string.stats_date_picker_title_week
        StatsPeriod.Month -> R.string.stats_date_picker_title_month
        StatsPeriod.Year -> R.string.stats_date_picker_title_year
        StatsPeriod.All -> R.string.stats_date_picker_title_day
    }
    val jumpLabelRes = when (selectedPeriod) {
        StatsPeriod.Day -> R.string.stats_date_picker_jump_today
        StatsPeriod.Week -> R.string.stats_date_picker_jump_this_week
        StatsPeriod.Month -> R.string.stats_date_picker_jump_this_month
        StatsPeriod.Year -> R.string.stats_date_picker_jump_this_year
        StatsPeriod.All -> R.string.stats_date_picker_jump_today
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
        ) {
            PickerHeaderRow(
                title = stringResource(titleRes),
                jumpLabel = if (isHistorical) stringResource(jumpLabelRes) else null,
                periodAccent = periodAccent,
                onJumpToCurrent = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onJumpToCurrent()
                    onDismissRequest()
                },
            )

            Spacer(modifier = Modifier.height(12.dp))

            val handlePick: (LocalDate) -> Unit = { picked ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelectDate(picked.coerceAtMost(today))
                onDismissRequest()
            }

            when (selectedPeriod) {
                StatsPeriod.Day, StatsPeriod.Week, StatsPeriod.Month -> {
                    val mode = when (selectedPeriod) {
                        StatsPeriod.Day -> CalendarSelectionMode.Day
                        StatsPeriod.Week -> CalendarSelectionMode.Week
                        StatsPeriod.Month -> CalendarSelectionMode.Month
                    }
                    CalendarPeriodPickerBody(
                        mode = mode,
                        anchorDate = anchorDate,
                        today = today,
                        activeEpochDays = summary.activeEpochDays,
                        activeYearMonths = summary.activeYearMonths,
                        periodAccent = periodAccent,
                        onPickDate = handlePick,
                    )
                }
                StatsPeriod.Year -> {
                    YearGridPickerBody(
                        anchorDate = anchorDate,
                        today = today,
                        yearlyDurationsMs = summary.yearlyDurationsMs,
                        periodAccent = periodAccent,
                        onPickDate = handlePick,
                    )
                }
                StatsPeriod.All -> Unit
            }
        }
    }
}

// endregion

// region 2. 月历面板主体 (Day / Week / Month) 与年份网格

@Composable
private fun CalendarPeriodPickerBody(
    mode: CalendarSelectionMode,
    anchorDate: LocalDate,
    today: LocalDate,
    activeEpochDays: Set<Long>,
    activeYearMonths: Set<Int>,
    periodAccent: ExpressiveAccentPair,
    onPickDate: (LocalDate) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val locale = currentJavaLocale
    val monthHeaderFormatter = rememberDateFormatter("yMMM")
    val currentMonth = remember(today) { YearMonth.from(today) }
    val selectedYearMonth = remember(anchorDate) { YearMonth.from(anchorDate) }
    var displayedMonth by remember(anchorDate) { mutableStateOf(YearMonth.from(anchorDate)) }
    var showMonthJumpMenu by remember { mutableStateOf(false) }

    val availableMonths = remember(activeYearMonths, anchorDate, currentMonth) {
        val earliestActive = activeYearMonths.minOrNull()?.let { key ->
            YearMonth.of(key / 100, key % 100)
        }
        val minBySpan = currentMonth.minusMonths(MIN_MONTH_POPOVER_SPAN - 1)
        val anchorYm = YearMonth.from(anchorDate)
        val earliest = listOfNotNull(earliestActive, anchorYm, minBySpan).min()
        buildList {
            var cursor = currentMonth
            while (!cursor.isBefore(earliest)) {
                add(cursor)
                cursor = cursor.minusMonths(1)
            }
        }
    }

    val selectedWeekStart = remember(anchorDate) {
        anchorDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
    val currentWeekStart = remember(today) {
        today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
    val anchorDowOffset = remember(anchorDate) { (anchorDate.dayOfWeek.value - 1).toLong() }

    val weekdayHeaders = remember(locale) {
        DayOfWeek.entries.map { it.getDisplayName(JavaTextStyle.NARROW, locale) }
    }

    MonthJumpStepperHeader(
        displayedMonth = displayedMonth,
        monthLabel = monthHeaderFormatter.format(displayedMonth.atDay(1)),
        canStepNext = displayedMonth.isBefore(currentMonth),
        menuExpanded = showMonthJumpMenu,
        availableMonths = availableMonths,
        activeYearMonths = activeYearMonths,
        periodAccent = periodAccent,
        formatMonth = { ym -> monthHeaderFormatter.format(ym.atDay(1)) },
        onStepPrev = { displayedMonth = displayedMonth.minusMonths(1) },
        onStepNext = {
            val next = displayedMonth.plusMonths(1)
            if (!next.isAfter(currentMonth)) displayedMonth = next
        },
        onToggleMenu = { showMonthJumpMenu = !showMonthJumpMenu },
        onDismissMenu = { showMonthJumpMenu = false },
        onJumpToMonth = { ym ->
            displayedMonth = ym
            showMonthJumpMenu = false
        },
    )

    Spacer(modifier = Modifier.height(8.dp))

    Row(modifier = Modifier.fillMaxWidth()) {
        weekdayHeaders.forEach { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }

    Spacer(modifier = Modifier.height(6.dp))

    AnimatedContent(
        targetState = displayedMonth,
        transitionSpec = {
            val direction = if (targetState.isAfter(initialState)) 1 else -1
            MotionTokens.horizontalSlideTransition(direction = direction, slideRatio = 0.14f)
        },
        label = "stats_calendar_month_anim",
    ) { month ->
        val gridStart = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val gridEnd = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        val weekCount = ((ChronoUnit.DAYS.between(gridStart, gridEnd).toInt() + 1) / STATS_DAYS_PER_WEEK)
            .coerceIn(1, CALENDAR_FIXED_WEEK_ROWS)
        val trailingEmptyRows = CALENDAR_FIXED_WEEK_ROWS - weekCount

        when (mode) {
            CalendarSelectionMode.Month -> {
                val isSelectedMonth = month == selectedYearMonth
                val isCurrentMonth = month == currentMonth
                val containerColor = when {
                    isSelectedMonth -> periodAccent.container.copy(alpha = 0.45f)
                    else -> colorScheme.surfaceContainer.copy(alpha = 0.65f)
                }
                val border = when {
                    isSelectedMonth -> BorderStroke(1.25.dp, periodAccent.onContainer.copy(alpha = 0.35f))
                    isCurrentMonth -> BorderStroke(1.dp, periodAccent.onContainer.copy(alpha = 0.42f))
                    else -> null
                }

                Surface(
                    shape = RoundedCornerShape(StatsDatePickerDefaults.MonthCardCorner),
                    color = containerColor,
                    border = border,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(StatsDatePickerDefaults.MonthCardCorner))
                        .clickable {
                            onPickDate(resolveDateInYearMonth(month, anchorDate.dayOfMonth, today))
                        },
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                    ) {
                        repeat(weekCount) { weekIndex ->
                            val weekMonday = gridStart.plusWeeks(weekIndex.toLong())
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(StatsDatePickerDefaults.DayCellHeight),
                            ) {
                                repeat(STATS_DAYS_PER_WEEK) { dowIdx ->
                                    val date = weekMonday.plusDays(dowIdx.toLong())
                                    if (date.month != month.month) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    } else {
                                        val isToday = date == today
                                        val isFuture = date.isAfter(today)
                                        val hasReading = date.toEpochDay() in activeEpochDays

                                        val textColor = when {
                                            isFuture -> colorScheme.onSurface.copy(alpha = 0.28f)
                                            isSelectedMonth -> periodAccent.onContainer
                                            else -> colorScheme.onSurface
                                        }
                                        val dotColor = if (isSelectedMonth) {
                                            periodAccent.onContainer
                                        } else {
                                            periodAccent.onContainer.copy(alpha = 0.78f)
                                        }

                                        CalendarDayContent(
                                            dayOfMonth = date.dayOfMonth,
                                            textColor = textColor,
                                            isBold = isToday || isSelectedMonth,
                                            hasReading = hasReading && !isFuture,
                                            dotColor = dotColor,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                        repeat(trailingEmptyRows) {
                            Spacer(modifier = Modifier.height(StatsDatePickerDefaults.DayCellHeight))
                        }
                    }
                }
            }

            CalendarSelectionMode.Week -> {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    repeat(weekCount) { weekIndex ->
                        val weekMonday = gridStart.plusWeeks(weekIndex.toLong())
                        val isSelectedWeek = weekMonday == selectedWeekStart
                        val isCurrentWeek = weekMonday == currentWeekStart
                        val isFutureWeek = weekMonday.isAfter(today)

                        val rowContainerColor = if (isSelectedWeek) periodAccent.container else Color.Transparent
                        val rowBorder = if (!isSelectedWeek && isCurrentWeek) {
                            BorderStroke(1.dp, periodAccent.onContainer.copy(alpha = 0.42f))
                        } else {
                            null
                        }

                        Surface(
                            shape = PillShape,
                            color = rowContainerColor,
                            border = rowBorder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(StatsDatePickerDefaults.WeekRowHeight)
                                .clip(PillShape)
                                .clickable(enabled = !isFutureWeek) {
                                    val target = weekMonday.plusDays(anchorDowOffset).coerceAtMost(today)
                                    onPickDate(target)
                                },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                repeat(STATS_DAYS_PER_WEEK) { dowIdx ->
                                    val date = weekMonday.plusDays(dowIdx.toLong())
                                    val inMonth = date.month == month.month
                                    val isFutureDay = date.isAfter(today)
                                    val hasReading = date.toEpochDay() in activeEpochDays

                                    val textColor = when {
                                        isFutureWeek || isFutureDay -> colorScheme.onSurface.copy(alpha = 0.28f)
                                        isSelectedWeek -> periodAccent.onContainer.copy(
                                            alpha = if (inMonth) 1f else 0.72f,
                                        )
                                        inMonth -> colorScheme.onSurface
                                        else -> colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                    }
                                    val dotColor = if (isSelectedWeek) {
                                        periodAccent.onContainer
                                    } else {
                                        periodAccent.onContainer.copy(alpha = if (inMonth) 0.78f else 0.40f)
                                    }

                                    CalendarDayContent(
                                        dayOfMonth = date.dayOfMonth,
                                        textColor = textColor,
                                        isBold = isSelectedWeek || date == today,
                                        hasReading = hasReading && !isFutureDay,
                                        dotColor = dotColor,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                    repeat(trailingEmptyRows) {
                        Spacer(modifier = Modifier.height(StatsDatePickerDefaults.WeekRowHeight))
                    }
                }
            }

            CalendarSelectionMode.Day -> {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    repeat(weekCount) { weekIndex ->
                        val weekMonday = gridStart.plusWeeks(weekIndex.toLong())
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(StatsDatePickerDefaults.DayCellHeight),
                        ) {
                            repeat(STATS_DAYS_PER_WEEK) { dowIdx ->
                                val date = weekMonday.plusDays(dowIdx.toLong())
                                if (date.month != month.month) {
                                    Spacer(modifier = Modifier.weight(1f))
                                } else {
                                    val isSelected = date == anchorDate
                                    val isToday = date == today
                                    val isFuture = date.isAfter(today)
                                    val hasReading = date.toEpochDay() in activeEpochDays

                                    val textColor = when {
                                        isFuture -> colorScheme.onSurface.copy(alpha = 0.28f)
                                        isSelected -> periodAccent.onContainer
                                        else -> colorScheme.onSurface
                                    }
                                    val dotColor = if (isSelected) {
                                        periodAccent.onContainer
                                    } else {
                                        periodAccent.onContainer.copy(alpha = 0.78f)
                                    }

                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(StatsDatePickerDefaults.DayCellHeight),
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isSelected) periodAccent.container else Color.Transparent,
                                            border = if (!isSelected && isToday) {
                                                BorderStroke(1.25.dp, periodAccent.onContainer.copy(alpha = 0.50f))
                                            } else {
                                                null
                                            },
                                            modifier = Modifier
                                                .size(StatsDatePickerDefaults.DayCircleSize)
                                                .clip(CircleShape)
                                                .clickable(enabled = !isFuture) { onPickDate(date) },
                                        ) {
                                            CalendarDayContent(
                                                dayOfMonth = date.dayOfMonth,
                                                textColor = textColor,
                                                isBold = isSelected || isToday,
                                                hasReading = hasReading && !isFuture,
                                                dotColor = dotColor,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    repeat(trailingEmptyRows) {
                        Spacer(modifier = Modifier.height(StatsDatePickerDefaults.DayCellHeight))
                    }
                }
            }
        }
    }
}

@Composable
private fun YearGridPickerBody(
    anchorDate: LocalDate,
    today: LocalDate,
    yearlyDurationsMs: Map<Int, Long>,
    periodAccent: ExpressiveAccentPair,
    onPickDate: (LocalDate) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val yearFormatter = rememberDateFormatter("y")
    val years = remember(yearlyDurationsMs, anchorDate.year, today.year) {
        val earliestRecorded = yearlyDurationsMs.keys.minOrNull() ?: today.year
        val minYear = minOf(earliestRecorded, anchorDate.year, today.year - (MIN_VISIBLE_YEAR_SPAN - 1))
        (today.year downTo minYear).toList()
    }
    val rows = remember(years) { years.chunked(YEAR_GRID_COLUMNS) }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        rows.forEach { rowYears ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                rowYears.forEach { year ->
                    val isSelected = year == anchorDate.year
                    val isCurrent = year == today.year
                    val durationMs = yearlyDurationsMs[year] ?: 0L
                    val hasReading = durationMs > 0L

                    val containerColor = if (isSelected) periodAccent.container else colorScheme.surfaceContainer
                    val primaryColor = if (isSelected) periodAccent.onContainer else colorScheme.onSurface
                    val secondaryColor = if (isSelected) {
                        periodAccent.onContainer.copy(alpha = 0.80f)
                    } else {
                        colorScheme.onSurfaceVariant.copy(alpha = if (hasReading) 0.90f else 0.55f)
                    }
                    val border = if (!isSelected && isCurrent) {
                        BorderStroke(1.25.dp, periodAccent.onContainer.copy(alpha = 0.50f))
                    } else {
                        null
                    }

                    Surface(
                        shape = RoundedCornerShape(StatsDatePickerDefaults.TileCorner),
                        color = containerColor,
                        border = border,
                        modifier = Modifier
                            .weight(1f)
                            .height(StatsDatePickerDefaults.YearTileHeight)
                            .clip(RoundedCornerShape(StatsDatePickerDefaults.TileCorner))
                            .clickable {
                                onPickDate(resolveDateInYear(year, anchorDate, today))
                            },
                    ) {
                        Column(
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = yearFormatter.format(LocalDate.of(year, 1, 1)),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (isSelected || isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                    color = primaryColor,
                                    maxLines = 1,
                                )
                                if (hasReading) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) {
                                                    periodAccent.onContainer
                                                } else {
                                                    periodAccent.onContainer.copy(alpha = 0.78f)
                                                },
                                            ),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (hasReading) {
                                    formatReadingDuration(durationMs)
                                } else {
                                    stringResource(R.string.stats_date_picker_no_reading)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = secondaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (rowYears.size < YEAR_GRID_COLUMNS) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

// endregion

// region 3. 辅助组件与日期对齐工具

@Composable
private fun PickerHeaderRow(
    title: String,
    jumpLabel: String?,
    periodAccent: ExpressiveAccentPair,
    onJumpToCurrent: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (jumpLabel != null) {
            Surface(
                shape = PillShape,
                color = periodAccent.container,
                modifier = Modifier
                    .clip(PillShape)
                    .clickable(onClick = onJumpToCurrent),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.MyLocation,
                        contentDescription = null,
                        tint = periodAccent.onContainer,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = jumpLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = periodAccent.onContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthJumpStepperHeader(
    displayedMonth: YearMonth,
    monthLabel: String,
    canStepNext: Boolean,
    menuExpanded: Boolean,
    availableMonths: List<YearMonth>,
    activeYearMonths: Set<Int>,
    periodAccent: ExpressiveAccentPair,
    formatMonth: (YearMonth) -> String,
    onStepPrev: () -> Unit,
    onStepNext: () -> Unit,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onJumpToMonth: (YearMonth) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val jumpDesc = stringResource(R.string.stats_date_picker_jump_month)
    val chevronRotation by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "stats_month_chevron_rot",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        IconButton(onClick = onStepPrev) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.stats_date_picker_prev_month),
                tint = colorScheme.onSurfaceVariant,
            )
        }

        Box(contentAlignment = Alignment.Center) {
            Surface(
                shape = PillShape,
                color = if (menuExpanded) colorScheme.surfaceContainerHigh else Color.Transparent,
                modifier = Modifier
                    .clip(PillShape)
                    .semantics {
                        role = Role.DropdownList
                        contentDescription = jumpDesc
                    }
                    .clickable(onClick = onToggleMenu),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                ) {
                    Text(
                        text = monthLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }
            }

            AperirePopoverMenu(
                expanded = menuExpanded,
                onDismissRequest = onDismissMenu,
                direction = PopoverDirection.Below,
                alignment = PopoverAlignment.Center,
                width = StatsDatePickerDefaults.MonthMenuWidth,
                maxHeight = StatsDatePickerDefaults.MonthMenuMaxHeight,
            ) {
                availableMonths.forEach { ym ->
                    val isSelected = ym == displayedMonth
                    val hasReading = (ym.year * 100 + ym.monthValue) in activeYearMonths
                    AperireMenuItem(
                        text = formatMonth(ym),
                        selected = isSelected,
                        trailingContent = if (hasReading) {
                            {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) {
                                                colorScheme.onSecondaryContainer
                                            } else {
                                                periodAccent.onContainer.copy(alpha = 0.78f)
                                            },
                                        ),
                                )
                            }
                        } else {
                            null
                        },
                        onClick = { onJumpToMonth(ym) },
                    )
                }
            }
        }

        IconButton(
            onClick = onStepNext,
            enabled = canStepNext,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = stringResource(R.string.stats_date_picker_next_month),
                tint = colorScheme.onSurfaceVariant.copy(alpha = if (canStepNext) 1f else 0.30f),
            )
        }
    }
}

@Composable
private fun CalendarDayContent(
    dayOfMonth: Int,
    textColor: Color,
    isBold: Boolean,
    hasReading: Boolean,
    dotColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Text(
            text = dayOfMonth.toString(),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        ActivityDot(visible = hasReading, color = dotColor)
    }
}

@Composable
private fun ActivityDot(
    visible: Boolean,
    color: Color,
) {
    Box(
        modifier = Modifier
            .size(StatsDatePickerDefaults.ActivityDotSize)
            .clip(CircleShape)
            .background(if (visible) color else Color.Transparent),
    )
}

private fun resolveDateInYearMonth(
    targetYearMonth: YearMonth,
    preferredDayOfMonth: Int,
    today: LocalDate,
): LocalDate {
    val day = preferredDayOfMonth.coerceIn(1, targetYearMonth.lengthOfMonth())
    return targetYearMonth.atDay(day).coerceAtMost(today)
}

private fun resolveDateInYear(
    targetYear: Int,
    anchorDate: LocalDate,
    today: LocalDate,
): LocalDate {
    val targetYm = YearMonth.of(targetYear, anchorDate.monthValue)
    return resolveDateInYearMonth(targetYm, anchorDate.dayOfMonth, today)
}

// endregion
