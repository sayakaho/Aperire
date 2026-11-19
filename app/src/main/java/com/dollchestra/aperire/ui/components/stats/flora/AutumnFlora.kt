package com.dollchestra.aperire.ui.components.stats.flora

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import com.dollchestra.aperire.ui.components.stats.BOTANICAL_HALF_PI
import com.dollchestra.aperire.ui.components.stats.BOTANICAL_TWO_PI
import com.dollchestra.aperire.ui.components.stats.BotanicalDot
import com.dollchestra.aperire.ui.components.stats.DewdropGeometry
import com.dollchestra.aperire.ui.components.stats.appendBotanicalBud
import com.dollchestra.aperire.ui.components.stats.botanicalHash01
import com.dollchestra.aperire.ui.components.stats.buildDewdropGeometry
import com.dollchestra.aperire.ui.components.stats.buildTaperedCubicStem
import com.dollchestra.aperire.ui.components.stats.evalCubic
import com.dollchestra.aperire.ui.components.stats.evalCubicTangent
import com.dollchestra.aperire.ui.components.stats.lerpFloat
import com.dollchestra.aperire.ui.components.stats.norm
import com.dollchestra.aperire.ui.components.stats.perp
import com.dollchestra.aperire.ui.components.stats.traceTaperedRibbon
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun populateMiscanthusPlume(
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
    val seed = context.seed

    val leanX = swaySign * minOf(halfSafeW * 0.62f, 9.2f * density)
    val p0 = origin
    val p1 = Offset(origin.x - leanX * 0.16f, origin.y - nominalH * 0.42f)
    val p2 = Offset(origin.x + leanX * 0.48f, origin.y - nominalH * 0.88f)
    val p3 = Offset(origin.x + leanX, origin.y - nominalH * 0.94f)
    buildTaperedCubicStem(stemPath, p0, p1, p2, p3, 1.15f * density, 0.24f * density)

    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(-swaySign * 0.42f, -0.90f),
        length = minOf(nominalH * 0.70f, halfSafeW * 1.48f),
        halfWidth = 1.65f * density,
        bend = -3.4f * swaySign * density,
        isBack = true,
        growthDelay = 0.06f,
    )
    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(swaySign * 0.34f, -0.94f),
        length = minOf(nominalH * 0.64f, halfSafeW * 1.38f),
        halfWidth = 1.50f * density,
        bend = 3.2f * swaySign * density,
        isBack = true,
        growthDelay = 0.12f,
    )
    leaves.appendMonthLeaf(
        origin = evalCubic(p0, p1, p2, p3, 0.22f),
        dir = Offset(-swaySign * 0.54f, -0.84f),
        length = minOf(nominalH * 0.50f, halfSafeW * 1.24f),
        halfWidth = 1.35f * density,
        bend = -2.8f * swaySign * density,
        isBack = false,
        growthDelay = 0.18f,
    )

    val plumeStart = 0.54f
    val plumeCount = ((nominalH / density) * 0.13f).roundToInt().coerceIn(5, 11)
    var tipAnchor = p3
    for (i in 0 until plumeCount) {
        val u = i.toFloat() / (plumeCount - 1).coerceAtLeast(1)
        val t = lerpFloat(plumeStart, 0.98f, u)
        val attach = evalCubic(p0, p1, p2, p3, t)
        val tan = evalCubicTangent(p0, p1, p2, p3, t)
        val env = 1f - 0.55f * u.pow(1.1f)
        val plumeLen = (7.4f * env + 2.8f) * density
        val plumeW = (1.65f * env + 0.55f) * density
        val side = if (i % 2 == 0) swaySign else -swaySign * 0.78f
        val fanSpread = (0.34f + 0.24f * (1f - u)) * side
        val dir = Offset(tan.x + fanSpread, tan.y * 0.72f + 0.14f * u).norm()
        val curl = side * (1.5f + botanicalHash01(seed, i, 7) * 1.1f) * density * env

        val featherPath = Path()
        appendPlumeFeather(featherPath, attach, dir, plumeLen, plumeW, curl)
        if (i == plumeCount - 1) {
            tipAnchor = attach + dir * (plumeLen * 0.85f)
        }
        val layer = when {
            u > 0.82f -> 2
            i % 3 == 0 -> 2
            i % 2 == 0 -> 1
            else -> 0
        }
        val bloomStart = 0.30f + u * context.bloomStagger
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = attach,
                calyxPath = null,
                backPath = null,
                mainPath = featherPath,
                creasePath = null,
                pivot = attach,
                layer = layer,
                growthStart = bloomStart,
                unfurlSide = side,
                isBud = false,
            ),
        )
        if (i < plumeCount - 2 && i % 3 == 1) {
            berries.add(
                CachedMonthBerry(
                    dot = BotanicalDot(attach + dir * (plumeLen * 0.58f), 0.52f * density),
                    growthStart = (bloomStart + 0.16f).coerceAtMost(0.78f),
                ),
            )
        }
    }
    return buildDewdropGeometry(tipAnchor, Offset(0f, 1f), 0.95f * density, 2.45f)
}

