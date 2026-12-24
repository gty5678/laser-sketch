package com.example.boschlaser

import android.content.Context
import android.os.SystemClock
import com.example.boschlaser.platform.AndroidBleTransport
import com.example.boschlaser.shared.ble.*
import com.example.boschlaser.shared.bosch.BoschLaserDevice
import com.example.boschlaser.shared.measurement.MeasurementRecord
import com.example.boschlaser.shared.measurement.LaserDevicePhase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Read-only typed projection of the existing transport/device state flows. */
data class BleManagerState(
    val transportPhase: BlePhase = BlePhase.DISCONNECTED,
    val transportFailure: BleFailure? = null,
    val devicePhase: LaserDevicePhase = LaserDevicePhase.DISCONNECTED,
    val deviceFailure: BleFailure? = null,
)

/** Host-facing BLE controller used by MainActivity; injected in Activity integration tests. */
interface BoschBleController {
    val connectionState: kotlinx.coroutines.flow.StateFlow<BleManagerState>
    val savedAddress: String?
    val savedName: String?
    val isConnected: Boolean
    fun scanAndConnect(scanId: Long)
    fun connectSaved(): Boolean
    fun connectAddress(address: String)
    fun disconnect()
    fun send(payload: ByteArray): Boolean
    fun close()
}

