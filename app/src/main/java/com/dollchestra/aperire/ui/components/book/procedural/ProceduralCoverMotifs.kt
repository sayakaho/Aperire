package com.dollchestra.aperire.ui.components.book.procedural

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal fun buildProceduralMotifScene(
    spec: ProceduralCoverSpec,
    isVerticalLayout: Boolean,
): HandInkScene {
    val rng = CoverRng(spec.seed xor 0x517cc1b727220a95L)
    val builder = HandInkSceneBuilder(rng)
    val palette = spec.palette

    val anchor = resolveMotifAnchor(spec.composition, isVerticalLayout)

    when (spec.motif.group) {
        CoverMotifGroup.STUDY -> builder.drawStudyMotif(spec.motif, palette, anchor)
        CoverMotifGroup.NATURE -> builder.drawNatureMotif(spec.motif, palette, anchor)
        CoverMotifGroup.SPACE -> builder.drawSpaceMotif(spec.motif, palette, anchor)
        CoverMotifGroup.MIND -> builder.drawMindMotif(spec.motif, palette, anchor)
    }

    if (spec.composition == CoverComposition.FRAMED_APERTURE) {
        val aperture = buildApertureFrame(anchor, rng)
        val wash = HandInkCommand.Fill(
            path = aperture,
            color = palette.washSecondary,
            alpha = if (palette.isDark) 0.38f else 0.45f,
            offsetX = 4.5f,
            offsetY = 4.0f,
        )
        val outline = HandInkCommand.StrokeCmd(
            path = aperture,
            color = palette.ink,
            width = 1.65f,
            alpha = 0.78f,
        )
        return builder.build(
            clipAperture = aperture,
            apertureOutline = outline,
            apertureWash = wash,
        )
    }

    return builder.build()
}

private data class MotifAnchor(
    val cx: Float,
    val cy: Float,
    val baseY: Float,
    val isVertical: Boolean,
    val isBleed: Boolean,
)

private fun resolveMotifAnchor(
    composition: CoverComposition,
    isVertical: Boolean,
): MotifAnchor = when (composition) {
    CoverComposition.FLOATING -> MotifAnchor(
        cx = if (isVertical) 104f else 133f,
        cy = if (isVertical) 264f else 258f,
        baseY = 330f,
        isVertical = isVertical,
        isBleed = false,
    )
    CoverComposition.FRAMED_APERTURE -> MotifAnchor(
        cx = if (isVertical) 104f else 133f,
        cy = 262f,
        baseY = 320f,
        isVertical = isVertical,
        isBleed = false,
    )
    CoverComposition.EDGE_BLEED -> MotifAnchor(
        cx = if (isVertical) 96f else 133f,
        cy = 276f,
        baseY = 342f,
        isVertical = isVertical,
        isBleed = true,
    )
    CoverComposition.SPLIT_BAND -> MotifAnchor(
        cx = 133f,
        cy = 272f,
        baseY = 334f,
        isVertical = false,
        isBleed = false,
    )
}

private fun buildApertureFrame(anchor: MotifAnchor, rng: CoverRng): Path {
    return if (rng.nextBoolean(0.55f)) {
        archOutlinePath(
            cx = anchor.cx,
            bottomY = anchor.baseY + 12f,
            width = 148f,
            height = 166f,
        )
    } else {
        handEllipsePath(
            cx = anchor.cx,
            cy = anchor.cy,
            rx = 76f,
            ry = 76f,
            rng = rng,
            wobble = 0.032f,
        )
    }
}

// region 1. Study & Still-Life Motifs

private fun HandInkSceneBuilder.drawStudyMotif(
    motif: CoverMotifKind,
    p: HumanistCoverPalette,
    a: MotifAnchor,
) {
    when (motif) {
        CoverMotifKind.STACKED_BOOKS -> drawStackedBooks(p, a)
        CoverMotifKind.OPEN_BOOK -> drawOpenBook(p, a)
        CoverMotifKind.CERAMIC_VASE -> drawCeramicVase(p, a)
        CoverMotifKind.WARM_TEACUP -> drawWarmTeacup(p, a)
        CoverMotifKind.HOURGLASS -> drawHourglass(p, a)
        CoverMotifKind.DESK_LAMP -> drawDeskLamp(p, a)
        else -> Unit
    }
}

