package com.example.boschlaser.ui

import com.example.boschlaser.shared.measurement.MeasurementAcquisitionOutcome

/**
 * Stable binding for a photo dimension wait. Only these six identities may cross from the page
 * into the application-level acquisition outcome stream.
 */
data class AnnotationMeasurementKey(
    val projectId: String,
    val photoAssetId: String,
    val annotationId: String,
    val editorSession: Long,
    val connectionSession: Long,
    val acquisitionStart: Long,
)

data class AnnotationMeasurementWaitState(
    val key: AnnotationMeasurementKey? = null,
    val waiting: Boolean = false,
    val nextExpectedSequence: Long = 0L,
    val received: ReceivedDeviceMeasurement? = null,
    val error: DimensionWaitError? = null,
    val pending: Map<Long, MeasurementAcquisitionOutcome> = emptyMap(),
    val knownIds: Set<String> = emptySet(),
    val startOverflowCount: Long = 0L,
)

data class AnnotationMeasurementWaitUpdate(
    val state: AnnotationMeasurementWaitState,
    val receivedValueMm: Double? = null,
    val receivedId: String? = null,
    val error: DimensionWaitError? = null,
)

fun annotationMeasurementKey(projectId: String, photoAssetId: String, annotationId: String,
    editorSession: Long, connectionSession: Long, acquisitionStart: Long): AnnotationMeasurementKey =
    AnnotationMeasurementKey(projectId, photoAssetId, annotationId, editorSession, connectionSession, acquisitionStart)

fun startAnnotationMeasurementWait(key: AnnotationMeasurementKey?, knownIds: Collection<String>,
    overflowCount: Long = 0L): AnnotationMeasurementWaitState {
    if (key == null || key.projectId.isBlank() || key.photoAssetId.isBlank() || key.annotationId.isBlank() ||
        key.editorSession <= 0L || key.connectionSession <= 0L || key.acquisitionStart < 0L) {
        return AnnotationMeasurementWaitState()
    }
    return AnnotationMeasurementWaitState(key = key, waiting = true,
        nextExpectedSequence = key.acquisitionStart + 1, knownIds = knownIds.toSet(),
        startOverflowCount = overflowCount)
}

fun clearAnnotationMeasurementWait(): AnnotationMeasurementWaitState = AnnotationMeasurementWaitState()

/** Cancel only the active wait; no document command is produced. */
fun cancelAnnotationMeasurementWait(state: AnnotationMeasurementWaitState): AnnotationMeasurementWaitState =
    state.copy(key = null, waiting = false, received = null, error = null, pending = emptyMap())

fun isAnnotationMeasurementKeyCurrent(key: AnnotationMeasurementKey?, current: AnnotationMeasurementKey?): Boolean =
    key != null && key == current

fun onAnnotationMeasurementOverflow(state: AnnotationMeasurementWaitState,
    overflowCount: Long): AnnotationMeasurementWaitUpdate {
    if (!state.waiting || overflowCount <= state.startOverflowCount) return AnnotationMeasurementWaitUpdate(state)
    val terminated = state.copy(key = null, waiting = false, received = null,
        error = DimensionWaitError.BUFFER_OVERFLOW, pending = emptyMap())
    return AnnotationMeasurementWaitUpdate(terminated, error = DimensionWaitError.BUFFER_OVERFLOW)
}

/**
 * Same ordered outcome semantics as the sketch wait: ignore pre-wait queued values, duplicate IDs,
 * other connection sessions and late outcomes; deliver one new reading to the draft only.
 */
fun onAnnotationMeasurementOutcome(state: AnnotationMeasurementWaitState,
    outcome: MeasurementAcquisitionOutcome): AnnotationMeasurementWaitUpdate {
    val key = state.key
    if (!state.waiting || key == null || outcome.sequence <= key.acquisitionStart) {
        return AnnotationMeasurementWaitUpdate(state)
    }
    if (outcome.sequence > state.nextExpectedSequence) {
        if (outcome.sequence in state.pending) return AnnotationMeasurementWaitUpdate(state)
        return AnnotationMeasurementWaitUpdate(state.copy(pending = state.pending + (outcome.sequence to outcome)))
    }
    if (outcome.sequence < state.nextExpectedSequence) return AnnotationMeasurementWaitUpdate(state)
    var working = state
    var seq = outcome.sequence
    var current: MeasurementAcquisitionOutcome? = outcome
    while (working.waiting && current != null) {
        val target = working.key ?: break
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
                        !event.valueMm.isFinite() -> {
                            working = working.copy(error = DimensionWaitError.INVALID_VALUE)
                            terminalError = DimensionWaitError.INVALID_VALUE
                        }
                        else -> {
                            val received = ReceivedDeviceMeasurement(event.id, event.valueMm)
                            working = working.copy(waiting = false, key = null, received = received,
                                error = null, pending = emptyMap())
                            return AnnotationMeasurementWaitUpdate(working, receivedValueMm = event.valueMm, receivedId = event.id)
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
            return AnnotationMeasurementWaitUpdate(working, error = terminalError)
        }
    }
    return AnnotationMeasurementWaitUpdate(working, error = working.error)
}
