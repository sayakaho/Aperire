package com.dollchestra.aperire.ui.components.stats.flora

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import com.dollchestra.aperire.ui.components.stats.BOTANICAL_TWO_PI
import com.dollchestra.aperire.ui.components.stats.BotanicalDot
import com.dollchestra.aperire.ui.components.stats.DewdropGeometry
import com.dollchestra.aperire.ui.components.stats.appendBotanicalBud
import com.dollchestra.aperire.ui.components.stats.buildDewdropGeometry
import com.dollchestra.aperire.ui.components.stats.buildTaperedCubicStem
import com.dollchestra.aperire.ui.components.stats.evalCubic
import com.dollchestra.aperire.ui.components.stats.lerpFloat
import com.dollchestra.aperire.ui.components.stats.norm
import com.dollchestra.aperire.ui.components.stats.perp
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun populateArchingBellflower(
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

    val archReach = minOf(halfSafeW * 0.78f, 11.5f * density) * swaySign
    val p0 = origin
    val p1 = Offset(origin.x - archReach * 0.18f, origin.y - nominalH * 0.68f)
    val p2 = Offset(origin.x + archReach * 0.36f, origin.y - nominalH * 1.32f)
    val p3 = Offset(origin.x + archReach, origin.y - nominalH * 0.96f)
    buildTaperedCubicStem(stemPath, p0, p1, p2, p3, 1.20f * density, 0.28f * density)

    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(-swaySign * 0.38f, -0.92f),
        length = minOf(nominalH * 0.62f, halfSafeW * 1.45f),
        halfWidth = 2.75f * density,
        bend = -2.5f * swaySign * density,
        isBack = true,
        growthDelay = 0.08f,
    )
    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(swaySign * 0.24f, -0.96f),
        length = minOf(nominalH * 0.48f, halfSafeW * 1.25f),
        halfWidth = 2.35f * density,
        bend = 2.0f * swaySign * density,
        isBack = false,
        growthDelay = 0.16f,
    )

    val bellCount = ((nominalH / density) * 0.08f).roundToInt().coerceIn(3, 6)
    var tipDewAnchor = p3
    for (i in 0 until bellCount) {
        val u = i.toFloat() / (bellCount - 1).coerceAtLeast(1)
        val t = lerpFloat(0.46f, 0.96f, u)
        val stemPt = evalCubic(p0, p1, p2, p3, t)
        val scaleEnv = 1.0f - 0.48f * u
        val bellLen = (5.4f * scaleEnv + 2.0f) * density
        val bellW = (3.6f * scaleEnv + 1.2f) * density
        val pedicelDrop = (2.6f * scaleEnv + 1.0f) * density
        val hookCtrl = Offset(stemPt.x + swaySign * pedicelDrop * 0.5f, stemPt.y + pedicelDrop * 0.15f)
        val bellTop = Offset(stemPt.x + swaySign * pedicelDrop * 0.35f, stemPt.y + pedicelDrop)

        val pedicelPath = Path().apply {
            moveTo(stemPt.x, stemPt.y)
            quadraticTo(hookCtrl.x, hookCtrl.y, bellTop.x, bellTop.y)
        }
        val bloomStart = 0.30f + u * context.bloomStagger

        if (u > 0.78f) {
            val budPath = Path()
            appendBotanicalBud(budPath, bellTop, Offset(swaySign * 0.15f, 1f), bellLen * 0.92f, bellW * 0.62f)
            tipDewAnchor = bellTop + Offset(0f, bellLen * 0.85f)
            organs.add(
                CachedMonthOrgan(
                    pedicelPath = pedicelPath,
                    pedicelOrigin = stemPt,
                    calyxPath = null,
                    backPath = null,
                    mainPath = budPath,
                    creasePath = null,
                    pivot = bellTop,
                    layer = 3,
                    growthStart = bloomStart,
                    unfurlSide = swaySign,
                    isBud = true,
                ),
            )
        } else {
            val calyxPath = Path()
            val interiorPath = Path()
            val bellPath = Path()
            val creasePath = if (i % 3 == 0) Path() else null
            appendNoddingBellSilhouette(
                calyxTarget = calyxPath,
                interiorTarget = interiorPath,
                bellTarget = bellPath,
                creaseTarget = creasePath,
                top = bellTop,
                tiltSign = swaySign,
                bellW = bellW,
                bellH = bellLen,
            )
            val layer = when (i % 3) {
                0 -> 2
                1 -> 1
                else -> 0
            }
            organs.add(
                CachedMonthOrgan(
                    pedicelPath = pedicelPath,
                    pedicelOrigin = stemPt,
                    calyxPath = calyxPath,
                    backPath = interiorPath,
                    mainPath = bellPath,
                    creasePath = creasePath,
                    pivot = bellTop,
                    layer = layer,
                    growthStart = bloomStart,
                    unfurlSide = swaySign,
                    isBud = false,
                ),
            )
            if (i == 0) {
                berries.add(
                    CachedMonthBerry(
                        dot = BotanicalDot(bellTop + Offset(0f, bellLen * 0.92f), 0.85f * density),
                        growthStart = (bloomStart + 0.18f).coerceAtMost(0.76f),
                    ),
                )
            }
        }
    }
    return buildDewdropGeometry(tipDewAnchor, Offset(0f, 1f), 1.05f * density, 2.50f)
}

