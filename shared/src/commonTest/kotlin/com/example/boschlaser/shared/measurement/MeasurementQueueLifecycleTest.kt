package com.example.boschlaser.shared.measurement

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MeasurementQueueLifecycleTest {
    private fun record(id: String, value: Double = 1000.0) =
        MeasurementRecord(Measurement(id, value, 1))

    @Test fun normalCloseDrainsAcceptedRecordsAndRejectsLaterArrivals() = runTest {
        val acquisition = MeasurementAcquisitionState()
        val session = acquisition.onReady()
        val outcomes = mutableListOf<MeasurementAcquisitionOutcome>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            acquisition.outcomes.collect { outcomes += it }
        }
        val gate = CompletableDeferred<Unit>()
        var started = false
        val saved = mutableListOf<String>()
        var failures = 0
        val queue = MeasurementSaveQueue(acquisition, save = { record ->
            if (!started) {
                started = true
                gate.await()
            }
            saved += record.measurement.id
        }, scope = backgroundScope, onFailure = { failures++ })

        assertTrue(queue.receive(record("a")))
        assertTrue(queue.receive(record("b")))
        assertTrue(queue.receive(record("c")))
        runCurrent()
        assertEquals(3L, acquisition.currentSequence())
        val closing = launch { queue.close() }
        runCurrent()
        assertFalse(closing.isCompleted, "close must wait for records already accepted")

        // Arrivals after close starts are explicitly rejected instead of silently queued.
        assertFalse(queue.receive(record("late")))
        assertEquals(1, failures)

        gate.complete(Unit)
        runCurrent()
        assertTrue(closing.isCompleted)
        assertTrue(queue.close(), "repeated close is idempotent")
        assertTrue(backgroundScope.isActive, "closing the queue must not cancel the host scope")

        assertEquals(listOf("a", "b", "c"), saved)
        assertEquals(0L, queue.abandonedRecords.value)
        assertEquals(listOf("a", "b", "c"), outcomes.filterIsInstance<MeasurementAcquisitionOutcome.Saved>()
            .map { it.measurement.id })
        assertEquals(session, (outcomes.last() as MeasurementAcquisitionOutcome.Saved).session)
        assertTrue(outcomes.any { it == MeasurementAcquisitionOutcome.SaveFailed(4L, session) },
            "Rejected post-close arrival must be reported as failed")
        assertTrue(outcomes.filterIsInstance<MeasurementAcquisitionOutcome.Saved>().all { it.sequence <= 3L })
    }

    @Test fun timedCloseCancelsStuckWriterAndReportsEveryUnfinishedRecordAsFailed() = runTest {
        val acquisition = MeasurementAcquisitionState()
        val session = acquisition.onReady()
        val outcomes = mutableListOf<MeasurementAcquisitionOutcome>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            acquisition.outcomes.collect { outcomes += it }
        }
        val gate = CompletableDeferred<Unit>()
        val saved = mutableListOf<String>()
        val queue = MeasurementSaveQueue(acquisition, save = { record ->
            if (record.measurement.id == "a") gate.await()
            saved += record.measurement.id
        }, scope = backgroundScope)

        queue.receive(record("a"))
        queue.receive(record("b"))
        queue.receive(record("c"))
        runCurrent()
        assertFalse(queue.close(timeoutMillis = 1_000), "blocked writer must not report a clean drain")

        assertEquals(emptyList(), saved)
        assertEquals(3L, queue.abandonedRecords.value)
        assertEquals(listOf(1L, 2L, 3L), outcomes.filterIsInstance<MeasurementAcquisitionOutcome.SaveFailed>()
            .map { it.sequence }.sorted())
        assertTrue(outcomes.filterIsInstance<MeasurementAcquisitionOutcome.SaveFailed>().all { it.session == session })
        assertTrue(backgroundScope.isActive)
        assertTrue(queue.close(), "a closed queue reports drained on later close")
    }

    @Test fun historyOperationsRunInAcceptanceOrderWithQueuedRecords() = runTest {
        val acquisition = MeasurementAcquisitionState()
        acquisition.onReady()
        val gate = CompletableDeferred<Unit>()
        var first = true
        val order = mutableListOf<String>()
        val stored = mutableListOf<String>()
        val queue = MeasurementSaveQueue(acquisition, save = { record ->
            if (first) {
                first = false
                gate.await()
            }
            order += "save:${record.measurement.id}"
            stored += record.measurement.id
        }, scope = backgroundScope)

        queue.receive(record("a"))
        queue.receive(record("b"))
        queue.receive(record("c"))
        runCurrent()
        assertEquals(emptyList(), order)

        val clear = launch { queue.execute { order += "clear"; stored.clear() } }
        runCurrent()
        queue.receive(record("d"))
        runCurrent()
        assertFalse(clear.isCompleted, "clear waits for records accepted before it")
        assertTrue(order.isEmpty())

        gate.complete(Unit)
        runCurrent()
        clear.join()
        runCurrent()
        assertEquals(listOf("save:a", "save:b", "save:c", "clear", "save:d"), order)
        assertEquals(listOf("d"), stored)
        assertTrue(queue.close())
    }

    @Test fun historyOperationFailureIsReportedToCallerAndLaterWorkStillRuns() = runTest {
        val acquisition = MeasurementAcquisitionState()
        acquisition.onReady()
        val stored = mutableListOf<String>()
        val queue = MeasurementSaveQueue(acquisition, save = { stored += it.measurement.id }, scope = backgroundScope)

        val failed = async {
            runCatching { queue.execute<String> { throw IllegalStateException("fixture clear failure") } }
        }
        runCurrent()
        val result = failed.await()
        assertTrue(result.isFailure)
        assertEquals("fixture clear failure", result.exceptionOrNull()?.message)

        assertTrue(queue.receive(record("after")))
        runCurrent()
        assertEquals(listOf("after"), stored)

        queue.execute { stored.remove("after") }
        assertEquals(emptyList(), stored)
        queue.execute { stored.clear() }
        queue.execute { stored.clear() }
        assertTrue(stored.isEmpty())
        assertTrue(queue.close())
    }

    @Test fun closingEmptyQueueCompletesAndSaveFailureStillPublishesOutcome() = runTest {
        val acquisition = MeasurementAcquisitionState()
        val session = acquisition.onReady()
        val outcomes = mutableListOf<MeasurementAcquisitionOutcome>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            acquisition.outcomes.collect { outcomes += it }
        }
        var failures = 0
        val queue = MeasurementSaveQueue(acquisition, save = { throw IllegalStateException("fixture") },
            scope = backgroundScope, onFailure = { failures++ })
        assertTrue(queue.close())
        assertTrue(queue.close(timeoutMillis = 50))

        val failing = MeasurementSaveQueue(acquisition, save = { throw IllegalStateException("fixture") },
            scope = backgroundScope, onFailure = { failures++ })
        assertTrue(failing.receive(record("bad")))
        runCurrent()
        assertTrue(failing.close())
        assertEquals(1, failures)
        assertEquals(listOf<MeasurementAcquisitionOutcome>(MeasurementAcquisitionOutcome.SaveFailed(1L, session)), outcomes)
    }
}
