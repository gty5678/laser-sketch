package com.example.boschlaser.shared.measurement

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
 * [execute] runs history operations on that same serial path so acceptance order is preserved.
 */
class MeasurementSaveQueue(
    private val acquisition: MeasurementAcquisitionState,
    private val save: suspend (MeasurementRecord) -> Unit,
    capacity: Int = 64,
    scope: CoroutineScope,
    private val onFailure: () -> Unit = {},
) {
    init { require(capacity > 0) }
    private sealed interface Work {
        class Record(val record: MeasurementRecord, val ticket: AcquisitionTicket) : Work
        class Operation(val block: suspend () -> Unit, val failed: (Throwable) -> Unit) : Work
    }
    private val queue = Channel<Work>(capacity)
    private val mutableAbandoned = MutableStateFlow(0L)
    /** Accepted records that never reached persistence because the writer was cancelled. */
    val abandonedRecords = mutableAbandoned.asStateFlow()
    private val writer: Job = scope.launch {
        var current: Work.Record? = null
        try {
            for (work in queue) {
                when (work) {
                    is Work.Record -> {
                        current = work
                        try {
                            save(work.record)
                            acquisition.publishSaved(work.ticket, work.record.measurement.id, work.record.measurement.valueMm)
                            current = null
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) {
                            acquisition.publishFailed(work.ticket)
                            onFailure()
                            current = null
                        }
                    }
                    is Work.Operation -> {
                        try { work.block() }
                        catch (cancelled: CancellationException) { work.failed(cancelled); throw cancelled }
                        catch (error: Exception) { work.failed(error) }
                    }
                }
            }
        } finally {
            current?.let {
                acquisition.publishFailed(it.ticket)
                mutableAbandoned.value += 1
            }
            while (true) {
                val rest = queue.tryReceive().getOrNull() ?: break
                when (rest) {
                    is Work.Record -> {
                        acquisition.publishFailed(rest.ticket)
                        mutableAbandoned.value += 1
                    }
                    is Work.Operation -> rest.failed(CancellationException("Measurement queue closed"))
                }
            }
        }
    }

    /** Returns false only when bounded pressure explicitly failed this ticket instead of delaying arrival. */
    fun receive(record: MeasurementRecord): Boolean {
        val ticket = acquisition.reserve()
        if (queue.trySend(Work.Record(record, ticket)).isSuccess) return true
        acquisition.publishFailed(ticket)
        onFailure()
        return false
    }

    /**
     * Runs a history operation (save/delete/clear) after all work accepted before it and before any
     * work accepted later. The caller observes the operation's result or failure directly.
     */
    suspend fun <T> execute(block: suspend () -> T): T {
        val result = CompletableDeferred<T>()
        queue.send(Work.Operation(
            block = { result.complete(block()) },
            failed = { failure -> result.completeExceptionally(failure) },
        ))
        return result.await()
    }

    /**
     * Normal close: stops intake, drains records accepted before close and waits for the serial
     * writer. Idempotent and never cancels the host scope. Returns false only when [timeoutMillis]
     * elapsed first; unfinished records then publish SaveFailed and increment [abandonedRecords].
     */
    suspend fun close(timeoutMillis: Long = Long.MAX_VALUE): Boolean {
        queue.close()
        if (timeoutMillis == Long.MAX_VALUE) {
            writer.join()
            return true
        }
        val drained = withTimeoutOrNull(timeoutMillis) { writer.join() } != null
        if (!drained) writer.cancelAndJoin()
        return drained
    }
}