internal fun populateSculptedIris(
    context: FloraBuildContext,
    stemPath: Path,
    leaves: MutableList<CachedMonthLeaf>,
    organs: MutableList<CachedMonthOrgan>,
    @Suppress("UNUSED_PARAMETER") berries: MutableList<CachedMonthBerry>,
): DewdropGeometry {
    val origin = context.origin
    val nominalH = context.nominalH
    val halfSafeW = context.halfSafeW
    val swaySign = context.swaySign
    val density = context.density

    val sway = swaySign * minOf(halfSafeW * 0.18f, 2.5f * density)
    val crownH = minOf(nominalH * 0.28f, 16.5f * density).coerceAtLeast(10f * density)
    val crownCenterY = origin.y - nominalH + crownH * 0.56f

    val p0 = origin
    val p1 = Offset(origin.x - sway * 0.35f, lerpFloat(origin.y, crownCenterY, 0.35f))
    val p2 = Offset(origin.x + sway * 0.50f, lerpFloat(origin.y, crownCenterY, 0.72f))
    val p3 = Offset(origin.x + sway, crownCenterY)
    buildTaperedCubicStem(stemPath, p0, p1, p2, p3, 1.35f * density, 0.55f * density)

    val leafFanH = nominalH * 0.58f
    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(-swaySign * 0.30f, -0.95f),
        length = minOf(leafFanH * 0.96f, halfSafeW * 1.55f),
        halfWidth = 2.35f * density,
        bend = -2.0f * swaySign * density,
        isBack = true,
        growthDelay = 0.08f,
    )
    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(swaySign * 0.34f, -0.94f),
        length = minOf(leafFanH * 0.86f, halfSafeW * 1.45f),
        halfWidth = 2.20f * density,
        bend = 1.8f * swaySign * density,
        isBack = true,
        growthDelay = 0.14f,
    )
    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(-swaySign * 0.54f, -0.84f),
        length = minOf(leafFanH * 0.66f, halfSafeW * 1.25f),
        halfWidth = 1.95f * density,
        bend = -2.2f * swaySign * density,
        isBack = false,
        growthDelay = 0.20f,
    )

    if (nominalH > 52f * density) {
        val budBase = evalCubic(p0, p1, p2, p3, 0.62f)
        val bDir = Offset(-swaySign * 0.42f, -0.90f).norm()
        val bTip = budBase + bDir * (4.8f * density)
        val sidePedicel = Path().apply {
            moveTo(budBase.x, budBase.y)
            quadraticTo(budBase.x - swaySign * 1.6f * density, budBase.y - 1.5f * density, bTip.x, bTip.y)
        }
        val sideBudPath = Path()
        appendBotanicalBud(sideBudPath, bTip, bDir, 5.2f * density, 2.0f * density)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = sidePedicel,
                pedicelOrigin = budBase,
                calyxPath = null,
                backPath = null,
                mainPath = sideBudPath,
                creasePath = null,
                pivot = bTip,
                layer = 3,
                growthStart = 0.38f,
                unfurlSide = -swaySign,
                isBud = true,
            ),
        )
    }

    val w = minOf(halfSafeW * 0.82f, crownH * 0.72f)
    val h = crownH * 0.56f

    fun addStandard(base: Offset, dir: Offset, length: Float, halfW: Float, layer: Int, start: Float, side: Float) {
        val p = Path()
        appendIrisStandard(p, base, dir, length, halfW)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = base,
                calyxPath = null,
                backPath = null,
                mainPath = p,
                creasePath = null,
                pivot = base,
                layer = layer,
                growthStart = start,
                unfurlSide = side,
                isBud = false,
            ),
        )
    }

    fun addFall(base: Offset, dir: Offset, length: Float, halfW: Float, curlSign: Float, start: Float, side: Float) {
        val p = Path()
        val c = Path()
        appendIrisFall(p, c, base, dir, length, halfW, curlSign)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = base,
                calyxPath = null,
                backPath = null,
                mainPath = p,
                creasePath = c,
                pivot = base,
                layer = 2,
                growthStart = start,
                unfurlSide = side,
                isBud = false,
            ),
        )
    }

    addStandard(p3, Offset(0f, -1f), h * 1.05f, w * 0.42f, layer = 0, start = 0.42f, side = 0f)
    addStandard(p3 + Offset(-w * 0.14f, 0f), Offset(-0.42f, -0.91f), h * 0.88f, w * 0.38f, layer = 1, start = 0.48f, side = -1f)
    addStandard(p3 + Offset(w * 0.14f, 0f), Offset(0.42f, -0.91f), h * 0.88f, w * 0.38f, layer = 1, start = 0.48f, side = 1f)

    addFall(p3, Offset(-0.78f, 0.62f), w * 0.96f, h * 0.68f, -1f, start = 0.56f, side = -1f)
    addFall(p3, Offset(0.78f, 0.62f), w * 0.96f, h * 0.68f, 1f, start = 0.56f, side = 1f)
    addFall(p3 + Offset(0f, 1f * density), Offset(0f, 1f), h * 0.92f, w * 0.48f, swaySign, start = 0.62f, side = swaySign)

    val bractOrigin = p3 + Offset(-swaySign * 1.2f * density, 2.2f * density)
    val bractPath = Path()
    appendBotanicalBud(bractPath, bractOrigin, Offset(-swaySign * 0.35f, -0.94f), h * 0.52f, w * 0.24f)
    leaves.add(
        CachedMonthLeaf(
            leafPath = bractPath,
            veinPath = Path(),
            origin = bractOrigin,
            dirX = -swaySign,
            isBack = true,
            growthDelay = 0.36f,
        ),
    )

    val dewSpot = p3 + Offset(-w * 0.62f, h * 0.56f)
    return buildDewdropGeometry(dewSpot, Offset(0f, 1f), 1.05f * density, 2.50f)
}