private fun HandInkSceneBuilder.drawStackedBooks(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx
    val baseY = a.baseY
    fill(handEllipsePath(cx, baseY - 52f, 60f, 46f, rng, 0.08f), p.washSecondary, alpha = 0.78f)

    val widths = floatArrayOf(112f, 96f, 82f)
    val heights = floatArrayOf(25f, 22f, 20f)
    var curY = baseY
    for (i in widths.indices) {
        val bw = widths[i]
        val bh = heights[i]
        val shift = rng.range(-6f, 6f)
        val bx = cx - bw * 0.5f + shift
        val by = curY - bh
        val bookPath = handPolylinePath(
            listOf(Offset(bx, by), Offset(bx + bw, by), Offset(bx + bw, curY), Offset(bx, curY)),
            rng,
            wobble = 1.3f,
            close = true,
        )
        if (i != 1) {
            fill(bookPath, if (i == 0) p.wash else p.washSecondary, alpha = 0.92f, offsetX = 5f, offsetY = 3.5f)
        }
        stroke(bookPath, p.ink, width = 2.05f)
        line(bx + 14f, by + 2f, bx + 14f, curY - 2f, p.ink, width = 1.35f, alpha = 0.7f, wobble = 0.7f)
        line(bx + bw - 14f, by + 2f, bx + bw - 14f, curY - 2f, p.ink, width = 1.35f, alpha = 0.7f, wobble = 0.7f)
        if (i == 1) {
            val rx = bx + bw * 0.68f
            val ribbon = Path().apply {
                moveTo(rx, curY)
                quadraticTo(rx + 10f, curY + 18f, rx + 4f, curY + 34f)
            }
            stroke(ribbon, p.wash, width = 3.2f, alpha = 0.95f)
            stroke(ribbon, p.ink, width = 1.35f, alpha = 0.85f)
        }
        curY = by - 2f
    }

    drawLittleStar(cx, curY - 22f, radius = 8.5f, p = p)
    line(cx - 70f, baseY + 3f, cx + 70f, baseY + 3f, p.ink, width = 1.65f, alpha = 0.68f)
}

private fun HandInkSceneBuilder.drawOpenBook(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx
    val baseY = a.baseY - 12f
    fill(handEllipsePath(cx + 8f, baseY - 38f, 64f, 44f, rng, 0.085f), p.washSecondary, alpha = 0.75f)

    val leftPage = Path().apply {
        moveTo(cx, baseY)
        quadraticTo(cx - 32f, baseY - 16f, cx - 68f, baseY - 6f)
        lineTo(cx - 60f, baseY - 68f)
        quadraticTo(cx - 26f, baseY - 78f, cx, baseY - 58f)
        close()
    }
    val rightPage = Path().apply {
        moveTo(cx, baseY)
        quadraticTo(cx + 32f, baseY - 16f, cx + 68f, baseY - 6f)
        lineTo(cx + 60f, baseY - 68f)
        quadraticTo(cx + 26f, baseY - 78f, cx, baseY - 58f)
        close()
    }
    risographShape(leftPage, p.wash, p.ink, offsetX = 5f, offsetY = 4f)
    risographShape(rightPage, p.washSecondary, p.ink, offsetX = 5f, offsetY = 4f)

    // Delicate handwritten text strokes inside pages
    for (row in 0..2) {
        val ly = baseY - 50f + row * 13f
        line(cx - 48f, ly, cx - 14f, ly + 2f, p.ink, width = 1.25f, alpha = 0.55f, wobble = 0.9f)
        line(cx + 14f, ly + 2f, cx + 46f, ly, p.ink, width = 1.25f, alpha = 0.55f, wobble = 0.9f)
    }
    // Floating bookmark ribbon above spine
    val bookmark = Path().apply {
        moveTo(cx + 2f, baseY - 58f)
        quadraticTo(cx + 14f, baseY - 84f, cx + 28f, baseY - 92f)
    }
    stroke(bookmark, p.ink, width = 1.75f, alpha = 0.85f)
    dot(cx + 30f, baseY - 93f, 3.2f, p.wash)
    line(cx - 72f, baseY + 12f, cx + 72f, baseY + 12f, p.ink, width = 1.6f, alpha = 0.65f)
}

private fun HandInkSceneBuilder.drawCeramicVase(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx
    val baseY = a.baseY
    fill(handEllipsePath(cx + 12f, baseY - 66f, 54f, 50f, rng, 0.08f), p.washSecondary, alpha = 0.80f)

    val bellyW = rng.range(42f, 54f)
    val neckW = rng.range(15f, 21f)
    val vh = rng.range(84f, 98f)
    val topY = baseY - vh
    val vasePath = Path().apply {
        moveTo(cx - neckW, topY)
        cubicTo(cx - neckW, topY + 22f, cx - bellyW, topY + 32f, cx - bellyW * 0.88f, baseY - 22f)
        cubicTo(cx - bellyW * 0.80f, baseY - 4f, cx - bellyW * 0.45f, baseY, cx, baseY)
        cubicTo(cx + bellyW * 0.45f, baseY, cx + bellyW * 0.80f, baseY - 4f, cx + bellyW * 0.88f, baseY - 22f)
        cubicTo(cx + bellyW, topY + 32f, cx + neckW, topY + 22f, cx + neckW, topY)
        close()
    }
    risographShape(vasePath, p.wash, p.ink, offsetX = 6f, offsetY = 4.5f, strokeWidth = 2.1f)
    line(cx - neckW - 3f, topY, cx + neckW + 3f, topY, p.ink, width = 2.15f, wobble = 0.9f)

    val lean = rng.sign()
    val stem = Path().apply {
        moveTo(cx - 2f * lean, topY)
        quadraticTo(cx - 12f * lean, topY - 26f, cx + 16f * lean, topY - 52f)
    }
    stroke(stem, p.ink, width = 1.85f)
    val bud = handEllipsePath(cx + 20f * lean, topY - 56f, 10f, 8.5f, rng, 0.08f)
    risographShape(bud, p.wash, p.ink, offsetX = 3f, offsetY = 2.5f, strokeWidth = 1.75f)
    line(cx - bellyW - 16f, baseY + 2f, cx + bellyW + 16f, baseY + 2f, p.ink, width = 1.65f, alpha = 0.7f)
}

