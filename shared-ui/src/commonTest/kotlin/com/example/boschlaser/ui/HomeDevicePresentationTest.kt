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

    @Test fun iosReconnectFailureStaysReconnectingUntilProtocolReady() {
        val reconnecting = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.CONNECTING, device = LaserDevicePhase.CONNECTING,
            connectionFailure = BleFailure.CONNECT, connectionRequested = true,
            allowScanWhenReady = false, allowDisconnectWhileActive = true))
        assertEquals(HomeDevicePhase.RECONNECTING, reconnecting.phase)
        assertEquals(HomeDeviceDetail.CONNECT_FAILED, reconnecting.detailStatus)
        assertTrue(reconnecting.inProgress)
        assertFalse(reconnecting.ready)

        val betweenAttempts = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.FAILED, device = LaserDevicePhase.FAILED,
            connectionFailure = BleFailure.TIMEOUT, connectionRequested = true,
            allowScanWhenReady = false, allowDisconnectWhileActive = true))
        assertEquals(HomeDevicePhase.RECONNECTING, betweenAttempts.phase)
        assertEquals(HomeDeviceDetail.TIMEOUT, betweenAttempts.detailStatus)

        val ready = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.READY, device = LaserDevicePhase.READY,
            connectionFailure = BleFailure.CONNECT, connectionRequested = true,
            allowScanWhenReady = false, allowDisconnectWhileActive = true))
        assertEquals(HomeDevicePhase.READY, ready.phase)
        assertTrue(ready.ready)
    }

    @Test fun scanningIgnoresStaleConnectionFailure() {
        val presentation = projectHomeDevice(HomeDeviceInput(
            bluetooth = BlePhase.SCANNING, connectionFailure = BleFailure.CONNECT,
            connectionRequested = true, allowScanWhenReady = false, allowDisconnectWhileActive = true))
        assertEquals(HomeDevicePhase.SCANNING, presentation.phase)
        assertEquals(HomeDeviceDetail.SCANNING, presentation.detailStatus)
        assertTrue(presentation.inProgress)
    }

    @Test fun localScanOutcomesAndCandidateWaitingAreExplicit() {
        val empty = projectHomeDevice(HomeDeviceInput(localNotice = HomeDeviceDetail.SCAN_EMPTY))
        assertEquals(HomeDevicePhase.ERROR, empty.phase)
        assertEquals(HomeDeviceDetail.SCAN_EMPTY, empty.detailStatus)

        val candidates = projectHomeDevice(HomeDeviceInput(localNotice = HomeDeviceDetail.CHOOSING_DEVICE))
        assertEquals(HomeDevicePhase.CONNECTING, candidates.phase)
        assertEquals(HomeDeviceDetail.CHOOSING_DEVICE, candidates.detailStatus)
        assertFalse(candidates.inProgress)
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
