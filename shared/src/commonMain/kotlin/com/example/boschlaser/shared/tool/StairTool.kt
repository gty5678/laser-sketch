package com.example.boschlaser.shared.tool

import com.example.boschlaser.shared.command.AddStairCommand
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.editor.SketchPreview
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Stair

class StairTool : SketchTool {
    private var pressedEntrance: Vec2? = null
    private var pressedScreenPoint: Vec2? = null

    override fun pointerDown(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        if (editor.state.stairAnchor == null) {
            pressedEntrance = snapped(editor, point, context)
            pressedScreenPoint = context.screenPoint
        }
        return pointerMove(editor, point, context)
    }

    override fun pointerMove(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        val accepted = snapped(editor, point, context)
        val anchor = activeAnchor(editor, context)
        val preset = editor.placement.stair
        val stair = if (anchor == null) preset.copy(origin = pressedEntrance ?: accepted) else {
            preset.copy(origin = anchor).movedEndpoint(false, accepted)
                ?: (editor.state.preview as? SketchPreview.Stair)?.stair
                ?: preset.copy(origin = anchor)
        }
        editor.updateState(editor.state.copy(preview = SketchPreview.Stair(stair),
            magnifierTarget = if (anchor == null) stair.origin else stair.end))
        return ToolUpdate()
    }

    override fun pointerUp(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        val accepted = snapped(editor, point, context)
        val anchor = activeAnchor(editor, context)
        val entrance = pressedEntrance ?: accepted
        pressedEntrance = null
        pressedScreenPoint = null
        val preset = editor.placement.stair
        if (anchor == null) {
            editor.updateState(editor.state.copy(stairAnchor = entrance,
                preview = SketchPreview.Stair(preset.copy(origin = entrance)), magnifierTarget = null))
            return ToolUpdate()
        }
        val stair = preset.copy(origin = anchor).movedEndpoint(false, accepted)
        if (stair == null) {
            editor.updateState(editor.state.copy(stairAnchor = anchor, magnifierTarget = null))
            return ToolUpdate()
        }
        val result = stair.copy(id = editor.nextId())
        val changed = editor.execute(AddStairCommand(result))
        cancel(editor)
        if (changed) editor.select(Selection.Stair(result.id))
        return ToolUpdate(changed)
    }

    internal fun refreshPreview(editor: SketchEditor, previous: Stair, preset: Stair) {
        val preview = (editor.state.preview as? SketchPreview.Stair)?.stair ?: return
        editor.updateState(editor.state.copy(preview = SketchPreview.Stair(
            preset.copy(origin = preview.origin,
                length = if (previous.length == preset.length) preview.length else preset.length,
                rotation = if (previous.rotation == preset.rotation) preview.rotation else preset.rotation))))
    }

    override fun cancel(editor: SketchEditor) {
        pressedEntrance = null
        pressedScreenPoint = null
        editor.updateState(editor.state.copy(stairAnchor = null, preview = null, magnifierTarget = null, snap = null))
    }

    private fun activeAnchor(editor: SketchEditor, context: PointerContext): Vec2? =
        editor.state.stairAnchor ?: pressedEntrance?.takeIf {
            val down = pressedScreenPoint ?: return@takeIf false
            Geometry.distance(down, context.screenPoint) > context.dragThreshold
        }

    private fun snapped(editor: SketchEditor, point: Vec2, context: PointerContext): Vec2 =
        context.gridStep?.let { editor.snapEngine.grid(point, it) } ?: point
}
