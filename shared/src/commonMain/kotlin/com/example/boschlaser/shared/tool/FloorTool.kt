package com.example.boschlaser.shared.tool

import com.example.boschlaser.shared.command.AddFloorCommand
import com.example.boschlaser.shared.command.UpdateFloorCommand
import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Floor

/** A tap fills a wall-enclosed room's inner face; a one-finger drag pans the sketch. */
internal class FloorTool : SketchTool {
    private val gesture = TapOrPanGesture()

    override fun pointerDown(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        gesture.down(context.screenPoint)
        return ToolUpdate()
    }

    override fun pointerMove(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate =
        gesture.drag(context.screenPoint, context.dragThreshold)

    override fun pointerUp(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        if (!gesture.end(context.screenPoint, context.dragThreshold)) return ToolUpdate()
        val region = editor.roomRegionAt(point)
        editor.updateState(editor.state.copy(failedFloorTap = point.takeIf { region == null }))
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
        gesture.cancel()
    }
}
