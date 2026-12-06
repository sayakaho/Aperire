package com.dollchestra.aperire.ui.components.book.procedural

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

internal sealed interface HandInkCommand {
    data class Fill(
        val path: Path,
        val color: Color,
        val alpha: Float = 1f,
        val offsetX: Float = 0f,
        val offsetY: Float = 0f,
    ) : HandInkCommand

    data class StrokeCmd(
        val path: Path,
        val color: Color,
        val width: Float,
        val alpha: Float = 0.92f,
    ) : HandInkCommand

    data class Dot(
        val cx: Float,
        val cy: Float,
        val radius: Float,
        val color: Color,
        val alpha: Float = 1f,
    ) : HandInkCommand
}

internal class HandInkScene(
    val commands: List<HandInkCommand>,
    val clipAperture: Path? = null,
    val apertureOutline: HandInkCommand.StrokeCmd? = null,
    val apertureWash: HandInkCommand.Fill? = null,
) {
    fun draw(
        scope: DrawScope,
        scaleX: Float,
        scaleY: Float,
        motifScale: Float = 1f,
        offsetYCanvas: Float = 0f,
    ) {
        scope.withTransform({
            scale(scaleX, scaleY, pivot = Offset.Zero)
            if (offsetYCanvas != 0f) {
                translate(0f, offsetYCanvas)
            }
            if (motifScale != 1f) {
                scale(
                    scaleX = motifScale,
                    scaleY = motifScale,
                    pivot = Offset(COVER_CANVAS_W * 0.5f, COVER_CANVAS_H - 36f),
                )
            }
        }) {
            apertureWash?.let { drawCommand(it) }
            if (clipAperture != null) {
                clipPath(clipAperture) {
                    for (cmd in commands) {
                        drawCommand(cmd)
                    }
                }
                apertureOutline?.let { drawCommand(it) }
            } else {
                for (cmd in commands) {
                    drawCommand(cmd)
                }
            }
        }
    }

    private fun DrawScope.drawCommand(cmd: HandInkCommand) {
        when (cmd) {
            is HandInkCommand.Fill -> {
                if (cmd.offsetX != 0f || cmd.offsetY != 0f) {
                    withTransform({ translate(cmd.offsetX, cmd.offsetY) }) {
                        drawPath(path = cmd.path, color = cmd.color, alpha = cmd.alpha)
                    }
                } else {
                    drawPath(path = cmd.path, color = cmd.color, alpha = cmd.alpha)
                }
            }
            is HandInkCommand.StrokeCmd -> {
                drawPath(
                    path = cmd.path,
                    color = cmd.color,
                    alpha = cmd.alpha,
                    style = Stroke(
                        width = cmd.width,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
            is HandInkCommand.Dot -> {
                drawCircle(
                    color = cmd.color,
                    radius = cmd.radius,
                    center = Offset(cmd.cx, cmd.cy),
                    alpha = cmd.alpha,
                )
            }
        }
    }
}

internal class HandInkSceneBuilder(val rng: CoverRng) {
    private val commands = ArrayList<HandInkCommand>(24)

    fun fill(
        path: Path,
        color: Color,
        alpha: Float = 1f,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
    ) {
        commands.add(HandInkCommand.Fill(path, color, alpha, offsetX, offsetY))
    }

    fun stroke(
        path: Path,
        color: Color,
        width: Float = 2.0f,
        alpha: Float = 0.92f,
    ) {
        commands.add(HandInkCommand.StrokeCmd(path, color, width, alpha))
    }

    fun dot(
        cx: Float,
        cy: Float,
        radius: Float,
        color: Color,
        alpha: Float = 1f,
    ) {
        commands.add(HandInkCommand.Dot(cx, cy, radius, color, alpha))
    }

    fun line(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        color: Color,
        width: Float = 2.0f,
        alpha: Float = 0.92f,
        wobble: Float = 1.6f,
    ) {
        stroke(handLinePath(x0, y0, x1, y1, rng, wobble), color, width, alpha)
    }

    fun risographShape(
        path: Path,
        fillColor: Color,
        inkColor: Color,
        offsetX: Float = 5.5f,
        offsetY: Float = 4.2f,
        fillAlpha: Float = 0.92f,
        strokeWidth: Float = 2.05f,
    ) {
        fill(path, fillColor, alpha = fillAlpha, offsetX = offsetX, offsetY = offsetY)
        stroke(path, inkColor, width = strokeWidth)
    }

    fun build(
        clipAperture: Path? = null,
        apertureOutline: HandInkCommand.StrokeCmd? = null,
        apertureWash: HandInkCommand.Fill? = null,
    ): HandInkScene = HandInkScene(
        commands = commands,
        clipAperture = clipAperture,
        apertureOutline = apertureOutline,
        apertureWash = apertureWash,
    )
}

internal fun handLinePath(
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    rng: CoverRng,
    wobble: Float = 1.6f,
): Path {
    val dx = x1 - x0
    val dy = y1 - y0
    val length = hypot(dx, dy)
    val path = Path().apply { moveTo(x0, y0) }
    if (length < 0.01f) return path

    val nx = -dy / length
    val ny = dx / length
    val factor = min(1.3f, length / 55f)
    val bow1 = rng.range(-wobble, wobble) * factor
    val bow2 = rng.range(-wobble * 0.7f, wobble * 0.7f) * factor
    path.cubicTo(
        x0 + dx * 0.33f + nx * bow1,
        y0 + dy * 0.33f + ny * bow1,
        x0 + dx * 0.67f + nx * bow2,
        y0 + dy * 0.67f + ny * bow2,
        x1,
        y1,
    )
    return path
}

internal fun handPolylinePath(
    points: List<Offset>,
    rng: CoverRng,
    wobble: Float = 1.5f,
    close: Boolean = false,
): Path {
    val path = Path()
    if (points.size < 2) return path

    val n = points.size
    val limit = if (close) n else n - 1
    path.moveTo(points[0].x, points[0].y)
    for (i in 0 until limit) {
        val p0 = points[i]
        val p1 = points[(i + 1) % n]
        val dx = p1.x - p0.x
        val dy = p1.y - p0.y
        val length = hypot(dx, dy)
        val nx = if (length > 0.01f) -dy / length else 0f
        val ny = if (length > 0.01f) dx / length else 0f
        val bow = rng.range(-wobble, wobble) * min(1.2f, length / 48f)
        path.quadraticTo(
            (p0.x + p1.x) * 0.5f + nx * bow,
            (p0.y + p1.y) * 0.5f + ny * bow,
            p1.x,
            p1.y,
        )
    }
    if (close) path.close()
    return path
}

internal fun handEllipsePath(
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    rng: CoverRng,
    wobble: Float = 0.055f,
    openGap: Boolean = false,
): Path {
    val segments = 16
    val p1 = rng.angle()
    val p2 = rng.angle()
    val startA = rng.angle()
    val tau = (PI * 2.0).toFloat()
    val span = tau * if (openGap) 0.955f else 1f
    val count = if (openGap) segments + 1 else segments
    val pts = ArrayList<Offset>(count)
    for (i in 0 until count) {
        val th = startA + span * (i.toFloat() / segments.toFloat())
        val mod = 1f + wobble * sin(2f * th + p1) + wobble * 0.65f * cos(3f * th + p2)
        pts.add(Offset(cx + cos(th) * rx * mod, cy + sin(th) * ry * mod))
    }

    val path = Path()
    if (openGap) {
        path.moveTo(pts[0].x, pts[0].y)
        for (i in 1 until pts.size - 1) {
            val midX = (pts[i].x + pts[i + 1].x) * 0.5f
            val midY = (pts[i].y + pts[i + 1].y) * 0.5f
            path.quadraticTo(pts[i].x, pts[i].y, midX, midY)
        }
        val last = pts.last()
        path.lineTo(last.x, last.y)
        return path
    }

    val prev = pts.last()
    path.moveTo((prev.x + pts[0].x) * 0.5f, (prev.y + pts[0].y) * 0.5f)
    for (i in 0 until segments) {
        val curr = pts[i]
        val next = pts[(i + 1) % segments]
        path.quadraticTo(curr.x, curr.y, (curr.x + next.x) * 0.5f, (curr.y + next.y) * 0.5f)
    }
    path.close()
    return path
}

internal fun archOutlinePath(
    cx: Float,
    bottomY: Float,
    width: Float,
    height: Float,
): Path {
    val radius = width * 0.5f
    val left = cx - radius
    val right = cx + radius
    val top = bottomY - height
    val arcCenterY = top + radius
    return Path().apply {
        moveTo(left, bottomY)
        lineTo(left, arcCenterY)
        arcTo(
            rect = Rect(left, top, right, top + width),
            startAngleDegrees = 180f,
            sweepAngleDegrees = 180f,
            forceMoveTo = false,
        )
        lineTo(right, bottomY)
        close()
    }
}

internal fun translatePath(source: Path, dx: Float, dy: Float): Path = Path().apply {
    addPath(source)
    transform(Matrix().apply { translate(dx, dy) })
}

internal object PaperGrainTexture {
    private const val TILE_SIZE = 96

    // Process-wide deterministic monochrome noise tile (~36 KB) shared by all procedural covers.
    val brush: ShaderBrush by lazy {
        val pixels = IntArray(TILE_SIZE * TILE_SIZE)
        val rng = CoverRng(0x41504552495245L)
        for (i in pixels.indices) {
            val v = rng.nextInt(256)
            val alpha = if (v > 140) ((v - 140) * 0.22f).toInt() else ((140 - v) * 0.16f).toInt()
            val gray = if (v > 140) 255 else 0
            pixels[i] = AndroidColor.argb(alpha.coerceIn(0, 30), gray, gray, gray)
        }
        val bitmap = Bitmap.createBitmap(pixels, TILE_SIZE, TILE_SIZE, Bitmap.Config.ARGB_8888)
        ShaderBrush(ImageShader(bitmap.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
}
