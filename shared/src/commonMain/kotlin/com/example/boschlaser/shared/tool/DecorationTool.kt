package com.example.boschlaser.shared.tool

import com.example.boschlaser.shared.command.AddDecorationCommand
import com.example.boschlaser.shared.editor.*
import com.example.boschlaser.shared.geometry.Vec2

class DecorationTool : SketchTool {
    override fun pointerDown(editor: SketchEditor, point: Vec2, context: PointerContext) = pointerMove(editor,point,context)
    override fun pointerMove(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        val center = context.gridStep?.let { editor.snapEngine.grid(point,it) } ?: point
        editor.updateState(editor.state.copy(preview = SketchPreview.Decoration(editor.placement.decoration.copy(center = center)),
            magnifierTarget = center))
        return ToolUpdate()
    }
    override fun pointerUp(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        pointerMove(editor,point,context)
        val item = (editor.state.preview as SketchPreview.Decoration).decoration.copy(id = editor.nextId())
        val changed = editor.execute(AddDecorationCommand(item))
        cancel(editor)
        if (changed) editor.select(Selection.Decoration(item.id))
        return ToolUpdate(changed)
    }
    override fun cancel(editor: SketchEditor) {
        editor.updateState(editor.state.copy(preview = null, magnifierTarget = null, snap = null))
    }
}
