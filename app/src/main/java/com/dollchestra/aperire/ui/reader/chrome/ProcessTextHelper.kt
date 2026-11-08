package com.dollchestra.aperire.ui.reader.chrome

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

/**
 * 封装系统级文本意图应用描述模型。
 */
data class ProcessTextAction(
    val id: String,
    val label: String,
    val icon: ImageBitmap?,
    val component: ComponentName
)

/**
 * Android 系统文本处理意图（ACTION_PROCESS_TEXT）探测与调度执行器。
 *
 * 承担职责：
 * 1. 动态探查手机上所有注册了文本处理意图的三方应用（如 Google 翻译、DeepL、欧路词典等）；
 * 2. 提取应用的高清应用图标与本地化标签；
 * 3. 构造显式 Intent 将选中纯文本安全投递至目标三方应用。
 */
object ProcessTextHelper {

    /**
     * 查询当前设备已安装的所有文本处理三方应用列表。
     */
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

    /**
     * 调起指定三方应用执行文本处理（查词、翻译等）。
     */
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

    /**
     * 唤起系统默认浏览器检索选中词句。
     */
    fun executeWebSearch(context: Context, text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                putExtra(SearchManager.QUERY, text)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }
    }

    /**
     * 调起系统标准分享面板。
     */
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
