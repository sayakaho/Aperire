package com.dollchestra.aperire.ui.components.stats.flora

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import com.dollchestra.aperire.ui.components.stats.BotanicalDot
import com.dollchestra.aperire.ui.components.stats.BotanicalPollenMote
import com.dollchestra.aperire.ui.components.stats.DewdropGeometry
import com.dollchestra.aperire.ui.components.stats.appendLanceolateLeaf

internal enum class BotanicalSeason {
    Spring,
    Summer,
    Autumn,
    Winter,
    ;

    companion object {
        fun fromMonth(monthValue: Int): BotanicalSeason = when (monthValue) {
            in 3..5 -> Spring
            in 6..8 -> Summer
            in 9..11 -> Autumn
            else -> Winter
        }
    }
}

internal class CachedMonthLeaf(
    val leafPath: Path,
    val veinPath: Path,
    val origin: Offset,
    val dirX: Float,
    val isBack: Boolean,
    val growthDelay: Float,
)

internal class CachedMonthOrgan(
    val pedicelPath: Path?,
    val pedicelOrigin: Offset,
    val calyxPath: Path?,
    val backPath: Path?,
    val mainPath: Path,
    val creasePath: Path?,
    val pivot: Offset,
    // 0 = 背瓣, 1 = 中瓣, 2 = 前瓣, 3 = 花蕾
    val layer: Int,
    val growthStart: Float,
    val unfurlSide: Float,
    val isBud: Boolean,
)

internal class CachedMonthBerry(
    val dot: BotanicalDot,
    val growthStart: Float,
)

internal class CachedDayPlant(
    val soilAnchor: Offset,
    val nominalPlantH: Float,
    val stemTopY: Float,
    val maxHalfExtentX: Float,
    val swaySign: Float,
    val auraCenter: Offset,
    val auraRadius: Float,
    val auraBrush: Brush,
    val stemPath: Path,
    val leaves: List<CachedMonthLeaf>,
    val organs: List<CachedMonthOrgan>,
    val berries: List<CachedMonthBerry>,
    val pollen: List<BotanicalPollenMote>,
    val dew: DewdropGeometry?,
)

internal class FloraBuildContext(
    val origin: Offset,
    val nominalH: Float,
    val halfSafeW: Float,
    val swaySign: Float,
    val density: Float,
    val seed: Int,
    val bloomStagger: Float,
)

internal fun MutableList<CachedMonthLeaf>.appendMonthLeaf(
    origin: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
    bend: Float,
    isBack: Boolean,
    growthDelay: Float,
) {
    val leafPath = Path()
    val veinPath = Path()
    appendLanceolateLeaf(
        leafPath = leafPath,
        veinPath = veinPath,
        origin = origin,
        dir = dir,
        length = length,
        halfWidth = halfWidth,
        bend = bend,
    )
    add(
        CachedMonthLeaf(
            leafPath = leafPath,
            veinPath = veinPath,
            origin = origin,
            dirX = if (dir.x >= 0f) 1f else -1f,
            isBack = isBack,
            growthDelay = growthDelay,
        ),
    )
}
