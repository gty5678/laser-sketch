package com.example.boschlaser.ui

import com.example.boschlaser.shared.measurement.AcquiredMeasurement
import com.example.boschlaser.shared.measurement.MeasurementAcquisitionOutcome
import kotlin.test.*

class AnnotationMeasurementWaitTest {
    private fun key(start: Long = 5L, session: Long = 2L, annotation: String = "dim",
        editorSession: Long = 7L) = annotationMeasurementKey("p", "a", annotation, editorSession, session, start)
    private fun saved(sequence: Long, session: Long = 2L, id: String, value: Double) =
        MeasurementAcquisitionOutcome.Saved(AcquiredMeasurement(sequence, session, id, value))

    @Test fun preWaitQueuedValueAndKnownDuplicateDoNotFillTheDraft() {
        var state = startAnnotationMeasurementWait(key(), listOf("old"))
        state = onAnnotationMeasurementOutcome(state, saved(5, id = "queued", value = 10.0)).state
        assertTrue(state.waiting)
        assertNull(state.received)
        state = onAnnotationMeasurementOutcome(state, saved(6, id = "old", value = 10.0)).state
        assertTrue(state.waiting)
        assertNull(state.received)
        val update = onAnnotationMeasurementOutcome(state, saved(7, id = "new", value = 10.0))
        assertEquals(10.0, update.receivedValueMm)
        assertEquals("new", update.receivedId)
        assertFalse(update.state.waiting)
        assertNull(update.state.key)
        // A later outcome can never fill again because the wait ended.
        val later = onAnnotationMeasurementOutcome(update.state, saved(8, id = "new2", value = 20.0))
        assertNull(later.receivedValueMm)
    }

    @Test fun staleConnectionSessionAndInvalidValueAreIgnoredOrReportedWithoutReceiving() {
        var state = startAnnotationMeasurementWait(key(session = 2L), emptyList())
        state = onAnnotationMeasurementOutcome(state, saved(6, session = 1L, id = "stale", value = 50.0)).state
        assertTrue(state.waiting)
        val invalid = onAnnotationMeasurementOutcome(state, saved(7, id = "invalid", value = Double.NaN))
        assertEquals(DimensionWaitError.INVALID_VALUE, invalid.error)
        assertNull(invalid.receivedValueMm)
        assertTrue(invalid.state.waiting)
        val valid = onAnnotationMeasurementOutcome(invalid.state, saved(8, id = "valid", value = 42.0))
        assertEquals(42.0, valid.receivedValueMm)
        assertFalse(valid.state.waiting)
    }

    @Test fun saveFailureKeepsWaitingWhileOverflowTerminatesWait() {
        val state = startAnnotationMeasurementWait(key(), emptyList(), overflowCount = 2L)
        val failed = onAnnotationMeasurementOutcome(state,
            MeasurementAcquisitionOutcome.SaveFailed(6L, 2L))
        assertEquals(DimensionWaitError.SAVE_FAILED, failed.error)
        assertTrue(failed.state.waiting)
        val overflow = onAnnotationMeasurementOverflow(state, 3L)
        assertEquals(DimensionWaitError.BUFFER_OVERFLOW, overflow.error)
        assertFalse(overflow.state.waiting)
        assertTrue(isAnnotationMeasurementKeyCurrent(key(), key()))
        assertFalse(isAnnotationMeasurementKeyCurrent(key(), key(editorSession = 8L)))
        assertFalse(isAnnotationMeasurementKeyCurrent(key(), key(annotation = "other")))
    }

    @Test fun outOfOrderOutcomesAreBufferedUntilContiguousAndCancellationClearsState() {
        var state = startAnnotationMeasurementWait(key(start = 10L), emptyList())
        state = onAnnotationMeasurementOutcome(state, saved(12, id = "c", value = 30.0)).state
        assertTrue(state.waiting)
        assertEquals(setOf(12L), state.pending.keys)
        state = onAnnotationMeasurementOutcome(state, saved(11, id = "b", value = 20.0)).state
        assertEquals(20.0, state.received?.valueMm)
        assertEquals("b", state.received?.id)
        assertFalse(state.waiting)
        val cancelled = cancelAnnotationMeasurementWait(startAnnotationMeasurementWait(key(), emptyList()))
        assertFalse(cancelled.waiting)
        assertNull(cancelled.key)
        assertNull(cancelled.received)
    }

    @Test fun invalidKeysNeverStartWait() {
        assertFalse(startAnnotationMeasurementWait(key(session = 0L), emptyList()).waiting)
        assertFalse(startAnnotationMeasurementWait(key(annotation = " "), emptyList()).waiting)
        assertFalse(startAnnotationMeasurementWait(null, emptyList()).waiting)
    }
}
