@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.boschlaser.ui

import com.example.boschlaser.shared.ble.*
import com.example.boschlaser.shared.bosch.BoschProtocol
import com.example.boschlaser.shared.measurement.LaserDevicePhase
import com.example.boschlaser.shared.measurement.MeasurementConnectionPhase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import platform.Foundation.*
import kotlin.test.*

class IosServicesCloseTest {
    private class FakeBackend : IosBleBackend {
        override val state = MutableStateFlow(BleState())
        override val notifications = MutableSharedFlow<ByteArray>(extraBufferCapacity = 8)
        override val found = MutableStateFlow<List<BleDevice>>(emptyList())
        var enableGate: CompletableDeferred<Unit>? = null
        override suspend fun scan(stopWhen: (BleDevice) -> Boolean): List<BleDevice> = emptyList()
        override suspend fun connect(device: BleDevice) {
            state.value = BleState(BlePhase.CONNECTING, device, sessionId = state.value.sessionId + 1)
        }
        override suspend fun disconnect() { state.value = BleState(sessionId = state.value.sessionId + 1) }
        override suspend fun write(serviceUuid: String, characteristicUuid: String, data: ByteArray) {
            if (data.contentEquals(BoschProtocol.enableMeasurements)) enableGate?.await()
        }
        override suspend fun subscribe(serviceUuid: String, characteristicUuid: String) {
            state.value = state.value.copy(phase = BlePhase.READY)
        }
    }

    private fun frame(meters: Float): ByteArray {
        val body = ByteArray(19)
        body[0] = 0xC0.toByte(); body[1] = 85; body[2] = 16; body[3] = 4
        for (index in 0..3) body[7 + index] = (meters.toBits() ushr (index * 8)).toByte()
        return body + BoschProtocol.crc8(body).toByte()
    }

    @Test fun normalDisposeDrainsAcceptedMeasurementsBeforeCancellingScope() = runBlocking {
        val backend = FakeBackend()
        val root = NSTemporaryDirectory() + "LaserSketchClose-" + NSUUID().UUIDString
        val gate = CompletableDeferred<Unit>()
        var first = true
        lateinit var services: IosAppServices
        services = IosAppServices(root, backend, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            beforeMeasurementSave = {
                if (first) {
                    first = false
                    gate.await()
                }
            })
        try {
            services.connect(BleDevice("fixture-device", "GLM fixture"))
            withTimeout(5_000) { services.device.state.first { it.phase == LaserDevicePhase.READY } }
            withTimeout(5_000) { services.acquisition.status.first { it.phase == MeasurementConnectionPhase.READY } }
            for (meters in listOf(1.0f, 2.0f, 3.0f)) {
                assertTrue(backend.notifications.tryEmit(frame(meters)))
            }
            withTimeout(5_000) {
                while (services.acquisition.currentSequence() < 3L) delay(5)
            }
            assertEquals(1L, services.acquisition.status.value.session)

            services.close()
            assertFalse(gate.isCompleted, "close must wait for the blocked first save")
            gate.complete(Unit)
            withTimeout(5_000) { services.scope.coroutineContext[Job]?.join() }

            val values = services.measurements.records.value.map { it.measurement.valueMm }
            assertEquals(listOf(1000.0, 2000.0, 3000.0), values)
            assertNull(services.failure.value)
        } finally {
            if (!gate.isCompleted) gate.complete(Unit)
            runCatching { services.close() }
            NSFileManager.defaultManager.removeItemAtPath(root, null)
        }
    }

    @Test fun measurementFrameDuringInitializationIsBufferedUntilTheNewReadySession() = runBlocking {
        val backend = FakeBackend().apply { enableGate = CompletableDeferred() }
        val root = NSTemporaryDirectory() + "LaserSketchInit-" + NSUUID().UUIDString
        val services = IosAppServices(root, backend, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        val outcomes = mutableListOf<com.example.boschlaser.shared.measurement.MeasurementAcquisitionOutcome>()
        val collector = launch(Dispatchers.Unconfined) { services.acquisition.outcomes.collect { outcomes += it } }
        try {
            services.connect(BleDevice("fixture-device", "GLM fixture"))
            withTimeout(5_000) { backend.state.first { it.phase == BlePhase.READY } }
            assertEquals(LaserDevicePhase.CONNECTING, services.device.state.value.phase)
            assertTrue(backend.notifications.tryEmit(frame(1.0f)))
            assertEquals(0L, services.acquisition.currentSequence())
            assertTrue(services.measurements.records.value.isEmpty())

            backend.enableGate!!.complete(Unit)
            withTimeout(5_000) { services.device.state.first { it.phase == LaserDevicePhase.READY } }
            withTimeout(5_000) { services.acquisition.status.first { it.phase == MeasurementConnectionPhase.READY } }
            withTimeout(5_000) { services.measurements.records.first { it.isNotEmpty() } }
            assertEquals(1L, services.acquisition.status.value.session)
            val saved = outcomes.single() as com.example.boschlaser.shared.measurement.MeasurementAcquisitionOutcome.Saved
            assertEquals(1L, saved.sequence)
            assertEquals(1L, saved.session)
            assertEquals(1000.0, saved.measurement.valueMm)
            assertEquals(1000.0, services.measurements.records.value.single().measurement.valueMm)
            assertNull(services.failure.value)
        } finally {
            collector.cancel()
            if (!backend.enableGate!!.isCompleted) backend.enableGate!!.complete(Unit)
            runCatching { services.close() }
            withTimeoutOrNull(5_000) { services.scope.coroutineContext[Job]?.join() }
            NSFileManager.defaultManager.removeItemAtPath(root, null)
        }
    }

    @Test fun clearRunsAfterQueuedRecordsAndBeforeLaterMeasurements() = runBlocking {
        val backend = FakeBackend()
        val root = NSTemporaryDirectory() + "LaserSketchClear-" + NSUUID().UUIDString
        val gate = CompletableDeferred<Unit>()
        var first = true
        val services = IosAppServices(root, backend, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            beforeMeasurementSave = {
                if (first) {
                    first = false
                    gate.await()
                }
            })
        try {
            services.connect(BleDevice("fixture-device", "GLM fixture"))
            withTimeout(5_000) { services.device.state.first { it.phase == LaserDevicePhase.READY } }
            withTimeout(5_000) { services.acquisition.status.first { it.phase == MeasurementConnectionPhase.READY } }
            assertTrue(backend.notifications.tryEmit(frame(1.0f)))
            withTimeout(5_000) { while (services.acquisition.currentSequence() < 1L) delay(5) }

            services.clearMeasurements()
            assertTrue(backend.notifications.tryEmit(frame(2.0f)))
            withTimeout(5_000) { while (services.acquisition.currentSequence() < 2L) delay(5) }

            gate.complete(Unit)
            withTimeout(5_000) {
                services.measurements.records.first { records -> records.any { it.measurement.valueMm == 2000.0 } }
            }
            assertEquals(listOf(2000.0), services.measurements.records.value.map { it.measurement.valueMm })
            assertNull(services.failure.value)
        } finally {
            if (!gate.isCompleted) gate.complete(Unit)
            runCatching { services.close() }
            withTimeoutOrNull(5_000) { services.scope.coroutineContext[Job]?.join() }
            NSFileManager.defaultManager.removeItemAtPath(root, null)
        }
    }
}
