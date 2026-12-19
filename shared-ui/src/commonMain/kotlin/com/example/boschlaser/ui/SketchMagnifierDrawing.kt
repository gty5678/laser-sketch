package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Vec2

data class SketchMagnifier(val target: Vec2, val zoom: Double)
data class MagnifierDrawingStyle(val background: Color, val shadow: Color, val border: Color)
data class MagnifierDrawingLayout(val center: Vec2, val radius: Double, val shadowCenter: Vec2,
    val shadowRadius: Double, val viewport: Viewport)

/** Root-coordinate area and overlay obstacles the lens (including its shadow) must not overlap. */
data class MagnifierPlacementArea(val available: Rect, val obstacles: List<Rect> = emptyList())

private fun magnifierOuterBounds(centerX: Double, centerY: Double, density: Double): Rect {
    val radius = 76.0 * density
    val left = centerX + 2.0 * density - radius
    val top = centerY + 3.0 * density - radius
    return Rect(left.toFloat(), top.toFloat(), (left + radius * 2).toFloat(), (top + radius * 2).toFloat())
}

/**
 * Places the lens inside the actually unobstructed root area. The target always maps to the lens
 * center; when the window cannot contain the 144 dp lens and its shadow, returns null to hide it.
 */
fun magnifierDrawingLayout(viewport: Viewport, magnifier: SketchMagnifier, density: Double,
    placement: MagnifierPlacementArea? = null): MagnifierDrawingLayout? {
    require(density.isFinite() && density > 0.0)
    require(magnifier.zoom.isFinite() && magnifier.zoom > 0.0)
    val radius = 72.0 * density
    val area = placement ?: MagnifierPlacementArea(Rect(0f, 0f, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY))
    val leftExtent = 74.0 * density
    val topExtent = 73.0 * density
    val width = 152.0 * density
    val height = 152.0 * density
    val available = area.available
    if (available.width + 1e-3 < width || available.height + 1e-3 < height) return null
    val epsilon = 0.01
    val targetScreen = viewport.worldToScreen(magnifier.target)
    val targetOffset = if (targetScreen.x.isFinite() && targetScreen.y.isFinite()) {
        Offset(targetScreen.x.toFloat(), targetScreen.y.toFloat())
    } else null
    fun fits(left: Double, top: Double): Boolean {
        if (left < available.left - epsilon || top < available.top - epsilon ||
            left + width > available.right + epsilon || top + height > available.bottom + epsilon) return false
        val bounds = Rect(left.toFloat(), top.toFloat(), (left + width).toFloat(), (top + height).toFloat())
        if (targetOffset != null && bounds.contains(targetOffset)) return false
        return area.obstacles.none { it.width > 0f && it.height > 0f && bounds.overlaps(it) }
    }
    val preferredLeft = available.left + 16.0 * density
    val preferredTop = available.top + 12.0 * density
    var chosenLeft = Double.NaN
    var chosenTop = Double.NaN
    if (fits(preferredLeft, preferredTop)) {
        chosenLeft = preferredLeft
        chosenTop = preferredTop
    } else {
        val step = 8.0 * density
        var top = available.top.toDouble()
        val maxTop = available.bottom - height
        while (top <= maxTop + epsilon && chosenLeft.isNaN()) {
            var left = available.left.toDouble()
            val maxLeft = available.right - width
            while (left <= maxLeft + epsilon) {
                if (fits(left, top)) { chosenLeft = left; chosenTop = top; break }
                left += step
            }
            top += step
        }
    }
    if (chosenLeft.isNaN()) return null
    val center = Vec2(chosenLeft + leftExtent, chosenTop + topExtent)
    val scale = (viewport.scale * magnifier.zoom).coerceAtMost(1.8)
    return MagnifierDrawingLayout(center, radius, center + Vec2(2.0, 3.0) * density,
        radius + 4.0 * density, Viewport(scale, center - magnifier.target * scale))
}

/** Only the clipped scene uses the magnified viewport; screen controls and grid retain px sizes. */
fun DrawScope.drawSketchMagnifier(layout: MagnifierDrawingLayout, style: MagnifierDrawingStyle,
    drawScene: DrawScope.(Viewport) -> Unit) {
    val center = Offset(layout.center.x.toFloat(), layout.center.y.toFloat())
    val radius = layout.radius.toFloat()
    drawCircle(style.shadow, layout.shadowRadius.toFloat(), Offset(layout.shadowCenter.x.toFloat(), layout.shadowCenter.y.toFloat()))
    val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center - Offset(radius, radius),
        center + Offset(radius, radius))) }
    clipPath(clip) {
        drawRect(style.background)
        drawScene(layout.viewport)
    }
    drawCircle(style.border, radius, center, style = Stroke(3f * density))
}

/** Bounds used to record the drawn lens for layout checks and tests. */
internal fun MagnifierDrawingLayout.outerBounds(): Rect {
    val density = radius / 72.0
    val x = center.x - (shadowRadius - 2.0 * density) // shadow left edge
    val y = center.y - (shadowRadius - 3.0 * density)
    val size = shadowRadius * 2.0
    return Rect(x.toFloat(), y.toFloat(), (x + size).toFloat(), (y + size).toFloat())
}