internal fun populateTulipCup(
    context: FloraBuildContext,
    stemPath: Path,
    leaves: MutableList<CachedMonthLeaf>,
    organs: MutableList<CachedMonthOrgan>,
    @Suppress("UNUSED_PARAMETER") berries: MutableList<CachedMonthBerry>,
): DewdropGeometry {
    val origin = context.origin
    val nominalH = context.nominalH
    val halfSafeW = context.halfSafeW
    val swaySign = context.swaySign
    val density = context.density

    val cupH = minOf(nominalH * 0.29f, 15.2f * density).coerceAtLeast(8.2f * density)
    val cupW = minOf(halfSafeW * 0.66f, 8.6f * density)
    val cupBase = Offset(
        origin.x + swaySign * minOf(halfSafeW * 0.16f, 2.2f * density),
        origin.y - nominalH + cupH * 0.88f,
    )
    val p0 = origin
    val p1 = Offset(origin.x - swaySign * 1.4f * density, lerpFloat(origin.y, cupBase.y, 0.36f))
    val p2 = Offset(origin.x + swaySign * 1.9f * density, lerpFloat(origin.y, cupBase.y, 0.72f))
    buildTaperedCubicStem(stemPath, p0, p1, p2, cupBase, 1.38f * density, 0.72f * density)

    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(-swaySign * 0.28f, -0.96f),
        length = minOf(nominalH * 0.64f, halfSafeW * 1.52f),
        halfWidth = 3.55f * density,
        bend = -2.2f * swaySign * density,
        isBack = true,
        growthDelay = 0.08f,
    )
    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(swaySign * 0.32f, -0.95f),
        length = minOf(nominalH * 0.56f, halfSafeW * 1.40f),
        halfWidth = 3.25f * density,
        bend = 2.0f * swaySign * density,
        isBack = false,
        growthDelay = 0.15f,
    )
    if (nominalH > 48f * density) {
        leaves.appendMonthLeaf(
            origin = evalCubic(p0, p1, p2, cupBase, 0.12f),
            dir = Offset(-swaySign * 0.44f, -0.90f),
            length = minOf(nominalH * 0.42f, halfSafeW * 1.20f),
            halfWidth = 2.65f * density,
            bend = -1.8f * swaySign * density,
            isBack = false,
            growthDelay = 0.22f,
        )
    }

    val leftWing = Path()
    appendTulipWingPetal(leftWing, cupBase, sideSign = -1f, cupW = cupW, cupH = cupH)
    organs.add(
        CachedMonthOrgan(
            pedicelPath = null,
            pedicelOrigin = cupBase,
            calyxPath = null,
            backPath = null,
            mainPath = leftWing,
            creasePath = null,
            pivot = cupBase,
            layer = 0,
            growthStart = 0.40f,
            unfurlSide = -1f,
            isBud = false,
        ),
    )

    val rightWing = Path()
    appendTulipWingPetal(rightWing, cupBase, sideSign = 1f, cupW = cupW, cupH = cupH)
    organs.add(
        CachedMonthOrgan(
            pedicelPath = null,
            pedicelOrigin = cupBase,
            calyxPath = null,
            backPath = null,
            mainPath = rightWing,
            creasePath = null,
            pivot = cupBase,
            layer = 0,
            growthStart = 0.43f,
            unfurlSide = 1f,
            isBud = false,
        ),
    )

    val backCore = Path()
    appendTulipCenterPetal(backCore, creaseTarget = null, cupBase = cupBase, cupW = cupW * 0.72f, cupH = cupH * 1.04f, swayOffset = swaySign * 0.4f * density)
    organs.add(
        CachedMonthOrgan(
            pedicelPath = null,
            pedicelOrigin = cupBase,
            calyxPath = null,
            backPath = null,
            mainPath = backCore,
            creasePath = null,
            pivot = cupBase,
            layer = 1,
            growthStart = 0.46f,
            unfurlSide = swaySign,
            isBud = false,
        ),
    )

    val frontCup = Path()
    val crease = Path()
    appendTulipCenterPetal(frontCup, creaseTarget = crease, cupBase = cupBase, cupW = cupW * 0.84f, cupH = cupH * 0.96f, swayOffset = 0f)
    organs.add(
        CachedMonthOrgan(
            pedicelPath = null,
            pedicelOrigin = cupBase,
            calyxPath = null,
            backPath = null,
            mainPath = frontCup,
            creasePath = crease,
            pivot = cupBase,
            layer = 2,
            growthStart = 0.52f,
            unfurlSide = 0f,
            isBud = false,
        ),
    )

    return buildDewdropGeometry(cupBase + Offset(swaySign * cupW * 0.72f, -cupH * 0.24f), Offset(0f, 1f), 1.0f * density, 2.50f)
}

