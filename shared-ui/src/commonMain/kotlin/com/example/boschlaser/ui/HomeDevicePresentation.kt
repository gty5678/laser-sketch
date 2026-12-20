package com.example.boschlaser.ui

import com.example.boschlaser.shared.ble.BleFailure
import com.example.boschlaser.shared.ble.BlePhase
import com.example.boschlaser.shared.measurement.LaserDevicePhase

/** Read-only presentation of existing BLE transport/device state; never owns connection policy. */
enum class HomeDevicePhase {
    DISCONNECTED, SCANNING, CONNECTING, RECONNECTING, READY,
    PERMISSION_DENIED, BLUETOOTH_OFF, ERROR,
}

enum class HomeDeviceDetail {
    NONE, DISCONNECTED, SCANNING, CONNECTING, DISCOVERING, CONNECTED_INITIALIZING, SUBSCRIBING, READY,
    RECONNECTING, RECONNECT_TIMEOUT, PERMISSION_NEEDED, PERMISSION_GRANTED, BLUETOOTH_OFF,
    SCAN_EMPTY, CHOOSING_DEVICE, SCAN_FAILED, CONNECT_FAILED, DEVICE_DISCONNECTED,
    SERVICE_MISSING, SUBSCRIBE_FAILED, WRITE_FAILED, TIMEOUT, NOT_CONNECTED, INVALID_DEVICE,
    OVERFLOW, NO_SAVED_DEVICE, CONNECTION_CLOSED, TRYING_DEVICE,
}

data class HomeDeviceActions(val scan: Boolean, val connectSaved: Boolean, val disconnect: Boolean)

data class HomeDevicePresentation(
    val phase: HomeDevicePhase = HomeDevicePhase.DISCONNECTED,
    val displayName: String = "",
    val detailStatus: HomeDeviceDetail = HomeDeviceDetail.DISCONNECTED,
    val ready: Boolean = false,
    val actions: HomeDeviceActions = HomeDeviceActions(scan = true, connectSaved = false, disconnect = false),
    val inProgress: Boolean = false,
)

data class HomeDeviceInput(
    val bluetooth: BlePhase = BlePhase.DISCONNECTED,
    val transportFailure: BleFailure? = null,
    val device: LaserDevicePhase = LaserDevicePhase.DISCONNECTED,
    val deviceFailure: BleFailure? = null,
    val connectionFailure: BleFailure? = null,
    val busy: Boolean = false,
    val connectionRequested: Boolean = false,
    val permissionDenied: Boolean = false,
    val localNotice: HomeDeviceDetail = HomeDeviceDetail.NONE,
    val deviceName: String? = null,
    val savedName: String? = null,
    val hasSavedDevice: Boolean = false,
    val permissionsGranted: Boolean = true,
    val allowScanWhenReady: Boolean = true,
    val allowDisconnectWhileActive: Boolean = false,
)

fun homeDeviceDetailForFailure(failure: BleFailure): HomeDeviceDetail = when (failure) {
    BleFailure.PERMISSION -> HomeDeviceDetail.PERMISSION_NEEDED
    BleFailure.DISABLED -> HomeDeviceDetail.BLUETOOTH_OFF
    BleFailure.SCAN -> HomeDeviceDetail.SCAN_FAILED
    BleFailure.CONNECT -> HomeDeviceDetail.CONNECT_FAILED
    BleFailure.SERVICE -> HomeDeviceDetail.SERVICE_MISSING
    BleFailure.SUBSCRIBE -> HomeDeviceDetail.SUBSCRIBE_FAILED
    BleFailure.WRITE -> HomeDeviceDetail.WRITE_FAILED
    BleFailure.DISCONNECTED -> HomeDeviceDetail.DEVICE_DISCONNECTED
    BleFailure.TIMEOUT -> HomeDeviceDetail.TIMEOUT
    BleFailure.NOT_CONNECTED -> HomeDeviceDetail.NOT_CONNECTED
    BleFailure.INVALID_DEVICE -> HomeDeviceDetail.INVALID_DEVICE
    BleFailure.OVERFLOW -> HomeDeviceDetail.OVERFLOW
}

