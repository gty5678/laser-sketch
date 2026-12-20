package com.example.boschlaser.shared.measurement

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MeasurementAcquisitionTest {
    @Test fun sequenceIsReservedAtReceptionAndPublishesOnlyAfterSaveSucceeds() = runTest {
        val state = MeasurementAcquisitionState()
        val session = state.onReady()
        assertEquals(1L, session)
        assertEquals(session, state.onReady(), "Repeated READY keeps the same session")
        val received = mutableListOf<MeasurementAcquisitionOutcome>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            state.outcomes.collect { received += it }
        }
        val first = state.reserve()
        val second = state.reserve()
        assertEquals(1L, first.sequence)
        assertEquals(2L, second.sequence)
        assertEquals(2L, state.currentSequence())
        assertTrue(received.isEmpty(), "No notification before save completes")
        state.publishFailed(first)
        state.publishSaved(second, "second-id", 2222.0)
        assertEquals(listOf(MeasurementAcquisitionOutcome.SaveFailed(1L, session),
            MeasurementAcquisitionOutcome.Saved(AcquiredMeasurement(2L, session, "second-id", 2222.0))), received)
    }

    @Test fun reconnectStartsNewSessionAndDisconnectedAcquisitionIsNotBindable() {
        val state = MeasurementAcquisitionState()
        val firstSession = state.onReady()
        state.onDisconnected()
        assertNull(state.status.value.session.takeIf { state.status.value.phase == MeasurementConnectionPhase.READY })
        assertEquals(0L, state.reserve().session)
        state.onFailed()
        val secondSession = state.onReady()
        assertTrue(secondSession > firstSession)
        assertEquals(secondSession, state.reserve().session)
        state.onConnecting()
        assertTrue(state.status.value.phase == MeasurementConnectionPhase.CONNECTING)
    }

    @Test fun boundedOutcomeBufferReportsPressureInsteadOfSilentlyDropping() = runTest {
        val state = MeasurementAcquisitionState(outcomeBufferCapacity = 1)
        state.onReady()
        val gate = CompletableDeferred<Unit>()
        val received = mutableListOf<MeasurementAcquisitionOutcome>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            state.outcomes.collect {
                received += it
                if (received.size == 1) gate.await()
            }
        }
        runCurrent()
        val first = state.reserve()
        state.publishSaved(first, "first", 1.0)
        val second = state.reserve()
        state.publishSaved(second, "second", 2.0)
        val third = state.reserve()
        state.publishSaved(third, "third", 3.0)
        assertEquals(1L, state.overflowCount.value)
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf(1L, 2L), received.map { it.sequence })
    }

    @Test fun notificationsAreNotReplayedToLaterCollectors() = runTest {
        val state = MeasurementAcquisitionState()
        val session = state.onReady()
        val ticket = state.reserve()
        val first = mutableListOf<MeasurementAcquisitionOutcome>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            state.outcomes.collect { first += it }
        }
        state.publishSaved(ticket, "id", 1000.0)
        job.cancel()
        assertEquals(1, first.size)
        val later = mutableListOf<MeasurementAcquisitionOutcome>()
        val laterJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            state.outcomes.collect { later += it }
        }
        assertEquals(0, later.size)
        assertEquals(session, (first.single() as MeasurementAcquisitionOutcome.Saved).measurement.session)
        laterJob.cancel()
    }
}
