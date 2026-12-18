package com.example.boschlaser.shared.tool

import com.example.boschlaser.shared.command.AddLineCommand
import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.editor.SketchPreview
import com.example.boschlaser.shared.editor.SnapContext
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.LineStyle
import com.example.boschlaser.shared.model.SketchLine

/**
 * Tap-confirmed ceiling projection outline. Polygon taps add vertices freely and tap the
 * first point to close; rectangle and circle confirm their two defining points. The host's
 * Finish action commits the current open polygon polyline.
 */
internal class LineTool : SketchTool {
    private fun snap(editor: SketchEditor, point: Vec2, context: PointerContext) =
        editor.snapEngine.snapLinework(editor.document, point,
            SnapContext(context.snapTolerance, context.gridStep, endpoints = true, controlLines = true,
                midpoints = true, intersections = true))

    private fun previewVertices(editor: SketchEditor, point: Vec2): List<Vec2> {
        val shape = editor.placement.ceilingShape
        val points = editor.state.linePoints
        if (shape == LineShape.POLYGON || points.isEmpty()) return points + point
        val first = points.first()
        return when (shape) {
            LineShape.CIRCLE -> SketchLine.circle(first, Geometry.distance(first, point))
            LineShape.RECTANGLE -> listOf(first, Vec2(point.x, first.y), point, Vec2(first.x, point.y))
            LineShape.POLYGON -> points + point
        }
    }

    private fun preview(editor: SketchEditor, point: Vec2, context: PointerContext) {
        val result = snap(editor, point, context)
        val shape = editor.placement.ceilingShape
        val vertices = previewVertices(editor, result.point)
        val closed = shape != LineShape.POLYGON && editor.state.linePoints.isNotEmpty() && vertices.size >= 3
        editor.updateState(editor.state.copy(
            preview = SketchPreview.Line(vertices, closed = closed,
                purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.DASHED, shape = shape),
            linePending = result.point, snap = result, magnifierTarget = result.point,
        ))
    }

    override fun pointerDown(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        preview(editor, point, context)
        return ToolUpdate()
    }

    override fun pointerMove(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        preview(editor, point, context)
        return ToolUpdate()
    }

    override fun pointerUp(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        preview(editor, point, context)
        val accepted = editor.state.snap?.point ?: point
        val shape = editor.placement.ceilingShape
        val points = editor.state.linePoints
        if (shape == LineShape.POLYGON) {
            if (points.size >= 3 && Geometry.distance(points.first(), accepted) <= context.endpointTolerance) {
                if (!SketchLine.validSimplePolygon(points)) return ToolUpdate(failure = ToolFailure.INVALID_LINE)
                val line = SketchLine(editor.nextId(), points, closed = true,
                    purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.DASHED, shape = LineShape.POLYGON)
                val changed = editor.execute(AddLineCommand(line))
                cancel(editor)
                return ToolUpdate(changed)
            }
            if (points.isEmpty()) {
                editor.updateState(editor.state.copy(
                    linePoints = listOf(accepted), linePending = null,
                    preview = SketchPreview.Line(listOf(accepted), purpose = LinePurpose.CEILING_PROJECTION,
                        lineStyle = LineStyle.DASHED, shape = LineShape.POLYGON),
                    magnifierTarget = null, snap = null,
                ))
                return ToolUpdate()
            }
            if (Geometry.distance(points.last(), accepted) < 1.0 ||
                (points.size == 2 && Geometry.distance(points.first(), accepted) < 1.0)) {
                editor.updateState(editor.state.copy(linePending = null, magnifierTarget = null, snap = null))
                return ToolUpdate()
            }
            val updated = points + accepted
            editor.updateState(editor.state.copy(
                linePoints = updated, linePending = null,
                preview = SketchPreview.Line(updated, purpose = LinePurpose.CEILING_PROJECTION,
                    lineStyle = LineStyle.DASHED, shape = LineShape.POLYGON),
                magnifierTarget = null, snap = null,
            ))
            return ToolUpdate()
        }
        if (points.isEmpty()) {
            editor.updateState(editor.state.copy(
                linePoints = listOf(accepted), linePending = null,
                preview = SketchPreview.Line(listOf(accepted), purpose = LinePurpose.CEILING_PROJECTION,
                    lineStyle = LineStyle.DASHED, shape = shape),
                magnifierTarget = null, snap = null,
            ))
            return ToolUpdate()
        }
        val first = points.first()
        val vertices = if (shape == LineShape.CIRCLE) SketchLine.circle(first, Geometry.distance(first, accepted))
        else listOf(first, Vec2(accepted.x, first.y), accepted, Vec2(first.x, accepted.y))
        if (!SketchLine.valid(vertices, true)) return ToolUpdate(failure = ToolFailure.INVALID_LINE)
        val line = runCatching {
            SketchLine(editor.nextId(), vertices, closed = true,
                purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.DASHED, shape = shape)
        }.getOrNull() ?: return ToolUpdate(failure = ToolFailure.INVALID_LINE)
        val changed = editor.execute(AddLineCommand(line))
        cancel(editor)
        return ToolUpdate(changed)
    }

    override fun cancel(editor: SketchEditor) {
        editor.updateState(editor.state.copy(linePoints = emptyList(), linePending = null, preview = null,
            magnifierTarget = null, snap = null))
    }
}
