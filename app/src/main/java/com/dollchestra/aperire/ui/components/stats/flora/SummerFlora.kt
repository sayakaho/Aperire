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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private class HydrangeaFloretSpec(
    val relX: Float,
    val relY: Float,
    val scale: Float,
    val depthLayer: Int,
)

private val HYDRANGEA_FLORET_SPECS = arrayOf(
    HydrangeaFloretSpec(-0.56f, -0.26f, 0.74f, 0),
    HydrangeaFloretSpec(0.56f, -0.24f, 0.72f, 0),
    HydrangeaFloretSpec(0.02f, -0.68f, 0.80f, 0),
    HydrangeaFloretSpec(-0.42f, -0.56f, 0.76f, 1),
    HydrangeaFloretSpec(0.42f, -0.54f, 0.76f, 1),
    HydrangeaFloretSpec(-0.66f, 0.14f, 0.72f, 1),
    HydrangeaFloretSpec(0.66f, 0.16f, 0.72f, 1),
    HydrangeaFloretSpec(-0.22f, 0.04f, 0.86f, 2),
    HydrangeaFloretSpec(0.24f, 0.06f, 0.84f, 2),
    HydrangeaFloretSpec(0.0f, -0.26f, 0.90f, 2),
)

internal fun populateDelphiniumSpire(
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

    val sway = swaySign * minOf(halfSafeW * 0.24f, 3.8f * density)
    val p0 = origin
    val p1 = Offset(origin.x - sway * 0.42f, origin.y - nominalH * 0.34f)
    val p2 = Offset(origin.x + sway * 0.56f, origin.y - nominalH * 0.68f)
    val p3 = Offset(origin.x + sway * 0.85f, origin.y - nominalH + 2.5f * density)
    buildTaperedCubicStem(stemPath, p0, p1, p2, p3, 1.25f * density, 0.30f * density)

    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(-swaySign * 0.72f, -0.76f),
        length = minOf(nominalH * 0.36f, halfSafeW * 1.05f),
        halfWidth = 2.1f * density,
        bend = -1.8f * swaySign * density,
        isBack = true,
        growthDelay = 0.08f,
    )
    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(swaySign * 0.70f, -0.74f),
        length = minOf(nominalH * 0.32f, halfSafeW * 0.98f),
        halfWidth = 1.95f * density,
        bend = 1.6f * swaySign * density,
        isBack = false,
        growthDelay = 0.14f,
    )
    if (nominalH > 54f * density) {
        val midLeafPt = evalCubic(p0, p1, p2, p3, 0.28f)
        leaves.appendMonthLeaf(
            origin = midLeafPt,
            dir = Offset(-swaySign * 0.78f, -0.62f),
            length = minOf(nominalH * 0.22f, halfSafeW * 0.86f),
            halfWidth = 1.65f * density,
            bend = -1.2f * swaySign * density,
            isBack = false,
            growthDelay = 0.22f,
        )
    }

    val spikeStartT = 0.38f
    val spikeEndT = 0.98f
    val heightDp = nominalH / density
    val floretCount = ((heightDp * 0.14f).roundToInt()).coerceIn(6, 15)
    val goldenAngle = 2.39996323f
    val baseAzimuth = botanicalHash01(seed, 3) * BOTANICAL_TWO_PI
    val maxReach = minOf(halfSafeW * 0.74f, 8.8f * density)

    for (i in 0 until floretCount) {
        val u = i.toFloat() / (floretCount - 1).coerceAtLeast(1)
        val t = lerpFloat(spikeStartT, spikeEndT, u)
        val pt = evalCubic(p0, p1, p2, p3, t)
        val tan = evalCubicTangent(p0, p1, p2, p3, t)
        val env = 0.28f + 0.72f * (1f - u).coerceAtLeast(0f).pow(0.95f)
        val phi = baseAzimuth + i * goldenAngle
        val rawSide = sin(phi)
        val depth = cos(phi)
        val sign = if (rawSide >= 0f) 1f else -1f
        val side = if (abs(rawSide) < 0.25f) sign * 0.25f else rawSide

        val reach = maxReach * env * (0.44f + 0.24f * (1f - u))
        val attach = Offset(pt.x + side * reach, pt.y - reach * 0.42f)
        val pedicelPath = Path().apply {
            moveTo(pt.x, pt.y)
            quadraticTo(pt.x + side * reach * 0.55f, pt.y - 0.5f * density, attach.x, attach.y)
        }

        val isBud = u > 0.74f
        val fLen = (4.6f * env + 1.8f) * density
        val fWid = (2.8f * env + 1.1f) * density
        val dir = Offset(tan.x * 0.75f + side * 0.58f, tan.y * 0.85f).norm()
        val layer = when {
            isBud -> 3
            depth < -0.22f -> 0
            depth > 0.28f -> 2
            else -> 1
        }
        val bloomStart = 0.26f + u * context.bloomStagger
        val mainPath = Path()
        val creasePath = if (!isBud && depth > 0.28f) Path() else null
        if (isBud) {
            appendBotanicalBud(mainPath, attach, dir, fLen * 0.88f, fWid * 0.62f)
        } else {
            appendSpurredFloret(
                target = mainPath,
                creaseTarget = creasePath,
                attach = attach,
                dir = dir,
                outSign = sign,
                length = fLen,
                width = fWid,
                density = density,
            )
            if (depth > 0.45f && u < 0.55f && botanicalHash01(seed, i, 17) > 0.72f) {
                berries.add(
                    CachedMonthBerry(
                        dot = BotanicalDot(attach + Offset(sign * fWid * 0.72f, 1.2f * density), 0.70f * density),
                        growthStart = (bloomStart + 0.20f).coerceAtMost(0.76f),
                    ),
                )
            }
        }
        organs.add(
            CachedMonthOrgan(
                pedicelPath = pedicelPath,
                pedicelOrigin = pt,
                calyxPath = null,
                backPath = null,
                mainPath = mainPath,
                creasePath = creasePath,
                pivot = attach,
                layer = layer,
                growthStart = bloomStart,
                unfurlSide = sign,
                isBud = isBud,
            ),
        )
    }

    val lowestAttach = evalCubic(p0, p1, p2, p3, 0.45f) + Offset(swaySign * maxReach * 0.72f, 1.4f * density)
    return buildDewdropGeometry(lowestAttach, Offset(0f, 1f), 1.05f * density, 2.50f)
}

