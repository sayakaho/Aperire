package com.dollchestra.aperire.ui.designsystem.adaptive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class AperireWindowWidthClass {
    Compact,
    Medium,
    Expanded,
}

object AdaptiveBreakpoints {
    val MediumWidth: Dp = 600.dp
    val ExpandedWidth: Dp = 840.dp

    val ReadableContentMaxWidth: Dp = 680.dp
    val EditorialContentMaxWidth: Dp = 720.dp
    val WideContentMaxWidth: Dp = 960.dp

    val ModalSheetMaxWidth: Dp = 560.dp
    val SideSheetWidth: Dp = 400.dp
    val NavigationSideSheetWidth: Dp = 380.dp
    val ExpandedSearchMaxWidth: Dp = 580.dp

    val SettingsMasterPaneWidth: Dp = 340.dp
    val BookDetailLeadPaneMinWidth: Dp = 320.dp
    val BookDetailLeadPaneMaxWidth: Dp = 400.dp
}

@Immutable
data class AperireAdaptiveLayout(
    val windowWidthDp: Dp,
    val widthClass: AperireWindowWidthClass,
) {
    val isCompact: Boolean
        get() = widthClass == AperireWindowWidthClass.Compact

    val isMediumOrWider: Boolean
        get() = widthClass != AperireWindowWidthClass.Compact

    val isExpanded: Boolean
        get() = widthClass == AperireWindowWidthClass.Expanded

    companion object {
        fun fromWidth(widthDp: Dp): AperireAdaptiveLayout = AperireAdaptiveLayout(
            windowWidthDp = widthDp,
            widthClass = resolveWindowWidthClass(widthDp),
        )
    }
}

fun resolveWindowWidthClass(widthDp: Dp): AperireWindowWidthClass = when {
    widthDp < AdaptiveBreakpoints.MediumWidth -> AperireWindowWidthClass.Compact
    widthDp < AdaptiveBreakpoints.ExpandedWidth -> AperireWindowWidthClass.Medium
    else -> AperireWindowWidthClass.Expanded
}

val LocalAperireAdaptiveLayout = compositionLocalOf<AperireAdaptiveLayout?> { null }

@Composable
fun rememberWindowAdaptiveLayout(): AperireAdaptiveLayout {
    val density = LocalDensity.current
    val widthPx = LocalWindowInfo.current.containerSize.width
    val widthDp = with(density) { widthPx.toDp() }
    return remember(widthDp) { AperireAdaptiveLayout.fromWidth(widthDp) }
}

@Composable
fun currentAperireAdaptiveLayout(): AperireAdaptiveLayout =
    LocalAperireAdaptiveLayout.current ?: rememberWindowAdaptiveLayout()

@Preview(
    name = "Phone Portrait",
    device = "spec:width=411dp,height=915dp,dpi=420",
    showBackground = true,
)
@Preview(
    name = "Foldable Unfolded",
    device = "spec:width=673dp,height=841dp,dpi=420",
    showBackground = true,
)
@Preview(
    name = "Tablet Landscape",
    device = "spec:width=1280dp,height=800dp,dpi=320",
    showBackground = true,
)
annotation class PreviewAperireFormFactors
