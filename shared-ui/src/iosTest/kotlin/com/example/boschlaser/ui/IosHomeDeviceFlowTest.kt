@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.boschlaser.ui

import com.example.boschlaser.shared.ble.*
import com.example.boschlaser.shared.measurement.LaserDevicePhase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import platform.Foundation.*
import platform.UIKit.*
import kotlin.test.*

class IosHomeDeviceFlowTest {
    private class ScanStep(
        val gate: CompletableDeferred<Unit>? = null,
        val result: List<BleDevice> = emptyList(),
        val failure: BleException? = null,
        val ignoreCancel: Boolean = false,
    )

    private class FakeBackend : IosBleBackend {
        override val state = MutableStateFlow(BleState())
        override val notifications = MutableSharedFlow<ByteArray>()
        override val found = MutableStateFlow<List<BleDevice>>(emptyList())
        val steps = mutableListOf<ScanStep>()
        var scanCalls = 0
        val connected = mutableListOf<String>()
        var disconnectCalls = 0

        override suspend fun scan(stopWhen: (BleDevice) -> Boolean): List<BleDevice> {
            val step = steps.removeAt(0)
            scanCalls++
            found.value = emptyList()
            state.value = BleState(BlePhase.SCANNING, sessionId = state.value.sessionId)
            if (step.gate != null) {
                try {
                    step.gate.await()
                } catch (cancelled: CancellationException) {
                    if (!step.ignoreCancel) {
                        state.value = BleState(sessionId = state.value.sessionId)
                        throw cancelled
                    }
                }
            }
            step.failure?.let {
                state.value = BleState(BlePhase.FAILED, failure = it.reason, sessionId = state.value.sessionId)
                throw it
            }
            found.value = step.result
            state.value = BleState(sessionId = state.value.sessionId)
            return step.result
        }

        override suspend fun connect(device: BleDevice) {
            connected += device.id
            state.value = BleState(BlePhase.CONNECTING, device, sessionId = state.value.sessionId + 1)
        }

        override suspend fun disconnect() {
            disconnectCalls++
            state.value = BleState(sessionId = state.value.sessionId + 0)
        }

        override suspend fun write(serviceUuid: String, characteristicUuid: String, data: ByteArray) = Unit
        override suspend fun subscribe(serviceUuid: String, characteristicUuid: String) {
            state.value = state.value.copy(phase = BlePhase.READY)
        }
    }

    private fun presentation(services: IosAppServices): HomeDevicePresentation {
        val transport = services.transport.state.value
        val device = services.device.state.value
        return projectHomeDevice(HomeDeviceInput(
            bluetooth = transport.phase, transportFailure = transport.failure,
            device = device.phase, deviceFailure = device.failure,
            connectionFailure = services.connectionFailure.value, busy = services.busy.value,
            connectionRequested = services.connectionRequested.value, reconnecting = services.reconnecting.value,
            deviceName = transport.device?.name, hasSavedDevice = false, permissionsGranted = true,
            allowScanWhenReady = false, allowDisconnectWhileActive = true,
            scanRound = services.scanRound.value))
    }

    private val deviceA = BleDevice("fixture-a", "GLM A", -40)
    private val deviceB = BleDevice("fixture-b", "GLM B", -55)

