@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.boschlaser.ui

import com.example.boschlaser.shared.ble.*
import com.example.boschlaser.shared.bosch.BoschLaserDevice
import com.example.boschlaser.shared.measurement.*
import com.example.boschlaser.shared.model.Project
import com.example.boschlaser.shared.storage.ProjectService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import platform.Foundation.*
import platform.UIKit.*

internal class IosAppServices(
    private val storageRoot: String? = null,
    bleBackend: IosBleBackend = IosBleTransport(),
    scopeOverride: CoroutineScope? = null,
    /** Test seam invoked before the default measurement save; production leaves it null. */
    private val beforeMeasurementSave: (suspend (MeasurementRecord) -> Unit)? = null,
) {
    val preferences = storageRoot?.let { NSUserDefaults(suiteName = "LaserSketchUITest.${it.substringAfterLast('-')}") } ?: NSUserDefaults.standardUserDefaults
    val scope = scopeOverride ?: CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store = IosProjectStore(storageRoot?.let { "$it/projects" })
    val projects = ProjectService(IosProjectRepository(store), ::now, ::uuid)
    private val accepted = mutableSetOf<Job>()
    val transport: IosBleBackend = bleBackend
    val device = BoschLaserDevice(transport, scope, ::now, { (NSProcessInfo.processInfo.systemUptime * 1000).toLong() }, ::uuid)
    val measurements = IosMeasurementRepository(storageRoot?.let { "$it/measurements.json" })
    /** App-level readiness, connection session and single post-save acquisition outcome stream. */
    val acquisition = MeasurementAcquisitionState()
    val failure = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val connectionFailure = MutableStateFlow<BleFailure?>(null)
    val scanRound = MutableStateFlow(HomeScanRound())
    val reconnecting = MutableStateFlow(false)
    private var scanOperation = 0L
    private var wanted: BleDevice? = if (storageRoot == null) preferences.stringForKey("laserDevice")?.let { BleDevice(it) } else null
    val connectionRequested = MutableStateFlow(wanted != null)
    private var foreground = true
    private var reconnect: Job? = null
    private var scanJob: Job? = null
    private val connectionActions = Mutex()
    private val observers = mutableListOf<Any>()
    private var eventsJob: Job? = null
    private var closed = false
    private lateinit var saveQueue: MeasurementSaveQueue
    init {
        storageRoot?.let { check(NSFileManager.defaultManager.createDirectoryAtPath(it, true, null, null)) }
        if (storageRoot == null) {
            val documents = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).first() as String
            check(NSFileManager.defaultManager.createDirectoryAtPath("$documents/Exports", true, null, null))
        }
        saveQueue = MeasurementSaveQueue(acquisition, save = { record ->
            beforeMeasurementSave?.invoke(record)
            measurements.save(record)
        }, scope = scope, onFailure = { failure.value = label("storage_error") })
        scope.launch {
            try { saveQueue.execute { measurements.refresh() } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { failure.value = label("storage_error") }
        }
        scope.launch {
            device.state.collect { state ->
                when (state.phase) {
                    LaserDevicePhase.READY -> {
                        acquisition.onReady()
                        if (scanRound.value.outcome != HomeScanOutcome.IDLE) {
                            scanRound.value = HomeScanRound(operation = ++scanOperation, outcome = HomeScanOutcome.CANCELLED)
                        }
                    }
                    LaserDevicePhase.CONNECTING -> acquisition.onConnecting()
                    LaserDevicePhase.FAILED -> acquisition.onFailed()
                    LaserDevicePhase.DISCONNECTED -> acquisition.onDisconnected()
                }
            }
        }
        eventsJob = scope.launch {
            device.events.collect { event -> event.measurement?.let { measurement ->
                // Reserve at arrival before the serial writer can suspend on the previous save.
                saveQueue.receive(MeasurementRecord(measurement, event.frame))
            } }
        }
        observers += NSNotificationCenter.defaultCenter.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, NSOperationQueue.mainQueue) {
            foreground = false; scanJob?.cancel()
            if (scanRound.value.outcome == HomeScanOutcome.SCANNING) scanRound.value = scanRound.value.cancelled()
            scope.launch { connectionActions.withLock { stopReconnect(); device.disconnect() } }
        }
        observers += NSNotificationCenter.defaultCenter.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) {
            foreground = true
            scope.launch { connectionActions.withLock { startReconnect() } }
        }
        startReconnect()
    }
    fun run(action: suspend () -> Unit): Job = scope.launch {
        try { action() } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { failure.value = if (error is BleException) label("ble_${error.reason.name.lowercase()}") else label("operation_failed") }
    }
    /** History mutations share the live-save serial queue so acceptance order is preserved. */
    fun clearMeasurements() = run { saveQueue.execute { measurements.clear() } }
    fun deleteMeasurement(id: String) = run { saveQueue.execute { measurements.delete(id) } }
    /** Accepted saves survive page disposal; a background task grants time on app suspension. */
    fun persist(action: suspend () -> Project, onSaved: (Project) -> Unit) {
        lateinit var job: Job
        val background = UIApplication.sharedApplication.beginBackgroundTaskWithExpirationHandler { job.cancel() }
        job = scope.launch(start = CoroutineStart.LAZY) {
            try { onSaved(action()) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { failure.value = label("storage_error") }
            finally { if (background != UIBackgroundTaskInvalid) UIApplication.sharedApplication.endBackgroundTask(background) }
        }
        accepted += job
        job.invokeOnCompletion { accepted.remove(job) }
        job.start()
    }
    private suspend fun stopReconnect() {
        val previous = reconnect
        reconnect = null
        reconnecting.value = false
        previous?.cancelAndJoin()
    }
    fun scan() {
        val operation = ++scanOperation
        scanRound.value = HomeScanRound().started(operation)
        connectionFailure.value = null
        scanJob?.cancel()
        scanJob = scope.launch {
            try {
                connectionActions.withLock {
                    stopReconnect()
                    device.disconnect()
                    busy.value = true
                    val devices = try { transport.scan() } finally { busy.value = false }
                    scanRound.value = scanRound.value.completed(operation, devices.size)
                }
            } catch (cancelled: CancellationException) {
                if (scanRound.value.operation == operation) {
                    scanRound.value = scanRound.value.cancelled(operation)
                }
                throw cancelled
            } catch (error: Exception) {
                if (scanRound.value.operation == operation) {
                    val reason = (error as? BleException)?.reason ?: BleFailure.SCAN
                    scanRound.value = scanRound.value.failed(operation, reason)
                    failure.value = if (error is BleException) label("ble_${reason.name.lowercase()}") else label("operation_failed")
                }
            }
        }
    }
    fun connect(target: BleDevice) {
        scanRound.value = HomeScanRound(operation = ++scanOperation, outcome = HomeScanOutcome.CANCELLED)
        connectionFailure.value = null
        scanJob?.cancel()
        run { connectionActions.withLock {
            stopReconnect()
            device.disconnect()
            wanted = target
            connectionRequested.value = true
            preferences.setObject(target.id, "laserDevice")
            startReconnect()
        } }
    }
    fun disconnect() {
        scanRound.value = HomeScanRound(operation = ++scanOperation, outcome = HomeScanOutcome.CANCELLED)
        scanJob?.cancel()
        run { connectionActions.withLock {
            stopReconnect()
            connectionFailure.value = null
            wanted = null
            connectionRequested.value = false
            preferences.removeObjectForKey("laserDevice")
            device.disconnect()
        } }
    }
    private fun startReconnect() {
        if (reconnect?.isActive == true || !foreground || wanted == null) return
        reconnecting.value = true
        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            var attempt = 0
            while (isActive && foreground && wanted != null) {
                if (device.state.value.phase != LaserDevicePhase.READY) {
                    busy.value = true
                    try { device.connect(checkNotNull(wanted)); attempt = 0; connectionFailure.value = null }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { attempt++; connectionFailure.value = (error as? BleException)?.reason ?: BleFailure.CONNECT }
                    finally { busy.value = false }
                }
                delay(if (attempt > 2) 10_000 else 2_000)
            }
        }
        reconnect = job
        job.invokeOnCompletion {
            if (reconnect === job) {
                reconnect = null
                reconnecting.value = false
            }
        }
        job.start()
    }
    fun close() {
        if (closed) return
        closed = true
        acquisition.onDisconnected()
        // Stop new BLE events before closing the queue so nothing is accepted during shutdown.
        eventsJob?.cancel()
        observers.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) }; observers.clear()
        scanRound.value = HomeScanRound(operation = ++scanOperation, outcome = HomeScanOutcome.CANCELLED)
        scanJob?.cancel()
        scope.launch {
            try {
                // Normal dispose drains accepted measurements before the shared scope is cancelled.
                if (::saveQueue.isInitialized && !saveQueue.close(CLOSE_DRAIN_TIMEOUT_MS)) {
                    failure.value = label("storage_error")
                }
                accepted.toList().joinAll()
                connectionActions.withLock { stopReconnect(); device.disconnect() }
            }
            finally { device.close(); scope.cancel() }
        }
    }

    private companion object {
        const val CLOSE_DRAIN_TIMEOUT_MS = 5_000L
    }
}
