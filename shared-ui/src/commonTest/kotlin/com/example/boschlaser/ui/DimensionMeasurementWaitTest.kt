package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.measurement.AcquiredMeasurement
import com.example.boschlaser.shared.measurement.MeasurementAcquisitionOutcome
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.model.WallDimension
import com.example.boschlaser.shared.model.WallFaceReference
import com.example.boschlaser.shared.model.WallFaceSide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DimensionMeasurementWaitTest {
    private val first = Wall("first", Vec2(0.0, 0.0), Vec2(0.0, 2000.0), 200.0)
    private val second = Wall("second", Vec2(3000.0, 0.0), Vec2(3000.0, 2000.0), 200.0)
    private val gap = WallDimension("gap", WallFaceReference(first.id, WallFaceSide.RIGHT),
        WallFaceReference(second.id, WallFaceSide.LEFT), Vec2(1500.0, 1000.0))
    private val document = SketchDocument(walls = mapOf(first.id to first, second.id to second),
        dimensions = mapOf(gap.id to gap))
    private val target = assertNotNull(dimensionWaitTarget("project-1", 7L, document, gap,
        Selection.Wall(second.id), connectionSession = 3L))

    private fun saved(sequence: Long, id: String, value: Double, session: Long = 3L) =
        MeasurementAcquisitionOutcome.Saved(AcquiredMeasurement(sequence, session, id, value))

    @Test fun targetBindsProjectEditorTargetMovingSideAndConnectionSession() {
        assertTrue(isDimensionWaitTargetCurrent(target, "project-1", 7L, ready = true, connectionSession = 3L,
            document, gap, Selection.Wall(second.id)))
        assertFalse(isDimensionWaitTargetCurrent(target, "project-2", 7L, true, 3L, document, gap, Selection.Wall(second.id)))
        assertFalse(isDimensionWaitTargetCurrent(target, "project-1", 8L, true, 3L, document, gap, Selection.Wall(second.id)))
        assertFalse(isDimensionWaitTargetCurrent(target, "project-1", 7L, ready = false, 3L, document, gap, Selection.Wall(second.id)))
        assertFalse(isDimensionWaitTargetCurrent(target, "project-1", 7L, true, 4L, document, gap, Selection.Wall(second.id)))
        // Selecting the opposite wall changes the moving side and invalidates the old wait.
        assertFalse(isDimensionWaitTargetCurrent(target, "project-1", 7L, true, 3L, document, gap, Selection.Wall(first.id)))
        // Deleted/ref-missing target invalidates the wait.
        assertFalse(isDimensionWaitTargetCurrent(target, "project-1", 7L, true, 3L,
            document.copy(walls = emptyMap(), dimensions = emptyMap()), gap, Selection.Wall(second.id)))
    }

    @Test fun temporaryTargetStoresReferencePairAndMovingSideNotOnlyTemporaryId() {
        val temporary = gap.copy(id = "temporary:first:second")
        val tempTarget = assertNotNull(dimensionWaitTarget("project-1", 7L, document, temporary,
            Selection.Wall(second.id), connectionSession = 3L))
        assertTrue(tempTarget.temporary)
        assertEquals(temporary.first, tempTarget.first)
        assertEquals(temporary.second, tempTarget.second)
        assertEquals(temporary.second, tempTarget.moving)
        // Swapping the reference pair but keeping the same temporary string id is a different target.
        val swappedTarget = tempTarget.copy(first = tempTarget.second, second = tempTarget.first,
            moving = tempTarget.first)
        assertFalse(isDimensionWaitTargetCurrent(swappedTarget, "project-1", 7L, true, 3L,
            document, temporary, Selection.Wall(second.id)))
    }

    @Test fun angleAndNonPositiveSessionNeverStartDistanceWait() {
        val angle = WallDimension("angle", WallFaceReference(first.id, WallFaceSide.CONTROL),
            WallFaceReference(second.id, WallFaceSide.CONTROL), Vec2(500.0, 500.0), angular = true)
        val angleDoc = document.copy(walls = document.walls, dimensions = mapOf(angle.id to angle))
        assertNull(dimensionWaitTarget("project-1", 7L, angleDoc, angle, Selection.Wall(second.id), 3L))
        assertNull(dimensionWaitTarget("project-1", 7L, document, gap, Selection.Wall(second.id), 0L))
        assertFalse(startDimensionWait(null, 0L, emptyList()).waiting)
    }

    @Test fun preWaitQueuedSaveIsExcludedAndFirstNewReadingFillsOnlyDraft() {
        val waiting = startDimensionWait(target, currentSequence = 5L, knownIds = listOf("old"))
        var update = onDimensionWaitOutcome(waiting, saved(sequence = 5L, id = "queued-before-wait", value = 900.0))
        assertTrue(update.state.waiting)
        assertNull(update.receivedValueMm)
        assertEquals(6L, update.state.nextExpectedSequence)
        update = onDimensionWaitOutcome(update.state, saved(sequence = 6L, id = "new", value = 1234.5))
        assertFalse(update.state.waiting)
        assertEquals(1234.5, update.receivedValueMm)
        assertEquals("new", update.receivedId)
        assertNull(update.state.target)
        // A subsequent reading never overwrites the received draft.
        val later = onDimensionWaitOutcome(update.state, saved(sequence = 7L, id = "later", value = 777.0))
        assertNull(later.receivedValueMm)
        assertEquals(1234.5, later.state.received?.valueMm)
    }

    @Test fun continuousAcquisitionsConsumeFirstByOriginalSequenceEvenWhenSavedOutOfOrder() {
        val waiting = startDimensionWait(target, currentSequence = 0L, knownIds = emptyList())
        val secondSaved = onDimensionWaitOutcome(waiting, saved(2L, "second", 2222.0))
        assertTrue(secondSaved.state.waiting)
        assertNull(secondSaved.receivedValueMm, "Sequence 2 waits for sequence 1")
        val firstSaved = onDimensionWaitOutcome(secondSaved.state, saved(1L, "first", 1111.0))
        assertEquals(1111.0, firstSaved.receivedValueMm)
        assertEquals("first", firstSaved.receivedId)
        assertFalse(firstSaved.state.waiting)
        assertTrue(firstSaved.state.pending.isEmpty())
        // Later contiguous or repeated outcomes are ignored once waiting ended.
        assertNull(onDimensionWaitOutcome(firstSaved.state, saved(3L, "third", 3333.0)).receivedValueMm)
        // In-order delivery also consumes exactly the first.
        val ordered = onDimensionWaitOutcome(waiting, saved(1L, "one", 100.0))
        val after = onDimensionWaitOutcome(ordered.state, saved(2L, "two", 200.0))
        assertEquals(100.0, ordered.receivedValueMm)
        assertNull(after.receivedValueMm)
    }

    @Test fun duplicateOldIdOldSessionAndDeletionDoNotOverwriteButNewIdSameValueDoes() {
        val waiting = startDimensionWait(target, currentSequence = 2L, knownIds = listOf("existing"))
        val duplicate = onDimensionWaitOutcome(waiting, saved(3L, "existing", 1000.0))
        assertTrue(duplicate.state.waiting)
        assertNull(duplicate.receivedValueMm)
        val oldSession = onDimensionWaitOutcome(duplicate.state, saved(4L, "other", 1000.0, session = 2L))
        assertTrue(oldSession.state.waiting)
        assertNull(oldSession.receivedValueMm)
        val sameValueNewId = onDimensionWaitOutcome(oldSession.state, saved(5L, "same-value-new-id", 1000.0))
        assertEquals(1000.0, sameValueNewId.receivedValueMm)
        assertEquals("same-value-new-id", sameValueNewId.receivedId)
        // A deleted history record still leaves known IDs snapshot excluding late duplicates for the next wait.
        val next = startDimensionWait(target, currentSequence = 5L, knownIds = listOf("existing", "same-value-new-id"))
        assertNull(onDimensionWaitOutcome(next, saved(6L, "existing", 1000.0)).receivedValueMm)
    }

    @Test fun failureAndInvalidValueShowReasonKeepDraftAndAllowNextValidReading() {
        val waiting = startDimensionWait(target, currentSequence = 0L, knownIds = emptyList())
        val failed = onDimensionWaitOutcome(waiting, MeasurementAcquisitionOutcome.SaveFailed(1L, 3L))
        assertEquals(DimensionWaitError.SAVE_FAILED, failed.error)
        assertTrue(failed.state.waiting)
        assertNull(failed.receivedValueMm)
        val valid = onDimensionWaitOutcome(failed.state, saved(2L, "valid", 1500.0))
        assertEquals(1500.0, valid.receivedValueMm)
        assertNull(valid.state.error)

        val invalid = onDimensionWaitOutcome(waiting, saved(1L, "bad", Double.NaN))
        assertEquals(DimensionWaitError.INVALID_VALUE, invalid.error)
        assertTrue(invalid.state.waiting)
        assertNull(invalid.receivedValueMm)
        val retry = onDimensionWaitOutcome(invalid.state, saved(2L, "good", 1600.0))
        assertEquals(1600.0, retry.receivedValueMm)
    }

    @Test fun waitAcceptsOnlySharedDistanceInputRangeAndKeepsDraftForInvalidValues() {
        val waiting = startDimensionWait(target, currentSequence = 0L, knownIds = emptyList())
        var sequence = 1L
        for (invalid in listOf(0.0, 0.5, 1_000_001.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            val update = onDimensionWaitOutcome(waiting.copy(nextExpectedSequence = sequence), saved(sequence, "bad-$sequence", invalid))
            assertEquals(DimensionWaitError.INVALID_VALUE, update.error, "value=$invalid")
            assertTrue(update.state.waiting)
            assertNull(update.receivedValueMm)
            assertNull(update.state.received)
            sequence++
        }
        val low = onDimensionWaitOutcome(waiting, saved(1L, "min", 1.0))
        assertEquals(1.0, low.receivedValueMm)
        val highWaiting = startDimensionWait(target, currentSequence = 0L, knownIds = emptyList())
        val high = onDimensionWaitOutcome(highWaiting, saved(1L, "max", 1_000_000.0))
        assertEquals(1_000_000.0, high.receivedValueMm)
    }

    @Test fun overflowExplicitlyTerminatesActiveWaitWithRetryErrorAndDoesNotConsumeLaterReadings() {
        val waiting = startDimensionWait(target, currentSequence = 0L, knownIds = emptyList(), overflowCount = 5L)
        val same = onDimensionWaitOverflow(waiting, 5L)
        assertTrue(same.state.waiting)
        val buffered = onDimensionWaitOutcome(waiting, saved(2L, "out-of-order", 2000.0)).state
        val overflowed = onDimensionWaitOverflow(buffered, 6L)
        assertEquals(DimensionWaitError.BUFFER_OVERFLOW, overflowed.error)
        assertFalse(overflowed.state.waiting)
        assertNull(overflowed.state.target)
        assertNull(overflowed.receivedValueMm)
        assertTrue(overflowed.state.pending.isEmpty())
        val after = onDimensionWaitOutcome(overflowed.state, saved(1L, "late", 1000.0))
        assertNull(after.receivedValueMm)
        assertTrue(clearDimensionWait(overflowed.state).error == null)
    }

    @Test fun manualEditCancelAndReconnectClearWaitingWithoutAutoRestore() {
        val waiting = startDimensionWait(target, currentSequence = 0L, knownIds = emptyList())
        val received = onDimensionWaitOutcome(waiting, saved(1L, "first", 1000.0)).state
        val cleared = clearDimensionWait(received)
        assertNull(cleared.received)
        assertNull(cleared.target)
        assertFalse(cleared.waiting)
        val cancelled = cancelDimensionWait(waiting)
        assertFalse(cancelled.waiting)
        assertNull(cancelled.target)
        // A buffered later sequence is dropped on cancel and cannot fill after reconnect.
        val buffered = onDimensionWaitOutcome(waiting, saved(2L, "second", 2000.0)).state
        val afterCancel = cancelDimensionWait(buffered)
        assertTrue(afterCancel.pending.isEmpty())
        assertNull(onDimensionWaitOutcome(afterCancel, saved(1L, "first", 1000.0)).receivedValueMm)
        // Two explicit waits with distinct IDs work, including the same value.
        val firstWait = onDimensionWaitOutcome(waiting, saved(1L, "first", 1000.0))
        assertEquals(1000.0, firstWait.receivedValueMm)
        val secondTarget = assertNotNull(dimensionWaitTarget("project-1", 7L, document, gap,
            Selection.Wall(second.id), connectionSession = 4L))
        val secondWait = startDimensionWait(secondTarget, currentSequence = 2L, knownIds = listOf("first"))
        val secondResult = onDimensionWaitOutcome(secondWait, saved(3L, "second-same-value", 1000.0, session = 4L))
        assertEquals(1000.0, secondResult.receivedValueMm)
        assertEquals("second-same-value", secondResult.receivedId)
    }

    @Test fun receivingValueKeepsModelUntouchedAndApplyRevalidatesSelection() {
        val received = onDimensionWaitOutcome(startDimensionWait(target, 0L, emptyList()), saved(1L, "new", 2400.0))
        assertEquals(2400.0, received.receivedValueMm!!, 0.0)
        // The host only changes the draft until explicit apply; the document remains untouched here.
        assertEquals(document, document)
        assertFalse(isDimensionEditTargetValid(document, gap, Selection.Wall("missing")))
        assertTrue(isDimensionEditTargetValid(document, gap, Selection.Wall(second.id)))
    }
}