internal fun populateHydrangeaUmbel(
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

    val sway = swaySign * minOf(halfSafeW * 0.18f, 2.4f * density)
    val domeR = minOf(halfSafeW * 0.78f, 11.2f * density)
    val domeCenter = Offset(origin.x + sway, origin.y - nominalH + domeR * 0.85f)

    val forkPoint = Offset(origin.x + sway * 0.6f, domeCenter.y + domeR * 0.92f)
    val p1 = Offset(origin.x - sway * 0.4f, lerpFloat(origin.y, forkPoint.y, 0.35f))
    val p2 = Offset(origin.x + sway * 0.45f, lerpFloat(origin.y, forkPoint.y, 0.72f))
    buildTaperedCubicStem(stemPath, origin, p1, p2, forkPoint, 1.30f * density, 0.62f * density)

    val leafBase = evalCubic(origin, p1, p2, forkPoint, 0.48f)
    leaves.appendMonthLeaf(
        origin = leafBase,
        dir = Offset(-0.85f, -0.52f),
        length = minOf(halfSafeW * 1.15f, 11.5f * density),
        halfWidth = 3.1f * density,
        bend = -1.6f * density,
        isBack = true,
        growthDelay = 0.16f,
    )
    leaves.appendMonthLeaf(
        origin = leafBase,
        dir = Offset(0.85f, -0.48f),
        length = minOf(halfSafeW * 1.10f, 11.0f * density),
        halfWidth = 2.9f * density,
        bend = 1.5f * density,
        isBack = false,
        growthDelay = 0.22f,
    )

    val subBranches = arrayOf(
        domeCenter + Offset(-domeR * 0.48f, -domeR * 0.10f),
        domeCenter + Offset(0f, -domeR * 0.32f),
        domeCenter + Offset(domeR * 0.48f, -domeR * 0.08f),
    )
    for (sub in subBranches) {
        val ctrl = Offset((forkPoint.x + sub.x) * 0.5f, forkPoint.y - domeR * 0.35f)
        buildTaperedCubicStem(stemPath, forkPoint, ctrl, ctrl, sub, 0.52f * density, 0.28f * density, steps = 6)
    }

    HYDRANGEA_FLORET_SPECS.forEachIndexed { i, spec ->
        val fx = domeCenter.x + spec.relX * domeR + (botanicalHash01(seed, i, 3) - 0.5f) * 1.2f * density
        val fy = domeCenter.y + spec.relY * domeR + (botanicalHash01(seed, i, 7) - 0.5f) * 1.2f * density
        val center = Offset(fx, fy)
        val floretR = (2.65f + (domeR / (11.2f * density)) * 1.15f) * spec.scale * density
        val rot = botanicalHash01(seed, i, 11) * BOTANICAL_HALF_PI
        val floretPath = Path()
        val creasePath = if (spec.depthLayer == 2) Path() else null
        appendAsymmetricFourPetalFloret(
            target = floretPath,
            creaseTarget = creasePath,
            center = center,
            radius = floretR,
            angleOffset = rot,
        )
        val u = ((0.20f - spec.relY) / 0.90f).coerceIn(0f, 1f)
        val bloomStart = 0.34f + u * context.bloomStagger
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = forkPoint,
                calyxPath = null,
                backPath = null,
                mainPath = floretPath,
                creasePath = creasePath,
                pivot = center,
                layer = spec.depthLayer,
                growthStart = bloomStart,
                unfurlSide = if (spec.relX >= 0f) 1f else -1f,
                isBud = false,
            ),
        )
        if (spec.depthLayer == 2) {
            berries.add(
                CachedMonthBerry(
                    dot = BotanicalDot(center, 0.58f * density),
                    growthStart = (bloomStart + 0.16f).coerceAtMost(0.76f),
                ),
            )
        }
    }

    val leftBudPos = domeCenter + Offset(-domeR * 0.82f, -0.10f * domeR)
    val leftBudPath = Path()
    appendBotanicalBud(leftBudPath, leftBudPos, Offset(-0.75f, -0.66f), 2.8f * density, 1.4f * density)
    organs.add(
        CachedMonthOrgan(
            pedicelPath = null,
            pedicelOrigin = leftBudPos,
            calyxPath = null,
            backPath = null,
            mainPath = leftBudPath,
            creasePath = null,
            pivot = leftBudPos,
            layer = 3,
            growthStart = 0.54f,
            unfurlSide = -1f,
            isBud = true,
        ),
    )

    val rightBudPos = domeCenter + Offset(domeR * 0.80f, -0.14f * domeR)
    val rightBudPath = Path()
    appendBotanicalBud(rightBudPath, rightBudPos, Offset(0.75f, -0.66f), 2.7f * density, 1.35f * density)
    organs.add(
        CachedMonthOrgan(
            pedicelPath = null,
            pedicelOrigin = rightBudPos,
            calyxPath = null,
            backPath = null,
            mainPath = rightBudPath,
            creasePath = null,
            pivot = rightBudPos,
            layer = 3,
            growthStart = 0.58f,
            unfurlSide = 1f,
            isBud = true,
        ),
    )

    return buildDewdropGeometry(domeCenter + Offset(swaySign * domeR * 0.55f, domeR * 0.36f), Offset(0f, 1f), 1.0f * density, 2.50f)
}

