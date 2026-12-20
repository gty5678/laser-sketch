package com.example.boschlaser.shared.measurement

import com.example.boschlaser.shared.ble.*
import com.example.boschlaser.shared.bosch.BoschLaserDevice
import com.example.boschlaser.shared.bosch.BoschProtocol
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class MeasurementArrivalBoundaryTest {
    private val candidate = BleDevice("fixture-device", "Fixture GLM")
    private class FakeTransport : BleTransport {
        val connection = MutableStateFlow(BleState())
        override val state = connection.asStateFlow()
        val chunks = MutableSharedFlow<ByteArray>()
        override val notifications = chunks.asSharedFlow()
        override suspend fun scan(stopWhen: (BleDevice) -> Boolean): List<BleDevice> = emptyList()
        override suspend fun connect(device: BleDevice) {
            connection.value = BleState(BlePhase.CONNECTING, device, sessionId = connection.value.sessionId + 1)
            connection.value = connection.value.copy(phase = BlePhase.CONNECTED)
        }
        override suspend fun subscribe(serviceUuid: String, characteristicUuid: String) {
            connection.value = connection.value.copy(phase = BlePhase.READY)
        }
        override suspend fun disconnect() { connection.value = BleState(sessionId = connection.value.sessionId + 1) }
        override suspend fun write(serviceUuid: String, characteristicUuid: String, data: ByteArray) = Unit
    }

    private fun frame(meters: Float): ByteArray {
        val body = ByteArray(19)
        body[0] = 0xC0.toByte(); body[1] = 85; body[2] = 16; body[3] = 4
        for (index in 0..3) body[7 + index] = (meters.toBits() ushr (index * 8)).toByte()
        return body + BoschProtocol.crc8(body).toByte()
    }

    @Test fun arrivalReservesBeforePreviousSaveSuspendsSoOnlyTheReadingAfterClickIsConsumed() = runTest {
        val transport = FakeTransport()
        val acquisition = MeasurementAcquisitionState()
        assertEquals(1L, acquisition.onReady())
        var idCounter = 0
        val device = BoschLaserDevice(transport, backgroundScope, { 123456L }, { 0L }) { "m${++idCounter}" }
        var saveCount = 0
        val firstSaveGate = CompletableDeferred<Unit>()
        val saved = mutableListOf<String>()
        val queue = MeasurementSaveQueue(acquisition, save = { record ->
            saveCount++
            if (saveCount == 1) firstSaveGate.await()
            saved += record.measurement.id
        }, scope = backgroundScope)
        val outcomes = mutableListOf<MeasurementAcquisitionOutcome>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            acquisition.outcomes.collect { outcomes += it }
        }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            device.events.collect { event ->
                event.measurement?.let { measurement -> queue.receive(MeasurementRecord(measurement, event.frame)) }
            }
        }
        device.connect(candidate)
        runCurrent()
        transport.chunks.emit(frame(2.5f))
        runCurrent()
        assertEquals(1L, acquisition.currentSequence())
        assertEquals(1, saveCount)
        // The first save is still suspended; the second parsed event arrives before the wait click.
        transport.chunks.emit(frame(3.0f))
        runCurrent()
        assertEquals(2L, acquisition.currentSequence())
        assertEquals(1, saveCount)
        val waitStartSequence = acquisition.currentSequence()
        assertEquals(2L, waitStartSequence)
        firstSaveGate.complete(Unit)
        runCurrent()
        assertEquals(2, saveCount)
        assertTrue(outcomes.isEmpty() || outcomes.all { (it as? MeasurementAcquisitionOutcome.Saved)?.measurement?.valueMm != 4500.0 })
        // A truly new reading after the click receives the next sequence and is the first one consumed.
        transport.chunks.emit(frame(4.5f))
        runCurrent()
        assertEquals(3L, acquisition.currentSequence())
        assertEquals(listOf("m1", "m2", "m3"), saved)
        assertEquals(listOf(1L, 2L, 3L), outcomes.map { it.sequence })
        val afterClick = outcomes.filterIsInstance<MeasurementAcquisitionOutcome.Saved>()
            .first { it.sequence > waitStartSequence }
        assertEquals(3L, afterClick.sequence)
        assertEquals("m3", afterClick.measurement.id)
        assertEquals(4500.0, afterClick.measurement.valueMm, 0.01)
        queue.close()
        device.close()
    }

    @Test fun saveFailurePublishesFailureAndContinuesWritingLaterRecordsOnce() = runTest {
        var saveCount = 0
        val acquisition = MeasurementAcquisitionState()
        val session = acquisition.onReady()
        val outcomes = mutableListOf<MeasurementAcquisitionOutcome>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            acquisition.outcomes.collect { outcomes += it }
        }
        var failures = 0
        val queue = MeasurementSaveQueue(acquisition, save = {
            saveCount++
            if (saveCount == 1) throw IllegalStateException("fixture failure")
        }, scope = backgroundScope, onFailure = { failures++ })
        runCurrent()
        queue.receive(MeasurementRecord(Measurement("first", 1000.0, 1)))
        queue.receive(MeasurementRecord(Measurement("second", 2000.0, 2)))
        runCurrent()
        assertEquals(1, failures)
        assertEquals(2, saveCount)
        assertEquals(listOf(MeasurementAcquisitionOutcome.SaveFailed(1L, session),
            MeasurementAcquisitionOutcome.Saved(AcquiredMeasurement(2L, session, "second", 2000.0))), outcomes)
        queue.close()
    }
}