internal fun populateDaffodilTrumpet(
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

    val flowerR = minOf(halfSafeW * 0.78f, 10.6f * density)
    val crownBase = Offset(
        origin.x - swaySign * minOf(halfSafeW * 0.14f, 1.8f * density),
        origin.y - nominalH + flowerR * 0.92f,
    )
    val neckTip = crownBase + Offset(swaySign * 2.2f * density, 1.0f * density)
    val p0 = origin
    val p1 = Offset(origin.x + swaySign * 1.2f * density, lerpFloat(origin.y, crownBase.y, 0.36f))
    val p2 = Offset(origin.x - swaySign * 2.4f * density, lerpFloat(origin.y, crownBase.y, 0.74f))
    buildTaperedCubicStem(stemPath, p0, p1, p2, neckTip, 1.24f * density, 0.48f * density)

    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(-swaySign * 0.22f, -0.97f),
        length = minOf(nominalH * 0.68f, halfSafeW * 1.56f),
        halfWidth = 1.95f * density,
        bend = -1.6f * swaySign * density,
        isBack = true,
        growthDelay = 0.08f,
    )
    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(swaySign * 0.18f, -0.98f),
        length = minOf(nominalH * 0.58f, halfSafeW * 1.40f),
        halfWidth = 1.80f * density,
        bend = 1.4f * swaySign * density,
        isBack = true,
        growthDelay = 0.13f,
    )
    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(-swaySign * 0.36f, -0.93f),
        length = minOf(nominalH * 0.46f, halfSafeW * 1.18f),
        halfWidth = 1.65f * density,
        bend = -1.8f * swaySign * density,
        isBack = false,
        growthDelay = 0.18f,
    )

    val spatheBract = Path().apply {
        moveTo(neckTip.x, neckTip.y)
        quadraticTo(neckTip.x - swaySign * 3.8f * density, neckTip.y - 3.6f * density, neckTip.x - swaySign * 5.2f * density, neckTip.y - 1.4f * density)
        quadraticTo(neckTip.x - swaySign * 2.0f * density, neckTip.y + 1.0f * density, neckTip.x, neckTip.y)
        close()
    }

    val flowerCenter = neckTip + Offset(swaySign * 1.8f * density, -0.4f * density)
    val petalCount = 6
    val tiltX = swaySign * 0.26f
    for (i in 0 until petalCount) {
        val a = -1.42f + i * (BOTANICAL_TWO_PI / petalCount)
        val dir = Offset(cos(a) * 0.80f + tiltX, sin(a) * 0.94f).norm()
        val pPath = Path()
        appendIrisStandard(pPath, flowerCenter, dir, flowerR * 0.96f, flowerR * 0.36f)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = flowerCenter,
                calyxPath = if (i == 0) spatheBract else null,
                backPath = null,
                mainPath = pPath,
                creasePath = null,
                pivot = flowerCenter,
                layer = if (i % 2 == 0) 0 else 1,
                growthStart = 0.40f + (i % 2) * 0.04f,
                unfurlSide = swaySign,
                isBud = false,
            ),
        )
    }

    val coronaPath = Path()
    val coronaCrease = Path()
    val coronaMouth = appendDaffodilCorona(
        target = coronaPath,
        creaseTarget = coronaCrease,
        base = flowerCenter,
        outSign = swaySign,
        length = flowerR * 0.72f,
        mouthHalfH = flowerR * 0.38f,
    )
    organs.add(
        CachedMonthOrgan(
            pedicelPath = null,
            pedicelOrigin = flowerCenter,
            calyxPath = null,
            backPath = null,
            mainPath = coronaPath,
            creasePath = coronaCrease,
            pivot = flowerCenter,
            layer = 2,
            growthStart = 0.50f,
            unfurlSide = swaySign,
            isBud = false,
        ),
    )

    berries.add(CachedMonthBerry(BotanicalDot(coronaMouth + Offset(-swaySign * 1.1f * density, -0.8f * density), 0.56f * density), 0.64f))
    berries.add(CachedMonthBerry(BotanicalDot(coronaMouth + Offset(-swaySign * 1.1f * density, 0.8f * density), 0.56f * density), 0.67f))

    return buildDewdropGeometry(flowerCenter + Offset(swaySign * flowerR * 0.64f, flowerR * 0.52f), Offset(0f, 1f), 1.0f * density, 2.50f)
}

