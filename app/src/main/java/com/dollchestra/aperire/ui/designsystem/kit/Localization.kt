package com.dollchestra.aperire.ui.designsystem.kit

import android.text.format.DateFormat as AndroidDateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.intl.Locale as ComposeLocale
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

/**
 * 响应式获取当前 Java 原生 Locale。
 * 底层直接委托给 Compose 快照系统（ComposeLocale.current），非空保证，0 Lint 警告。
 */
val currentJavaLocale: Locale
    @Composable
    @ReadOnlyComposable
    get() = ComposeLocale.current.platformLocale

/**
 * 响应式获取由 Android 系统根据当前 Locale 优化后的最佳日期格式化器。
 * 当系统或应用语言发生变更时，自动触发重组并更新为匹配新语言的最佳模式。
 *
 * @param skeleton Android 日期骨架（例如 "MMMd", "yMMMd", "Hm"）
 */
@Composable
fun rememberDateFormatter(skeleton: String): DateTimeFormatter {
    val locale = currentJavaLocale
    return remember(skeleton, locale) {
        val pattern = AndroidDateFormat.getBestDateTimePattern(locale, skeleton)
        DateTimeFormatter.ofPattern(pattern, locale)
    }
}

/**
 * 响应式获取星期本地化文字列表（周一到周日）。
 */
@Composable
fun rememberDayOfWeekNames(style: JavaTextStyle = JavaTextStyle.SHORT): List<String> {
    val locale = currentJavaLocale
    return remember(style, locale) {
        DayOfWeek.entries.map { it.getDisplayName(style, locale) }
    }
}