private fun HandInkSceneBuilder.drawWarmTeacup(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx - 4f
    val baseY = a.baseY - 4f
    fill(handEllipsePath(cx + 10f, baseY - 46f, 56f, 46f, rng, 0.09f), p.washSecondary, alpha = 0.78f)

    val cw = rng.range(76f, 88f)
    val ch = rng.range(54f, 64f)
    val topY = baseY - ch
    val cupPath = Path().apply {
        moveTo(cx - cw * 0.5f, topY)
        cubicTo(cx - cw * 0.52f, baseY - 6f, cx - cw * 0.30f, baseY, cx, baseY)
        cubicTo(cx + cw * 0.30f, baseY, cx + cw * 0.52f, baseY - 6f, cx + cw * 0.5f, topY)
        close()
    }
    risographShape(cupPath, p.wash, p.ink, offsetX = 6f, offsetY = 4.5f, strokeWidth = 2.15f)

    val hx = cx + cw * 0.5f - 2f
    val hy = topY + ch * 0.42f
    val handle = Path().apply {
        moveTo(hx, hy - 13f)
        cubicTo(hx + 25f, hy - 14f, hx + 25f, hy + 18f, hx - 3f, hy + 14f)
    }
    stroke(handle, p.ink, width = 2.15f)
    line(cx - cw * 0.70f, baseY + 4f, cx + cw * 0.74f, baseY + 4f, p.ink, width = 2.0f)

    for (offset in floatArrayOf(-12f, 10f)) {
        val sx = cx + offset
        val sy = topY - 12f
        val steam = Path().apply {
            moveTo(sx, sy)
            quadraticTo(sx - 10f, sy - 16f, sx + 2f, sy - 32f)
            quadraticTo(sx + 12f, sy - 46f, sx - 2f, sy - 58f)
        }
        stroke(steam, p.ink, width = 1.55f, alpha = 0.74f)
    }
}

private fun HandInkSceneBuilder.drawHourglass(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx
    val cy = a.cy + 4f
    val hw = 38f
    val hh = 56f
    fill(handEllipsePath(cx + 10f, cy, 56f, 52f, rng, 0.08f), p.washSecondary, alpha = 0.75f)

    val upperGlass = Path().apply {
        moveTo(cx - hw, cy - hh)
        lineTo(cx + hw, cy - hh)
        cubicTo(cx + hw, cy - hh * 0.35f, cx + 6f, cy - 8f, cx, cy)
        cubicTo(cx - 6f, cy - 8f, cx - hw, cy - hh * 0.35f, cx - hw, cy - hh)
        close()
    }
    val lowerGlass = Path().apply {
        moveTo(cx, cy)
        cubicTo(cx + 6f, cy + 8f, cx + hw, cy + hh * 0.35f, cx + hw, cy + hh)
        lineTo(cx - hw, cy + hh)
        cubicTo(cx - hw, cy + hh * 0.35f, cx - 6f, cy + 8f, cx, cy)
        close()
    }
    // Warm Risograph sand settling in lower bulb
    val sandMound = Path().apply {
        moveTo(cx - hw * 0.78f, cy + hh)
        quadraticTo(cx, cy + hh * 0.28f, cx + hw * 0.78f, cy + hh)
        close()
    }
    fill(sandMound, p.wash, alpha = 0.94f, offsetX = 4.5f, offsetY = 2.5f)
    stroke(upperGlass, p.ink, width = 2.0f)
    stroke(lowerGlass, p.ink, width = 2.0f)

    // Wooden caps
    line(cx - hw - 10f, cy - hh, cx + hw + 10f, cy - hh, p.ink, width = 2.6f, wobble = 1.1f)
    line(cx - hw - 10f, cy + hh, cx + hw + 10f, cy + hh, p.ink, width = 2.6f, wobble = 1.1f)
    // Falling sand dots
    dot(cx, cy + 12f, 2.0f, p.ink, alpha = 0.8f)
    dot(cx, cy + 22f, 1.8f, p.ink, alpha = 0.65f)
    dot(cx, cy + 31f, 1.6f, p.ink, alpha = 0.55f)
}

