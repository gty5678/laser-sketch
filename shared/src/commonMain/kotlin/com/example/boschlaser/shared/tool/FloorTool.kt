package com.example.boschlaser.shared.tool

import com.example.boschlaser.shared.command.AddFloorCommand
import com.example.boschlaser.shared.command.UpdateFloorCommand
import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Floor

/** A tap fills a wall-enclosed room's inner face; a one-finger drag pans the sketch. */
internal class FloorTool : SketchTool {
    private var down: Vec2? = null
    private var last: Vec2? = null

    override fun pointerDown(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        down = context.screenPoint
        last = null
        return ToolUpdate()
    }

    override fun pointerMove(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        val start = down ?: return ToolUpdate()
        val screen = context.screenPoint
        if (last == null && Geometry.distance(start, screen) <= context.dragThreshold) return ToolUpdate()
        val delta = screen - (last ?: start)
        last = screen
        return ToolUpdate(panBy = delta)
    }

    override fun pointerUp(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        val start = down
        val tapped = start != null && last == null && Geometry.distance(start, context.screenPoint) <= context.dragThreshold
        cancel(editor)
        if (!tapped) return ToolUpdate()
        val region = editor.roomRegionAt(point)
        editor.updateState(editor.state.copy(openFloorAnchors = if (region == null) listOf(point) else emptyList()))
        if (region == null) return ToolUpdate(failure = ToolFailure.FLOOR_NOT_ENCLOSED)
        val fill = editor.placement.floorFill
        val existing = editor.floorForRegion(region)
        if (existing != null) {
            if (existing.fill == fill) return ToolUpdate()
            return ToolUpdate(documentChanged = editor.execute(UpdateFloorCommand(existing.copy(fill = fill))))
        }
        val id = editor.nextId()
        if (id in editor.document.floors) return ToolUpdate()
        return ToolUpdate(documentChanged = editor.execute(AddFloorCommand(Floor(id, point, fill))))
    }

    override fun cancel(editor: SketchEditor) {
        down = null
        last = null
    }
}
