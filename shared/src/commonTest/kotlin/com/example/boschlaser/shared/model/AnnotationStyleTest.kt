package com.example.boschlaser.shared.model

import com.example.boschlaser.shared.command.UpdateDrawingSettingsCommand
import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.geometry.Vec2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnnotationStyleTest {
    @Test fun defaultStyleMatchesPaperMillimetreTableAndDefaultScale() {
        val document = SketchDocument()
        assertEquals(50.0, document.drawingScale)
        assertEquals(AnnotationStyle(), document.annotationStyle)
        assertEquals(125.0, document.paperToModelMm(2.5))
        assertEquals(150.0, document.paperToModelMm(3.0))
        assertEquals(175.0, document.paperToModelMm(3.5))
        assertEquals(125.0, document.paperToModelMm(2.5))
        assertEquals(75.0, document.paperToModelMm(1.5))
        assertEquals(40.0, document.paperToModelMm(0.8))
    }

    @Test fun paperConversionUsesDrawingScaleThenViewportWithoutDeviceDensity() {
        val at50 = SketchDocument()
        val at100 = at50.copy(drawingScale = 100.0)
        assertEquals(125.0, at50.paperToModelMm(2.5))
        assertEquals(250.0, at100.paperToModelMm(2.5))
        assertEquals(12.5, at50.paperToScreenPx(2.5, 0.1))
        assertEquals(25.0, at100.paperToScreenPx(2.5, 0.1))
        assertEquals(25.0, at50.paperToScreenPx(2.5, 0.2))
        assertEquals(50.0, at100.paperToScreenPx(2.5, 0.2))
    }

    @Test fun noteHeightOverrideTakesPrecedenceAsPaperMillimetres() {
        val style = AnnotationStyle(noteTextHeightMm = 3.0)
        val defaultNote = Note("a", "Default", Vec2(0.0, 0.0))
        val customNote = Note("b", "Custom", Vec2(0.0, 0.0), heightMm = 4.5)
        assertEquals(3.0, defaultNote.paperHeightMm(style))
        assertEquals(4.5, customNote.paperHeightMm(style))
        val document = SketchDocument(notes = mapOf(defaultNote.id to defaultNote, customNote.id to customNote),
            annotationStyle = style, drawingScale = 100.0)
        assertEquals(300.0, document.paperToModelMm(document.notePaperHeightMm(defaultNote)))
        assertEquals(450.0, document.paperToModelMm(document.notePaperHeightMm(customNote)))
    }

    @Test fun illegalScaleAndPaperSizesAreRejected() {
        listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach {
            assertFalse(AnnotationStyle.validDrawingScale(it))
            assertFailsWith<IllegalArgumentException> { SketchDocument(drawingScale = it) }
            assertNull(UpdateDrawingSettingsCommand(it, AnnotationStyle()).apply(SketchDocument()))
        }
        listOf(0.0, -2.5, Double.NaN, Double.POSITIVE_INFINITY).forEach {
            assertFailsWith<IllegalArgumentException> { AnnotationStyle(dimensionTextHeightMm = it) }
            assertFailsWith<IllegalArgumentException> { Note("id", "Text", Vec2(0.0, 0.0), heightMm = it) }
        }
    }

    @Test fun drawingSettingsChangeIsUndoableAndLeavesGeometryUntouched() {
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(0.0, 2000.0), 200.0)
        val other = Wall("other", Vec2(3000.0, 0.0), Vec2(3000.0, 2000.0), 200.0)
        val dimension = WallDimension("dimension", WallFaceReference(wall.id, WallFaceSide.RIGHT),
            WallFaceReference(other.id, WallFaceSide.LEFT), Vec2(1500.0, 1000.0))
        val note = Note("note", "Label", Vec2(1000.0, 1000.0), Vec2(1500.0, 1500.0))
        val editor = SketchEditor(SketchDocument(walls = mapOf(wall.id to wall, other.id to other),
            dimensions = mapOf(dimension.id to dimension), notes = mapOf(note.id to note)))
        val style = AnnotationStyle(dimensionTextHeightMm = 4.0, noteTextHeightMm = 5.0)
        assertTrue(editor.execute(UpdateDrawingSettingsCommand(100.0, style)))
        assertEquals(100.0, editor.document.drawingScale)
        assertEquals(style, editor.document.annotationStyle)
        assertEquals(mapOf(wall.id to wall, other.id to other), editor.document.walls)
        assertEquals(mapOf(dimension.id to dimension), editor.document.dimensions)
        assertEquals(mapOf(note.id to note), editor.document.notes)
        assertTrue(editor.undo())
        assertEquals(50.0, editor.document.drawingScale)
        assertEquals(AnnotationStyle(), editor.document.annotationStyle)
        assertTrue(editor.redo())
        assertEquals(100.0, editor.document.drawingScale)
        assertEquals(style, editor.document.annotationStyle)
    }

    @Test fun noteHeightOverrideIsValidatedUndoableAndClearsBackToDefault() {
        val editor = SketchEditor()
        assertTrue(editor.addNote("Check", Vec2(0.0, 0.0)))
        val id = editor.document.notes.keys.single()
        assertFalse(editor.updateNoteHeight(id, 0.0))
        assertFalse(editor.updateNoteHeight(id, Double.NaN))
        assertTrue(editor.updateNoteHeight(id, 4.5))
        assertEquals(4.5, editor.document.notes.getValue(id).heightMm)
        assertTrue(editor.undo())
        assertNull(editor.document.notes.getValue(id).heightMm)
        assertTrue(editor.redo())
        assertEquals(4.5, editor.document.notes.getValue(id).heightMm)
        assertTrue(editor.updateNoteHeight(id, null))
        assertNull(editor.document.notes.getValue(id).heightMm)
    }
}