internal fun populateCosmosBloom(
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
    val seed = context.seed

    val flowerR = minOf(halfSafeW * 0.82f, 11.4f * density)
    val headCenter = Offset(origin.x + swaySign * minOf(halfSafeW * 0.24f, 3.6f * density), origin.y - nominalH + flowerR * 0.92f)
    val p0 = origin
    val p1 = Offset(origin.x - swaySign * 2.2f * density, lerpFloat(origin.y, headCenter.y, 0.34f))
    val p2 = Offset(origin.x + swaySign * 3.4f * density, lerpFloat(origin.y, headCenter.y, 0.72f))
    buildTaperedCubicStem(stemPath, p0, p1, p2, headCenter, 1.10f * density, 0.34f * density)

    appendCosmosFiligreeTuft(
        leaves = leaves,
        origin = evalCubic(p0, p1, p2, headCenter, 0.28f),
        sideSign = -swaySign,
        reach = minOf(halfSafeW * 1.15f, 11.0f * density),
        density = density,
        isBack = true,
        baseDelay = 0.10f,
    )
    appendCosmosFiligreeTuft(
        leaves = leaves,
        origin = evalCubic(p0, p1, p2, headCenter, 0.50f),
        sideSign = swaySign,
        reach = minOf(halfSafeW * 1.00f, 9.6f * density),
        density = density,
        isBack = false,
        baseDelay = 0.18f,
    )

    if (nominalH > 42f * density) {
        val branchOrigin = evalCubic(p0, p1, p2, headCenter, 0.62f)
        val bDir = Offset(-swaySign * 0.62f, -0.78f).norm()
        val bTip = branchOrigin + bDir * minOf(halfSafeW * 0.72f, 8.2f * density)
        val pedicel = Path().apply {
            moveTo(branchOrigin.x, branchOrigin.y)
            quadraticTo(branchOrigin.x - swaySign * 2.6f * density, branchOrigin.y - 3.0f * density, bTip.x, bTip.y)
        }
        val budPath = Path()
        appendBotanicalBud(budPath, bTip, bDir, 4.0f * density, 1.8f * density)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = pedicel,
                pedicelOrigin = branchOrigin,
                calyxPath = null,
                backPath = null,
                mainPath = budPath,
                creasePath = null,
                pivot = bTip,
                layer = 3,
                growthStart = 0.44f,
                unfurlSide = -swaySign,
                isBud = true,
            ),
        )
    }

    val calyxCup = Path().apply {
        val cw = 2.8f * density
        moveTo(headCenter.x - cw, headCenter.y + 0.4f * density)
        quadraticTo(headCenter.x, headCenter.y + 3.6f * density, headCenter.x + cw, headCenter.y + 0.4f * density)
        quadraticTo(headCenter.x, headCenter.y - 0.6f * density, headCenter.x - cw, headCenter.y + 0.4f * density)
        close()
    }

    val petalCount = 8
    val rotOffset = botanicalHash01(seed, 11) * 0.35f
    val verticalSquash = 0.84f
    for (i in 0 until petalCount) {
        val angle = rotOffset + i * (BOTANICAL_TWO_PI / petalCount)
        val dir = Offset(cos(angle), sin(angle) * verticalSquash).norm()
        val petalLen = flowerR * (0.86f + botanicalHash01(seed, i, 3) * 0.14f)
        val petalW = flowerR * 0.33f
        val petalPath = Path()
        val creasePath = if (i % 2 == 0) Path() else null
        appendNotchedRayPetal(petalPath, creasePath, headCenter, dir, petalLen, petalW)
        val isFront = sin(angle) >= -0.15f
        val layer = when {
            i % 2 == 0 && isFront -> 2
            i % 2 == 0 -> 1
            else -> 0
        }
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = headCenter,
                calyxPath = if (i == 0) calyxCup else null,
                backPath = null,
                mainPath = petalPath,
                creasePath = creasePath,
                pivot = headCenter,
                layer = layer,
                growthStart = 0.34f + (i % 4) * 0.05f,
                unfurlSide = if (cos(angle) >= 0f) 1f else -1f,
                isBud = false,
            ),
        )
    }

    val diskRingCount = 6
    val diskR = flowerR * 0.19f
    for (i in 0 until diskRingCount) {
        val a = i * (BOTANICAL_TWO_PI / diskRingCount) + 0.3f
        berries.add(
            CachedMonthBerry(
                dot = BotanicalDot(
                    pos = Offset(headCenter.x + cos(a) * diskR, headCenter.y + sin(a) * diskR * verticalSquash),
                    radius = 0.72f * density,
                ),
                growthStart = 0.56f + (i % 2) * 0.05f,
            ),
        )
    }
    berries.add(CachedMonthBerry(BotanicalDot(headCenter, 0.92f * density), growthStart = 0.60f))

    return buildDewdropGeometry(
        headCenter + Offset(swaySign * flowerR * 0.56f, flowerR * 0.52f),
        Offset(0f, 1f),
        1.0f * density,
        2.50f,
    )
}