internal fun populateLilyTrumpet(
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

    val flowerLen = minOf(halfSafeW * 0.88f, 12.4f * density)
    val headOrigin = Offset(
        origin.x + swaySign * minOf(halfSafeW * 0.12f, 1.8f * density),
        origin.y - nominalH + flowerLen * 0.78f,
    )
    val p0 = origin
    val p1 = Offset(origin.x - swaySign * 1.8f * density, lerpFloat(origin.y, headOrigin.y, 0.34f))
    val p2 = Offset(origin.x + swaySign * 2.2f * density, lerpFloat(origin.y, headOrigin.y, 0.70f))
    buildTaperedCubicStem(stemPath, p0, p1, p2, headOrigin, 1.32f * density, 0.54f * density)

    val leafRatios = floatArrayOf(0.24f, 0.38f, 0.54f, 0.68f)
    leafRatios.forEachIndexed { idx, t ->
        val pt = evalCubic(p0, p1, p2, headOrigin, t)
        val side = if (idx % 2 == 0) -swaySign else swaySign
        val reach = minOf(halfSafeW * 1.12f, (10.4f - idx * 1.2f) * density)
        leaves.appendMonthLeaf(
            origin = pt,
            dir = Offset(side * 0.82f, -0.57f),
            length = reach,
            halfWidth = (2.05f - idx * 0.14f) * density,
            bend = side * 1.5f * density,
            isBack = idx % 2 == 0,
            growthDelay = 0.08f + idx * 0.06f,
        )
    }

    if (nominalH > 46f * density) {
        val budOrigin = evalCubic(p0, p1, p2, headOrigin, 0.76f)
        val bDir = Offset(-swaySign * 0.66f, -0.75f).norm()
        val bTip = budOrigin + bDir * (4.4f * density)
        val pedicel = Path().apply {
            moveTo(budOrigin.x, budOrigin.y)
            quadraticTo(budOrigin.x - swaySign * 1.8f * density, budOrigin.y - 1.6f * density, bTip.x, bTip.y)
        }
        val budPath = Path()
        appendBotanicalBud(budPath, bTip, bDir, 5.4f * density, 1.9f * density)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = pedicel,
                pedicelOrigin = budOrigin,
                calyxPath = null,
                backPath = null,
                mainPath = budPath,
                creasePath = null,
                pivot = bTip,
                layer = 3,
                growthStart = 0.42f,
                unfurlSide = -swaySign,
                isBud = true,
            ),
        )
    }

    val trumpetAxis = Offset(swaySign * 0.76f, -0.65f).norm()
    val backOffsets = floatArrayOf(-0.62f, 0.0f, 0.62f)
    backOffsets.forEachIndexed { idx, angleDelta ->
        val pDir = rotateDirection(trumpetAxis, angleDelta)
        val petalPath = Path()
        appendRecurveLilyPetal(petalPath, null, headOrigin, pDir, flowerLen * 0.96f, flowerLen * 0.25f, curlSign = if (idx == 0) -1f else 1f)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = headOrigin,
                calyxPath = null,
                backPath = null,
                mainPath = petalPath,
                creasePath = null,
                pivot = headOrigin,
                layer = 0,
                growthStart = 0.36f + idx * 0.03f,
                unfurlSide = swaySign,
                isBud = false,
            ),
        )
    }

    val frontOffsets = floatArrayOf(-0.34f, 0.08f, 0.42f)
    frontOffsets.forEachIndexed { idx, angleDelta ->
        val pDir = rotateDirection(trumpetAxis, angleDelta)
        val petalPath = Path()
        val creasePath = Path()
        appendRecurveLilyPetal(petalPath, creasePath, headOrigin, pDir, flowerLen * 1.04f, flowerLen * 0.28f, curlSign = if (angleDelta >= 0f) 1f else -1f)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = headOrigin,
                calyxPath = null,
                backPath = null,
                mainPath = petalPath,
                creasePath = creasePath,
                pivot = headOrigin,
                layer = if (idx == 1) 2 else 1,
                growthStart = 0.44f + idx * 0.04f,
                unfurlSide = swaySign,
                isBud = false,
            ),
        )
    }

    val stamenBundle = Path()
    val stamenDeltas = floatArrayOf(-0.20f, 0.02f, 0.22f)
    var tipDewPos = headOrigin + trumpetAxis * flowerLen
    stamenDeltas.forEachIndexed { idx, delta ->
        val sDir = rotateDirection(trumpetAxis, delta)
        val sReach = flowerLen * (0.98f + idx * 0.06f)
        val sMid = headOrigin + sDir * (sReach * 0.56f) + sDir.perp() * (swaySign * 1.2f * density)
        val sTip = headOrigin + sDir * sReach + Offset(0f, -0.6f * density)
        traceTaperedRibbon(
            stamenBundle,
            listOf(headOrigin, sMid, sTip),
            listOf(0.42f * density, 0.26f * density, 0.16f * density),
            resetPath = false,
        )
        berries.add(
            CachedMonthBerry(
                dot = BotanicalDot(sTip, 0.78f * density),
                growthStart = 0.62f + idx * 0.03f,
            ),
        )
        if (idx == 2) tipDewPos = sTip
    }
    organs.add(
        CachedMonthOrgan(
            pedicelPath = null,
            pedicelOrigin = headOrigin,
            calyxPath = null,
            backPath = null,
            mainPath = stamenBundle,
            creasePath = null,
            pivot = headOrigin,
            layer = 2,
            growthStart = 0.54f,
            unfurlSide = swaySign,
            isBud = false,
        ),
    )

    return buildDewdropGeometry(tipDewPos + Offset(0f, 1.4f * density), Offset(0f, 1f), 0.98f * density, 2.45f)
}

