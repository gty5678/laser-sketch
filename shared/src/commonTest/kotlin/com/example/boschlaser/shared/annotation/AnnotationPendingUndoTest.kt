package com.example.boschlaser.shared.annotation

import kotlin.test.*

class AnnotationPendingUndoTest {
    private val existing = DimensionAnnotation("existing", PhotoPoint(.1, .1), PhotoPoint(.9, .1), "Old", -1)
    private val point = PhotoPoint(.5, .5)

    @Test fun rawUndoCannotTouchConfirmedHistoryWhileAreaDraftHasPoints() {
        val editor = AnnotationEditor()
        editor.execute(AddAnnotationCommand(existing))
        editor.setMode(AnnotationMode.AREA)
        editor.appendAreaPoint(point)
        assertFalse(editor.undo())
        assertEquals(existing, editor.document.annotations[existing.id])
        assertTrue(editor.canUndo)
        assertEquals(listOf(point), editor.state.creation.areaPoints)
        assertTrue(editor.undoPendingCreation())
        assertTrue(editor.state.creation.areaPoints.isEmpty())
        assertEquals(existing, editor.document.annotations[existing.id])
        // The confirmed history remains available once the draft is empty.
        assertTrue(editor.undo())
        assertTrue(editor.document.annotations.isEmpty())
    }

    @Test fun angleDraftUndoRemovesOnlyLastPointAndRedoIsRejectedDuringDraft() {
        val editor = AnnotationEditor(AnnotationDocument(mapOf(existing.id to existing)))
        editor.setMode(AnnotationMode.ANGLE)
        editor.placeAnglePoint(point, "unused", -1)
        editor.placeAnglePoint(PhotoPoint(.2, .2), "unused", -1)
        assertFalse(editor.redo())
        assertEquals(2, editor.state.creation.anglePoints.size)
        assertTrue(editor.undoPendingCreation())
        assertEquals(listOf(point), editor.state.creation.anglePoints)
        assertFalse(editor.undo())
        assertEquals(existing, editor.document.annotations[existing.id])
    }

    @Test fun undoPreservesValidSelectionAndClearsSelectionForDeletedEntity() {
        val editor = AnnotationEditor(AnnotationDocument(mapOf(existing.id to existing)))
        editor.setMode(AnnotationMode.MOVE, preserveSelection = true)
        editor.select(AnnotationSelectionTarget(existing.id))
        editor.execute(UpdateAnnotationCommand(existing.copy(label = "New")))
        assertTrue(editor.undo())
        assertEquals(AnnotationSelectionTarget(existing.id), editor.state.selection)
        editor.execute(DeleteAnnotationCommand(existing.id))
        assertTrue(editor.undo())
        // Undo of deletion restores the entity; a deleted entity is not left selected.
        assertTrue(existing.id in editor.document.annotations)
        editor.execute(DeleteAnnotationCommand(existing.id))
        assertNull(editor.state.selection)
        assertTrue(editor.undo())
    }
}
