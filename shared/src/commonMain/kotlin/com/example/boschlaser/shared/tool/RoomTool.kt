package com.example.boschlaser.shared.tool

import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.geometry.Vec2

/** A tap labels a room or edits its existing label. A one-finger drag pans the sketch. */
internal class RoomTool(private val defaultName: ((Int) -> String)?) : SketchTool {
    private val gesture = TapOrPanGesture()

    override fun pointerDown(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        gesture.down(context.screenPoint)
        return ToolUpdate()
    }

    override fun pointerMove(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate =
        gesture.drag(context.screenPoint, context.dragThreshold)

    override fun pointerUp(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        if (!gesture.end(context.screenPoint, context.dragThreshold)) return ToolUpdate()
        val room = context.roomLabelId?.let(editor::roomForLabel) ?: editor.roomAt(point)
            ?: return ToolUpdate(failure = ToolFailure.ROOM_NOT_ENCLOSED)
        if (room.label != null || defaultName == null) return ToolUpdate(editRoom = room)
        val usedNames = editor.document.rooms.values.mapTo(mutableSetOf()) { it.name }
        val name = (1..usedNames.size + 1).asSequence().map(defaultName).first { it !in usedNames }
        return ToolUpdate(documentChanged = editor.saveRoom(room, name))
    }

    override fun cancel(editor: SketchEditor) {
        gesture.cancel()
    }
}