/** Android host compatibility controller; protocol and GATT live below this boundary. */
class BoschBleManager(context: Context, private val listener: Listener) : BoschBleController {
    data class ScanCandidate(val name: String, val address: String, val rssi: Int, val advertisedServices: List<String>) {
        val displayText: String get() = "$name  ·  $address  ·  ${rssi} dBm"
    }
    interface Listener {
        fun onConnectionStatus(message: String)
        /** [sessionId] identifies one READY connection; delayed callbacks from older sessions stay stale. */
        fun onConnected(name: String, address: String, sessionId: Long = 0L)
        fun onDisconnected(sessionId: Long = 0L)
        fun onMeasurement(measurement: MeasurementRecord)
        fun onScanCandidates(devices: List<ScanCandidate>, scanId: Long)
        fun onError(message: String, scanId: Long = 0L, sessionId: Long = 0L)
        fun onScanEmpty(scanId: Long) {}
        fun onScanMatched(scanId: Long) {}
        fun onBleFailure(reason: BleFailure, scanId: Long = 0L, sessionId: Long = 0L) {}
    }
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences("bosch_glm", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val transport = AndroidBleTransport(appContext)
    private val device = BoschLaserDevice(transport, scope, System::currentTimeMillis, SystemClock::elapsedRealtime)
    private var operation: Job? = null
    private var operationGeneration = 0L
    private var nextConnectionSession = 0L
    private var activeConnectionSession = 0L
    private var connectedId: String? = null
    private var closed = false
    override val savedAddress: String? get() = preferences.getString("address", null)
    override val savedName: String? get() = preferences.getString("name", null)
    override val isConnected: Boolean get() = device.state.value.phase == LaserDevicePhase.READY
    private val mutableConnectionState = MutableStateFlow(BleManagerState(
        transport.state.value.phase, transport.state.value.failure,
        device.state.value.phase, device.state.value.failure))
    override val connectionState = mutableConnectionState.asStateFlow()
    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            transport.state.collect { state ->
                mutableConnectionState.update {
                    it.copy(transportPhase = state.phase, transportFailure = state.failure)
                }
                val resource = when (state.phase) {
                    BlePhase.SCANNING -> R.string.ble_scanning
                    BlePhase.CONNECTING -> R.string.ble_connecting
                    BlePhase.DISCOVERING -> R.string.ble_discovering
                    BlePhase.SUBSCRIBING -> R.string.ble_subscribing
                    BlePhase.CONNECTED -> R.string.ble_service_found
                    else -> null
                }
                if (resource != null) status(resource)
            }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            device.state.collect { state ->
                mutableConnectionState.update {
                    it.copy(devicePhase = state.phase, deviceFailure = state.failure)
                }
                if (state.phase == LaserDevicePhase.READY && connectedId != state.deviceId) {
                    val current = transport.state.value.device ?: return@collect
                    connectedId = current.id
                    activeConnectionSession = ++nextConnectionSession
                    val name = current.name ?: appContext.getString(R.string.ble_default_device)
                    preferences.edit().putString("address", current.id).putString("name", name).apply()
                    listener.onConnected(name, current.id, activeConnectionSession)
                } else if (state.phase != LaserDevicePhase.READY && connectedId != null) {
                    connectedId = null
                    val session = activeConnectionSession
                    activeConnectionSession = 0L
                    listener.onDisconnected(session)
                }
                if (state.phase == LaserDevicePhase.FAILED && connectedId != null) {
                    state.failure?.let { report(BleException(it), sessionId = activeConnectionSession) }
                }
            }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            device.events.collect { event ->
                val item = event.measurement ?: return@collect
                listener.onMeasurement(MeasurementRecord(item, event.frame))
            }
        }
    }
    override fun scanAndConnect(scanId: Long) = startOperation(scanId) {
        val devices = transport.scan { BoschLaserDevice.matches(it, savedAddress) }
        val matched = devices.firstOrNull { BoschLaserDevice.matches(it, savedAddress) }
        if (matched != null) { listener.onScanMatched(scanId); device.connect(matched) }
        else if (devices.isEmpty()) { status(R.string.ble_scan_empty); listener.onScanEmpty(scanId) }
        else {
            status(R.string.ble_choose_device)
            listener.onScanCandidates(devices.map { ScanCandidate(it.name ?: appContext.getString(R.string.ble_unnamed),
                it.id, it.rssi ?: 0, it.advertisedServices) }, scanId)
        }
    }
    override fun connectSaved(): Boolean {
        val address = savedAddress ?: return false
        connectAddress(address, savedName)
        return true
    }
    override fun connectAddress(address: String) = connectAddress(address, null)
    private fun connectAddress(address: String, name: String?) = startOperation { device.connect(BleDevice(address, name)) }
    override fun disconnect() {
        operationGeneration++
        operation?.cancel()
        transport.close()
    }
    override fun send(payload: ByteArray): Boolean {
        if (!isConnected || closed) { report(BleException(BleFailure.NOT_CONNECTED)); return false }
        val token = operationGeneration
        val session = activeConnectionSession
        scope.launch { perform(token, null, session) { device.send(payload.copyOf()) } }
        return true
    }
    override fun close() {
        closed = true
        disconnect()
        device.close()
        scope.cancel()
    }
    private fun startOperation(scanId: Long? = null, action: suspend () -> Unit) {
        if (closed) return
        val token = ++operationGeneration
        val previous = operation
        previous?.cancel()
        transport.close()
        operation = scope.launch {
            previous?.join()
            if (token != operationGeneration) return@launch
            perform(token, scanId, null, action)
        }
    }
    private suspend fun perform(token: Long, scanId: Long?, sessionId: Long?, action: suspend () -> Unit) {
        try { action() }
        catch (failure: CancellationException) { throw failure }
        catch (failure: BleException) { report(failure, scanId, sessionId ?: activeConnectionSession, token) }
        catch (failure: SecurityException) { report(BleException(BleFailure.PERMISSION), scanId, sessionId ?: activeConnectionSession, token) }
    }
    private fun status(resource: Int) { listener.onConnectionStatus(appContext.getString(resource)) }
    private fun report(failure: BleException, scanId: Long? = null, sessionId: Long = 0L,
        operationToken: Long? = null) {
        if (operationToken != null && operationToken != operationGeneration) return
        val resource = when (failure.reason) {
            BleFailure.PERMISSION -> R.string.ble_permission_required
            BleFailure.DISABLED -> R.string.ble_disabled
            BleFailure.SCAN -> R.string.ble_scan_failed
            BleFailure.CONNECT -> R.string.ble_connect_failed
            BleFailure.SERVICE -> R.string.ble_service_missing
            BleFailure.SUBSCRIBE -> R.string.ble_subscribe_failed
            BleFailure.WRITE -> R.string.ble_write_failed
            BleFailure.TIMEOUT -> R.string.ble_timeout
            BleFailure.INVALID_DEVICE -> R.string.ble_invalid_device
            BleFailure.OVERFLOW -> R.string.ble_notification_overflow
            BleFailure.DISCONNECTED, BleFailure.NOT_CONNECTED -> R.string.ble_not_connected
        }
        listener.onBleFailure(failure.reason, scanId ?: 0L, sessionId)
        listener.onError(appContext.getString(resource), scanId ?: 0L, sessionId)
    }
}
