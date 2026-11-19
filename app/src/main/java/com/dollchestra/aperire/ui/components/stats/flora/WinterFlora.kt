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
import com.dollchestra.aperire.ui.components.stats.lerpFloat
import com.dollchestra.aperire.ui.components.stats.norm
import com.dollchestra.aperire.ui.components.stats.perp
import com.dollchestra.aperire.ui.components.stats.traceTaperedRibbon
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun populateSnowdropBell(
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

    val archReach = minOf(halfSafeW * 0.68f, 9.6f * density) * swaySign
    val p0 = origin
    val p1 = Offset(origin.x - swaySign * 1.4f * density, origin.y - nominalH * 0.64f)
    val p2 = Offset(origin.x + archReach * 0.44f, origin.y - nominalH * 1.24f)
    val bellAttach = Offset(origin.x + archReach, origin.y - nominalH * 0.88f)
    buildTaperedCubicStem(stemPath, p0, p1, p2, bellAttach, 1.12f * density, 0.32f * density)

    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(-swaySign * 0.24f, -0.97f),
        length = minOf(nominalH * 0.56f, halfSafeW * 1.42f),
        halfWidth = 1.90f * density,
        bend = -1.6f * swaySign * density,
        isBack = true,
        growthDelay = 0.08f,
    )
    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(swaySign * 0.20f, -0.98f),
        length = minOf(nominalH * 0.48f, halfSafeW * 1.28f),
        halfWidth = 1.75f * density,
        bend = 1.5f * swaySign * density,
        isBack = false,
        growthDelay = 0.14f,
    )

    val bellScale = (nominalH / (48f * density)).coerceIn(0.68f, 1.18f)
    val tipDew = appendSnowdropFlower(
        organs = organs,
        berries = berries,
        attach = bellAttach,
        tiltSign = swaySign,
        bellLen = 7.4f * density * bellScale,
        bellW = 5.4f * density * bellScale,
        growthStart = 0.42f,
        density = density,
    )

    if (nominalH > 46f * density) {
        val twinOrigin = Offset(origin.x - swaySign * 1.6f * density, origin.y)
        val twinArch = -minOf(halfSafeW * 0.52f, 7.2f * density) * swaySign
        val tp1 = Offset(twinOrigin.x + swaySign * 0.8f * density, origin.y - nominalH * 0.42f)
        val tp2 = Offset(twinOrigin.x + twinArch * 0.46f, origin.y - nominalH * 0.82f)
        val twinAttach = Offset(twinOrigin.x + twinArch, origin.y - nominalH * 0.62f)
        buildTaperedCubicStem(stemPath, twinOrigin, tp1, tp2, twinAttach, 0.90f * density, 0.26f * density)

        appendSnowdropFlower(
            organs = organs,
            berries = berries,
            attach = twinAttach,
            tiltSign = -swaySign,
            bellLen = 5.6f * density * bellScale,
            bellW = 4.2f * density * bellScale,
            growthStart = 0.50f,
            density = density,
        )
    }

    return buildDewdropGeometry(tipDew, Offset(0f, 1f), 1.0f * density, 2.50f)
}

