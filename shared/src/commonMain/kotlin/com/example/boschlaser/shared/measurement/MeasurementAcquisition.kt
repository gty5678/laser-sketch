package com.example.boschlaser.shared.measurement

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
class MeasurementAcquisitionState(outcomeBufferCapacity: Int = 64) {
    init { require(outcomeBufferCapacity > 0) }
    private val mutableStatus = MutableStateFlow(MeasurementConnectionStatus())
    val status = mutableStatus.asStateFlow()
    private val mutableOutcomes = MutableSharedFlow<MeasurementAcquisitionOutcome>(extraBufferCapacity = outcomeBufferCapacity)
    val outcomes = mutableOutcomes.asSharedFlow()
    private val mutableOverflowCount = MutableStateFlow(0L)
    /** Monotonic count of outcomes dropped by the bounded buffer; observers terminate waits explicitly. */
    val overflowCount = mutableOverflowCount.asStateFlow()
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
        publish(MeasurementAcquisitionOutcome.Saved(
            AcquiredMeasurement(ticket.sequence, ticket.session, id, valueMm)))
    }

    fun publishFailed(ticket: AcquisitionTicket) {
        publish(MeasurementAcquisitionOutcome.SaveFailed(ticket.sequence, ticket.session))
    }

    private fun publish(outcome: MeasurementAcquisitionOutcome) {
        if (!mutableOutcomes.tryEmit(outcome)) mutableOverflowCount.value += 1
    }
}

/**
 * Bounded live ingestion queue: reserves at arrival before a previous save can suspend, then
 * persists once per record on the original repository path through one serial writer.
 */
class MeasurementSaveQueue(
    private val acquisition: MeasurementAcquisitionState,
    private val save: suspend (MeasurementRecord) -> Unit,
    capacity: Int = 64,
    scope: CoroutineScope,
    private val onFailure: () -> Unit = {},
) {
    init { require(capacity > 0) }
    private val queue = Channel<Pair<MeasurementRecord, AcquisitionTicket>>(capacity)
    private val writer: Job = scope.launch {
        for ((record, ticket) in queue) {
            try {
                save(record)
                acquisition.publishSaved(ticket, record.measurement.id, record.measurement.valueMm)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                acquisition.publishFailed(ticket)
                onFailure()
            }
        }
    }

    /** Returns false only when bounded pressure explicitly failed this ticket instead of delaying arrival. */
    fun receive(record: MeasurementRecord): Boolean {
        val ticket = acquisition.reserve()
        if (queue.trySend(record to ticket).isSuccess) return true
        acquisition.publishFailed(ticket)
        onFailure()
        return false
    }

    fun close() { queue.close(); writer.cancel() }
}
