package com.dollchestra.aperire.ui.components.stats.flora

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import com.dollchestra.aperire.ui.components.stats.BOTANICAL_TWO_PI
import com.dollchestra.aperire.ui.components.stats.BotanicalDot
import com.dollchestra.aperire.ui.components.stats.BotanicalPollenMote
import com.dollchestra.aperire.ui.components.stats.DewdropGeometry
import com.dollchestra.aperire.ui.components.stats.appendBotanicalBud
import com.dollchestra.aperire.ui.components.stats.botanicalHash01
import com.dollchestra.aperire.ui.components.stats.buildDewdropGeometry
import com.dollchestra.aperire.ui.components.stats.buildTaperedCubicStem
import com.dollchestra.aperire.ui.components.stats.evalCubic
import com.dollchestra.aperire.ui.components.stats.evalCubicTangent
import com.dollchestra.aperire.ui.components.stats.norm
import com.dollchestra.aperire.ui.components.stats.traceTaperedRibbon
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal class FloraSpeciesEntry(
    val id: String,
    // 支持单花种跨季节共享注册；当前四季各使用专属花卉
    val seasons: Set<BotanicalSeason>,
    val minRatio: Float = 0f,
    val stemTopY: (soilAnchorY: Float, nominalH: Float) -> Float = { anchorY, h -> anchorY - h },
    val build: (
        context: FloraBuildContext,
        stemPath: Path,
        leaves: MutableList<CachedMonthLeaf>,
        organs: MutableList<CachedMonthOrgan>,
        berries: MutableList<CachedMonthBerry>,
    ) -> DewdropGeometry?,
)

internal object FloraCatalog {
    private val entries: List<FloraSpeciesEntry> = listOf(
        FloraSpeciesEntry(
            id = "arching_bellflower",
            seasons = setOf(BotanicalSeason.Spring),
            minRatio = 0f,
            stemTopY = { anchorY, h -> anchorY - h * 1.12f },
            build = ::populateArchingBellflower,
        ),
        FloraSpeciesEntry(
            id = "tulip_cup",
            seasons = setOf(BotanicalSeason.Spring),
            minRatio = 0f,
            build = ::populateTulipCup,
        ),
        FloraSpeciesEntry(
            id = "daffodil_trumpet",
            seasons = setOf(BotanicalSeason.Spring),
            minRatio = 0.42f,
            build = ::populateDaffodilTrumpet,
        ),
        FloraSpeciesEntry(
            id = "sculpted_iris",
            seasons = setOf(BotanicalSeason.Spring),
            minRatio = 0.68f,
            build = ::populateSculptedIris,
        ),
        FloraSpeciesEntry(
            id = "delphinium_spire",
            seasons = setOf(BotanicalSeason.Summer),
            minRatio = 0f,
            build = ::populateDelphiniumSpire,
        ),
        FloraSpeciesEntry(
            id = "lily_trumpet",
            seasons = setOf(BotanicalSeason.Summer),
            minRatio = 0f,
            build = ::populateLilyTrumpet,
        ),
        FloraSpeciesEntry(
            id = "hydrangea_umbel",
            seasons = setOf(BotanicalSeason.Summer),
            minRatio = 0.44f,
            build = ::populateHydrangeaUmbel,
        ),
        FloraSpeciesEntry(
            id = "lotus_bloom",
            seasons = setOf(BotanicalSeason.Summer),
            minRatio = 0.68f,
            build = ::populateLotusBloom,
        ),
        FloraSpeciesEntry(
            id = "miscanthus_plume",
            seasons = setOf(BotanicalSeason.Autumn),
            minRatio = 0f,
            stemTopY = { anchorY, h -> anchorY - h * 1.04f },
            build = ::populateMiscanthusPlume,
        ),
        FloraSpeciesEntry(
            id = "cosmos_bloom",
            seasons = setOf(BotanicalSeason.Autumn),
            minRatio = 0f,
            build = ::populateCosmosBloom,
        ),
        FloraSpeciesEntry(
            id = "spider_lily",
            seasons = setOf(BotanicalSeason.Autumn),
            minRatio = 0.42f,
            build = ::populateSpiderLily,
        ),
        FloraSpeciesEntry(
            id = "autumn_chrysanthemum",
            seasons = setOf(BotanicalSeason.Autumn),
            minRatio = 0.68f,
            build = ::populateAutumnChrysanthemum,
        ),
        FloraSpeciesEntry(
            id = "snowdrop_bell",
            seasons = setOf(BotanicalSeason.Winter),
            minRatio = 0f,
            stemTopY = { anchorY, h -> anchorY - h * 1.08f },
            build = ::populateSnowdropBell,
        ),
        FloraSpeciesEntry(
            id = "plum_blossom",
            seasons = setOf(BotanicalSeason.Winter),
            minRatio = 0f,
            stemTopY = { anchorY, h -> anchorY - h * 1.04f },
            build = ::populatePlumBlossom,
        ),
        FloraSpeciesEntry(
            id = "winterberry_branch",
            seasons = setOf(BotanicalSeason.Winter),
            minRatio = 0.44f,
            build = ::populateWinterberryBranch,
        ),
        FloraSpeciesEntry(
            id = "camellia_bloom",
            seasons = setOf(BotanicalSeason.Winter),
            minRatio = 0.68f,
            build = ::populateCamelliaBloom,
        ),
    )