    @Test fun scanOutcomesDrivePillDetailAndCandidatesWithGenerationSafety() = runBlocking {
        val backend = FakeBackend()
        val root = NSTemporaryDirectory() + "LaserSketchHomeFlow-" + NSUUID().UUIDString
        val services = IosAppServices(root, backend, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        try {
            assertEquals(HomeDevicePhase.DISCONNECTED, presentation(services).phase)

            val firstGate = CompletableDeferred<Unit>()
            backend.steps += ScanStep(firstGate, listOf(deviceA, deviceB))
            services.scan()
            assertTrue(services.busy.value, "Android/iOS host busy must cover the in-flight scan")
            assertEquals(HomeDevicePhase.SCANNING, presentation(services).phase)
            assertEquals(HomeDeviceDetail.SCANNING, presentation(services).detailStatus)
            firstGate.complete(Unit)
            val candidates = withTimeout(5_000) { services.scanRound.first { it.outcome == HomeScanOutcome.AWAITING_CHOICE } }
            assertFalse(services.busy.value, "busy must release when the scan result arrives")
            val candidatesPresentation = presentation(services)
            assertEquals(HomeDevicePhase.AWAITING_CHOICE, candidatesPresentation.phase)
            assertEquals(HomeDeviceDetail.CHOOSING_DEVICE, candidatesPresentation.detailStatus)
            assertFalse(candidatesPresentation.inProgress)
            assertEquals(2, candidates.candidateCount)
            assertEquals(listOf(deviceA, deviceB), backend.found.value)
            assertEquals("home_device_awaiting_choice", iosHomeDeviceDetailLabel(candidatesPresentation.detailStatus))

            backend.steps += ScanStep(result = emptyList())
            services.scan()
            val empty = withTimeout(5_000) { services.scanRound.first { it.outcome == HomeScanOutcome.COMPLETED_EMPTY } }
            val emptyPresentation = presentation(services)
            assertEquals(HomeDevicePhase.SCAN_EMPTY, emptyPresentation.phase)
            assertEquals(HomeDeviceDetail.SCAN_EMPTY, emptyPresentation.detailStatus)
            assertFalse(emptyPresentation.inProgress)
            assertEquals(0, empty.candidateCount)
            assertTrue(backend.found.value.isEmpty())
            assertEquals("home_device_scan_empty", iosHomeDeviceDetailLabel(emptyPresentation.detailStatus))

            // A recovered scan must not inherit a previous reconnect failure.
            services.connectionFailure.value = BleFailure.PERMISSION
            services.connectionRequested.value = true
            val thirdGate = CompletableDeferred<Unit>()
            backend.steps += ScanStep(thirdGate, listOf(deviceA))
            services.scan()
            assertEquals(HomeDevicePhase.SCANNING, presentation(services).phase)
            thirdGate.complete(Unit)
            withTimeout(5_000) { services.scanRound.first { it.outcome == HomeScanOutcome.AWAITING_CHOICE } }
            assertEquals(HomeDevicePhase.AWAITING_CHOICE, presentation(services).phase)

            // This round's real permission failure is still shown.
            services.connectionRequested.value = true
            services.reconnecting.value = false
            backend.steps += ScanStep(failure = BleException(BleFailure.DISABLED))
            services.scan()
            withTimeout(5_000) { services.scanRound.first { it.outcome == HomeScanOutcome.FAILED } }
            assertFalse(services.busy.value, "busy must release after a failed scan so retry remains possible")
            assertEquals(HomeDevicePhase.BLUETOOTH_OFF, presentation(services).phase)
            assertEquals(HomeDeviceDetail.BLUETOOTH_OFF, presentation(services).detailStatus)

            // Connecting from a candidate ends the scan round and reaches protocol READY only through the device.
            backend.steps += ScanStep(result = listOf(deviceB))
            services.scan()
            withTimeout(5_000) { services.scanRound.first { it.outcome == HomeScanOutcome.AWAITING_CHOICE } }
            services.connect(deviceB)
            assertEquals(HomeScanOutcome.CANCELLED, services.scanRound.value.outcome)
            withTimeout(5_000) { services.device.state.first { it.phase == LaserDevicePhase.READY } }
            assertEquals(HomeDevicePhase.READY, presentation(services).phase)
            assertTrue(presentation(services).ready)
            assertEquals(listOf(deviceB.id), backend.connected)
        } finally {
            services.close()
            NSFileManager.defaultManager.removeItemAtPath(root, null)
        }
    }

    @Test fun staleLateScanCallbackCannotOverwriteNewerRoundAndIdleOldRequestIsNotReconnecting() = runBlocking {
        val backend = FakeBackend()
        val root = NSTemporaryDirectory() + "LaserSketchHomeFlow-" + NSUUID().UUIDString
        val services = IosAppServices(root, backend, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        try {
            services.connectionFailure.value = BleFailure.CONNECT
            services.connectionRequested.value = true
            services.reconnecting.value = false
            assertEquals(HomeDevicePhase.DISCONNECTED, presentation(services).phase)
            services.reconnecting.value = true
            assertEquals(HomeDevicePhase.RECONNECTING, presentation(services).phase)
            assertEquals(HomeDeviceDetail.CONNECT_FAILED, presentation(services).detailStatus)
            services.reconnecting.value = false

            val oldGate = CompletableDeferred<Unit>()
            val newGate = CompletableDeferred<Unit>()
            backend.steps += ScanStep(oldGate, listOf(deviceA), ignoreCancel = true)
            backend.steps += ScanStep(newGate, emptyList())
            services.scan()
            val oldOperation = services.scanRound.value.operation
            services.scan()
            val newOperation = services.scanRound.value.operation
            assertTrue(newOperation > oldOperation)
            oldGate.complete(Unit)
            val scanningNew = presentation(services)
            assertEquals(HomeDevicePhase.SCANNING, scanningNew.phase)
            assertEquals(HomeScanOutcome.SCANNING, services.scanRound.value.outcome)
            newGate.complete(Unit)
            val completed = withTimeout(5_000) { services.scanRound.first { it.outcome == HomeScanOutcome.COMPLETED_EMPTY } }
            assertEquals(newOperation, completed.operation)
            val empty = presentation(services)
            assertEquals(HomeDevicePhase.SCAN_EMPTY, empty.phase)
            assertTrue(backend.found.value.isEmpty())

            services.disconnect()
            val cancelled = presentation(services)
            assertEquals(HomeDevicePhase.DISCONNECTED, cancelled.phase)
            assertEquals(HomeScanOutcome.CANCELLED, services.scanRound.value.outcome)
            assertFalse(services.connectionRequested.value)
            assertNull(services.preferences.stringForKey("laserDevice"))
        } finally {
            services.close()
            NSFileManager.defaultManager.removeItemAtPath(root, null)
        }
    }

    @Test fun appBackgroundAndActiveManageTheConnectionWithoutAnySheetLifecycle() = runBlocking {
        val backend = FakeBackend()
        val root = NSTemporaryDirectory() + "LaserSketchLifecycle-" + NSUUID().UUIDString
        val services = IosAppServices(root, backend, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        try {
            services.connect(deviceA)
            assertEquals(deviceA.id, services.preferences.stringForKey("laserDevice"))
            assertTrue(services.connectionRequested.value)
            withTimeout(5_000) { services.device.state.first { it.phase == LaserDevicePhase.READY } }
            assertEquals(HomeDevicePhase.READY, presentation(services).phase)

            val disconnectsBeforeBackground = backend.disconnectCalls
            NSNotificationCenter.defaultCenter.postNotificationName(UIApplicationDidEnterBackgroundNotification, null)
            withTimeout(5_000) { services.reconnecting.first { !it } }
            assertTrue(backend.disconnectCalls > disconnectsBeforeBackground, "Background must release the link")
            assertEquals(HomeDevicePhase.DISCONNECTED, presentation(services).phase)

            // Foreground resumes the host-owned reconnect loop; no sheet boolean participates in lifecycle.
            NSNotificationCenter.defaultCenter.postNotificationName(UIApplicationDidBecomeActiveNotification, null)
            withTimeout(5_000) { services.reconnecting.first { it } }
            withTimeout(5_000) { services.device.state.first { it.phase == LaserDevicePhase.READY } }
            assertEquals(HomeDevicePhase.READY, presentation(services).phase)

            services.disconnect()
            assertFalse(services.connectionRequested.value)
            assertNull(services.preferences.stringForKey("laserDevice"))
        } finally {
            services.close()
            NSFileManager.defaultManager.removeItemAtPath(root, null)
        }
    }
}