private fun HandInkSceneBuilder.drawDeskLamp(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx
    val baseY = a.baseY - 2f
    // Warm glowing cone of reading light (borderless wash)
    val glow = handPolylinePath(
        listOf(
            Offset(cx - 24f, baseY - 76f),
            Offset(cx + 24f, baseY - 76f),
            Offset(cx + 62f, baseY - 2f),
            Offset(cx - 62f, baseY - 2f),
        ),
        rng,
        wobble = 2.0f,
        close = true,
    )
    fill(glow, p.wash, alpha = 0.82f)

    // Minimal mid-century mushroom/dome lamp shade
    val shade = Path().apply {
        moveTo(cx - 46f, baseY - 76f)
        cubicTo(cx - 46f, baseY - 122f, cx + 46f, baseY - 122f, cx + 46f, baseY - 76f)
        close()
    }
    risographShape(shade, p.washSecondary, p.ink, offsetX = 5f, offsetY = 3.5f, strokeWidth = 2.15f)
    // Stem & rounded base
    line(cx, baseY - 76f, cx, baseY - 10f, p.ink, width = 2.2f, wobble = 1.1f)
    val stand = Path().apply {
        moveTo(cx - 28f, baseY)
        quadraticTo(cx, baseY - 16f, cx + 28f, baseY)
        close()
    }
    stroke(stand, p.ink, width = 2.1f)
    line(cx - 68f, baseY + 2f, cx + 68f, baseY + 2f, p.ink, width = 1.65f, alpha = 0.68f)
}

// endregion

// region 2. Nature & Seasons Motifs

private fun HandInkSceneBuilder.drawNatureMotif(
    motif: CoverMotifKind,
    p: HumanistCoverPalette,
    a: MotifAnchor,
) {
    when (motif) {
        CoverMotifKind.BOTANICAL_SPRIG -> drawBotanicalSprig(p, a)
        CoverMotifKind.HILLS_AND_MOON -> drawHillsAndMoon(p, a)
        CoverMotifKind.GINKGO_LEAF -> drawGinkgoLeaf(p, a)
        CoverMotifKind.PAPER_BOAT -> drawPaperBoat(p, a)
        CoverMotifKind.CLOUD_AND_RAIN -> drawCloudAndRain(p, a)
        else -> Unit
    }
}

private fun HandInkSceneBuilder.drawBotanicalSprig(p: HumanistCoverPalette, a: MotifAnchor) {
    val lean = if (a.isVertical) 1f else rng.sign()
    val x0 = if (a.isBleed) 16f else (if (a.isVertical) 74f else a.cx - 20f * lean)
    val y0 = a.baseY + 4f
    val x2 = if (a.isVertical) 142f else a.cx + 28f * lean
    val y2 = if (a.isVertical) 206f else 192f
    val ctrlX = (x0 + x2) * 0.5f - lean * rng.range(14f, 24f)
    val ctrlY = (y0 + y2) * 0.5f + rng.range(-8f, 12f)

    fill(handEllipsePath(x0 + 22f, y0 - 28f, 44f, 34f, rng, 0.09f), p.washSecondary, alpha = 0.84f)

    val leafTs = floatArrayOf(0.28f, 0.46f, 0.64f, 0.80f, 0.98f)
    for (idx in leafTs.indices) {
        val t = leafTs[idx]
        val mt = 1f - t
        val px = mt * mt * x0 + 2f * mt * t * ctrlX + t * t * x2
        val py = mt * mt * y0 + 2f * mt * t * ctrlY + t * t * y2
        val tx = 2f * mt * (ctrlX - x0) + 2f * t * (x2 - ctrlX)
        val ty = 2f * mt * (ctrlY - y0) + 2f * t * (y2 - ctrlY)
        val ang = atan2(ty, tx)
        val side = if (idx % 2 == 0) 1f else -1f
        val leafAng = if (idx == leafTs.lastIndex) {
            ang + rng.range(-0.18f, 0.18f)
        } else {
            ang + side * rng.range(0.68f, 1.04f)
        }
        val lLen = if (idx == leafTs.lastIndex) rng.range(26f, 32f) else rng.range(32f, 43f) * (1f - t * 0.22f)
        val lWid = lLen * rng.range(0.36f, 0.48f)

        val tipX = px + cos(leafAng) * lLen
        val tipY = py + sin(leafAng) * lLen
        val perp = leafAng + (PI * 0.5).toFloat()
        val midX = px + cos(leafAng) * (lLen * 0.52f)
        val midY = py + sin(leafAng) * (lLen * 0.52f)
        val leafPath = Path().apply {
            moveTo(px, py)
            quadraticTo(midX + cos(perp) * lWid, midY + sin(perp) * lWid, tipX, tipY)
            quadraticTo(midX - cos(perp) * lWid, midY - sin(perp) * lWid, px, py)
            close()
        }
        val fillCol = if (idx % 2 == 0) p.wash else p.washSecondary
        risographShape(leafPath, fillCol, p.ink, offsetX = 4.5f, offsetY = 4f, strokeWidth = 1.85f)
        line(
            px,
            py,
            px + cos(leafAng) * (lLen * 0.72f),
            py + sin(leafAng) * (lLen * 0.72f),
            p.ink,
            width = 1.15f,
            alpha = 0.72f,
            wobble = 0.8f,
        )
    }

    val stemPath = Path().apply {
        moveTo(x0, y0)
        quadraticTo(ctrlX, ctrlY, x2, y2)
    }
    stroke(stemPath, p.ink, width = 2.15f)
    if (!a.isBleed) {
        line(x0 - 22f, y0 + 2f, x0 + 36f, y0 + 1f, p.ink, width = 1.45f, alpha = 0.62f)
    }
}