/**
 * Protocol readiness (`LaserDevicePhase.READY`) is the only source of truth for measurable state.
 * Stale transport/connection failures never override an active progress phase or a READY device.
 */
fun projectHomeDevice(input: HomeDeviceInput): HomeDevicePresentation {
    val displayName = input.deviceName?.takeIf { it.isNotBlank() }
        ?: input.savedName?.takeIf { it.isNotBlank() }
        ?: ""
    val ready = input.device == LaserDevicePhase.READY
    val actions = HomeDeviceActions(
        scan = !input.busy && (input.allowScanWhenReady || !ready),
        connectSaved = !ready && input.hasSavedDevice && input.permissionsGranted,
        disconnect = ready || (input.allowDisconnectWhileActive &&
            (input.bluetooth != BlePhase.DISCONNECTED || input.busy || input.connectionRequested)),
    )
    if (ready) return HomeDevicePresentation(
        HomeDevicePhase.READY, displayName, HomeDeviceDetail.READY, ready = true,
        actions = actions, inProgress = false,
    )

    val notice = input.localNotice
    val permissionFailure = input.permissionDenied ||
        notice == HomeDeviceDetail.PERMISSION_NEEDED ||
        (input.device == LaserDevicePhase.FAILED && input.deviceFailure == BleFailure.PERMISSION) ||
        (input.bluetooth == BlePhase.FAILED && input.transportFailure == BleFailure.PERMISSION) ||
        ((input.connectionRequested || input.connectionFailure != null) && input.connectionFailure == BleFailure.PERMISSION)
    if (permissionFailure) return HomeDevicePresentation(
        HomeDevicePhase.PERMISSION_DENIED, displayName, HomeDeviceDetail.PERMISSION_NEEDED,
        ready = false, actions = actions, inProgress = false,
    )

    val bluetoothOff = notice == HomeDeviceDetail.BLUETOOTH_OFF ||
        (input.device == LaserDevicePhase.FAILED && input.deviceFailure == BleFailure.DISABLED) ||
        (input.bluetooth == BlePhase.FAILED && input.transportFailure == BleFailure.DISABLED) ||
        ((input.connectionRequested || input.connectionFailure != null) && input.connectionFailure == BleFailure.DISABLED)
    if (bluetoothOff) return HomeDevicePresentation(
        HomeDevicePhase.BLUETOOTH_OFF, displayName, HomeDeviceDetail.BLUETOOTH_OFF,
        ready = false, actions = actions, inProgress = false,
    )

    if (notice == HomeDeviceDetail.SCAN_EMPTY) return HomeDevicePresentation(
        HomeDevicePhase.ERROR, displayName, HomeDeviceDetail.SCAN_EMPTY,
        ready = false, actions = actions, inProgress = false,
    )
    if (notice == HomeDeviceDetail.CHOOSING_DEVICE) return HomeDevicePresentation(
        HomeDevicePhase.CONNECTING, displayName, HomeDeviceDetail.CHOOSING_DEVICE,
        ready = false, actions = actions, inProgress = false,
    )
    if (notice == HomeDeviceDetail.RECONNECTING || notice == HomeDeviceDetail.RECONNECT_TIMEOUT) {
        val detail = if (notice == HomeDeviceDetail.RECONNECT_TIMEOUT) HomeDeviceDetail.RECONNECT_TIMEOUT
            else progressDetail(input) ?: HomeDeviceDetail.CONNECTING
        return HomeDevicePresentation(
            HomeDevicePhase.RECONNECTING, displayName, detail,
            ready = false, actions = actions, inProgress = true,
        )
    }

    val progress = progressDetail(input)
    val reconnecting = input.connectionRequested && input.bluetooth != BlePhase.SCANNING &&
        (input.connectionFailure != null || input.device == LaserDevicePhase.FAILED)
    if (reconnecting) {
        val detail = input.connectionFailure?.let(::homeDeviceDetailForFailure)
            ?: input.deviceFailure?.let(::homeDeviceDetailForFailure)
            ?: progress ?: HomeDeviceDetail.CONNECTING
        return HomeDevicePresentation(
            HomeDevicePhase.RECONNECTING, displayName, detail,
            ready = false, actions = actions, inProgress = true,
        )
    }
    if (progress != null) return HomeDevicePresentation(
        if (progress == HomeDeviceDetail.SCANNING) HomeDevicePhase.SCANNING else HomeDevicePhase.CONNECTING,
        displayName, progress, ready = false, actions = actions, inProgress = true,
    )
    if (notice == HomeDeviceDetail.CONNECTING || notice == HomeDeviceDetail.TRYING_DEVICE) {
        return HomeDevicePresentation(
            HomeDevicePhase.CONNECTING, displayName, notice,
            ready = false, actions = actions, inProgress = true,
        )
    }
    if (notice == HomeDeviceDetail.PERMISSION_GRANTED) return HomeDevicePresentation(
        HomeDevicePhase.CONNECTING, displayName, HomeDeviceDetail.PERMISSION_GRANTED,
        ready = false, actions = actions, inProgress = false,
    )

    val failure = when {
        input.device == LaserDevicePhase.FAILED ->
            input.deviceFailure ?: input.transportFailure ?: input.connectionFailure
        input.bluetooth == BlePhase.FAILED ->
            input.transportFailure ?: input.deviceFailure ?: input.connectionFailure
        input.connectionFailure != null && !input.connectionRequested -> input.connectionFailure
        else -> null
    }
    if (failure != null) {
        val detail = homeDeviceDetailForFailure(failure)
        val phase = when (detail) {
            HomeDeviceDetail.PERMISSION_NEEDED -> HomeDevicePhase.PERMISSION_DENIED
            HomeDeviceDetail.BLUETOOTH_OFF -> HomeDevicePhase.BLUETOOTH_OFF
            else -> HomeDevicePhase.ERROR
        }
        return HomeDevicePresentation(phase, displayName, detail, ready = false, actions = actions, inProgress = false)
    }
    if (notice != HomeDeviceDetail.NONE) {
        val phase = when (notice) {
            HomeDeviceDetail.DISCONNECTED, HomeDeviceDetail.CONNECTION_CLOSED,
            HomeDeviceDetail.NO_SAVED_DEVICE, HomeDeviceDetail.DEVICE_DISCONNECTED -> HomeDevicePhase.DISCONNECTED
            else -> HomeDevicePhase.ERROR
        }
        return HomeDevicePresentation(phase, displayName, notice, ready = false, actions = actions, inProgress = false)
    }
    return HomeDevicePresentation(
        HomeDevicePhase.DISCONNECTED, displayName, HomeDeviceDetail.DISCONNECTED,
        ready = false, actions = actions, inProgress = false,
    )
}

private fun progressDetail(input: HomeDeviceInput): HomeDeviceDetail? = when {
    input.bluetooth == BlePhase.SCANNING -> HomeDeviceDetail.SCANNING
    input.bluetooth == BlePhase.CONNECTING -> HomeDeviceDetail.CONNECTING
    input.bluetooth == BlePhase.DISCOVERING -> HomeDeviceDetail.DISCOVERING
    input.bluetooth == BlePhase.CONNECTED -> HomeDeviceDetail.CONNECTED_INITIALIZING
    input.bluetooth == BlePhase.SUBSCRIBING -> HomeDeviceDetail.SUBSCRIBING
    input.bluetooth == BlePhase.READY && input.device == LaserDevicePhase.CONNECTING ->
        HomeDeviceDetail.CONNECTED_INITIALIZING
    input.device == LaserDevicePhase.CONNECTING -> HomeDeviceDetail.CONNECTING
    else -> null
}
