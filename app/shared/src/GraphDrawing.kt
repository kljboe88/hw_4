package org.example.demo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

class CartesianPoint(var x: Double, var y: Double) {
    constructor(sp: ScreenPoint, cc: CoordinateConverter) : this(sp.x.toDouble(), sp.y.toDouble()) {
        val cp = cc.toCartesianPoint(sp)
        x = cp.x
        y = cp.y
    }

    fun toScreenPoint(cc: CoordinateConverter): ScreenPoint = cc.toScreenPoint(this)

    fun dist(other: CartesianPoint): Double {
        return sqrt((x - other.x).pow(2) + (y - other.y).pow(2))
    }
}

class ScreenPoint(var x: Float, var y: Float) {
    constructor(offset: Offset) : this(offset.x, offset.y)

    constructor(cp: CartesianPoint, cc: CoordinateConverter) : this(0f, 0f) {
        val sp = cc.toScreenPoint(cp)
        x = sp.x
        y = sp.y
    }

    fun toCartesianPoint(cc: CoordinateConverter): CartesianPoint = cc.toCartesianPoint(this)

    fun toOffset(): Offset = Offset(x, y)

    fun dist(other: ScreenPoint): Double {
        return sqrt((x - other.x).toDouble().pow(2) + (y - other.y).toDouble().pow(2))
    }
}

class CoordinateConverter(
    xMin: Double,
    xMax: Double,
    yMin: Double,
    yMax: Double,
    width: Float = 0f,
    height: Float = 0f,
) {
    var xMin by mutableStateOf(xMin)
    var xMax by mutableStateOf(xMax)
    var yMin by mutableStateOf(yMin)
    var yMax by mutableStateOf(yMax)
    var width by mutableStateOf(width)
    var height by mutableStateOf(height)

    private val initialXMin = xMin
    private val initialXMax = xMax
    private val initialYMin = yMin
    private val initialYMax = yMax

    constructor(xMin: Double, xMax: Double, yMin: Double, yMax: Double, drawScope: DrawScope) :
        this(xMin, xMax, yMin, yMax, drawScope.size.width, drawScope.size.height)

    fun toScreenPoint(cp: CartesianPoint): ScreenPoint {
        val x = (cp.x - xMin) * width / (xMax - xMin)
        val y = (yMax - cp.y) * height / (yMax - yMin)
        return ScreenPoint(x.toFloat(), y.toFloat())
    }

    fun toCartesianPoint(sp: ScreenPoint): CartesianPoint {
        val x = sp.x * (xMax - xMin) / width + xMin
        val y = yMax - sp.y * (yMax - yMin) / height
        return CartesianPoint(x, y)
    }

    fun changeX() {
        if (width <= 0f || height <= 0f || xMax == xMin) return
        val pix = width / (xMax - xMin)
        val y = height / pix
        val yMean = (yMax + yMin) / 2
        yMin = yMean - y / 2
        yMax = yMean + y / 2
    }

    fun changeY() {
        if (width <= 0f || height <= 0f || yMax == yMin) return
        val pix = height / (yMax - yMin)
        val x = width / pix
        val xMean = (xMax + xMin) / 2
        xMin = xMean - x / 2
        xMax = xMean + x / 2
    }

    fun resetViewport() {
        xMin = initialXMin
        xMax = initialXMax
        yMin = initialYMin
        yMax = initialYMax
    }

    fun zoomAt(screenPosition: Offset, factor: Double) {
        if (width <= 0f || height <= 0f || xMax <= xMin || yMax <= yMin) return
        val oldWidth = xMax - xMin
        val oldHeight = yMax - yMin
        val newWidth = (oldWidth * factor).coerceIn(MIN_SPAN, MAX_SPAN)
        val newHeight = (oldHeight * factor).coerceIn(MIN_SPAN, MAX_SPAN)

        val anchor = toCartesianPoint(ScreenPoint(screenPosition.x, screenPosition.y))
        val relX = ((anchor.x - xMin) / oldWidth).coerceIn(0.0, 1.0)
        val relY = ((yMax - anchor.y) / oldHeight).coerceIn(0.0, 1.0)

        xMin = anchor.x - relX * newWidth
        xMax = xMin + newWidth
        yMax = anchor.y + relY * newHeight
        yMin = yMax - newHeight
    }

    fun zoomToSelection(start: Offset, end: Offset, zoomIn: Boolean) {
        if (width <= 0f || height <= 0f) return
        val left = minOf(start.x, end.x)
        val right = maxOf(start.x, end.x)
        val top = minOf(start.y, end.y)
        val bottom = maxOf(start.y, end.y)
        val rectWidth = right - left
        val rectHeight = bottom - top
        if (rectWidth < MIN_DRAG_PX || rectHeight < MIN_DRAG_PX) return

        if (zoomIn) {
            val p1 = toCartesianPoint(ScreenPoint(left, top))
            val p2 = toCartesianPoint(ScreenPoint(right, bottom))
            if (p2.x - p1.x < MIN_SPAN || p1.y - p2.y < MIN_SPAN) return
            xMin = p1.x
            xMax = p2.x
            yMax = p1.y
            yMin = p2.y
        } else {
            val factor = maxOf(width / rectWidth, height / rectHeight).toDouble()
            val center = toCartesianPoint(ScreenPoint((left + right) / 2f, (top + bottom) / 2f))
            val newWidth = ((xMax - xMin) * factor).coerceAtMost(MAX_SPAN)
            val newHeight = ((yMax - yMin) * factor).coerceAtMost(MAX_SPAN)
            xMin = center.x - newWidth / 2
            xMax = center.x + newWidth / 2
            yMin = center.y - newHeight / 2
            yMax = center.y + newHeight / 2
        }
    }

    companion object {
        const val MIN_SPAN = 1e-6
        const val MAX_SPAN = 1e5
        const val MIN_DRAG_PX = 8f
    }
}

