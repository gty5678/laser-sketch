package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.geometry.WallDimensionGeometry
import com.example.boschlaser.shared.measurement.MeasurementAcquisitionOutcome
import com.example.boschlaser.shared.model.DimensionReference
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.WallDimension

/** Stable binding for an explicit wait: no project, editor, target, moving side or connection crossing. */
data class DimensionWaitTarget(
    val projectId: String,
    val editorSession: Long,
    val dimensionId: String,
    val temporary: Boolean,
    val first: DimensionReference,
    val second: DimensionReference,
    val moving: DimensionReference,
    val angular: Boolean,
    val connectionSession: Long,
)

data class ReceivedDeviceMeasurement(val id: String, val valueMm: Double)

enum class DimensionWaitError { SAVE_FAILED, INVALID_VALUE, BUFFER_OVERFLOW }

data class DimensionMeasurementWaitState(
    val target: DimensionWaitTarget? = null,
    val startSequence: Long = 0L,
    val nextExpectedSequence: Long = 0L,
    val waiting: Boolean = false,
    val received: ReceivedDeviceMeasurement? = null,
    val error: DimensionWaitError? = null,
    val pending: Map<Long, MeasurementAcquisitionOutcome> = emptyMap(),
    val knownIds: Set<String> = emptySet(),
    val startOverflowCount: Long = 0L,
)

data class DimensionWaitUpdate(
    val state: DimensionMeasurementWaitState,
    val receivedValueMm: Double? = null,
    val receivedId: String? = null,
    val error: DimensionWaitError? = null,
)

/** Resolve the live target; temporary dimensions are bound by their reference pair, not only a string ID. */
fun dimensionWaitTarget(projectId: String, editorSession: Long, document: SketchDocument,
    dimension: WallDimension, selection: Selection?, connectionSession: Long): DimensionWaitTarget? {
    if (connectionSession <= 0L || !isDimensionEditTargetValid(document, dimension, selection)) return null
    val summary = dimensionEditSummary(document, dimension, selection) ?: return null
    if (summary.angular) return null
    return DimensionWaitTarget(projectId, editorSession, dimension.id, summary.temporary,
        summary.oriented.first, summary.oriented.second, summary.oriented.second, summary.angular, connectionSession)
}

fun isDimensionWaitTargetCurrent(target: DimensionWaitTarget, projectId: String, editorSession: Long,
    ready: Boolean, connectionSession: Long, document: SketchDocument, dimension: WallDimension,
    selection: Selection?): Boolean {
    if (!ready || target.projectId != projectId || target.editorSession != editorSession) return false
    if (target.connectionSession != connectionSession) return false
    if (!isDimensionEditTargetValid(document, dimension, selection)) return false
    val live = dimensionWaitTarget(projectId, editorSession, document, dimension, selection, connectionSession) ?: return false
    return live == target
}

fun startDimensionWait(target: DimensionWaitTarget?, currentSequence: Long,
    knownIds: Collection<String>, overflowCount: Long = 0L): DimensionMeasurementWaitState {
    if (target == null || target.angular || target.connectionSession <= 0L) return DimensionMeasurementWaitState()
    return DimensionMeasurementWaitState(target = target, startSequence = currentSequence,
        nextExpectedSequence = currentSequence + 1, waiting = true, knownIds = knownIds.toSet(),
        startOverflowCount = overflowCount)
}

/** Explicitly terminate a wait when outcome delivery overflowed instead of stalling on a missing sequence. */
fun onDimensionWaitOverflow(state: DimensionMeasurementWaitState, overflowCount: Long): DimensionWaitUpdate {
    if (!state.waiting || overflowCount <= state.startOverflowCount) return DimensionWaitUpdate(state)
    val terminated = state.copy(target = null, waiting = false, received = null,
        error = DimensionWaitError.BUFFER_OVERFLOW, pending = emptyMap())
    return DimensionWaitUpdate(terminated, error = DimensionWaitError.BUFFER_OVERFLOW)
}

/** Release waiting and discard any received/error source status because the user chose a different value. */
fun clearDimensionWait(state: DimensionMeasurementWaitState): DimensionMeasurementWaitState =
    DimensionMeasurementWaitState()

/** Cancel only the active wait while discarding queued outcomes and source status. */
fun cancelDimensionWait(state: DimensionMeasurementWaitState): DimensionMeasurementWaitState =
    state.copy(target = null, waiting = false, received = null, error = null, pending = emptyMap())

/**
 * Consume outcomes in original acquisition sequence. Pre-wait queued saves, duplicate IDs, old sessions
 * and out-of-order contiguous outcomes never overwrite the draft or consume a later reading.
 */
fun onDimensionWaitOutcome(state: DimensionMeasurementWaitState, outcome: MeasurementAcquisitionOutcome): DimensionWaitUpdate {
    if (!state.waiting || state.target == null || outcome.sequence < state.nextExpectedSequence) {
        return DimensionWaitUpdate(state)
    }
    if (outcome.sequence > state.nextExpectedSequence) {
        if (outcome.sequence in state.pending) return DimensionWaitUpdate(state)
        return DimensionWaitUpdate(state.copy(pending = state.pending + (outcome.sequence to outcome)))
    }
    var working = state
    var seq = outcome.sequence
    var current: MeasurementAcquisitionOutcome? = outcome
    while (working.waiting && current != null) {
        val target = working.target ?: break
        working = working.copy(nextExpectedSequence = seq + 1)
        var terminalError: DimensionWaitError? = null
        when (current) {
            is MeasurementAcquisitionOutcome.SaveFailed -> if (current.session == target.connectionSession) {
                working = working.copy(error = DimensionWaitError.SAVE_FAILED)
                terminalError = DimensionWaitError.SAVE_FAILED
            }
            is MeasurementAcquisitionOutcome.Saved -> {
                val event = current.measurement
                if (event.session == target.connectionSession) {
                    when {
                        event.id in working.knownIds -> Unit
                        !isDimensionInputInRange(false, event.valueMm) -> {
                            working = working.copy(error = DimensionWaitError.INVALID_VALUE)
                            terminalError = DimensionWaitError.INVALID_VALUE
                        }
                        else -> {
                            val received = ReceivedDeviceMeasurement(event.id, event.valueMm)
                            working = working.copy(waiting = false, target = null, received = received,
                                error = null, pending = emptyMap())
                            return DimensionWaitUpdate(working, receivedValueMm = event.valueMm, receivedId = event.id)
                        }
                    }
                }
            }
        }
        val nextSequence = seq + 1
        val pending = working.pending[nextSequence]
        if (pending != null) {
            working = working.copy(pending = working.pending - nextSequence)
            seq = nextSequence
            current = pending
        } else current = null
        if (terminalError != null && current == null) {
            return DimensionWaitUpdate(working, error = terminalError)
        }
    }
    return DimensionWaitUpdate(working, error = working.error)
}