internal fun populatePlumBlossom(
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

    val reach = minOf(halfSafeW * 0.72f, 10.6f * density)
    val k1 = Offset(origin.x - swaySign * reach * 0.36f, origin.y - nominalH * 0.34f)
    val k2 = Offset(origin.x + swaySign * reach * 0.54f, origin.y - nominalH * 0.68f)
    val k3 = Offset(origin.x - swaySign * reach * 0.14f, origin.y - nominalH * 0.96f)
    val mainWoodPts = listOf(
        origin,
        lerpPoint(origin, k1, 0.48f),
        k1,
        lerpPoint(k1, k2, 0.52f),
        k2,
        lerpPoint(k2, k3, 0.54f),
        k3,
    )
    val mainRadii = listOf(
        1.55f * density,
        1.32f * density,
        1.14f * density,
        0.94f * density,
        0.78f * density,
        0.54f * density,
        0.28f * density,
    )
    traceTaperedRibbon(stemPath, mainWoodPts, mainRadii, resetPath = false)

    val twigAOrigin = k1
    val twigATip = Offset(origin.x - swaySign * reach * 0.84f, origin.y - nominalH * 0.58f)
    val twigMidA = lerpPoint(twigAOrigin, twigATip, 0.48f) + Offset(0f, 1.4f * density)
    traceTaperedRibbon(
        stemPath,
        listOf(twigAOrigin, twigMidA, twigATip),
        listOf(0.88f * density, 0.54f * density, 0.24f * density),
        resetPath = false,
    )

    var twigBTip: Offset? = null
    if (nominalH > 42f * density) {
        val twigBOrigin = k2
        val bTip = Offset(origin.x + swaySign * reach * 0.90f, origin.y - nominalH * 0.88f)
        val twigMidB = lerpPoint(twigBOrigin, bTip, 0.50f) + Offset(-swaySign * 1.0f * density, 1.2f * density)
        traceTaperedRibbon(
            stemPath,
            listOf(twigBOrigin, twigMidB, bTip),
            listOf(0.68f * density, 0.42f * density, 0.22f * density),
            resetPath = false,
        )
        twigBTip = bTip
    }

    leaves.appendMonthLeaf(
        origin = origin,
        dir = Offset(swaySign * 0.45f, -0.88f),
        length = minOf(nominalH * 0.14f, 4.4f * density),
        halfWidth = 1.2f * density,
        bend = 0.6f * swaySign * density,
        isBack = true,
        growthDelay = 0.16f,
    )

    val flowerNodes = buildList {
        add(PlumNode(twigATip, radius = 4.0f * density, facingY = 0.84f, delay = 0.36f, isBud = false, side = -swaySign))
        add(PlumNode(lerpPoint(k1, k2, 0.62f), radius = 4.6f * density, facingY = 0.96f, delay = 0.44f, isBud = false, side = swaySign))
        if (twigBTip != null) {
            add(PlumNode(twigBTip, radius = 3.7f * density, facingY = 0.78f, delay = 0.52f, isBud = false, side = swaySign))
        }
        add(PlumNode(lerpPoint(k2, k3, 0.64f), radius = 4.2f * density, facingY = 0.90f, delay = 0.56f, isBud = false, side = -swaySign))
        add(PlumNode(k3, radius = 2.6f * density, facingY = 1f, delay = 0.60f, isBud = true, side = -swaySign))
    }

    flowerNodes.forEachIndexed { idx, node ->
        if (node.isBud) {
            val budPath = Path()
            appendBotanicalBud(budPath, node.pos, Offset(-swaySign * 0.28f, -0.96f), node.radius * 1.55f, node.radius * 0.74f)
            organs.add(
                CachedMonthOrgan(
                    pedicelPath = null,
                    pedicelOrigin = node.pos,
                    calyxPath = null,
                    backPath = null,
                    mainPath = budPath,
                    creasePath = null,
                    pivot = node.pos,
                    layer = 3,
                    growthStart = node.delay,
                    unfurlSide = node.side,
                    isBud = true,
                ),
            )
        } else {
            val calyxPath = Path().apply {
                val r = node.radius * 0.38f
                moveTo(node.pos.x - r, node.pos.y)
                quadraticTo(node.pos.x, node.pos.y + r * 1.15f, node.pos.x + r, node.pos.y)
                close()
            }
            val blossomPath = Path()
            val rot = botanicalHash01(seed, idx, 17) * 0.8f
            appendFivePetalPlumCorolla(blossomPath, node.pos, node.radius, node.facingY, rot)
            val layer = when (idx % 3) {
                0 -> 1
                1 -> 2
                else -> 0
            }
            organs.add(
                CachedMonthOrgan(
                    pedicelPath = null,
                    pedicelOrigin = node.pos,
                    calyxPath = calyxPath,
                    backPath = null,
                    mainPath = blossomPath,
                    creasePath = null,
                    pivot = node.pos,
                    layer = layer,
                    growthStart = node.delay,
                    unfurlSide = node.side,
                    isBud = false,
                ),
            )
            val stamenR = node.radius * 0.30f
            for (s in 0 until 3) {
                val sa = rot + s * (BOTANICAL_TWO_PI / 3f)
                berries.add(
                    CachedMonthBerry(
                        dot = BotanicalDot(
                            Offset(node.pos.x + cos(sa) * stamenR, node.pos.y + sin(sa) * stamenR * node.facingY),
                            0.52f * density,
                        ),
                        growthStart = (node.delay + 0.16f).coerceAtMost(0.80f),
                    ),
                )
            }
        }
    }

    return buildDewdropGeometry(twigATip + Offset(0f, 3.2f * density), Offset(0f, 1f), 0.96f * density, 2.45f)
}

