package com.example.boschlaser

import com.example.boschlaser.shared.annotation.AnnotationDocument
import com.example.boschlaser.shared.annotation.DimensionAnnotation
import com.example.boschlaser.shared.annotation.PhotoPoint
import com.example.boschlaser.shared.annotation.TextAnnotation
import com.example.boschlaser.shared.annotation.UpdateAnnotationCommand
import com.example.boschlaser.shared.annotation.AnnotationEditor
import com.example.boschlaser.shared.measurement.AcquiredMeasurement
import com.example.boschlaser.shared.measurement.MeasurementAcquisitionOutcome
import com.example.boschlaser.ui.AnnotationDraftApplyResult
import com.example.boschlaser.ui.AnnotationMeasurementKey
import com.example.boschlaser.ui.AnnotationRecentMeasurement
import com.example.boschlaser.ui.AnnotationUndoAction
import com.example.boschlaser.ui.DimensionWaitError
import org.junit.Assert.*
import org.junit.Test

class AnnotationPageStateTest {
    private fun state() = AnnotationPageState(listOf("mm", "cm", "m"), listOf("mm²", "cm²", "m²"))
    private val dimension = DimensionAnnotation("dim", PhotoPoint(.1, .2), PhotoPoint(.8, .2), "1200 mm", -1, 1)
    private val text = TextAnnotation("text", PhotoPoint(.4, .4), "Original", -1, 1, true)

    @Test fun propertyDraftEditsStayTransientUntilApplyAndCancelDiscards() {
        val state = state()
        state.openProperties(text)
        assertTrue(state.propertiesOpen)
        state.updateDraft(state.propertyDraft!!.withText("ABC"))
        assertEquals("Original", state.propertyDraft!!.original.let { (it as TextAnnotation).text })
        state.closeProperties()
        assertFalse(state.propertiesOpen)
        assertNull(state.propertyDraft)

        state.openProperties(text)
        state.updateDraft(state.propertyDraft!!.withText("Changed"))
        val editor = AnnotationEditor(AnnotationDocument(mapOf(text.id to text)))
        val applied = state.applyDraft(editor.document, text.id) { draft, session ->
            com.example.boschlaser.ui.applyAnnotationPropertyDraft(editor, draft, editor.state.selection?.annotationId ?: text.id,
                session, state.units)
        }
        assertEquals(AnnotationDraftApplyResult.APPLIED, applied)
        assertEquals("Changed", (editor.document.annotations.getValue(text.id) as TextAnnotation).text)
        assertFalse(state.propertiesOpen)
    }

    @Test fun staleOrMismatchedDraftBindingIsRejectedWithoutWriting() {
        val state = state()
        val editor = AnnotationEditor(AnnotationDocument(mapOf(dimension.id to dimension)))
        state.openProperties(dimension)
        state.updateDraft(state.propertyDraft!!.withQuantity("2000"))
        val result = state.applyDraft(editor.document, "other") { draft, session ->
            com.example.boschlaser.ui.applyAnnotationPropertyDraft(editor, draft, "other", session, state.units)
        }
        assertEquals(AnnotationDraftApplyResult.REJECTED, result)
        assertEquals(dimension, editor.document.annotations.getValue(dimension.id))
        assertFalse(editor.canUndo)
        assertTrue(state.propertiesOpen)
    }

    @Test fun draftEqualityAndUnitChangesDoNotTouchDocumentUntilApply() {
        val state = state()
        val editor = AnnotationEditor(AnnotationDocument(mapOf(dimension.id to dimension)))
        editor.setMode(com.example.boschlaser.shared.annotation.AnnotationMode.MOVE, preserveSelection = true)
        editor.select(com.example.boschlaser.shared.annotation.AnnotationSelectionTarget(dimension.id))
        state.openProperties(dimension)
        state.updateDraft(state.propertyDraft!!.withQuantity("125.75"))
        val converted = state.propertyDraft!!.withUnit(1, false, state.units)
        assertNotNull(converted)
        state.updateDraft(converted!!)
        assertEquals(dimension, editor.document.annotations.getValue(dimension.id))
        val applied = state.applyDraft(editor.document, dimension.id) { draft, session ->
            com.example.boschlaser.ui.applyAnnotationPropertyDraft(editor, draft, dimension.id, session, state.units)
        }
        assertEquals(AnnotationDraftApplyResult.APPLIED, applied)
        assertEquals("12.575 cm", (editor.document.annotations.getValue(dimension.id) as DimensionAnnotation).label)
        assertTrue(editor.undo())
        assertEquals(dimension, editor.document.annotations.getValue(dimension.id))
    }

    @Test fun measurementWaitFillsDraftOnlyOnceAndNeverTheDocument() {
        val state = state()
        state.openProperties(dimension)
        val key = AnnotationMeasurementKey("p", "a", dimension.id, 1L, 3L, 5L)
        state.startMeasurementWait(key, listOf("old"))
        assertTrue(state.waitingForMeasurement)
        state.onMeasurementOutcome(MeasurementAcquisitionOutcome.Saved(
            AcquiredMeasurement(6L, 3L, "new", 16777217.1)), 0L)
        assertFalse(state.waitingForMeasurement)
        assertTrue(state.fillDraftWithMeasurement(16777217.1, "16777217.1"))
        assertEquals(16777217.1, state.propertyDraft!!.measurementValueMm)
        assertNull(state.measurementError)
        // A second outcome after the wait ended is ignored.
        state.onMeasurementOutcome(MeasurementAcquisitionOutcome.Saved(
            AcquiredMeasurement(7L, 3L, "new2", 1.0)), 0L)
        assertEquals(16777217.1, state.propertyDraft!!.measurementValueMm)
        assertNull(state.documentOf(dimension))
    }

    @Test fun cancellationAndErrorsLeaveDraftWithoutStaleOutcome() {
        val state = state()
        state.openProperties(dimension)
        val key = AnnotationMeasurementKey("p", "a", dimension.id, 1L, 3L, 5L)
        state.startMeasurementWait(key, emptyList())
        state.cancelMeasurementWait()
        assertFalse(state.waitingForMeasurement)
        val update = state.onMeasurementOutcome(MeasurementAcquisitionOutcome.Saved(
            AcquiredMeasurement(6L, 3L, "late", 50.0)), 0L)
        assertNull(update.receivedValueMm)
        state.startMeasurementWait(key, emptyList())
        val invalid = state.onMeasurementOutcome(MeasurementAcquisitionOutcome.Saved(
            AcquiredMeasurement(6L, 3L, "bad", Double.NaN)), 0L)
        assertEquals(DimensionWaitError.INVALID_VALUE, invalid.error)
        assertTrue(state.waitingForMeasurement)
    }

    @Test fun recentValuesKeepStableIdsAndOnlyThree() {
        val state = state()
        state.updateRecentMeasurements(listOf(
            AnnotationRecentMeasurement("b", "202 mm", 202.0),
            AnnotationRecentMeasurement("a", "101 mm", 101.0),
            AnnotationRecentMeasurement("c", "303 mm", 303.0),
            AnnotationRecentMeasurement("d", "404 mm", 404.0),
        ))
        assertEquals(listOf("b", "a", "c"), state.recentMeasurements.map { it.id })
    }
}

private fun AnnotationPageState.documentOf(annotation: com.example.boschlaser.shared.annotation.Annotation): AnnotationDocument? = null