private fun appendNoddingBellSilhouette(
    calyxTarget: Path,
    interiorTarget: Path,
    bellTarget: Path,
    creaseTarget: Path?,
    top: Offset,
    tiltSign: Float,
    bellW: Float,
    bellH: Float,
) {
    val shift = tiltSign * bellW * 0.18f
    val leftSkirt = Offset(top.x + shift - bellW, top.y + bellH)
    val midSkirt = Offset(top.x + shift, top.y + bellH * 1.14f)
    val rightSkirt = Offset(top.x + shift + bellW, top.y + bellH)

    interiorTarget.moveTo(leftSkirt.x + bellW * 0.22f, leftSkirt.y - bellH * 0.08f)
    interiorTarget.quadraticTo(top.x + shift, top.y + bellH * 0.72f, rightSkirt.x - bellW * 0.22f, rightSkirt.y - bellH * 0.08f)
    interiorTarget.quadraticTo(top.x + shift, top.y + bellH * 1.04f, leftSkirt.x + bellW * 0.22f, leftSkirt.y - bellH * 0.08f)
    interiorTarget.close()

    bellTarget.moveTo(top.x, top.y)
    bellTarget.cubicTo(
        top.x - bellW * 0.65f,
        top.y + bellH * 0.14f,
        leftSkirt.x + bellW * 0.08f,
        leftSkirt.y - bellH * 0.30f,
        leftSkirt.x,
        leftSkirt.y,
    )
    bellTarget.quadraticTo(top.x + shift - bellW * 0.42f, top.y + bellH * 1.06f, midSkirt.x, midSkirt.y)
    bellTarget.quadraticTo(top.x + shift + bellW * 0.42f, top.y + bellH * 1.06f, rightSkirt.x, rightSkirt.y)
    bellTarget.cubicTo(
        rightSkirt.x - bellW * 0.08f,
        rightSkirt.y - bellH * 0.30f,
        top.x + bellW * 0.65f,
        top.y + bellH * 0.14f,
        top.x,
        top.y,
    )
    bellTarget.close()

    calyxTarget.moveTo(top.x - bellW * 0.36f, top.y + bellH * 0.18f)
    calyxTarget.quadraticTo(top.x, top.y - bellH * 0.10f, top.x + bellW * 0.36f, top.y + bellH * 0.18f)
    calyxTarget.quadraticTo(top.x, top.y + bellH * 0.06f, top.x - bellW * 0.36f, top.y + bellH * 0.18f)
    calyxTarget.close()

    if (creaseTarget != null) {
        creaseTarget.moveTo(top.x, top.y + bellH * 0.18f)
        creaseTarget.quadraticTo(top.x + shift * 0.5f, top.y + bellH * 0.58f, midSkirt.x, midSkirt.y - bellH * 0.14f)
    }
}