private fun HandInkSceneBuilder.drawHillsAndMoon(p: HumanistCoverPalette, a: MotifAnchor) {
    val sunX = if (a.isVertical) rng.range(76f, 122f) else rng.range(96f, 174f)
    val sunY = rng.range(216f, 238f)
    val sunR = rng.range(23f, 29f)

    fill(handEllipsePath(sunX, sunY, sunR, sunR, rng, 0.06f), p.wash, alpha = 0.94f)
    stroke(handEllipsePath(sunX - 4f, sunY - 3f, sunR, sunR, rng, 0.06f, openGap = true), p.ink, width = 1.75f)

    val h1Y = 296f
    val p1X = rng.range(60f, 110f)
    val p1Y = rng.range(258f, 276f)
    val backHill = Path().apply {
        moveTo(-8f, h1Y)
        quadraticTo(p1X, p1Y, 152f, h1Y - 6f)
        quadraticTo(212f, h1Y - 22f, COVER_CANVAS_W + 8f, h1Y - 12f)
        lineTo(COVER_CANVAS_W + 8f, COVER_CANVAS_H + 8f)
        lineTo(-8f, COVER_CANVAS_H + 8f)
        close()
    }
    fill(backHill, p.washSecondary, alpha = 0.88f)

    val h2Y = 324f
    val p2X = rng.range(140f, 204f)
    val p2Y = rng.range(282f, 298f)
    val frontRidge = Path().apply {
        moveTo(-8f, h2Y - 10f)
        quadraticTo(74f, h2Y + 8f, 142f, h2Y - 12f)
        quadraticTo(p2X, p2Y, COVER_CANVAS_W + 8f, h2Y - 4f)
    }
    stroke(frontRidge, p.ink, width = 2.0f)

    for (i in 0..2) {
        val wy = 336f + i * 11f
        val wx0 = 32f + i * 24f + rng.range(-8f, 8f)
        val wx1 = wx0 + rng.range(54f, 92f)
        line(wx0, wy, wx1, wy, p.ink, width = 1.4f, alpha = 0.64f - i * 0.14f, wobble = 2.1f)
    }

    drawLittleBird(sunX + sunR + 22f, sunY - 10f, 1.0f, p)
    drawLittleBird(sunX + sunR + 40f, sunY - 20f, 0.72f, p)
}

private fun HandInkSceneBuilder.drawGinkgoLeaf(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx
    val stemBaseY = a.baseY
    val hubY = stemBaseY - 44f
    val tilt = rng.range(-0.22f, 0.22f)

    fill(handEllipsePath(cx + 12f, hubY - 34f, 54f, 44f, rng, 0.08f), p.washSecondary, alpha = 0.78f)

    // Classic bi-lobed ginkgo fan path
    val leafPath = Path().apply {
        moveTo(cx, hubY)
        cubicTo(cx - 28f, hubY - 24f, cx - 58f, hubY - 52f, cx - 44f, hubY - 78f)
        quadraticTo(cx - 22f, hubY - 96f, cx - 2f, hubY - 74f)
        quadraticTo(cx + 2f, hubY - 64f, cx + 5f, hubY - 75f)
        quadraticTo(cx + 26f, hubY - 96f, cx + 48f, hubY - 74f)
        cubicTo(cx + 58f, hubY - 48f, cx + 28f, hubY - 22f, cx, hubY)
        close()
    }
    risographShape(leafPath, p.wash, p.ink, offsetX = 5.5f, offsetY = 4.5f, strokeWidth = 2.0f)

    // Delicate radiating veins
    val veinEnds = listOf(
        Offset(cx - 32f, hubY - 66f),
        Offset(cx - 14f, hubY - 74f),
        Offset(cx + 16f, hubY - 73f),
        Offset(cx + 34f, hubY - 62f),
    )
    for (pt in veinEnds) {
        line(cx, hubY - 4f, pt.x, pt.y, p.ink, width = 1.15f, alpha = 0.58f, wobble = 1.0f)
    }
    // Slender curved stem
    val stem = Path().apply {
        moveTo(cx, hubY)
        quadraticTo(cx - 10f * tilt * 4f, hubY + 22f, cx - 14f, stemBaseY)
    }
    stroke(stem, p.ink, width = 2.1f)
    line(cx - 48f, stemBaseY + 3f, cx + 48f, stemBaseY + 3f, p.ink, width = 1.5f, alpha = 0.62f)
}