    fun buildDayBotanicalPlant(
        centerX: Float,
        soilAnchorY: Float,
        paneWidthPx: Float,
        minPlantH: Float,
        maxPlantH: Float,
        density: Float,
        date: LocalDate,
        dayIndex: Int,
        isActive: Boolean,
        ratio: Float,
        budThresholdRatio: Float,
        bloomStagger: Float,
        accentColor: Color,
    ): CachedDayPlant {
        val stemPath = Path()
        val leaves = ArrayList<CachedMonthLeaf>(6)
        val organs = ArrayList<CachedMonthOrgan>(16)
        val berries = ArrayList<CachedMonthBerry>(6)

        val soilAnchor = Offset(centerX, soilAnchorY)
        val swaySign = if (date.dayOfMonth % 2 == 0) 1f else -1f

        if (!isActive) {
            val h = (7.5f + botanicalHash01(dayIndex, 3) * 2.5f) * density
            leaves.appendMonthLeaf(
                origin = soilAnchor,
                dir = Offset(-0.72f * swaySign, -0.76f),
                length = h,
                halfWidth = 1.65f * density,
                bend = -1.2f * swaySign * density,
                isBack = true,
                growthDelay = 0.14f,
            )
            leaves.appendMonthLeaf(
                origin = soilAnchor,
                dir = Offset(0.76f * swaySign, -0.70f),
                length = h * 0.92f,
                halfWidth = 1.55f * density,
                bend = 1.1f * swaySign * density,
                isBack = false,
                growthDelay = 0.22f,
            )
            val shootPts = listOf(
                soilAnchor,
                Offset(centerX + swaySign * 0.8f * density, soilAnchorY - h * 0.45f),
                Offset(centerX - swaySign * 1.1f * density, soilAnchorY - h * 0.82f),
            )
            traceTaperedRibbon(stemPath, shootPts, listOf(0.85f * density, 0.55f * density, 0.30f * density))
            return CachedDayPlant(
                soilAnchor = soilAnchor,
                nominalPlantH = h,
                stemTopY = soilAnchorY - h * 1.15f,
                maxHalfExtentX = 18f * density,
                swaySign = swaySign,
                auraCenter = Offset(centerX, soilAnchorY - h * 0.5f),
                auraRadius = 12f * density,
                auraBrush = Brush.radialGradient(listOf(Color.Transparent, Color.Transparent)),
                stemPath = stemPath,
                leaves = leaves,
                organs = organs,
                berries = berries,
                pollen = emptyList(),
                dew = null,
            )
        }

        val nominalH = (maxPlantH * ratio.coerceIn(0f, 1f)).coerceAtLeast(minPlantH)
        val halfSafeW = (paneWidthPx * 0.40f).coerceAtMost(17.5f * density)

        val auraCenter = Offset(centerX, soilAnchorY - nominalH * 0.62f)
        val auraRadius = maxOf(16f * density, nominalH * 0.42f).coerceAtMost(32f * density)
        val auraBrush = Brush.radialGradient(
            0.0f to accentColor.copy(alpha = 0.14f),
            1.0f to Color.Transparent,
            center = auraCenter,
            radius = auraRadius,
        )

        val seed = date.toEpochDay().toInt() * 43 + 13
        val context = FloraBuildContext(
            origin = soilAnchor,
            nominalH = nominalH,
            halfSafeW = halfSafeW,
            swaySign = swaySign,
            density = density,
            seed = seed,
            bloomStagger = bloomStagger,
        )

        val stemTopY: Float
        val dew: DewdropGeometry?
        if (ratio < budThresholdRatio) {
            stemTopY = soilAnchorY - nominalH
            dew = populateYoungShootBud(context, stemPath, leaves, organs, berries)
        } else {
            val species = resolveSpecies(date = date, ratio = ratio)
            stemTopY = species.stemTopY(soilAnchorY, nominalH)
            dew = species.build(context, stemPath, leaves, organs, berries)
        }

        val pollen = organs
            .filter { !it.isBud && it.layer >= 1 }
            .filterIndexed { index, _ -> index % 2 == 0 }
            .take(5)
            .mapIndexed { index, organ ->
                val angle = botanicalHash01(seed, index, 43) * BOTANICAL_TWO_PI
                BotanicalPollenMote(
                    origin = organ.pivot,
                    drift = Offset(cos(angle) * 2.8f, -abs(sin(angle)) * 3.2f - 1.0f) * density,
                    radius = (0.34f + botanicalHash01(seed, index, 47) * 0.24f) * density,
                    delay = (organ.growthStart + 0.08f).coerceAtMost(0.66f),
                )
            }

        return CachedDayPlant(
            soilAnchor = soilAnchor,
            nominalPlantH = nominalH,
            stemTopY = stemTopY,
            maxHalfExtentX = maxOf(halfSafeW * 1.6f, 24f * density),
            swaySign = swaySign,
            auraCenter = auraCenter,
            auraRadius = auraRadius,
            auraBrush = auraBrush,
            stemPath = stemPath,
            leaves = leaves,
            organs = organs,
            berries = berries,
            pollen = pollen,
            dew = dew,
        )
    }