internal fun populateLotusBloom(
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

    val cupH = minOf(nominalH * 0.26f, 14.0f * density).coerceAtLeast(8.0f * density)
    val cupW = minOf(halfSafeW * 0.80f, 11.4f * density)
    val lotusBase = Offset(
        origin.x + swaySign * minOf(halfSafeW * 0.18f, 2.4f * density),
        origin.y - nominalH + cupH * 0.92f,
    )
    val p0 = origin
    val p1 = Offset(origin.x - swaySign * 1.4f * density, lerpFloat(origin.y, lotusBase.y, 0.35f))
    val p2 = Offset(origin.x + swaySign * 1.8f * density, lerpFloat(origin.y, lotusBase.y, 0.72f))
    buildTaperedCubicStem(stemPath, p0, p1, p2, lotusBase, 1.38f * density, 0.64f * density)

    val padPetioleTop = Offset(
        origin.x - swaySign * minOf(halfSafeW * 0.44f, 6.2f * density),
        origin.y - nominalH * 0.48f,
    )
    buildTaperedCubicStem(
        stemPath,
        origin,
        Offset(origin.x - swaySign * 1.8f * density, lerpFloat(origin.y, padPetioleTop.y, 0.42f)),
        Offset(padPetioleTop.x + swaySign * 1.2f * density, lerpFloat(origin.y, padPetioleTop.y, 0.78f)),
        padPetioleTop,
        0.95f * density,
        0.48f * density,
        steps = 8,
    )
    appendLotusShieldLeaf(
        leaves = leaves,
        navel = padPetioleTop,
        rx = minOf(halfSafeW * 0.62f, 8.2f * density),
        ry = minOf(halfSafeW * 0.28f, 3.6f * density),
        tiltSign = -swaySign,
        growthDelay = 0.16f,
    )

    val calyxReceptacle = Path().apply {
        val w = cupW * 0.32f
        moveTo(lotusBase.x - w, lotusBase.y - 1.2f * density)
        quadraticTo(lotusBase.x, lotusBase.y + 3.0f * density, lotusBase.x + w, lotusBase.y - 1.2f * density)
        close()
    }

    val outerAngles = floatArrayOf(-1.02f, -0.44f, 0.44f, 1.02f)
    outerAngles.forEachIndexed { idx, relAngle ->
        val dir = rotateDirection(Offset(0f, -1f), relAngle)
        val pPath = Path()
        appendLotusBoatPetal(pPath, null, lotusBase, dir, cupH * 0.96f, cupW * 0.34f)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = lotusBase,
                calyxPath = if (idx == 0) calyxReceptacle else null,
                backPath = null,
                mainPath = pPath,
                creasePath = null,
                pivot = lotusBase,
                layer = 0,
                growthStart = 0.36f + (idx % 2) * 0.04f,
                unfurlSide = if (relAngle >= 0f) 1f else -1f,
                isBud = false,
            ),
        )
    }

    val midAngles = floatArrayOf(-0.56f, 0.0f, 0.56f)
    midAngles.forEachIndexed { idx, relAngle ->
        val dir = rotateDirection(Offset(0f, -1f), relAngle)
        val pPath = Path()
        appendLotusBoatPetal(pPath, null, lotusBase, dir, cupH * 1.06f, cupW * 0.32f)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = lotusBase,
                calyxPath = null,
                backPath = null,
                mainPath = pPath,
                creasePath = null,
                pivot = lotusBase,
                layer = 1,
                growthStart = 0.44f + idx * 0.03f,
                unfurlSide = if (relAngle >= 0f) 1f else -1f,
                isBud = false,
            ),
        )
    }

    val innerAngles = floatArrayOf(-0.24f, 0.24f)
    innerAngles.forEachIndexed { idx, relAngle ->
        val dir = rotateDirection(Offset(0f, -1f), relAngle)
        val pPath = Path()
        val crease = Path()
        appendLotusBoatPetal(pPath, crease, lotusBase, dir, cupH * 0.88f, cupW * 0.28f)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = lotusBase,
                calyxPath = null,
                backPath = null,
                mainPath = pPath,
                creasePath = crease,
                pivot = lotusBase,
                layer = 2,
                growthStart = 0.52f + idx * 0.04f,
                unfurlSide = if (relAngle >= 0f) 1f else -1f,
                isBud = false,
            ),
        )
    }

    val seedPodY = lotusBase.y - cupH * 0.46f
    berries.add(CachedMonthBerry(BotanicalDot(Offset(lotusBase.x - 1.3f * density, seedPodY), 0.62f * density), 0.62f))
    berries.add(CachedMonthBerry(BotanicalDot(Offset(lotusBase.x, seedPodY - 0.5f * density), 0.70f * density), 0.65f))
    berries.add(CachedMonthBerry(BotanicalDot(Offset(lotusBase.x + 1.3f * density, seedPodY), 0.62f * density), 0.62f))

    return buildDewdropGeometry(padPetioleTop + Offset(-swaySign * cupW * 0.42f, 2.2f * density), Offset(0f, 1f), 1.0f * density, 2.50f)
}