internal fun populateWinterberryBranch(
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

    val lean = swaySign * minOf(halfSafeW * 0.24f, 3.4f * density)
    val p0 = origin
    val p1 = Offset(origin.x - lean * 0.55f, origin.y - nominalH * 0.36f)
    val p2 = Offset(origin.x + lean * 0.72f, origin.y - nominalH * 0.72f)
    val p3 = Offset(origin.x + lean, origin.y - nominalH * 0.96f)
    buildTaperedCubicStem(stemPath, p0, p1, p2, p3, 1.40f * density, 0.36f * density)

    val forkPt = evalCubic(p0, p1, p2, p3, 0.44f)
    val sideReach = minOf(halfSafeW * 0.70f, 9.0f * density) * -swaySign
    val sideTip = Offset(forkPt.x + sideReach, forkPt.y - nominalH * 0.28f)
    buildTaperedCubicStem(
        stemPath,
        forkPt,
        lerpPoint(forkPt, sideTip, 0.40f) + Offset(0f, 2.0f * density),
        lerpPoint(forkPt, sideTip, 0.75f),
        sideTip,
        0.78f * density,
        0.26f * density,
        steps = 8,
    )

    val leafNodes = listOf(0.28f, 0.58f, 0.78f)
    leafNodes.forEachIndexed { idx, t ->
        val pt = evalCubic(p0, p1, p2, p3, t)
        val side = if (idx % 2 == 0) swaySign else -swaySign
        appendSpinyHollyLeaf(
            leaves = leaves,
            origin = pt,
            dir = Offset(side * 0.78f, -0.62f),
            length = minOf(halfSafeW * 0.92f, 8.8f * density) * (1f - 0.14f * idx),
            halfWidth = 2.85f * density,
            isBack = idx == 0,
            growthDelay = 0.12f + idx * 0.08f,
        )
    }

    val clusterAnchors = buildList {
        add(evalCubic(p0, p1, p2, p3, 0.36f) to swaySign)
        add(lerpPoint(forkPt, sideTip, 0.64f) to -swaySign)
        add(sideTip to -swaySign)
        add(evalCubic(p0, p1, p2, p3, 0.66f) to -swaySign)
        add(evalCubic(p0, p1, p2, p3, 0.84f) to swaySign)
    }

    clusterAnchors.forEachIndexed { cIdx, (anchor, side) ->
        val clusterStart = 0.36f + cIdx * 0.07f
        val clusterCount = if (cIdx % 2 == 0) 3 else 4
        for (b in 0 until clusterCount) {
            val angle = b * 1.65f + botanicalHash01(seed, cIdx, b) * 0.6f
            val offsetDist = (1.1f + (b % 2) * 1.15f) * density
            val pos = anchor + Offset(cos(angle) * offsetDist + side * 0.9f * density, sin(angle) * offsetDist)
            val radius = (1.10f + botanicalHash01(seed, cIdx * 7 + b, 11) * 0.58f) * density
            berries.add(
                CachedMonthBerry(
                    dot = BotanicalDot(pos, radius),
                    growthStart = (clusterStart + b * 0.03f).coerceAtMost(0.78f),
                ),
            )
        }
    }

    val apexBudPath = Path()
    appendBotanicalBud(apexBudPath, p3, Offset(swaySign * 0.18f, -0.98f), 3.6f * density, 1.45f * density)
    organs.add(
        CachedMonthOrgan(
            pedicelPath = null,
            pedicelOrigin = p3,
            calyxPath = null,
            backPath = null,
            mainPath = apexBudPath,
            creasePath = null,
            pivot = p3,
            layer = 3,
            growthStart = 0.54f,
            unfurlSide = swaySign,
            isBud = true,
        ),
    )

    return buildDewdropGeometry(sideTip + Offset(0f, 1.5f * density), Offset(0f, 1f), 0.98f * density, 2.50f)
}