private fun appendIrisStandard(
    target: Path,
    base: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val tip = base + d * length
    val left = base + d * (length * 0.56f) + n * halfWidth
    val right = base + d * (length * 0.56f) - n * halfWidth
    target.moveTo(base.x, base.y)
    target.cubicTo(
        base.x + d.x * length * 0.20f + n.x * halfWidth * 0.72f,
        base.y + d.y * length * 0.20f + n.y * halfWidth * 0.72f,
        left.x - d.x * length * 0.12f,
        left.y - d.y * length * 0.12f,
        left.x,
        left.y,
    )
    target.cubicTo(
        left.x + d.x * length * 0.25f,
        left.y + d.y * length * 0.25f,
        tip.x + n.x * halfWidth * 0.35f,
        tip.y + n.y * halfWidth * 0.35f,
        tip.x,
        tip.y,
    )
    target.cubicTo(
        tip.x - n.x * halfWidth * 0.35f,
        tip.y - n.y * halfWidth * 0.35f,
        right.x + d.x * length * 0.25f,
        right.y + d.y * length * 0.25f,
        right.x,
        right.y,
    )
    target.cubicTo(
        right.x - d.x * length * 0.12f,
        right.y - d.y * length * 0.12f,
        base.x + d.x * length * 0.20f - n.x * halfWidth * 0.72f,
        base.y + d.y * length * 0.20f - n.y * halfWidth * 0.72f,
        base.x,
        base.y,
    )
    target.close()
}