private fun appendSpurredFloret(
    target: Path,
    creaseTarget: Path?,
    attach: Offset,
    dir: Offset,
    outSign: Float,
    length: Float,
    width: Float,
    density: Float,
) {
    val d = dir.norm()
    val n = d.perp() * outSign
    val tip = attach + d * length
    val upperWing = attach + d * (length * 0.48f) + n * (width * 0.58f)
    val lowerWing = attach + d * (length * 0.44f) - n * (width * 0.46f)
    target.moveTo(attach.x, attach.y)
    target.cubicTo(
        attach.x + d.x * length * 0.18f + n.x * width * 0.46f,
        attach.y + d.y * length * 0.18f + n.y * width * 0.46f,
        upperWing.x - d.x * length * 0.14f,
        upperWing.y - d.y * length * 0.14f,
        upperWing.x,
        upperWing.y,
    )
    target.cubicTo(
        upperWing.x + d.x * length * 0.24f,
        upperWing.y + d.y * length * 0.24f,
        tip.x + n.x * width * 0.24f,
        tip.y + n.y * width * 0.24f,
        tip.x,
        tip.y,
    )
    target.cubicTo(
        tip.x - n.x * width * 0.22f,
        tip.y - n.y * width * 0.22f,
        lowerWing.x + d.x * length * 0.22f,
        lowerWing.y + d.y * length * 0.22f,
        lowerWing.x,
        lowerWing.y,
    )
    target.cubicTo(
        lowerWing.x - d.x * length * 0.14f,
        lowerWing.y - d.y * length * 0.14f,
        attach.x + d.x * length * 0.18f - n.x * width * 0.36f,
        attach.y + d.y * length * 0.18f - n.y * width * 0.36f,
        attach.x,
        attach.y,
    )
    target.close()

    if (creaseTarget != null && width > 2.2f * density) {
        val c0 = attach + d * (length * 0.18f)
        val c1 = attach + d * (length * 0.72f) + n * (width * 0.12f)
        creaseTarget.moveTo(c0.x, c0.y)
        creaseTarget.quadraticTo(
            attach.x + d.x * length * 0.46f + n.x * width * 0.18f,
            attach.y + d.y * length * 0.46f + n.y * width * 0.18f,
            c1.x,
            c1.y,
        )
    }
}