internal fun populateSpiderLily(
    context: FloraBuildContext,
    stemPath: Path,
    @Suppress("UNUSED_PARAMETER") leaves: MutableList<CachedMonthLeaf>,
    organs: MutableList<CachedMonthOrgan>,
    berries: MutableList<CachedMonthBerry>,
): DewdropGeometry {
    val origin = context.origin
    val nominalH = context.nominalH
    val halfSafeW = context.halfSafeW
    val swaySign = context.swaySign
    val density = context.density
    val seed = context.seed

    val headReach = minOf(halfSafeW * 0.94f, 13.8f * density)
    val umbelCenter = Offset(
        origin.x + swaySign * minOf(halfSafeW * 0.12f, 1.8f * density),
        origin.y - nominalH + headReach * 0.68f,
    )
    val p0 = origin
    val p1 = Offset(origin.x - swaySign * 1.4f * density, lerpFloat(origin.y, umbelCenter.y, 0.34f))
    val p2 = Offset(origin.x + swaySign * 1.8f * density, lerpFloat(origin.y, umbelCenter.y, 0.70f))
    buildTaperedCubicStem(stemPath, p0, p1, p2, umbelCenter, 1.28f * density, 0.50f * density)

    val spatheBract = Path().apply {
        moveTo(umbelCenter.x - 1.6f * density, umbelCenter.y)
        quadraticTo(umbelCenter.x - 4.4f * density, umbelCenter.y + 3.4f * density, umbelCenter.x - 3.6f * density, umbelCenter.y + 5.8f * density)
        quadraticTo(umbelCenter.x - 1.2f * density, umbelCenter.y + 2.4f * density, umbelCenter.x, umbelCenter.y + 0.8f * density)
        quadraticTo(umbelCenter.x + 1.2f * density, umbelCenter.y + 2.4f * density, umbelCenter.x + 3.6f * density, umbelCenter.y + 5.8f * density)
        quadraticTo(umbelCenter.x + 4.4f * density, umbelCenter.y + 3.4f * density, umbelCenter.x + 1.6f * density, umbelCenter.y)
        close()
    }

    val floretAngles = if (nominalH > 46f * density) {
        floatArrayOf(-2.52f, -1.96f, -1.42f, -0.90f, -0.44f)
    } else {
        floatArrayOf(-2.45f, -1.78f, -1.18f, -0.58f)
    }

    var lowestTip = umbelCenter + Offset(swaySign * headReach * 0.5f, 3f * density)
    floretAngles.forEachIndexed { idx, baseAngle ->
        val angle = baseAngle + (botanicalHash01(seed, idx, 5) - 0.5f) * 0.12f
        val radialDir = Offset(cos(angle), sin(angle)).norm()
        val curlSign = if (radialDir.x >= 0f) 1f else -1f
        val petalBase = umbelCenter + radialDir * (1.8f * density)
        val bloomStart = 0.34f + idx * (context.bloomStagger / floretAngles.size)
        val layer = when (idx % 3) {
            0 -> 0
            1 -> 2
            else -> 1
        }

        val pedicel = Path().apply {
            moveTo(umbelCenter.x, umbelCenter.y)
            lineTo(petalBase.x, petalBase.y)
        }

        val petalCluster = Path()
        val petalReach = headReach * lerpFloat(0.68f, 0.88f, botanicalHash01(seed, idx, 9))
        appendRecurveStrapPetal(
            target = petalCluster,
            origin = petalBase,
            dir = radialDir,
            length = petalReach,
            curlSign = curlSign,
            width = 1.42f * density,
            recurvature = 0.58f,
        )
        appendRecurveStrapPetal(
            target = petalCluster,
            origin = petalBase,
            dir = Offset(cos(angle + curlSign * 0.24f), sin(angle + curlSign * 0.24f)).norm(),
            length = petalReach * 0.86f,
            curlSign = -curlSign,
            width = 1.18f * density,
            recurvature = 0.44f,
        )

        val stamenCluster = Path()
        val stamenCount = 2
        for (s in 0 until stamenCount) {
            val sSpread = (s - 0.5f) * 0.24f
            val sAngle = angle + sSpread
            val sDir = Offset(cos(sAngle), sin(sAngle)).norm()
            val sReach = headReach * (0.98f + s * 0.14f)
            val antherPos = appendCurvedStamen(
                target = stamenCluster,
                origin = petalBase,
                dir = sDir,
                length = sReach,
                curlSign = curlSign,
                density = density,
            )
            berries.add(
                CachedMonthBerry(
                    dot = BotanicalDot(antherPos, 0.64f * density),
                    growthStart = (bloomStart + 0.18f).coerceAtMost(0.82f),
                ),
            )
            if (idx == floretAngles.lastIndex && s == 0) {
                lowestTip = antherPos
            }
        }

        organs.add(
            CachedMonthOrgan(
                pedicelPath = pedicel,
                pedicelOrigin = umbelCenter,
                calyxPath = if (idx == 0) spatheBract else null,
                backPath = null,
                mainPath = petalCluster,
                creasePath = null,
                pivot = petalBase,
                layer = layer,
                growthStart = bloomStart,
                unfurlSide = curlSign,
                isBud = false,
            ),
        )
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = petalBase,
                calyxPath = null,
                backPath = null,
                mainPath = stamenCluster,
                creasePath = null,
                pivot = petalBase,
                layer = 2,
                growthStart = (bloomStart + 0.06f).coerceAtMost(0.76f),
                unfurlSide = curlSign,
                isBud = false,
            ),
        )
    }

    return buildDewdropGeometry(lowestTip + Offset(0f, 1.2f * density), Offset(0f, 1f), 0.96f * density, 2.45f)
}

