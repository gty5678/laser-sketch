package com.example.boschlaser.ui

import com.example.boschlaser.shared.annotation.*
import kotlin.test.*

class AnnotationPropertyDraftTest {
    private val units = AnnotationPropertyUnits(listOf("mm", "cm", "m"), listOf("mm²", "cm²", "m²"))
    private fun binding(id: String = "text", session: Long = 1L) = AnnotationDraftBinding(id, session)

    @Test fun textDraftCommitsMultipleFieldChangesOnceAndUndoRestoresOriginal() {
        val original = TextAnnotation("text", PhotoPoint(.123456789123, .234567891234), "Original", -1, 0, true)
        val editor = AnnotationEditor(AnnotationDocument(mapOf(original.id to original)))
        var draft = newAnnotationDraft(original, binding(), units)
        draft = draft.withText("ABC").withTextSize(2).withWhiteBackground(false).withColor(-65536)
        assertEquals(original, editor.document.annotations[original.id])
        assertTrue(draft.hasChanges(units))
        assertEquals(AnnotationDraftApplyResult.APPLIED,
            applyAnnotationPropertyDraft(editor, draft, original.id, 1L, units))
        val updated = editor.document.annotations.getValue(original.id) as TextAnnotation
        assertEquals("ABC", updated.text)
        assertEquals(2, updated.sizePreset)
        assertFalse(updated.whiteBackground)
        assertEquals(-65536, updated.colorArgb)
        assertEquals(original.position, updated.position)
        assertTrue(editor.undo())
        assertEquals(original, editor.document.annotations[original.id])
        assertTrue(editor.redo())
        assertEquals(updated, editor.document.annotations[original.id])
    }

    @Test fun equalValueApplyDoesNotWriteHistoryAndRejectedBindingsLeaveDocument() {
        val original = DimensionAnnotation("dim", PhotoPoint(.1, .2), PhotoPoint(.8, .2), "1200 mm", -1, 1)
        val editor = AnnotationEditor(AnnotationDocument(mapOf(original.id to original)))
        val draft = newAnnotationDraft(original, binding("dim"), units)
        assertEquals(AnnotationDraftApplyResult.UNCHANGED,
            applyAnnotationPropertyDraft(editor, draft, "dim", 1L, units))
        assertFalse(editor.canUndo)
        assertEquals(AnnotationDraftApplyResult.REJECTED,
            applyAnnotationPropertyDraft(editor, draft, "other", 1L, units))
        assertEquals(AnnotationDraftApplyResult.REJECTED,
            applyAnnotationPropertyDraft(editor, draft, "dim", 2L, units))
        val changed = draft.withQuantity("2000")
        assertEquals(AnnotationDraftApplyResult.APPLIED,
            applyAnnotationPropertyDraft(editor, changed, "dim", 1L, units))
        assertEquals("2000 mm", (editor.document.annotations.getValue("dim") as DimensionAnnotation).label)
        // Reusing the stale draft whose original no longer matches must reject without writing.
        val stale = draft.withQuantity("3000")
        assertEquals(AnnotationDraftApplyResult.REJECTED,
            applyAnnotationPropertyDraft(editor, stale, "dim", 1L, units))
        assertEquals("2000 mm", (editor.document.annotations.getValue("dim") as DimensionAnnotation).label)
        assertTrue(editor.undo())
        assertEquals(original, editor.document.annotations["dim"])
        assertFalse(editor.canUndo)
    }

    @Test fun choosingCurrentUnitAgainIsNoOp() {
        val original = DimensionAnnotation("dim", PhotoPoint(.1, .2), PhotoPoint(.8, .2), "Legacy text", -1, 1)
        val draft = newAnnotationDraft(original, binding("dim"), units)
        assertSame(draft, draft.withUnit(0, false, units))
        assertNull(draft.withUnit(1, false, units))
        assertFalse(draft.hasChanges(units))
    }

    @Test fun oldEmptyAndNonNumericLabelsStayUntouchedOrCancelUntilEdited() {
        val empty = AreaAnnotation("area", listOf(PhotoPoint(.1, .1), PhotoPoint(.9, .1), PhotoPoint(.5, .8)), "", -1)
        val nonNumeric = DimensionAnnotation("dim", PhotoPoint(.1, .1), PhotoPoint(.9, .1), "Door A", -1, 1)
        val emptyDraft = newAnnotationDraft(empty, binding("area"), units)
        assertFalse(emptyDraft.hasChanges(units))
        assertEquals(empty, emptyDraft.materialize(units))
        // Empty labels stay empty through an allowed unit selection and never write history.
        val emptyConverted = assertNotNull(emptyDraft.withUnit(1, true, units))
        assertEquals(empty, emptyConverted.materialize(units))
        assertFalse(emptyConverted.hasChanges(units))
        val textDraft = newAnnotationDraft(nonNumeric, binding("dim"), units)
        assertFalse(textDraft.hasChanges(units))
        assertEquals(nonNumeric, textDraft.materialize(units))
        assertNull(textDraft.withUnit(1, false, units))
        assertEquals("Door A", (textDraft.materialize(units) as DimensionAnnotation).label)
    }

    @Test fun measurementDraftKeepsExactDoubleAndConvertsUnitsWithoutRoundingIntermediate() {
        val original = DimensionAnnotation("dim", PhotoPoint(.1, .2), PhotoPoint(.8, .2), "Old label", -1, 1)
        var draft = newAnnotationDraft(original, binding("dim"), units)
        draft = draft.withMeasurement(16777217.1, "16777217.1")
        assertEquals(16777217.1, draft.measurementValueMm)
        val inMetres = assertNotNull(draft.withUnit(2, false, units))
        assertEquals(16777217.1, inMetres.measurementValueMm)
        val label = (inMetres.materialize(units) as DimensionAnnotation).label
        assertEquals("16777.2171 m", label)
    }

    @Test fun quantityUnitConversionPreservesGeometryAndDoublePoints() {
        val original = DimensionAnnotation("dim", PhotoPoint(1.0 / 3.0, 2.0 / 7.0), PhotoPoint(.876543219876, .2), "125.75", -1, 1)
        val editor = AnnotationEditor(AnnotationDocument(mapOf(original.id to original)))
        var draft = newAnnotationDraft(original, binding("dim"), units)
        draft = assertNotNull(draft.withUnit(1, false, units))
        assertEquals("12.575 cm", (draft.materialize(units) as DimensionAnnotation).label)
        assertEquals(AnnotationDraftApplyResult.APPLIED,
            applyAnnotationPropertyDraft(editor, draft, original.id, 1L, units))
        val updated = editor.document.annotations.getValue(original.id) as DimensionAnnotation
        assertEquals(original.start, updated.start)
        assertEquals(original.end, updated.end)
        assertEquals("12.575 cm", updated.label)
    }
}
