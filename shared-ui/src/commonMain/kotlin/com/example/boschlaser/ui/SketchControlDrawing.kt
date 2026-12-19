package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.WallGeometry
import com.example.boschlaser.shared.model.Wall

data class ControlDrawingStyle(val control: Color, val halo: Color)
data class WallControlDrawingStyle(val line: Color, val widthPx: Float,
    val pathEffect: PathEffect?, val point: ControlDrawingStyle)

/** Walls connected to the selected wall use the existing shared endpoint/attachment predicate. */
internal fun wallControlConnections(selected: Wall, walls: Collection<Wall>): List<Wall> {
    val selectedLine = WallGeometry.referenceLine(selected)
    return walls.filter { other ->
        if (other.id == selected.id) return@filter false
        val otherLine = WallGeometry.referenceLine(other)
        Geometry.distanceToSegment(other.start, selectedLine) < .1 ||
            Geometry.distanceToSegment(other.end, selectedLine) < .1 ||
            Geometry.distanceToSegment(selected.start, otherLine) < .1 ||
            Geometry.distanceToSegment(selected.end, otherLine) < .1
    }
}

data class SketchWallControlPlan(
    val selected: Wall? = null,
    val connected: List<Wall> = emptyList(),
)

/**
 * One visibility decision per frame: empty selection and wall drawing show no wall edit controls;
 * a selected wall shows itself solid and only its connected neighbours as weak dashed controls.
 */
fun sketchWallControlPlan(walls: Collection<Wall>, selection: Selection?, tool: ToolType,
    showSelection: Boolean): SketchWallControlPlan {
    if (!showSelection || tool != ToolType.SELECT) return SketchWallControlPlan()
    val selected = (selection as? Selection.Wall)?.let { target ->
        walls.firstOrNull { it.id == target.id }
    } ?: return SketchWallControlPlan()
    return SketchWallControlPlan(selected, wallControlConnections(selected, walls))
}

/** Coordinates are the semantic wall reference line, including non-central alignments. */
fun DrawScope.drawSketchWallControls(wall: Wall, viewport: Viewport, selected: Boolean, style: WallControlDrawingStyle,
    skipStart: Boolean = false, skipEnd: Boolean = false) {
    val start = viewport.worldToScreen(wall.start)
    val end = viewport.worldToScreen(wall.end)
    drawLine(style.line, start.screenOffset(), end.screenOffset(), strokeWidth = style.widthPx, pathEffect = style.pathEffect)
    if (selected) {
        if (!skipStart) drawCircle(style.line, 9f, start.screenOffset(), style = Stroke(style.widthPx))
        if (!skipEnd) drawCircle(style.line, 9f, end.screenOffset(), style = Stroke(style.widthPx))
    } else {
        if (!skipStart) drawSketchControlPoint(wall.start, viewport, style.point)
        if (!skipEnd) drawSketchControlPoint(wall.end, viewport, style.point)
    }
}

fun DrawScope.drawSketchControlPoint(point: Vec2, viewport: Viewport, style: ControlDrawingStyle) {
    val center = viewport.worldToScreen(point).screenOffset()
    drawCircle(style.halo, 8f, center)
    drawCircle(style.control, 5f, center)
}

fun DrawScope.drawSketchWallStart(point: Vec2, viewport: Viewport, style: ControlDrawingStyle,
    crossColor: Color, crossWidthPx: Float) {
    val center = viewport.worldToScreen(point).screenOffset()
    drawCircle(style.halo, 10f, center)
    drawCircle(style.control, 7f, center)
    drawLine(crossColor, center - Offset(14f, 0f), center + Offset(14f, 0f), crossWidthPx)
    drawLine(crossColor, center - Offset(0f, 14f), center + Offset(0f, 14f), crossWidthPx)
}

private fun Vec2.screenOffset() = Offset(x.toFloat(), y.toFloat())