internal fun populateAutumnChrysanthemum(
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
    val seed = context.seed

    val headR = minOf(halfSafeW * 0.86f, 12.6f * density)
    val headCenter = Offset(origin.x + swaySign * minOf(halfSafeW * 0.16f, 2.2f * density), origin.y - nominalH + headR * 0.96f)
    val p0 = origin
    val p1 = Offset(origin.x - swaySign * 1.6f * density, lerpFloat(origin.y, headCenter.y, 0.36f))
    val p2 = Offset(origin.x + swaySign * 2.2f * density, lerpFloat(origin.y, headCenter.y, 0.72f))
    buildTaperedCubicStem(stemPath, p0, p1, p2, headCenter + Offset(0f, headR * 0.20f), 1.38f * density, 0.66f * density)

    val lowLeafPt = evalCubic(p0, p1, p2, headCenter, 0.30f)
    appendLobedMumLeaf(
        leaves = leaves,
        origin = lowLeafPt,
        dir = Offset(-swaySign * 0.76f, -0.65f),
        length = minOf(halfSafeW * 1.18f, 11.4f * density),
        halfWidth = 3.5f * density,
        isBack = true,
        growthDelay = 0.10f,
    )
    val midLeafPt = evalCubic(p0, p1, p2, headCenter, 0.54f)
    appendLobedMumLeaf(
        leaves = leaves,
        origin = midLeafPt,
        dir = Offset(swaySign * 0.78f, -0.62f),
        length = minOf(halfSafeW * 1.06f, 10.2f * density),
        halfWidth = 3.1f * density,
        isBack = false,
        growthDelay = 0.18f,
    )

    val involucre = Path().apply {
        val cw = headR * 0.42f
        val baseY = headCenter.y + headR * 0.22f
        moveTo(headCenter.x - cw, baseY)
        quadraticTo(headCenter.x, baseY + 3.4f * density, headCenter.x + cw, baseY)
        close()
    }

    val outerCount = 9
    val rot0 = botanicalHash01(seed, 3) * 0.4f
    for (i in 0 until outerCount) {
        val a = rot0 + i * (BOTANICAL_TWO_PI / outerCount)
        val dir = Offset(cos(a), sin(a) * 0.88f).norm()
        val pPath = Path()
        val curlSign = if (cos(a) >= 0f) -1f else 1f
        appendIncurvedMumPetal(
            target = pPath,
            creaseTarget = null,
            origin = headCenter,
            dir = dir,
            length = headR * (0.94f + botanicalHash01(seed, i, 13) * 0.12f),
            halfWidth = 1.65f * density,
            hookSign = curlSign,
        )
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = headCenter,
                calyxPath = if (i == 0) involucre else null,
                backPath = null,
                mainPath = pPath,
                creasePath = null,
                pivot = headCenter,
                layer = 0,
                growthStart = 0.34f + (i % 3) * 0.03f,
                unfurlSide = if (cos(a) >= 0f) 1f else -1f,
                isBud = false,
            ),
        )
    }

    val midCount = 7
    for (i in 0 until midCount) {
        val a = rot0 + 0.36f + i * (BOTANICAL_TWO_PI / midCount)
        val dir = Offset(cos(a), sin(a) * 0.85f).norm()
        val pPath = Path()
        val curlSign = if (cos(a) >= 0f) -1f else 1f
        appendIncurvedMumPetal(
            target = pPath,
            creaseTarget = null,
            origin = headCenter,
            dir = dir,
            length = headR * 0.72f,
            halfWidth = 1.50f * density,
            hookSign = curlSign,
        )
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = headCenter,
                calyxPath = null,
                backPath = null,
                mainPath = pPath,
                creasePath = null,
                pivot = headCenter,
                layer = 1,
                growthStart = 0.42f + (i % 3) * 0.03f,
                unfurlSide = if (cos(a) >= 0f) 1f else -1f,
                isBud = false,
            ),
        )
    }

    val innerCount = 5
    for (i in 0 until innerCount) {
        val a = rot0 + 0.70f + i * (BOTANICAL_TWO_PI / innerCount)
        val dir = Offset(cos(a), sin(a) * 0.82f).norm()
        val pPath = Path()
        val crease = Path()
        val curlSign = if (cos(a) >= 0f) -1f else 1f
        appendIncurvedMumPetal(
            target = pPath,
            creaseTarget = crease,
            origin = headCenter,
            dir = dir,
            length = headR * 0.46f,
            halfWidth = 1.35f * density,
            hookSign = curlSign,
        )
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = headCenter,
                calyxPath = null,
                backPath = null,
                mainPath = pPath,
                creasePath = crease,
                pivot = headCenter,
                layer = 2,
                growthStart = 0.50f + i * 0.025f,
                unfurlSide = if (cos(a) >= 0f) 1f else -1f,
                isBud = false,
            ),
        )
    }

    berries.add(CachedMonthBerry(BotanicalDot(headCenter, 1.05f * density), growthStart = 0.62f))
    return buildDewdropGeometry(
        headCenter + Offset(swaySign * headR * 0.62f, headR * 0.54f),
        Offset(0f, 1f),
        1.0f * density,
        2.50f,
    )
}