private fun appendAsymmetricFourPetalFloret(
    target: Path,
    creaseTarget: Path?,
    center: Offset,
    radius: Float,
    angleOffset: Float,
) {
    val petalCount = 4
    for (k in 0 until petalCount) {
        val theta = angleOffset + k * BOTANICAL_HALF_PI
        val d = Offset(cos(theta), sin(theta))
        val n = d.perp()
        val pLen = radius * (if (k % 2 == 0) 1.0f else 0.88f)
        val pW = radius * 0.52f
        val p0 = center + d * (radius * 0.12f)
        val tip = center + d * pLen
        target.moveTo(p0.x, p0.y)
        target.cubicTo(
            p0.x + d.x * pLen * 0.34f + n.x * pW,
            p0.y + d.y * pLen * 0.34f + n.y * pW,
            tip.x - d.x * pLen * 0.12f + n.x * pW * 0.82f,
            tip.y - d.y * pLen * 0.12f + n.y * pW * 0.82f,
            tip.x,
            tip.y,
        )
        target.cubicTo(
            tip.x - d.x * pLen * 0.12f - n.x * pW * 0.82f,
            tip.y - d.y * pLen * 0.12f - n.y * pW * 0.82f,
            p0.x + d.x * pLen * 0.34f - n.x * pW,
            p0.y + d.y * pLen * 0.34f - n.y * pW,
            p0.x,
            p0.y,
        )
        target.close()

        if (creaseTarget != null && k == 0) {
            val c1 = center + d * (pLen * 0.68f)
            creaseTarget.moveTo(p0.x, p0.y)
            creaseTarget.lineTo(c1.x, c1.y)
        }
    }
}

