package com.example.boschlaser.shared.tool

import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.editor.*
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.WallDimensionGeometry

internal class BoxSelectTool : SketchTool {
    override fun pointerDown(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        val box = editor.state.boxSelection ?: return ToolUpdate()
        editor.updateState(editor.state.copy(boxSelection = box.copy(
            startWorld = point, startScreen = context.screenPoint, window = null, candidates = emptySet(),
        )))
        return ToolUpdate()
    }

    override fun pointerMove(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        val box = editor.state.boxSelection ?: return ToolUpdate()
        val window = window(box, point, context) ?: return ToolUpdate()
        editor.updateState(editor.state.copy(boxSelection = box.copy(
            window = window, candidates = selectInWindow(editor.document, window, editor.annotationsVisible,
                includeCeiling = true),
        )))
        return ToolUpdate()
    }

    override fun pointerUp(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        val box = editor.state.boxSelection ?: return ToolUpdate()
        if (box.startWorld == null) return ToolUpdate()
        val window = window(box, point, context)
        val selected = if (window != null) {
            box.selected + selectInWindow(editor.document, window, editor.annotationsVisible,
                includeCeiling = true)
        } else {
            val target = tappedEntity(editor, point, context)
            when {
                target == null -> emptySet()
                target in box.selected -> box.selected - target
                else -> box.selected + target
            }
        }
        editor.updateBoxSelection(selected)
        return ToolUpdate()
    }

    override fun cancel(editor: SketchEditor) {
        val box = editor.state.boxSelection ?: return
        editor.updateState(editor.state.copy(boxSelection = BoxSelection(box.selected, box.dependent)))
    }

    private fun window(box: BoxSelection, point: Vec2, context: PointerContext): SelectionWindow? {
        val start = box.startWorld ?: return null
        val startScreen = box.startScreen ?: return null
        if (box.window == null && Geometry.distance(startScreen, context.screenPoint) <= context.dragThreshold) return null
        return SelectionWindow(start, point)
    }

    private fun tappedEntity(editor: SketchEditor, point: Vec2, context: PointerContext): Selection? {
        val document = editor.document
        val dimension = if (!editor.annotationsVisible) null else context.dimensionLabelId?.let { document.dimensions[it] }
            ?: WallDimensionGeometry.hit(document, point, context.wallTolerance)
        if (dimension != null) return Selection.Dimension(dimension.id)
        val hit = editor.hitTestEngine.hitTest(document, point, HitTestContext(
            context.endpointTolerance, context.openingTolerance, context.columnTolerance, context.wallTolerance,
            linePriority = LinePurpose.CEILING_PROJECTION,
        ), editor.roomPlan()).firstOrNull { editor.annotationsVisible || it !is HitResult.Note }
        return when (hit) {
            is HitResult.Wall -> Selection.Wall(hit.wallId)
            is HitResult.WallEndpoint -> Selection.Wall(hit.wallId)
            is HitResult.Column -> Selection.Column(hit.columnId)
            is HitResult.Opening -> Selection.Opening(hit.openingId)
            is HitResult.Decoration -> Selection.Decoration(hit.decorationId)
            is HitResult.Stair -> Selection.Stair(hit.stairId)
            is HitResult.Board -> Selection.Board(hit.boardId)
            is HitResult.Floor -> Selection.Floor(hit.floorId)
            is HitResult.Line -> Selection.Line(hit.lineId)
            is HitResult.Note -> null
            null -> null
        }
    }
}