internal fun populateCamelliaBloom(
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

    val flowerR = minOf(halfSafeW * 0.84f, 11.8f * density)
    val headCenter = Offset(origin.x + swaySign * minOf(halfSafeW * 0.14f, 2.0f * density), origin.y - nominalH + flowerR * 0.95f)
    val p0 = origin
    val p1 = Offset(origin.x - swaySign * 1.4f * density, lerpFloat(origin.y, headCenter.y, 0.35f))
    val p2 = Offset(origin.x + swaySign * 2.0f * density, lerpFloat(origin.y, headCenter.y, 0.72f))
    buildTaperedCubicStem(stemPath, p0, p1, p2, headCenter + Offset(0f, flowerR * 0.24f), 1.42f * density, 0.68f * density)

    appendCamelliaGlossLeaf(
        leaves = leaves,
        origin = evalCubic(p0, p1, p2, headCenter, 0.34f),
        dir = Offset(-swaySign * 0.78f, -0.62f),
        length = minOf(halfSafeW * 1.12f, 10.8f * density),
        halfWidth = 3.85f * density,
        isBack = true,
        growthDelay = 0.10f,
    )
    appendCamelliaGlossLeaf(
        leaves = leaves,
        origin = evalCubic(p0, p1, p2, headCenter, 0.56f),
        dir = Offset(swaySign * 0.82f, -0.58f),
        length = minOf(halfSafeW * 1.04f, 10.0f * density),
        halfWidth = 3.55f * density,
        isBack = false,
        growthDelay = 0.18f,
    )

    if (nominalH > 48f * density) {
        val budBase = evalCubic(p0, p1, p2, headCenter, 0.68f)
        val bDir = Offset(-swaySign * 0.48f, -0.88f).norm()
        val bTip = budBase + bDir * (4.4f * density)
        val pedicel = Path().apply {
            moveTo(budBase.x, budBase.y)
            quadraticTo(budBase.x - swaySign * 1.4f * density, budBase.y - 1.4f * density, bTip.x, bTip.y)
        }
        val budPath = Path()
        appendBotanicalBud(budPath, bTip, bDir, 4.2f * density, 2.25f * density)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = pedicel,
                pedicelOrigin = budBase,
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

    val calyxCup = Path().apply {
        val cw = flowerR * 0.46f
        val cy = headCenter.y + flowerR * 0.30f
        moveTo(headCenter.x - cw, cy)
        quadraticTo(headCenter.x, cy + 3.6f * density, headCenter.x + cw, cy)
        close()
    }

    val baseRot = botanicalHash01(seed, 5) * 0.5f
    val outerCount = 6
    for (i in 0 until outerCount) {
        val a = baseRot + i * (BOTANICAL_TWO_PI / outerCount)
        val dir = Offset(cos(a), sin(a) * 0.88f).norm()
        val pPath = Path()
        appendBroadCamelliaPetal(pPath, null, headCenter, dir, flowerR * 0.96f, flowerR * 0.56f)
        organs.add(
            CachedMonthOrgan(
                pedicelPath = null,
                pedicelOrigin = headCenter,
                calyxPath = if (i == 0) calyxCup else null,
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

    val midCount = 5
    for (i in 0 until midCount) {
        val a = baseRot + 0.52f + i * (BOTANICAL_TWO_PI / midCount)
        val dir = Offset(cos(a), sin(a) * 0.86f).norm()
        val pPath = Path()
        appendBroadCamelliaPetal(pPath, null, headCenter, dir, flowerR * 0.72f, flowerR * 0.44f)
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
                growthStart = 0.44f + (i % 3) * 0.03f,
                unfurlSide = if (cos(a) >= 0f) 1f else -1f,
                isBud = false,
            ),
        )
    }

    val innerCount = 4
    for (i in 0 until innerCount) {
        val a = baseRot + 0.88f + i * (BOTANICAL_TWO_PI / innerCount)
        val dir = Offset(cos(a), sin(a) * 0.84f).norm()
        val pPath = Path()
        val crease = Path()
        appendBroadCamelliaPetal(pPath, crease, headCenter, dir, flowerR * 0.46f, flowerR * 0.30f)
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
                growthStart = 0.54f + i * 0.025f,
                unfurlSide = if (cos(a) >= 0f) 1f else -1f,
                isBud = false,
            ),
        )
    }

    for (s in 0 until 3) {
        val sa = baseRot + s * (BOTANICAL_TWO_PI / 3f)
        val sr = flowerR * 0.14f
        berries.add(
            CachedMonthBerry(
                dot = BotanicalDot(Offset(headCenter.x + cos(sa) * sr, headCenter.y + sin(sa) * sr * 0.85f), 0.72f * density),
                growthStart = 0.64f,
            ),
        )
    }

    return buildDewdropGeometry(
        headCenter + Offset(swaySign * flowerR * 0.58f, flowerR * 0.52f),
        Offset(0f, 1f),
        1.0f * density,
        2.50f,
    )
}