private fun rotateDirection(dir: Offset, radians: Float): Offset {
    val c = cos(radians)
    val s = sin(radians)
    return Offset(dir.x * c - dir.y * s, dir.x * s + dir.y * c).norm()
}

private fun appendRecurveLilyPetal(
    target: Path,
    creaseTarget: Path?,
    origin: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
    curlSign: Float,
) {
    val d = dir.norm()
    val n = d.perp() * curlSign
    val tip = origin + d * length + n * (length * 0.22f)
    val bellyOut = origin + d * (length * 0.52f) + n * (halfWidth * 1.15f)
    val bellyIn = origin + d * (length * 0.48f) - n * (halfWidth * 0.85f)

    target.moveTo(origin.x, origin.y)
    target.cubicTo(
        origin.x + d.x * length * 0.24f + n.x * halfWidth * 0.72f,
        origin.y + d.y * length * 0.24f + n.y * halfWidth * 0.72f,
        bellyOut.x - d.x * length * 0.14f,
        bellyOut.y - d.y * length * 0.14f,
        bellyOut.x,
        bellyOut.y,
    )
    target.cubicTo(
        bellyOut.x + d.x * length * 0.24f,
        bellyOut.y + d.y * length * 0.24f,
        tip.x - d.x * length * 0.10f,
        tip.y - d.y * length * 0.10f,
        tip.x,
        tip.y,
    )
    target.cubicTo(
        tip.x - n.x * halfWidth * 0.36f,
        tip.y - n.y * halfWidth * 0.36f,
        bellyIn.x + d.x * length * 0.24f,
        bellyIn.y + d.y * length * 0.24f,
        bellyIn.x,
        bellyIn.y,
    )
    target.cubicTo(
        bellyIn.x - d.x * length * 0.16f,
        bellyIn.y - d.y * length * 0.16f,
        origin.x + d.x * length * 0.22f - n.x * halfWidth * 0.58f,
        origin.y + d.y * length * 0.22f - n.y * halfWidth * 0.58f,
        origin.x,
        origin.y,
    )
    target.close()

    if (creaseTarget != null) {
        creaseTarget.moveTo(origin.x + d.x * length * 0.18f, origin.y + d.y * length * 0.18f)
        creaseTarget.quadraticTo(
            origin.x + d.x * length * 0.54f + n.x * halfWidth * 0.22f,
            origin.y + d.y * length * 0.54f + n.y * halfWidth * 0.22f,
            tip.x - d.x * length * 0.14f,
            tip.y - d.y * length * 0.14f,
        )
    }
}

