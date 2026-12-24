package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SketchHistorySelectionTest {
    @Test fun unavailableUndoAndRedoDoNotClearSelection() {
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(2000.0, 0.0))
        val editor = SketchEditor(SketchDocument(walls = mapOf(wall.id to wall)))
        editor.select(Selection.Wall(wall.id))
        assertFalse(editor.undo())
        assertEquals(Selection.Wall(wall.id), editor.state.selection)
        assertFalse(editor.undoPlacement())
        assertEquals(Selection.Wall(wall.id), editor.state.selection)
        assertFalse(editor.redo())
        assertEquals(Selection.Wall(wall.id), editor.state.selection)
        // Actual history navigation still clears selection as before.
        assertTrue(editor.execute(com.example.boschlaser.shared.command.ChangeWallThicknessCommand(wall.id, 300.0)))
        assertTrue(editor.undo())
        assertEquals(null, editor.state.selection)
        assertFalse(editor.undo())
    }
}