private fun HandInkSceneBuilder.drawPaperBoat(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx
    val waterY = a.baseY - 22f
    fill(handEllipsePath(cx + 14f, waterY - 44f, 42f, 40f, rng, 0.07f), p.washSecondary, alpha = 0.78f)

    // Minimal folded origami boat hull + central triangular sail
    val hull = handPolylinePath(
        listOf(
            Offset(cx - 56f, waterY - 14f),
            Offset(cx + 56f, waterY - 14f),
            Offset(cx + 36f, waterY + 6f),
            Offset(cx - 36f, waterY + 6f),
        ),
        rng,
        wobble = 1.3f,
        close = true,
    )
    val sail = handPolylinePath(
        listOf(
            Offset(cx - 24f, waterY - 14f),
            Offset(cx + 2f, waterY - 64f),
            Offset(cx + 26f, waterY - 14f),
        ),
        rng,
        wobble = 1.4f,
        close = true,
    )
    risographShape(hull, p.wash, p.ink, offsetX = 5f, offsetY = 4f, strokeWidth = 2.05f)
    stroke(sail, p.ink, width = 2.0f)
    line(cx + 1f, waterY - 62f, cx, waterY - 14f, p.ink, width = 1.35f, alpha = 0.7f, wobble = 0.8f)

    // Relaxed ripple strokes across the water
    for (row in 0..2) {
        val wy = waterY + 14f + row * 12f
        val halfSpan = 76f - row * 12f
        val wave = Path().apply {
            moveTo(cx - halfSpan, wy)
            quadraticTo(cx - halfSpan * 0.4f, wy - 5f, cx, wy)
            quadraticTo(cx + halfSpan * 0.4f, wy + 5f, cx + halfSpan, wy)
        }
        stroke(wave, p.ink, width = 1.6f - row * 0.15f, alpha = 0.76f - row * 0.16f)
    }
    drawLittleBird(cx - 42f, waterY - 66f, 0.85f, p)
}

private fun HandInkSceneBuilder.drawCloudAndRain(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx
    val cy = a.cy - 18f
    val cloudPath = Path().apply {
        moveTo(cx - 50f, cy + 16f)
        cubicTo(cx - 64f, cy + 16f, cx - 64f, cy - 10f, cx - 42f, cy - 12f)
        cubicTo(cx - 38f, cy - 38f, cx - 2f, cy - 44f, cx + 10f, cy - 22f)
        cubicTo(cx + 26f, cy - 34f, cx + 52f, cy - 18f, cx + 48f, cy + 2f)
        cubicTo(cx + 60f, cy + 4f, cx + 58f, cy + 16f, cx + 44f, cy + 16f)
        close()
    }
    fill(handEllipsePath(cx + 24f, cy - 22f, 22f, 22f, rng, 0.06f), p.wash, alpha = 0.90f)
    risographShape(cloudPath, p.washSecondary, p.ink, offsetX = 5.5f, offsetY = 4.5f, strokeWidth = 2.05f)

    // Diagonal delicate hand-drawn rain drops
    val cols = floatArrayOf(-34f, -16f, 2f, 20f, 36f)
    for (idx in cols.indices) {
        val rx = cx + cols[idx]
        val ry = cy + 30f + (idx % 2) * 10f
        val len = rng.range(18f, 26f)
        line(rx, ry, rx - 8f, ry + len, p.ink, width = 1.55f, alpha = 0.72f, wobble = 0.9f)
        if (idx % 2 == 0) {
            line(rx - 12f, ry + len + 10f, rx - 18f, ry + len + 24f, p.ink, width = 1.35f, alpha = 0.52f, wobble = 0.7f)
        }
    }
}

// endregion

// region 3. Space & Thresholds Motifs (Aperire = to open)

private fun HandInkSceneBuilder.drawSpaceMotif(
    motif: CoverMotifKind,
    p: HumanistCoverPalette,
    a: MotifAnchor,
) {
    when (motif) {
        CoverMotifKind.SUNLIT_WINDOW -> drawSunlitWindow(p, a)
        CoverMotifKind.ARCHWAY_STEPS -> drawArchwaySteps(p, a)
        CoverMotifKind.ARCHED_BRIDGE -> drawArchedBridge(p, a)
        else -> Unit
    }
}