private fun appendPlumeFeather(
    target: Path,
    origin: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
    curl: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val tip = origin + d * length + n * curl
    val c1Out = origin + d * (length * 0.30f) + n * (halfWidth * 1.15f + curl * 0.25f)
    val c2Out = origin + d * (length * 0.72f) + n * (halfWidth * 0.42f + curl * 0.72f)
    val c2In = origin + d * (length * 0.72f) + n * (-halfWidth * 0.36f + curl * 0.66f)
    val c1In = origin + d * (length * 0.30f) + n * (-halfWidth * 0.90f + curl * 0.20f)
    target.moveTo(origin.x, origin.y)
    target.cubicTo(c1Out.x, c1Out.y, c2Out.x, c2Out.y, tip.x, tip.y)
    target.cubicTo(c2In.x, c2In.y, c1In.x, c1In.y, origin.x, origin.y)
    target.close()
}

private fun appendCosmosFiligreeTuft(
    leaves: MutableList<CachedMonthLeaf>,
    origin: Offset,
    sideSign: Float,
    reach: Float,
    density: Float,
    isBack: Boolean,
    baseDelay: Float,
) {
    val leafPath = Path()
    val veinPath = Path()
    val needleAngles = floatArrayOf(-0.62f, -0.32f, -0.02f)
    val lengths = floatArrayOf(0.84f, 1.0f, 0.76f)
    needleAngles.forEachIndexed { idx, yOffset ->
        val dir = Offset(sideSign * 0.82f, yOffset).norm()
        val segLen = reach * lengths[idx]
        val d = dir
        val n = d.perp()
        val hw = 0.72f * density
        val bend = sideSign * (1.2f + idx * 0.5f) * density
        val tip = origin + d * segLen
        leafPath.moveTo(origin.x, origin.y)
        leafPath.cubicTo(
            origin.x + d.x * segLen * 0.32f + n.x * (hw + bend * 0.35f),
            origin.y + d.y * segLen * 0.32f + n.y * (hw + bend * 0.35f),
            origin.x + d.x * segLen * 0.74f + n.x * (hw * 0.4f + bend * 0.75f),
            origin.y + d.y * segLen * 0.74f + n.y * (hw * 0.4f + bend * 0.75f),
            tip.x,
            tip.y,
        )
        leafPath.cubicTo(
            origin.x + d.x * segLen * 0.74f + n.x * (-hw * 0.35f + bend * 0.65f),
            origin.y + d.y * segLen * 0.74f + n.y * (-hw * 0.35f + bend * 0.65f),
            origin.x + d.x * segLen * 0.32f + n.x * (-hw * 0.85f + bend * 0.25f),
            origin.y + d.y * segLen * 0.32f + n.y * (-hw * 0.85f + bend * 0.25f),
            origin.x,
            origin.y,
        )
        leafPath.close()

        val vEnd = origin + d * (segLen * 0.78f) + n * (bend * 0.42f)
        veinPath.moveTo(origin.x, origin.y)
        veinPath.lineTo(vEnd.x, vEnd.y)
    }
    leaves.add(
        CachedMonthLeaf(
            leafPath = leafPath,
            veinPath = veinPath,
            origin = origin,
            dirX = sideSign,
            isBack = isBack,
            growthDelay = baseDelay,
        ),
    )
}