private fun appendIrisFall(
    target: Path,
    creaseTarget: Path,
    base: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
    curlSign: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val tip = base + d * length + n * (curlSign * halfWidth * 0.18f)
    val outer = base + d * (length * 0.52f) + n * (halfWidth * 0.96f)
    val inner = base + d * (length * 0.52f) - n * (halfWidth * 0.96f)

    target.moveTo(base.x, base.y)
    target.cubicTo(
        base.x + d.x * length * 0.18f + n.x * halfWidth * 0.65f,
        base.y + d.y * length * 0.18f + n.y * halfWidth * 0.65f,
        outer.x - d.x * length * 0.16f,
        outer.y - d.y * length * 0.16f,
        outer.x,
        outer.y,
    )
    target.cubicTo(
        outer.x + d.x * length * 0.28f,
        outer.y + d.y * length * 0.28f,
        tip.x + n.x * halfWidth * 0.45f,
        tip.y + n.y * halfWidth * 0.45f,
        tip.x,
        tip.y,
    )
    target.cubicTo(
        tip.x - n.x * halfWidth * 0.45f,
        tip.y - n.y * halfWidth * 0.45f,
        inner.x + d.x * length * 0.28f,
        inner.y + d.y * length * 0.28f,
        inner.x,
        inner.y,
    )
    target.cubicTo(
        inner.x - d.x * length * 0.16f,
        inner.y - d.y * length * 0.16f,
        base.x + d.x * length * 0.18f - n.x * halfWidth * 0.65f,
        base.y + d.y * length * 0.18f - n.y * halfWidth * 0.65f,
        base.x,
        base.y,
    )
    target.close()

    val c0 = base + d * (length * 0.18f)
    val c1 = base + d * (length * 0.78f)
    creaseTarget.moveTo(c0.x, c0.y)
    creaseTarget.quadraticTo(
        base.x + d.x * length * 0.48f + n.x * (curlSign * halfWidth * 0.16f),
        base.y + d.y * length * 0.48f + n.y * (curlSign * halfWidth * 0.16f),
        c1.x,
        c1.y,
    )
}

private fun appendTulipWingPetal(
    target: Path,
    cupBase: Offset,
    sideSign: Float,
    cupW: Float,
    cupH: Float,
) {
    val outerTip = Offset(cupBase.x + sideSign * cupW * 0.72f, cupBase.y - cupH * 0.94f)
    val outerBelly = Offset(cupBase.x + sideSign * cupW * 1.06f, cupBase.y - cupH * 0.42f)
    val innerSide = Offset(cupBase.x + sideSign * cupW * 0.14f, cupBase.y - cupH * 0.52f)
    target.moveTo(cupBase.x, cupBase.y)
    target.cubicTo(
        cupBase.x + sideSign * cupW * 0.92f,
        cupBase.y - cupH * 0.08f,
        outerBelly.x,
        outerBelly.y + cupH * 0.12f,
        outerBelly.x,
        outerBelly.y,
    )
    target.cubicTo(
        outerBelly.x,
        outerBelly.y - cupH * 0.28f,
        outerTip.x + sideSign * cupW * 0.16f,
        outerTip.y + cupH * 0.16f,
        outerTip.x,
        outerTip.y,
    )
    target.cubicTo(
        outerTip.x - sideSign * cupW * 0.26f,
        outerTip.y + cupH * 0.10f,
        innerSide.x,
        innerSide.y - cupH * 0.18f,
        cupBase.x,
        cupBase.y,
    )
    target.close()
}