    private fun resolveSpecies(date: LocalDate, ratio: Float): FloraSpeciesEntry {
        val pool = candidatePool(date, ratio)
        if (pool.size == 1) return pool[0]
        val prevEntry = pickFromPool(candidatePool(date.minusDays(1L), ratio), date.minusDays(1L))
        val deduped = pool.filter { it.id != prevEntry.id }
        return pickFromPool(deduped.ifEmpty { pool }, date)
    }

    // 某季节已注册花种不足两种时回退全图鉴，避免单月长期重复单一花型
    private fun candidatePool(date: LocalDate, ratio: Float): List<FloraSpeciesEntry> {
        val season = BotanicalSeason.fromMonth(date.monthValue)
        val seasonal = entries.filter { season in it.seasons && ratio >= it.minRatio }
        if (seasonal.size >= 2) return seasonal
        val allEligible = entries.filter { ratio >= it.minRatio }
        return allEligible.ifEmpty { entries }
    }

    private fun pickFromPool(pool: List<FloraSpeciesEntry>, date: LocalDate): FloraSpeciesEntry {
        val epochDay = date.toEpochDay().toInt()
        val idx = ((botanicalHash01(epochDay, date.monthValue, 19) * pool.size).toInt())
            .coerceIn(0, pool.lastIndex)
        return pool[idx]
    }
}