private class PlumNode(
    val pos: Offset,
    val radius: Float,
    val facingY: Float,
    val delay: Float,
    val isBud: Boolean,
    val side: Float,
)

private fun lerpPoint(a: Offset, b: Offset, t: Float): Offset =
    Offset(lerpFloat(a.x, b.x, t), lerpFloat(a.y, b.y, t))

private fun appendSnowdropFlower(
    organs: MutableList<CachedMonthOrgan>,
    berries: MutableList<CachedMonthBerry>,
    attach: Offset,
    tiltSign: Float,
    bellLen: Float,
    bellW: Float,
    growthStart: Float,
    density: Float,
): Offset {
    val axis = Offset(tiltSign * 0.12f, 1f).norm()
    val lat = axis.perp()
    val ovaryTip = attach + axis * (bellLen * 0.24f)

    val calyxPath = Path().apply {
        val ovW = bellW * 0.24f
        moveTo(attach.x, attach.y)
        cubicTo(
            attach.x + lat.x * ovW * 1.4f,
            attach.y + lat.y * ovW * 1.4f,
            ovaryTip.x + lat.x * ovW,
            ovaryTip.y + lat.y * ovW,
            ovaryTip.x,
            ovaryTip.y,
        )
        cubicTo(
            ovaryTip.x - lat.x * ovW,
            ovaryTip.y - lat.y * ovW,
            attach.x - lat.x * ovW * 1.4f,
            attach.y - lat.y * ovW * 1.4f,
            attach.x,
            attach.y,
        )
        close()
    }

    val innerCupPath = Path().apply {
        val cupBase = ovaryTip
        val cupBottom = ovaryTip + axis * (bellLen * 0.44f)
        val cupW = bellW * 0.28f
        moveTo(cupBase.x, cupBase.y)
        quadraticTo(cupBase.x + lat.x * cupW * 1.15f + axis.x * bellLen * 0.2f, cupBase.y + lat.y * cupW * 1.15f + axis.y * bellLen * 0.2f, cupBottom.x + lat.x * cupW * 0.85f, cupBottom.y + lat.y * cupW * 0.85f)
        lineTo(cupBottom.x - lat.x * cupW * 0.85f, cupBottom.y - lat.y * cupW * 0.85f)
        quadraticTo(cupBase.x - lat.x * cupW * 1.15f + axis.x * bellLen * 0.2f, cupBase.y - lat.y * cupW * 1.15f + axis.y * bellLen * 0.2f, cupBase.x, cupBase.y)
        close()
    }

    val outerWingsPath = Path()
    val creasePath = Path()
    val petalDirs = arrayOf(
        Offset(-0.46f + tiltSign * 0.08f, 0.88f).norm(),
        Offset(tiltSign * 0.12f, 0.99f).norm(),
        Offset(0.46f + tiltSign * 0.08f, 0.88f).norm(),
    )
    val petalLengths = floatArrayOf(0.84f, 0.72f, 0.84f)
    petalDirs.forEachIndexed { idx, pDir ->
        val pLen = bellLen * petalLengths[idx]
        val pW = bellW * (if (idx == 1) 0.22f else 0.26f)
        val n = pDir.perp()
        val tip = ovaryTip + pDir * pLen
        val belly = ovaryTip + pDir * (pLen * 0.52f)
        outerWingsPath.moveTo(ovaryTip.x, ovaryTip.y)
        outerWingsPath.cubicTo(
            ovaryTip.x + pDir.x * pLen * 0.22f + n.x * pW * 0.5f,
            ovaryTip.y + pDir.y * pLen * 0.22f + n.y * pW * 0.5f,
            belly.x + n.x * pW,
            belly.y + n.y * pW,
            tip.x,
            tip.y,
        )
        outerWingsPath.cubicTo(
            belly.x - n.x * pW,
            belly.y - n.y * pW,
            ovaryTip.x + pDir.x * pLen * 0.22f - n.x * pW * 0.5f,
            ovaryTip.y + pDir.y * pLen * 0.22f - n.y * pW * 0.5f,
            ovaryTip.x,
            ovaryTip.y,
        )
        outerWingsPath.close()

        creasePath.moveTo(ovaryTip.x + pDir.x * pLen * 0.20f, ovaryTip.y + pDir.y * pLen * 0.20f)
        creasePath.lineTo(ovaryTip.x + pDir.x * pLen * 0.74f, ovaryTip.y + pDir.y * pLen * 0.74f)
    }

    organs.add(
        CachedMonthOrgan(
            pedicelPath = null,
            pedicelOrigin = attach,
            calyxPath = calyxPath,
            backPath = innerCupPath,
            mainPath = outerWingsPath,
            creasePath = creasePath,
            pivot = attach,
            layer = 2,
            growthStart = growthStart,
            unfurlSide = tiltSign,
            isBud = false,
        ),
    )

    val bellTip = ovaryTip + axis * (bellLen * 0.86f)
    berries.add(
        CachedMonthBerry(
            dot = BotanicalDot(ovaryTip + axis * (bellLen * 0.46f), 0.56f * density),
            growthStart = (growthStart + 0.16f).coerceAtMost(0.80f),
        ),
    )
    return bellTip
}

