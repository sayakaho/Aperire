package com.dollchestra.aperire.ui.designsystem.theme

import android.text.format.DateFormat as AndroidDateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.intl.Locale as ComposeLocale
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

val currentJavaLocale: Locale
    @Composable
    @ReadOnlyComposable
    get() {
        val configuration = LocalConfiguration.current
        return configuration.locales[0] ?: ComposeLocale.current.platformLocale
    }

private val FormatterCache = ConcurrentHashMap<Pair<Locale, String>, DateTimeFormatter>()

@Composable
fun rememberDateFormatter(skeleton: String): DateTimeFormatter {
    val locale = currentJavaLocale
    return remember(skeleton, locale) {
        FormatterCache.computeIfAbsent(locale to skeleton) { (loc, skel) ->
            val pattern = AndroidDateFormat.getBestDateTimePattern(loc, skel)
            DateTimeFormatter.ofPattern(pattern, loc)
        }
    }
}

@Composable
fun rememberDayOfWeekNames(
    style: JavaTextStyle = JavaTextStyle.SHORT,
    firstDayOfWeek: DayOfWeek? = null
): List<String> {
    val locale = currentJavaLocale
    return remember(style, locale, firstDayOfWeek) {
        val startDay = firstDayOfWeek ?: WeekFields.of(locale).firstDayOfWeek
        (0 until 7).map { offset ->
            val day = startDay.plus(offset.toLong())
            day.getDisplayName(style, locale)
        }
    }
}