private fun populateYoungShootBud(
    context: FloraBuildContext,
    stemPath: Path,
    leaves: MutableList<CachedMonthLeaf>,
    organs: MutableList<CachedMonthOrgan>,
    berries: MutableList<CachedMonthBerry>,
): DewdropGeometry {
    val origin = context.origin
    val nominalH = context.nominalH
    val halfSafeW = context.halfSafeW
    val swaySign = context.swaySign
    val density = context.density

    val sway = swaySign * minOf(halfSafeW * 0.25f, 3.2f * density)
    val p0 = origin
    val p1 = Offset(origin.x - sway * 0.45f, origin.y - nominalH * 0.35f)
    val p2 = Offset(origin.x + sway * 0.65f, origin.y - nominalH * 0.72f)
    val budH = minOf(4.8f * density, nominalH * 0.34f)
    val p3 = Offset(origin.x + sway, origin.y - nominalH + budH * 0.92f)
    buildTaperedCubicStem(stemPath, p0, p1, p2, p3, 1.05f * density, 0.36f * density)

    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(-swaySign * 0.68f, -0.82f),
        length = minOf(nominalH * 0.54f, halfSafeW * 1.1f),
        halfWidth = 2.1f * density,
        bend = -1.6f * swaySign * density,
        isBack = true,
        growthDelay = 0.10f,
    )
    leaves.appendMonthLeaf(
        origin = evalCubic(p0, p1, p2, p3, 0.25f),
        dir = Offset(swaySign * 0.72f, -0.78f),
        length = minOf(nominalH * 0.44f, halfSafeW * 0.95f),
        halfWidth = 1.85f * density,
        bend = 1.4f * swaySign * density,
        isBack = false,
        growthDelay = 0.20f,
    )

    val mainTan = evalCubicTangent(p0, p1, p2, p3, 1f)
    val mainBudPath = Path()
    appendBotanicalBud(mainBudPath, p3, mainTan, budH, minOf(2.2f * density, budH * 0.48f))
    organs.add(
        CachedMonthOrgan(
            pedicelPath = null,
            pedicelOrigin = p3,
            calyxPath = null,
            backPath = null,
            mainPath = mainBudPath,
            creasePath = null,
            pivot = p3,
            layer = 3,
            growthStart = 0.42f,
            unfurlSide = swaySign,
            isBud = true,
        ),
    )
    if (nominalH >= 20f * density) {
        val sidePt = evalCubic(p0, p1, p2, p3, 0.72f)
        val sideDir = Offset(-swaySign * 0.52f, -0.85f).norm()
        val sideReach = minOf(3.2f * density, nominalH * 0.16f)
        val sideTip = sidePt + sideDir * sideReach
        val sidePedicel = Path().apply {
            moveTo(sidePt.x, sidePt.y)
            quadraticTo(sidePt.x - swaySign * sideReach * 0.5f, sidePt.y - sideReach * 0.38f, sideTip.x, sideTip.y)
        }
        val sideBudPath = Path()
        appendBotanicalBud(sideBudPath, sideTip, sideDir, minOf(3.4f * density, nominalH * 0.22f), 1.45f * density)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = sidePedicel,
                pedicelOrigin = sidePt,
                calyxPath = null,
                backPath = null,
                mainPath = sideBudPath,
                creasePath = null,
                pivot = sideTip,
                layer = 3,
                growthStart = 0.52f,
                unfurlSide = -swaySign,
                isBud = true,
            ),
        )
    }
    berries.add(
        CachedMonthBerry(
            dot = BotanicalDot(evalCubic(p0, p1, p2, p3, 0.56f) + Offset(swaySign * 2.2f * density, -0.8f * density), 0.70f * density),
            growthStart = 0.56f,
        ),
    )

    return buildDewdropGeometry(p3 + Offset(swaySign * 1.4f * density, 1.5f * density), Offset(0f, 1f), 1.05f * density, 2.50f)
}