private fun appendNotchedRayPetal(
    target: Path,
    creaseTarget: Path?,
    center: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val base = center + d * (length * 0.14f)
    val leftShoulder = center + d * (length * 0.84f) + n * halfWidth
    val leftLobe = center + d * length + n * (halfWidth * 0.56f)
    val notch = center + d * (length * 0.90f)
    val rightLobe = center + d * length - n * (halfWidth * 0.56f)
    val rightShoulder = center + d * (length * 0.84f) - n * halfWidth

    target.moveTo(base.x, base.y)
    target.cubicTo(
        base.x + d.x * length * 0.28f + n.x * halfWidth * 0.75f,
        base.y + d.y * length * 0.28f + n.y * halfWidth * 0.75f,
        leftShoulder.x - d.x * length * 0.16f,
        leftShoulder.y - d.y * length * 0.16f,
        leftShoulder.x,
        leftShoulder.y,
    )
    target.quadraticTo(leftLobe.x, leftLobe.y, notch.x, notch.y)
    target.quadraticTo(rightLobe.x, rightLobe.y, rightShoulder.x, rightShoulder.y)
    target.cubicTo(
        rightShoulder.x - d.x * length * 0.16f,
        rightShoulder.y - d.y * length * 0.16f,
        base.x + d.x * length * 0.28f - n.x * halfWidth * 0.75f,
        base.y + d.y * length * 0.28f - n.y * halfWidth * 0.75f,
        base.x,
        base.y,
    )
    target.close()

    if (creaseTarget != null) {
        val cStart = center + d * (length * 0.24f)
        val cEnd = center + d * (length * 0.74f)
        creaseTarget.moveTo(cStart.x, cStart.y)
        creaseTarget.lineTo(cEnd.x, cEnd.y)
    }
}

