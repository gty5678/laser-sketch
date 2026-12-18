package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.boschlaser.shared.editor.SketchPreview
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.LineStyle
import com.example.boschlaser.shared.model.SketchLine

/**
 * Screen-pixel linework appearance. Dash lengths stay in screen pixels so patterns
 * remain visible and stable at every viewport zoom and drawing scale.
 */
data class LineworkDrawingStyle(
    val planColor: Color = Color(0xFF1C1F20),
    val ceilingColor: Color = Color(0xFF3F6B82),
    val planWidthPx: Float = 2f,
    val ceilingWidthPx: Float = 1.5f,
    val selectedWidthPx: Float = 4f,
    val dashOnPx: Float = 9f,
    val dashOffPx: Float = 6f,
    val dashDotOnPx: Float = 10f,
    val dashDotGapPx: Float = 4f,
    val dashDotLengthPx: Float = 2f,
) {
    init {
        require(listOf(planWidthPx, ceilingWidthPx, selectedWidthPx, dashOnPx, dashOffPx,
            dashDotOnPx, dashDotGapPx, dashDotLengthPx).all { it.isFinite() && it > 0f })
    }
}

/** Pure dash pattern used by previews, selection highlights and final rendering. */
fun lineworkDashPattern(style: LineworkDrawingStyle, lineStyle: LineStyle): FloatArray? = when (lineStyle) {
    LineStyle.SOLID -> null
    LineStyle.DASHED -> floatArrayOf(style.dashOnPx, style.dashOffPx)
    LineStyle.DASH_DOT -> floatArrayOf(style.dashDotOnPx, style.dashDotGapPx, style.dashDotLengthPx, style.dashDotGapPx)
}

fun lineworkPathEffect(style: LineworkDrawingStyle, lineStyle: LineStyle): PathEffect? =
    lineworkDashPattern(style, lineStyle)?.let { PathEffect.dashPathEffect(it, 0f) }

fun lineworkStrokeWidth(style: LineworkDrawingStyle, purpose: LinePurpose, selected: Boolean): Float = when {
    selected -> style.selectedWidthPx
    purpose == LinePurpose.CEILING_PROJECTION -> style.ceilingWidthPx
    else -> style.planWidthPx
}

fun lineworkColor(style: LineworkDrawingStyle, purpose: LinePurpose, selectedColor: Color?): Color =
    selectedColor ?: if (purpose == LinePurpose.CEILING_PROJECTION) style.ceilingColor else style.planColor

internal fun DrawScope.drawSketchLinework(line: SketchLine, viewport: Viewport, color: Color, widthPx: Float,
    style: LineworkDrawingStyle) {
    if (line.vertices.size < 2) return
    val path = Path()
    if (line.shape == LineShape.CIRCLE && line.closed && line.vertices.size >= 3) {
        val points = line.vertices.map { viewport.worldToScreen(it) }
        val bounds = Rect(points.minOf { it.x }.toFloat(), points.minOf { it.y }.toFloat(),
            points.maxOf { it.x }.toFloat(), points.maxOf { it.y }.toFloat())
        path.addOval(bounds)
    } else {
        val first = viewport.worldToScreen(line.vertices.first())
        path.moveTo(first.x.toFloat(), first.y.toFloat())
        line.vertices.drop(1).forEach {
            val point = viewport.worldToScreen(it)
            path.lineTo(point.x.toFloat(), point.y.toFloat())
        }
        if (line.closed) path.close()
    }
    drawPath(path, color, style = Stroke(widthPx, pathEffect = lineworkPathEffect(style, line.lineStyle)))
}

internal fun DrawScope.drawSketchLineControls(line: SketchLine, viewport: Viewport, selectedVertex: Int?,
    style: SketchSceneStyle, showEdgeControls: Boolean = false) {
    if (line.vertices.isEmpty()) return
    val outline = style.selectedControls.line
    line.controls.forEachIndexed { index, point ->
        val screen = viewport.worldToScreen(point)
        val center = Offset(screen.x.toFloat(), screen.y.toFloat())
        drawCircle(if (index == selectedVertex) outline else Color.White, 5f, center)
        drawCircle(outline, 5f, center, style = Stroke(2f))
    }
    if (showEdgeControls && line.shape == LineShape.POLYGON && line.closed) {
        val points = line.vertices.map { viewport.worldToScreen(it) }
        points.indices.forEach { i ->
            val midpoint = (points[i] + points[(i + 1) % points.size]) * .5
            val center = Offset(midpoint.x.toFloat(), midpoint.y.toFloat())
            drawCircle(Color.White, 6f, center)
            drawCircle(outline, 6f, center, style = Stroke(1f))
            drawLine(outline, center - Offset(3f, 0f), center + Offset(3f, 0f), 1f)
            drawLine(outline, center - Offset(0f, 3f), center + Offset(0f, 3f), 1f)
        }
    }
}

internal fun DrawScope.drawSketchLineworkPreview(preview: SketchPreview.Line, viewport: Viewport,
    style: SketchSceneStyle) {
    if (preview.vertices.isEmpty()) return
    val line = runCatching {
        SketchLine("preview", preview.vertices, preview.closed && preview.vertices.size >= 3,
            preview.purpose, preview.lineStyle, shape = preview.shape)
    }.getOrNull()
    val color = style.selectedControls.line
    val width = style.selectedControls.widthPx
    if (line != null) {
        drawSketchLinework(line, viewport, color, width, style.linework)
    } else {
        // One-point placement placeholder: show the pending control point only.
        drawSketchControlPoint(preview.vertices.first(), viewport, style.selectedControls.point)
        return
    }
    if (preview.shape != LineShape.CIRCLE) {
        preview.vertices.forEach { drawSketchControlPoint(it, viewport, style.selectedControls.point) }
    }
}
