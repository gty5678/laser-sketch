package com.example.boschlaser.shared.measurement

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