enum class ApproximationMode {
    NONE,
    LEFT,
    CENTER,
    RIGHT,
    TRAPEZOID,
    DARBOUX_LOWER,
    DARBOUX_UPPER,
    DARBOUX_BOTH,
}

fun functionScreenPoint(p: Int, sizeInfo: CoordinateConverter): Offset {
    val spX = p.toFloat()
    val dpX = ScreenPoint(spX, 0f).toCartesianPoint(sizeInfo).x
    val dpY = f(dpX)
    val spY = CartesianPoint(dpX, dpY).toScreenPoint(sizeInfo).y
    return Offset(spX, spY)
}

fun drawAxis(drawScope: DrawScope, cc: CoordinateConverter) {
    val sp0 = CartesianPoint(0.0, 0.0).toScreenPoint(cc)
    drawScope.drawLine(
        color = Color.Black,
        start = Offset(0f, sp0.y),
        end = Offset(cc.width, sp0.y),
    )
    drawScope.drawLine(
        color = Color.Black,
        start = Offset(sp0.x, 0f),
        end = Offset(sp0.x, cc.height),
    )
}

fun drawFunction(drawScope: DrawScope, sizeInfo: CoordinateConverter) {
    val path = Path()
    var isFirst = true
    for (i in 0..sizeInfo.width.toInt()) {
        val p = functionScreenPoint(i, sizeInfo)
        if (isFirst) {
            path.moveTo(p.x, p.y)
            isFirst = false
        } else {
            path.lineTo(p.x, p.y)
        }
    }
    drawScope.drawPath(path, Color.Blue, style = Stroke(width = 2f))
}

fun drawValueRectangle(
    drawScope: DrawScope,
    cc: CoordinateConverter,
    x0: Double,
    x1: Double,
    yValue: Double,
    color: Color,
) {
    val left = cc.toScreenPoint(CartesianPoint(x0, 0.0)).x
    val right = cc.toScreenPoint(CartesianPoint(x1, 0.0)).x
    val zeroY = cc.toScreenPoint(CartesianPoint(0.0, 0.0)).y
    val valueY = cc.toScreenPoint(CartesianPoint(0.0, yValue)).y

    drawScope.drawRect(
        color = color,
        topLeft = Offset(minOf(left, right), minOf(zeroY, valueY)),
        size = Size(abs(right - left), abs(valueY - zeroY)),
        style = Stroke(width = 2f),
    )
}

fun drawApproximation(
    drawScope: DrawScope,
    cc: CoordinateConverter,
    partitions: Int,
    mode: ApproximationMode,
) {
    if (mode == ApproximationMode.NONE) return
    val n = partitions.coerceAtLeast(1)
    val dx = (cc.xMax - cc.xMin) / n
    val color = Color.Magenta

    for (i in 0 until n) {
        val x0 = cc.xMin + i * dx
        val x1 = x0 + dx
        when (mode) {
            ApproximationMode.LEFT -> drawValueRectangle(drawScope, cc, x0, x1, f(x0), color)
            ApproximationMode.RIGHT -> drawValueRectangle(drawScope, cc, x0, x1, f(x1), color)
            ApproximationMode.CENTER -> drawValueRectangle(drawScope, cc, x0, x1, f((x0 + x1) / 2), color)
            ApproximationMode.TRAPEZOID -> {
                val p0 = CartesianPoint(x0, 0.0).toScreenPoint(cc)
                val p1 = CartesianPoint(x0, f(x0)).toScreenPoint(cc)
                val p2 = CartesianPoint(x1, f(x1)).toScreenPoint(cc)
                val p3 = CartesianPoint(x1, 0.0).toScreenPoint(cc)
                val path = Path().apply {
                    moveTo(p0.x, p0.y)
                    lineTo(p1.x, p1.y)
                    lineTo(p2.x, p2.y)
                    lineTo(p3.x, p3.y)
                    close()
                }
                drawScope.drawPath(path, color, style = Stroke(width = 2f))
            }
            else -> Unit
        }
    }
}

fun drawDarboux(
    drawScope: DrawScope,
    cc: CoordinateConverter,
    result: DarbouxResult,
    drawLower: Boolean,
    drawUpper: Boolean,
) {
    val lowerColor = Color(0xFF2E7D32)
    val upperColor = Color(0xFFC62828)
    val n = result.lowerHeights.size

    for (i in 0 until n) {
        val x0 = result.xMin + i * result.dx
        val x1 = x0 + result.dx
        if (drawLower) {
            drawValueRectangle(drawScope, cc, x0, x1, result.lowerHeights[i], lowerColor)
        }
        if (drawUpper) {
            drawValueRectangle(drawScope, cc, x0, x1, result.upperHeights[i], upperColor)
        }
    }
}