private fun appendRecurveStrapPetal(
    target: Path,
    origin: Offset,
    dir: Offset,
    length: Float,
    curlSign: Float,
    width: Float,
    recurvature: Float,
) {
    val d = dir.norm()
    val n = d.perp() * curlSign
    val steps = 10
    val pts = ArrayList<Offset>(steps + 1)
    val radii = ArrayList<Float>(steps + 1)
    for (i in 0..steps) {
        val t = i.toFloat() / steps
        val reach = t * length * (1f - 0.18f * t * t)
        val arch = sin(t * PI.toFloat()) * width * 1.45f - t * t * t * length * recurvature * 0.62f
        val wave = sin(t * BOTANICAL_TWO_PI * 1.5f) * width * 0.22f
        pts.add(origin + d * reach + n * (arch + wave))
        val taper = if (t < 0.72f) lerpFloat(0.45f, 1f, t / 0.72f) else lerpFloat(1f, 0.18f, (t - 0.72f) / 0.28f)
        radii.add(width * taper)
    }
    traceTaperedRibbon(target, pts, radii, resetPath = false)
}

private fun appendCurvedStamen(
    target: Path,
    origin: Offset,
    dir: Offset,
    length: Float,
    curlSign: Float,
    density: Float,
): Offset {
    val d = dir.norm()
    val n = d.perp() * curlSign
    val p0 = origin
    val p1 = origin + d * (length * 0.42f) + n * (length * 0.14f)
    val p2 = origin + d * (length * 0.80f) - n * (length * 0.22f)
    val p3 = origin + d * length - n * (length * 0.36f) + Offset(0f, -length * 0.16f)

    val steps = 8
    val pts = ArrayList<Offset>(steps + 1)
    val radii = ArrayList<Float>(steps + 1)
    for (i in 0..steps) {
        val t = i.toFloat() / steps
        pts.add(evalCubic(p0, p1, p2, p3, t))
        radii.add(lerpFloat(0.38f * density, 0.16f * density, t))
    }
    traceTaperedRibbon(target, pts, radii, resetPath = false)
    return p3
}