private fun HandInkSceneBuilder.drawSunlitWindow(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx - 4f
    val bottomY = a.baseY - 26f
    val ww = rng.range(74f, 86f)
    val wh = rng.range(102f, 116f)
    val x0 = cx - ww * 0.5f
    val x1 = cx + ww * 0.5f
    val topY = bottomY - wh
    val r = ww * 0.5f
    val arcY = topY + r
    val isArched = rng.nextBoolean(0.60f)
    val sunDir = if (a.isVertical) 1f else rng.sign()

    val beamDx = sunDir * rng.range(30f, 44f)
    val beamH = 44f
    val beamPath = handPolylinePath(
        listOf(
            Offset(x0 + 4f, bottomY),
            Offset(x1 - 4f, bottomY),
            Offset(x1 + beamDx, bottomY + beamH),
            Offset(x0 + beamDx + 6f, bottomY + beamH),
        ),
        rng,
        wobble = 1.7f,
        close = true,
    )
    fill(beamPath, p.wash, alpha = 0.90f)

    val winPath = if (isArched) {
        archOutlinePath(cx, bottomY, ww, wh)
    } else {
        handPolylinePath(
            listOf(Offset(x0, bottomY), Offset(x0, topY), Offset(x1, topY), Offset(x1, bottomY)),
            rng,
            wobble = 1.4f,
            close = true,
        )
    }
    fill(winPath, p.washSecondary, alpha = 0.85f, offsetX = -sunDir * 4.5f, offsetY = 4f)
    fill(handEllipsePath(cx - sunDir * ww * 0.16f, topY + wh * 0.34f, 12.5f, 12.5f, rng, 0.07f), p.wash)

    if (isArched) {
        line(x0, bottomY, x0, arcY, p.ink, width = 2.05f, wobble = 1.3f)
        line(x1, bottomY, x1, arcY, p.ink, width = 2.05f, wobble = 1.3f)
        val arcTop = Path().apply {
            arcTo(Rect(x0, topY, x1, topY + ww), 180f, 180f, forceMoveTo = true)
        }
        stroke(arcTop, p.ink, width = 2.05f)
    } else {
        stroke(winPath, p.ink, width = 2.05f)
    }

    line(x0 - 11f, bottomY, x1 + 11f, bottomY, p.ink, width = 2.25f, wobble = 1.5f)
    val barY = topY + wh * 0.56f
    line(x0, barY, x1, barY, p.ink, width = 1.55f, wobble = 1.1f)
    line(cx, topY + if (isArched) r * 0.18f else 0f, cx, bottomY, p.ink, width = 1.55f, wobble = 1.1f)
}

private fun HandInkSceneBuilder.drawArchwaySteps(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx
    val doorY = a.baseY - 26f
    val dw = rng.range(68f, 80f)
    val dh = rng.range(94f, 106f)
    val r = dw * 0.5f
    val x0 = cx - r
    val x1 = cx + r
    val topY = doorY - dh
    val arcY = topY + r

    val archPath = archOutlinePath(cx, doorY, dw, dh)
    fill(archPath, p.wash, alpha = 0.92f, offsetX = 5.5f, offsetY = 4.2f)

    // Slightly ajar inner door leaf
    val leafW = dw * 0.42f
    val leafPath = handPolylinePath(
        listOf(
            Offset(x0 + 2f, doorY),
            Offset(x0 + 2f, arcY + 2f),
            Offset(x0 + leafW, arcY + 10f),
            Offset(x0 + leafW, doorY - 6f),
        ),
        rng,
        wobble = 1.2f,
        close = true,
    )
    fill(leafPath, p.washSecondary, alpha = 0.90f)
    stroke(leafPath, p.ink, width = 1.8f)

    line(x0, doorY, x0, arcY, p.ink, width = 2.15f, wobble = 1.3f)
    line(x1, doorY, x1, arcY, p.ink, width = 2.15f, wobble = 1.3f)
    val arcTop = Path().apply {
        arcTo(Rect(x0, topY, x1, topY + dw), 180f, 180f, forceMoveTo = true)
    }
    stroke(arcTop, p.ink, width = 2.15f)

    for (s in 0..2) {
        val sy = doorY + s * 11.5f
        val pad = s * 10.5f
        line(x0 - 8f - pad, sy, x1 + 8f + pad, sy, p.ink, width = 1.95f - s * 0.15f, wobble = 1.3f)
    }
}

private fun HandInkSceneBuilder.drawArchedBridge(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx
    val waterY = a.baseY - 22f
    val span = 68f
    fill(handEllipsePath(cx + 18f, waterY - 56f, 22f, 22f, rng, 0.06f), p.wash, alpha = 0.90f)

    val bridgeBody = Path().apply {
        moveTo(cx - span, waterY)
        quadraticTo(cx, waterY - 46f, cx + span, waterY)
        lineTo(cx + span * 0.64f, waterY)
        quadraticTo(cx, waterY - 26f, cx - span * 0.64f, waterY)
        close()
    }
    risographShape(bridgeBody, p.washSecondary, p.ink, offsetX = 5f, offsetY = 4f, strokeWidth = 2.0f)

    // Hand-drawn handrail echoing the bridge curve
    val rail = Path().apply {
        moveTo(cx - span + 6f, waterY - 12f)
        quadraticTo(cx, waterY - 56f, cx + span - 6f, waterY - 12f)
    }
    stroke(rail, p.ink, width = 1.5f, alpha = 0.82f)

    // Mirror reflection arch & ripples below water
    val reflection = Path().apply {
        moveTo(cx - span * 0.60f, waterY + 6f)
        quadraticTo(cx, waterY + 30f, cx + span * 0.60f, waterY + 6f)
    }
    stroke(reflection, p.ink, width = 1.35f, alpha = 0.45f)
    for (i in 0..2) {
        val wy = waterY + 4f + i * 11f
        line(cx - 72f + i * 14f, wy, cx + 72f - i * 14f, wy, p.ink, width = 1.45f, alpha = 0.65f - i * 0.15f, wobble = 1.9f)
    }
}

