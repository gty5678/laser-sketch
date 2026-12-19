package com.example.boschlaser.shared.measurement

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MeasurementConnectionPhase { DISCONNECTED, CONNECTING, READY, FAILED }
data class MeasurementConnectionStatus(val phase: MeasurementConnectionPhase = MeasurementConnectionPhase.DISCONNECTED,
    val session: Long = 0L)

/** Sequence assigned when a live device event is accepted, before its queued persistence completes. */
data class AcquisitionTicket(val sequence: Long, val session: Long)

data class AcquiredMeasurement(val sequence: Long, val session: Long, val id: String, val valueMm: Double)

/** Non-replayable acquisition outcomes; delivered once, only after persistence succeeds or fails. */
sealed interface MeasurementAcquisitionOutcome {
    val sequence: Long
    val session: Long
    data class Saved(val measurement: AcquiredMeasurement) : MeasurementAcquisitionOutcome {
        override val sequence get() = measurement.sequence
        override val session get() = measurement.session
    }
    data class SaveFailed(override val sequence: Long, override val session: Long) : MeasurementAcquisitionOutcome
}

/**
 * App-level readiness, connection session and acquisition sequencing shared by both platforms.
 * Live records are reserved at reception and published only after the original save path finishes.
 */
class MeasurementAcquisitionState {
    private val mutableStatus = MutableStateFlow(MeasurementConnectionStatus())
    val status = mutableStatus.asStateFlow()
    private val mutableOutcomes = MutableSharedFlow<MeasurementAcquisitionOutcome>(extraBufferCapacity = 64)
    val outcomes = mutableOutcomes.asSharedFlow()
    private var lastSequence = 0L
    private var lastSession = 0L

    fun onConnecting() {
        val current = mutableStatus.value
        if (current.phase != MeasurementConnectionPhase.CONNECTING) {
            mutableStatus.value = current.copy(phase = MeasurementConnectionPhase.CONNECTING)
        }
    }

    /** Entering READY always starts a fresh connection session; repeated READY keeps the same one. */
    fun onReady(): Long {
        val current = mutableStatus.value
        if (current.phase != MeasurementConnectionPhase.READY) {
            lastSession = maxOf(lastSession, current.session) + 1
            mutableStatus.value = MeasurementConnectionStatus(MeasurementConnectionPhase.READY, lastSession)
        }
        return mutableStatus.value.session
    }

    fun onDisconnected() {
        val current = mutableStatus.value
        if (current.phase != MeasurementConnectionPhase.DISCONNECTED) {
            mutableStatus.value = current.copy(phase = MeasurementConnectionPhase.DISCONNECTED)
        }
    }

    fun onFailed() {
        val current = mutableStatus.value
        if (current.phase != MeasurementConnectionPhase.FAILED) {
            mutableStatus.value = current.copy(phase = MeasurementConnectionPhase.FAILED)
        }
    }

    /** Last sequence reserved at reception, including queued records whose save has not finished. */
    fun currentSequence(): Long = lastSequence

    fun reserve(): AcquisitionTicket {
        lastSequence += 1
        val current = mutableStatus.value
        return AcquisitionTicket(lastSequence,
            if (current.phase == MeasurementConnectionPhase.READY) current.session else 0L)
    }

    fun publishSaved(ticket: AcquisitionTicket, id: String, valueMm: Double) {
        mutableOutcomes.tryEmit(MeasurementAcquisitionOutcome.Saved(
            AcquiredMeasurement(ticket.sequence, ticket.session, id, valueMm)))
    }

    fun publishFailed(ticket: AcquisitionTicket) {
        mutableOutcomes.tryEmit(MeasurementAcquisitionOutcome.SaveFailed(ticket.sequence, ticket.session))
    }
}
