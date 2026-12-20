package com.example.boschlaser.ui

import com.example.boschlaser.shared.ble.BleFailure
import com.example.boschlaser.shared.ble.BlePhase
import com.example.boschlaser.shared.measurement.LaserDevicePhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeDevicePresentationTest {
    @Test fun disconnectedDefaultsToUnreadyWithoutInventingCapabilities() {
        val presentation = projectHomeDevice(HomeDeviceInput(savedName = "GLM 50"))
        assertEquals(HomeDevicePhase.DISCONNECTED, presentation.phase)
        assertEquals(HomeDeviceDetail.DISCONNECTED, presentation.detailStatus)
        assertEquals("GLM 50", presentation.displayName)
        assertFalse(presentation.ready)
        assertFalse(presentation.inProgress)
        assertTrue(presentation.actions.scan)
        assertFalse(presentation.actions.connectSaved)
        assertFalse(presentation.actions.disconnect)
    }

    @Test fun scanningAndConnectingShowProgress() {
        val scanning = projectHomeDevice(HomeDeviceInput(bluetooth = BlePhase.SCANNING))
        assertEquals(HomeDevicePhase.SCANNING, scanning.phase)
        assertEquals(HomeDeviceDetail.SCANNING, scanning.detailStatus)
        assertTrue(scanning.inProgress)
        assertFalse(scanning.ready)

        val connecting = projectHomeDevice(HomeDeviceInput(bluetooth = BlePhase.DISCOVERING,
            device = LaserDevicePhase.CONNECTING))
        assertEquals(HomeDevicePhase.CONNECTING, connecting.phase)
        assertEquals(HomeDeviceDetail.DISCOVERING, connecting.detailStatus)
        assertTrue(connecting.inProgress)
        assertFalse(connecting.ready)
    }

    @Test fun transportReadyBeforeProtocolReadyIsStillNotMeasureable() {
        val presentation = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.READY, device = LaserDevicePhase.CONNECTING, deviceName = "GLM"))
        assertEquals(HomeDevicePhase.CONNECTING, presentation.phase)
        assertEquals(HomeDeviceDetail.CONNECTED_INITIALIZING, presentation.detailStatus)
        assertFalse(presentation.ready)
        assertTrue(presentation.inProgress)
    }

    @Test fun onlyProtocolReadyIsReadyAndIgnoresStaleFailures() {
        val presentation = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.READY, transportFailure = BleFailure.CONNECT,
            device = LaserDevicePhase.READY, deviceFailure = BleFailure.SUBSCRIBE,
            connectionFailure = BleFailure.PERMISSION, connectionRequested = true,
            deviceName = "GLM 50-27", savedName = "Old GLM"))
        assertEquals(HomeDevicePhase.READY, presentation.phase)
        assertEquals(HomeDeviceDetail.READY, presentation.detailStatus)
        assertEquals("GLM 50-27", presentation.displayName)
        assertTrue(presentation.ready)
        assertFalse(presentation.inProgress)
        assertTrue(presentation.actions.scan)
        assertFalse(presentation.actions.connectSaved)
        assertTrue(presentation.actions.disconnect)
    }

    @Test fun failedPermissionAndBluetoothOffAreTypedErrors() {
        val failed = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.FAILED, transportFailure = BleFailure.TIMEOUT,
            device = LaserDevicePhase.FAILED, deviceFailure = BleFailure.TIMEOUT))
        assertEquals(HomeDevicePhase.ERROR, failed.phase)
        assertEquals(HomeDeviceDetail.TIMEOUT, failed.detailStatus)
        assertFalse(failed.ready)
        assertFalse(failed.inProgress)

        val permission = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.FAILED, transportFailure = BleFailure.PERMISSION))
        assertEquals(HomeDevicePhase.PERMISSION_DENIED, permission.phase)
        assertEquals(HomeDeviceDetail.PERMISSION_NEEDED, permission.detailStatus)

        val denied = projectHomeDevice(HomeDeviceInput(permissionDenied = true))
        assertEquals(HomeDevicePhase.PERMISSION_DENIED, denied.phase)

        val disabled = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.FAILED, transportFailure = BleFailure.DISABLED))
        assertEquals(HomeDevicePhase.BLUETOOTH_OFF, disabled.phase)
        assertEquals(HomeDeviceDetail.BLUETOOTH_OFF, disabled.detailStatus)
    }

    @Test fun androidReconnectNoticesPrecedeTransientTransportStates() {
        val reconnecting = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.CONNECTING, device = LaserDevicePhase.CONNECTING,
            localNotice = HomeDeviceDetail.RECONNECTING))
        assertEquals(HomeDevicePhase.RECONNECTING, reconnecting.phase)
        assertEquals(HomeDeviceDetail.CONNECTING, reconnecting.detailStatus)
        assertTrue(reconnecting.inProgress)
        assertFalse(reconnecting.ready)

        val timeout = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.DISCONNECTED, localNotice = HomeDeviceDetail.RECONNECT_TIMEOUT))
        assertEquals(HomeDevicePhase.RECONNECTING, timeout.phase)
        assertEquals(HomeDeviceDetail.RECONNECT_TIMEOUT, timeout.detailStatus)
    }

    @Test fun iosReconnectFailureStaysReconnectingOnlyWhileReconnectIsActive() {
        val reconnecting = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.CONNECTING, device = LaserDevicePhase.CONNECTING,
            connectionFailure = BleFailure.CONNECT, connectionRequested = true, reconnecting = true,
            allowScanWhenReady = false, allowDisconnectWhileActive = true))
        assertEquals(HomeDevicePhase.RECONNECTING, reconnecting.phase)
        assertEquals(HomeDeviceDetail.CONNECT_FAILED, reconnecting.detailStatus)
        assertTrue(reconnecting.inProgress)
        assertFalse(reconnecting.ready)

        val betweenAttempts = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.FAILED, device = LaserDevicePhase.FAILED,
            connectionFailure = BleFailure.TIMEOUT, connectionRequested = true, reconnecting = true,
            allowScanWhenReady = false, allowDisconnectWhileActive = true))
        assertEquals(HomeDevicePhase.RECONNECTING, betweenAttempts.phase)
        assertEquals(HomeDeviceDetail.TIMEOUT, betweenAttempts.detailStatus)

        val idleOldRequest = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.DISCONNECTED, device = LaserDevicePhase.DISCONNECTED,
            connectionFailure = BleFailure.CONNECT, connectionRequested = true, reconnecting = false,
            allowScanWhenReady = false, allowDisconnectWhileActive = true))
        assertEquals(HomeDevicePhase.DISCONNECTED, idleOldRequest.phase)
        assertEquals(HomeDeviceDetail.DISCONNECTED, idleOldRequest.detailStatus)
        assertFalse(idleOldRequest.inProgress)

        val ready = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.READY, device = LaserDevicePhase.READY,
            connectionFailure = BleFailure.CONNECT, connectionRequested = true, reconnecting = true,
            allowScanWhenReady = false, allowDisconnectWhileActive = true))
        assertEquals(HomeDevicePhase.READY, ready.phase)
        assertTrue(ready.ready)
    }

    @Test fun scanningIgnoresStaleConnectionFailure() {
        for (failure in listOf(BleFailure.CONNECT, BleFailure.PERMISSION, BleFailure.DISABLED)) {
            val presentation = projectHomeDevice(HomeDeviceInput(
                bluetooth = BlePhase.SCANNING, connectionFailure = failure,
                connectionRequested = true, allowScanWhenReady = false, allowDisconnectWhileActive = true))
            assertEquals(HomeDevicePhase.SCANNING, presentation.phase)
            assertEquals(HomeDeviceDetail.SCANNING, presentation.detailStatus)
            assertTrue(presentation.inProgress)
        }
    }

    @Test fun localScanStartAndOutcomesAreExplicit() {
        val localStart = projectHomeDevice(HomeDeviceInput(localNotice = HomeDeviceDetail.SCANNING))
        assertEquals(HomeDevicePhase.SCANNING, localStart.phase)
        assertEquals(HomeDeviceDetail.SCANNING, localStart.detailStatus)
        assertTrue(localStart.inProgress)

        val gap = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.DISCONNECTED, scanRound = HomeScanRound().started(1)))
        assertEquals(HomeDevicePhase.SCANNING, gap.phase)
        assertTrue(gap.inProgress)

        val emptyNotice = projectHomeDevice(HomeDeviceInput(localNotice = HomeDeviceDetail.SCAN_EMPTY))
        assertEquals(HomeDevicePhase.SCAN_EMPTY, emptyNotice.phase)
        assertEquals(HomeDeviceDetail.SCAN_EMPTY, emptyNotice.detailStatus)

        val emptyRound = projectHomeDevice(HomeDeviceInput(scanRound = HomeScanRound().started(1).completed(1, 0)))
        assertEquals(HomeDevicePhase.SCAN_EMPTY, emptyRound.phase)
        assertEquals(HomeDeviceDetail.SCAN_EMPTY, emptyRound.detailStatus)
        assertFalse(emptyRound.inProgress)

        val candidatesNotice = projectHomeDevice(HomeDeviceInput(localNotice = HomeDeviceDetail.CHOOSING_DEVICE))
        assertEquals(HomeDevicePhase.AWAITING_CHOICE, candidatesNotice.phase)
        assertEquals(HomeDeviceDetail.CHOOSING_DEVICE, candidatesNotice.detailStatus)
        assertFalse(candidatesNotice.inProgress)

        val candidatesRound = projectHomeDevice(HomeDeviceInput(scanRound = HomeScanRound().started(2).completed(2, 2)))
        assertEquals(HomeDevicePhase.AWAITING_CHOICE, candidatesRound.phase)
        assertEquals(HomeDeviceDetail.CHOOSING_DEVICE, candidatesRound.detailStatus)
        assertFalse(candidatesRound.inProgress)
        assertFalse(candidatesRound.phase == HomeDevicePhase.CONNECTING)
    }

    @Test fun scanRoundOperationTokenRejectsCancelledAndStaleEvents() {
        val scanning = HomeScanRound().started(3)
        assertEquals(HomeDevicePhase.SCANNING, projectHomeDevice(HomeDeviceInput(scanRound = scanning)).phase)
        assertEquals(HomeScanOutcome.SCANNING, scanning.completed(2, 2).outcome)
        assertEquals(HomeScanOutcome.AWAITING_CHOICE, scanning.completed(3, 2).outcome)
        assertEquals(HomeScanOutcome.COMPLETED_EMPTY, scanning.completed(3, 0).outcome)
        assertEquals(HomeScanOutcome.FAILED, scanning.failed(3, BleFailure.SCAN).outcome)
        assertEquals(BleFailure.SCAN, scanning.failed(3, BleFailure.SCAN).failure)
        assertEquals(HomeScanOutcome.SCANNING, scanning.failed(2, BleFailure.SCAN).outcome)

        val cancelled = scanning.cancelled()
        assertEquals(HomeScanOutcome.CANCELLED, cancelled.outcome)
        assertEquals(HomeScanOutcome.CANCELLED, cancelled.completed(3, 2).outcome)
        assertEquals(HomeScanOutcome.CANCELLED, cancelled.failed(3, BleFailure.PERMISSION).outcome)
        val afterCancel = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.DISCONNECTED, connectionFailure = BleFailure.CONNECT,
            connectionRequested = true, reconnecting = false, scanRound = cancelled))
        assertEquals(HomeDevicePhase.DISCONNECTED, afterCancel.phase)
        assertEquals(HomeDeviceDetail.DISCONNECTED, afterCancel.detailStatus)

        val oldCallbackAfterNewScan = scanning.started(4)
        assertEquals(HomeScanOutcome.SCANNING, oldCallbackAfterNewScan.completed(3, 2).outcome)
        assertEquals(0, oldCallbackAfterNewScan.completed(3, 2).candidateCount)
    }

    @Test fun freshScanFailuresUseThisRoundsReasonAndReadinessStillWins() {
        val permission = projectHomeDevice(HomeDeviceInput(
            scanRound = HomeScanRound().started(1).failed(1, BleFailure.PERMISSION)))
        assertEquals(HomeDevicePhase.PERMISSION_DENIED, permission.phase)
        assertEquals(HomeDeviceDetail.PERMISSION_NEEDED, permission.detailStatus)

        val disabled = projectHomeDevice(HomeDeviceInput(
            scanRound = HomeScanRound().started(1).failed(1, BleFailure.DISABLED)))
        assertEquals(HomeDevicePhase.BLUETOOTH_OFF, disabled.phase)
        assertEquals(HomeDeviceDetail.BLUETOOTH_OFF, disabled.detailStatus)

        val failedScan = projectHomeDevice(HomeDeviceInput(
            scanRound = HomeScanRound().started(1).failed(1, BleFailure.SCAN)))
        assertEquals(HomeDevicePhase.ERROR, failedScan.phase)
        assertEquals(HomeDeviceDetail.SCAN_FAILED, failedScan.detailStatus)

        val recoveredNewScan = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.FAILED, transportFailure = BleFailure.PERMISSION,
            connectionFailure = BleFailure.PERMISSION, connectionRequested = true,
            scanRound = HomeScanRound().started(2)))
        assertEquals(HomeDevicePhase.SCANNING, recoveredNewScan.phase)
        assertEquals(HomeDeviceDetail.SCANNING, recoveredNewScan.detailStatus)
        assertTrue(recoveredNewScan.inProgress)

        val readyWithResidualFailure = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.READY, device = LaserDevicePhase.READY,
            connectionFailure = BleFailure.PERMISSION, reconnecting = true,
            scanRound = HomeScanRound().started(1).failed(1, BleFailure.PERMISSION)))
        assertEquals(HomeDevicePhase.READY, readyWithResidualFailure.phase)
        assertEquals(HomeDeviceDetail.READY, readyWithResidualFailure.detailStatus)
        assertTrue(readyWithResidualFailure.ready)
    }

    @Test fun availableActionsFollowHostGatingPolicies() {
        val androidSaved = projectHomeDevice(HomeDeviceInput(
            hasSavedDevice = true, permissionsGranted = true, allowScanWhenReady = true))
        assertTrue(androidSaved.actions.scan)
        assertTrue(androidSaved.actions.connectSaved)
        assertFalse(androidSaved.actions.disconnect)

        val unpermitted = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.FAILED, transportFailure = BleFailure.PERMISSION,
            hasSavedDevice = true, permissionsGranted = false))
        assertFalse(unpermitted.actions.connectSaved)
        assertFalse(unpermitted.actions.disconnect)

        val iosReady = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.READY, device = LaserDevicePhase.READY,
            allowScanWhenReady = false, allowDisconnectWhileActive = true))
        assertFalse(iosReady.actions.scan)
        assertTrue(iosReady.actions.disconnect)

        val iosBusy = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.SCANNING, busy = true,
            connectionRequested = true, allowScanWhenReady = false, allowDisconnectWhileActive = true))
        assertFalse(iosBusy.actions.scan)
        assertTrue(iosBusy.actions.disconnect)
    }

    @Test fun staleFailureDoesNotOverrideActiveConnectingProgress() {
        val presentation = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.CONNECTING, device = LaserDevicePhase.CONNECTING,
            deviceFailure = BleFailure.CONNECT, transportFailure = BleFailure.CONNECT))
        assertEquals(HomeDevicePhase.CONNECTING, presentation.phase)
        assertEquals(HomeDeviceDetail.CONNECTING, presentation.detailStatus)
        assertFalse(presentation.ready)
    }
}