private fun appendTulipCenterPetal(
    target: Path,
    creaseTarget: Path?,
    cupBase: Offset,
    cupW: Float,
    cupH: Float,
    swayOffset: Float,
) {
    val tip = Offset(cupBase.x + swayOffset, cupBase.y - cupH)
    val leftBelly = Offset(cupBase.x - cupW * 0.76f + swayOffset * 0.4f, cupBase.y - cupH * 0.46f)
    val rightBelly = Offset(cupBase.x + cupW * 0.76f + swayOffset * 0.4f, cupBase.y - cupH * 0.46f)
    target.moveTo(cupBase.x, cupBase.y)
    target.cubicTo(
        cupBase.x - cupW * 0.72f,
        cupBase.y - cupH * 0.12f,
        leftBelly.x,
        leftBelly.y + cupH * 0.14f,
        leftBelly.x,
        leftBelly.y,
    )
    target.cubicTo(
        leftBelly.x,
        leftBelly.y - cupH * 0.30f,
        tip.x - cupW * 0.26f,
        tip.y + cupH * 0.12f,
        tip.x,
        tip.y,
    )
    target.cubicTo(
        tip.x + cupW * 0.26f,
        tip.y + cupH * 0.12f,
        rightBelly.x,
        rightBelly.y - cupH * 0.30f,
        rightBelly.x,
        rightBelly.y,
    )
    target.cubicTo(
        rightBelly.x,
        rightBelly.y + cupH * 0.14f,
        cupBase.x + cupW * 0.72f,
        cupBase.y - cupH * 0.12f,
        cupBase.x,
        cupBase.y,
    )
    target.close()

    if (creaseTarget != null) {
        creaseTarget.moveTo(cupBase.x, cupBase.y - cupH * 0.14f)
        creaseTarget.lineTo(tip.x, tip.y + cupH * 0.16f)
    }
}

private fun appendDaffodilCorona(
    target: Path,
    creaseTarget: Path,
    base: Offset,
    outSign: Float,
    length: Float,
    mouthHalfH: Float,
): Offset {
    val axis = Offset(outSign * 0.94f, -0.34f).norm()
    val lat = axis.perp()
    val mouth = base + axis * length
    val topLip = mouth + lat * (mouthHalfH * outSign)
    val midTopLip = mouth + lat * (mouthHalfH * 0.44f * outSign) + axis * (length * 0.12f)
    val midBotLip = mouth - lat * (mouthHalfH * 0.44f * outSign) + axis * (length * 0.12f)
    val botLip = mouth - lat * (mouthHalfH * outSign)

    target.moveTo(base.x, base.y)
    target.cubicTo(
        base.x + axis.x * length * 0.32f + lat.x * mouthHalfH * 0.42f * outSign,
        base.y + axis.y * length * 0.32f + lat.y * mouthHalfH * 0.42f * outSign,
        topLip.x - axis.x * length * 0.20f,
        topLip.y - axis.y * length * 0.20f,
        topLip.x,
        topLip.y,
    )
    target.quadraticTo(midTopLip.x, midTopLip.y, mouth.x + axis.x * length * 0.04f, mouth.y + axis.y * length * 0.04f)
    target.quadraticTo(midBotLip.x, midBotLip.y, botLip.x, botLip.y)
    target.cubicTo(
        botLip.x - axis.x * length * 0.20f,
        botLip.y - axis.y * length * 0.20f,
        base.x + axis.x * length * 0.32f - lat.x * mouthHalfH * 0.42f * outSign,
        base.y + axis.y * length * 0.32f - lat.y * mouthHalfH * 0.42f * outSign,
        base.x,
        base.y,
    )
    target.close()

    creaseTarget.moveTo(base.x + axis.x * length * 0.22f, base.y + axis.y * length * 0.22f)
    creaseTarget.lineTo(mouth.x - axis.x * length * 0.12f, mouth.y - axis.y * length * 0.12f)
    return mouth
}