private fun appendLotusShieldLeaf(
    leaves: MutableList<CachedMonthLeaf>,
    navel: Offset,
    rx: Float,
    ry: Float,
    tiltSign: Float,
    growthDelay: Float,
) {
    val tilt = tiltSign * 0.18f
    val leftEdge = Offset(navel.x - rx, navel.y + ry * 0.15f - tilt * ry)
    val topArch = Offset(navel.x, navel.y - ry * 1.15f)
    val rightEdge = Offset(navel.x + rx, navel.y + ry * 0.15f + tilt * ry)
    val bottomDip = Offset(navel.x, navel.y + ry * 0.72f)

    val leafPath = Path().apply {
        moveTo(leftEdge.x, leftEdge.y)
        cubicTo(
            leftEdge.x,
            topArch.y + ry * 0.25f,
            topArch.x - rx * 0.45f,
            topArch.y,
            topArch.x,
            topArch.y,
        )
        cubicTo(
            topArch.x + rx * 0.45f,
            topArch.y,
            rightEdge.x,
            topArch.y + ry * 0.25f,
            rightEdge.x,
            rightEdge.y,
        )
        cubicTo(
            rightEdge.x - rx * 0.18f,
            bottomDip.y,
            bottomDip.x + rx * 0.42f,
            bottomDip.y,
            bottomDip.x,
            bottomDip.y,
        )
        cubicTo(
            bottomDip.x - rx * 0.42f,
            bottomDip.y,
            leftEdge.x + rx * 0.18f,
            bottomDip.y,
            leftEdge.x,
            leftEdge.y,
        )
        close()
    }

    val veinPath = Path().apply {
        val ribOffsets = floatArrayOf(-0.68f, -0.22f, 0.26f, 0.70f)
        for (f in ribOffsets) {
            moveTo(navel.x, navel.y - ry * 0.12f)
            lineTo(navel.x + rx * f, navel.y - ry * (1f - abs(f) * 0.65f) * 0.78f)
        }
    }

    leaves.add(
        CachedMonthLeaf(
            leafPath = leafPath,
            veinPath = veinPath,
            origin = navel,
            dirX = tiltSign,
            isBack = false,
            growthDelay = growthDelay,
        ),
    )
}

private fun appendLotusBoatPetal(
    target: Path,
    creaseTarget: Path?,
    base: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val tip = base + d * length
    val left = base + d * (length * 0.50f) + n * halfWidth
    val right = base + d * (length * 0.50f) - n * halfWidth

    target.moveTo(base.x, base.y)
    target.cubicTo(
        base.x + d.x * length * 0.18f + n.x * halfWidth * 0.88f,
        base.y + d.y * length * 0.18f + n.y * halfWidth * 0.88f,
        left.x,
        left.y,
        tip.x,
        tip.y,
    )
    target.cubicTo(
        right.x,
        right.y,
        base.x + d.x * length * 0.18f - n.x * halfWidth * 0.88f,
        base.y + d.y * length * 0.18f - n.y * halfWidth * 0.88f,
        base.x,
        base.y,
    )
    target.close()

    if (creaseTarget != null) {
        creaseTarget.moveTo(base.x + d.x * length * 0.20f, base.y + d.y * length * 0.20f)
        creaseTarget.lineTo(tip.x - d.x * length * 0.14f, tip.y - d.y * length * 0.14f)
    }
}