private fun appendLobedMumLeaf(
    leaves: MutableList<CachedMonthLeaf>,
    origin: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
    isBack: Boolean,
    growthDelay: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val tip = origin + d * length
    val lobe1Out = origin + d * (length * 0.38f) + n * (halfWidth * 1.05f)
    val sinusOut = origin + d * (length * 0.56f) + n * (halfWidth * 0.42f)
    val lobe2Out = origin + d * (length * 0.76f) + n * (halfWidth * 0.84f)
    val lobe2In = origin + d * (length * 0.76f) - n * (halfWidth * 0.80f)
    val sinusIn = origin + d * (length * 0.56f) - n * (halfWidth * 0.40f)
    val lobe1In = origin + d * (length * 0.38f) - n * (halfWidth * 0.96f)

    val leafPath = Path().apply {
        moveTo(origin.x, origin.y)
        quadraticTo(origin.x + d.x * length * 0.20f + n.x * halfWidth * 0.8f, origin.y + d.y * length * 0.20f + n.y * halfWidth * 0.8f, lobe1Out.x, lobe1Out.y)
        lineTo(sinusOut.x, sinusOut.y)
        quadraticTo(lobe2Out.x + n.x * halfWidth * 0.2f, lobe2Out.y + n.y * halfWidth * 0.2f, lobe2Out.x, lobe2Out.y)
        quadraticTo(tip.x + n.x * halfWidth * 0.32f, tip.y + n.y * halfWidth * 0.32f, tip.x, tip.y)
        quadraticTo(tip.x - n.x * halfWidth * 0.32f, tip.y - n.y * halfWidth * 0.32f, lobe2In.x, lobe2In.y)
        quadraticTo(lobe2In.x - n.x * halfWidth * 0.2f, lobe2In.y - n.y * halfWidth * 0.2f, sinusIn.x, sinusIn.y)
        lineTo(lobe1In.x, lobe1In.y)
        quadraticTo(origin.x + d.x * length * 0.20f - n.x * halfWidth * 0.7f, origin.y + d.y * length * 0.20f - n.y * halfWidth * 0.7f, origin.x, origin.y)
        close()
    }
    val veinPath = Path().apply {
        moveTo(origin.x, origin.y)
        lineTo(origin.x + d.x * length * 0.82f, origin.y + d.y * length * 0.82f)
    }
    leaves.add(
        CachedMonthLeaf(
            leafPath = leafPath,
            veinPath = veinPath,
            origin = origin,
            dirX = if (d.x >= 0f) 1f else -1f,
            isBack = isBack,
            growthDelay = growthDelay,
        ),
    )
}

private fun appendIncurvedMumPetal(
    target: Path,
    creaseTarget: Path?,
    origin: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
    hookSign: Float,
) {
    val d = dir.norm()
    val n = d.perp() * hookSign
    val tip = origin + d * length + n * (length * 0.22f)
    val midOut = origin + d * (length * 0.62f) + n * (halfWidth * 1.10f + length * 0.10f)
    val midIn = origin + d * (length * 0.60f) + n * (-halfWidth * 0.75f + length * 0.08f)

    target.moveTo(origin.x, origin.y)
    target.cubicTo(
        origin.x + d.x * length * 0.26f + n.x * halfWidth * 0.9f,
        origin.y + d.y * length * 0.26f + n.y * halfWidth * 0.9f,
        midOut.x,
        midOut.y,
        tip.x,
        tip.y,
    )
    target.cubicTo(
        midIn.x,
        midIn.y,
        origin.x + d.x * length * 0.26f - n.x * halfWidth * 0.7f,
        origin.y + d.y * length * 0.26f - n.y * halfWidth * 0.7f,
        origin.x,
        origin.y,
    )
    target.close()

    if (creaseTarget != null) {
        val cEnd = origin + d * (length * 0.68f) + n * (length * 0.12f)
        creaseTarget.moveTo(origin.x + d.x * length * 0.22f, origin.y + d.y * length * 0.22f)
        creaseTarget.quadraticTo(
            origin.x + d.x * length * 0.48f + n.x * (halfWidth * 0.25f),
            origin.y + d.y * length * 0.48f + n.y * (halfWidth * 0.25f),
            cEnd.x,
            cEnd.y,
        )
    }
}