private fun appendFivePetalPlumCorolla(
    target: Path,
    center: Offset,
    radius: Float,
    facingY: Float,
    angleOffset: Float,
) {
    val petals = 5
    for (i in 0 until petals) {
        val a = angleOffset + i * (BOTANICAL_TWO_PI / petals) - BOTANICAL_HALF_PI
        val dir = Offset(cos(a), sin(a) * facingY).norm()
        val n = dir.perp()
        val petalLen = radius * (if (sin(a) > 0f) 0.96f else 0.88f)
        val halfW = radius * 0.42f
        val root = center + dir * (radius * 0.14f)
        val crown = center + dir * petalLen
        val leftShoulder = center + dir * (petalLen * 0.66f) + n * halfW
        val rightShoulder = center + dir * (petalLen * 0.66f) - n * halfW

        target.moveTo(root.x, root.y)
        target.cubicTo(
            root.x + dir.x * petalLen * 0.22f + n.x * halfW * 0.85f,
            root.y + dir.y * petalLen * 0.22f + n.y * halfW * 0.85f,
            leftShoulder.x,
            leftShoulder.y,
            crown.x,
            crown.y,
        )
        target.cubicTo(
            rightShoulder.x,
            rightShoulder.y,
            root.x + dir.x * petalLen * 0.22f - n.x * halfW * 0.85f,
            root.y + dir.y * petalLen * 0.22f - n.y * halfW * 0.85f,
            root.x,
            root.y,
        )
        target.close()
    }
}

