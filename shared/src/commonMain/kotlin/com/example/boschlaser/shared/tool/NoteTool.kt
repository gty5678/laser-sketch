package com.example.boschlaser.shared.tool

import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.editor.SketchPreview
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Vec2

/** A tap places a text note; dragging from the anchor also records a leader arrow tip. */
internal class NoteTool : SketchTool {
    private var downWorld: Vec2? = null
    private var downScreen: Vec2? = null
    private var dragging = false

    override fun pointerDown(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        downWorld = point
        downScreen = context.screenPoint
        dragging = false
        editor.updateState(editor.state.copy(preview = SketchPreview.Note(point), magnifierTarget = point))
        return ToolUpdate()
    }

    override fun pointerMove(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        val anchor = downWorld ?: return ToolUpdate()
        val start = downScreen ?: context.screenPoint
        if (!dragging && Geometry.distance(start, context.screenPoint) > context.dragThreshold) dragging = true
        val leader = if (dragging) point else null
        editor.updateState(editor.state.copy(preview = SketchPreview.Note(anchor, leader), magnifierTarget = leader ?: anchor))
        return ToolUpdate()
    }

    override fun pointerUp(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        val anchor = downWorld ?: return ToolUpdate()
        pointerMove(editor, point, context)
        val leader = if (dragging) point else null
        cancel(editor)
        return ToolUpdate(editNote = NoteDraft(anchor, leader))
    }

    override fun cancel(editor: SketchEditor) {
        downWorld = null
        downScreen = null
        dragging = false
        editor.updateState(editor.state.copy(preview = null, magnifierTarget = null, snap = null))
    }
}