// endregion

// region 4. Mind & Marginalia Motifs

private fun HandInkSceneBuilder.drawMindMotif(
    motif: CoverMotifKind,
    p: HumanistCoverPalette,
    a: MotifAnchor,
) {
    when (motif) {
        CoverMotifKind.HAND_SPARK -> drawHandSpark(p, a)
        CoverMotifKind.MARGINALIA_LOOP -> drawMarginaliaLoop(p, a)
        else -> Unit
    }
}

private fun HandInkSceneBuilder.drawHandSpark(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx
    val cy = a.cy
    fill(handEllipsePath(cx + 8f, cy + 6f, 43f, 39f, rng, 0.10f), p.wash, alpha = 0.92f)

    val rays = 7 + rng.nextInt(3)
    val tau = (PI * 2.0).toFloat()
    val baseA = rng.range(0f, tau / rays)
    for (i in 0 until rays) {
        val angle = baseA + (tau * i) / rays + rng.range(-0.14f, 0.14f)
        val r0 = rng.range(11f, 16f)
        val r1 = if (i % 2 == 0) rng.range(50f, 70f) else rng.range(33f, 48f)
        line(
            cx + cos(angle) * r0,
            cy + sin(angle) * r0,
            cx + cos(angle) * r1,
            cy + sin(angle) * r1,
            p.ink,
            width = rng.range(2.2f, 2.9f),
            wobble = 2.4f,
        )
    }
    stroke(handEllipsePath(cx, cy, 9.5f, 9f, rng, 0.08f, openGap = true), p.ink, width = 2.1f)
}

private fun HandInkSceneBuilder.drawMarginaliaLoop(p: HumanistCoverPalette, a: MotifAnchor) {
    val cx = a.cx
    val cy = a.cy
    fill(handEllipsePath(cx - 20f, cy + 15f, 54f, 40f, rng, 0.10f), p.washSecondary, alpha = 0.90f)
    fill(handEllipsePath(cx + 26f, cy - 12f, 40f, 34f, rng, 0.11f), p.wash, alpha = 0.92f)

    val flip = rng.sign()
    val loop = Path().apply {
        moveTo(cx - 64f * flip, cy + 32f)
        cubicTo(cx - 30f * flip, cy + 34f, cx - 18f * flip, cy - 42f, cx + 12f * flip, cy - 40f)
        cubicTo(cx + 38f * flip, cy - 38f, cx + 36f * flip, cy + 14f, cx + 2f * flip, cy + 18f)
        cubicTo(cx - 26f * flip, cy + 22f, cx - 20f * flip, cy - 18f, cx + 18f * flip, cy - 12f)
        cubicTo(cx + 46f * flip, cy - 8f, cx + 54f * flip, cy + 24f, cx + 68f * flip, cy + 20f)
    }
    stroke(loop, p.ink, width = 2.2f)
    dot(cx + 75f * flip, cy + 18f, 3.2f, p.ink)
}

// endregion

// region 5. Micro Editorial Accents

private fun HandInkSceneBuilder.drawLittleStar(cx: Float, cy: Float, radius: Float, p: HumanistCoverPalette) {
    for (deg in intArrayOf(0, 60, 120)) {
        val rad = (deg + rng.range(-8f, 8f)) * (PI.toFloat() / 180f)
        val dx = cos(rad) * radius
        val dy = sin(rad) * radius
        line(cx - dx, cy - dy, cx + dx, cy + dy, p.ink, width = 1.65f, wobble = 0.6f)
    }
}

private fun HandInkSceneBuilder.drawLittleBird(bx: Float, by: Float, scale: Float, p: HumanistCoverPalette) {
    if (bx > COVER_CANVAS_W - 22f || bx < 18f) return
    val bird = Path().apply {
        moveTo(bx - 7f * scale, by + 2f * scale)
        quadraticTo(bx - 3f * scale, by - 4f * scale, bx, by)
        quadraticTo(bx + 3f * scale, by - 4f * scale, bx + 7f * scale, by + 2f * scale)
    }
    stroke(bird, p.ink, width = 1.4f, alpha = 0.80f)
}

// endregion