private fun appendSpinyHollyLeaf(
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
    val sp1Out = origin + d * (length * 0.34f) + n * (halfWidth * 1.15f)
    val in1Out = origin + d * (length * 0.50f) + n * (halfWidth * 0.55f)
    val sp2Out = origin + d * (length * 0.70f) + n * (halfWidth * 0.96f)
    val in2Out = origin + d * (length * 0.84f) + n * (halfWidth * 0.40f)

    val in2In = origin + d * (length * 0.84f) - n * (halfWidth * 0.40f)
    val sp2In = origin + d * (length * 0.70f) - n * (halfWidth * 0.96f)
    val in1In = origin + d * (length * 0.50f) - n * (halfWidth * 0.55f)
    val sp1In = origin + d * (length * 0.34f) - n * (halfWidth * 1.15f)

    val leafPath = Path().apply {
        moveTo(origin.x, origin.y)
        quadraticTo(origin.x + d.x * length * 0.18f + n.x * halfWidth * 0.4f, origin.y + d.y * length * 0.18f + n.y * halfWidth * 0.4f, sp1Out.x, sp1Out.y)
        quadraticTo(in1Out.x, in1Out.y, sp2Out.x, sp2Out.y)
        quadraticTo(in2Out.x, in2Out.y, tip.x, tip.y)
        quadraticTo(in2In.x, in2In.y, sp2In.x, sp2In.y)
        quadraticTo(in1In.x, in1In.y, sp1In.x, sp1In.y)
        quadraticTo(origin.x + d.x * length * 0.18f - n.x * halfWidth * 0.4f, origin.y + d.y * length * 0.18f - n.y * halfWidth * 0.4f, origin.x, origin.y)
        close()
    }
    val veinPath = Path().apply {
        moveTo(origin.x, origin.y)
        lineTo(origin.x + d.x * length * 0.86f, origin.y + d.y * length * 0.86f)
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

private fun appendCamelliaGlossLeaf(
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
    val leafPath = Path().apply {
        moveTo(origin.x, origin.y)
        cubicTo(
            origin.x + d.x * length * 0.24f + n.x * halfWidth * 1.18f,
            origin.y + d.y * length * 0.24f + n.y * halfWidth * 1.18f,
            origin.x + d.x * length * 0.72f + n.x * halfWidth * 0.86f,
            origin.y + d.y * length * 0.72f + n.y * halfWidth * 0.86f,
            tip.x,
            tip.y,
        )
        cubicTo(
            origin.x + d.x * length * 0.72f - n.x * halfWidth * 0.82f,
            origin.y + d.y * length * 0.72f - n.y * halfWidth * 0.82f,
            origin.x + d.x * length * 0.24f - n.x * halfWidth * 1.10f,
            origin.y + d.y * length * 0.24f - n.y * halfWidth * 1.10f,
            origin.x,
            origin.y,
        )
        close()
    }
    val veinPath = Path().apply {
        moveTo(origin.x, origin.y)
        lineTo(origin.x + d.x * length * 0.84f, origin.y + d.y * length * 0.84f)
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

private fun appendBroadCamelliaPetal(
    target: Path,
    creaseTarget: Path?,
    center: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val root = center + d * (length * 0.08f)
    val tip = center + d * length
    val leftShoulder = center + d * (length * 0.72f) + n * halfWidth
    val rightShoulder = center + d * (length * 0.72f) - n * halfWidth

    target.moveTo(root.x, root.y)
    target.cubicTo(
        root.x + d.x * length * 0.22f + n.x * halfWidth * 0.92f,
        root.y + d.y * length * 0.22f + n.y * halfWidth * 0.92f,
        leftShoulder.x,
        leftShoulder.y,
        tip.x,
        tip.y,
    )
    target.cubicTo(
        rightShoulder.x,
        rightShoulder.y,
        root.x + d.x * length * 0.22f - n.x * halfWidth * 0.92f,
        root.y + d.y * length * 0.22f - n.y * halfWidth * 0.92f,
        root.x,
        root.y,
    )
    target.close()

    if (creaseTarget != null) {
        creaseTarget.moveTo(center.x + d.x * length * 0.24f, center.y + d.y * length * 0.24f)
        creaseTarget.lineTo(center.x + d.x * length * 0.68f, center.y + d.y * length * 0.68f)
    }
}
