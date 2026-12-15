package com.example.boschlaser.shared.tool

import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Vec2

/** A tap labels a room or edits its existing label. A one-finger drag pans the sketch. */
internal class RoomTool(private val defaultName: ((Int) -> String)?) : SketchTool {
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
        val room = context.roomLabelId?.let(editor::roomForLabel) ?: editor.roomAt(point)
            ?: return ToolUpdate(failure = ToolFailure.ROOM_NOT_ENCLOSED)
        if (room.label != null || defaultName == null) return ToolUpdate(editRoom = room)
        val usedNames = editor.document.rooms.values.mapTo(mutableSetOf()) { it.name }
        val name = (1..usedNames.size + 1).asSequence().map(defaultName).first { it !in usedNames }
        return ToolUpdate(documentChanged = editor.saveRoom(room, name))
    }

    override fun cancel(editor: SketchEditor) {
        down = null
        last = null
    }
}
