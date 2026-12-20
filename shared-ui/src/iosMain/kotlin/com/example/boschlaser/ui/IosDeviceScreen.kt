package com.example.boschlaser.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.ble.BlePhase
import com.example.boschlaser.shared.measurement.LaserDevicePhase
import com.example.boschlaser.shared.measurement.MeasurementCsv

internal fun iosHomeDeviceDetailLabel(detail: HomeDeviceDetail): String = when (detail) {
    HomeDeviceDetail.NONE, HomeDeviceDetail.DISCONNECTED, HomeDeviceDetail.NO_SAVED_DEVICE ->
        label("ble_phase_disconnected")
    HomeDeviceDetail.SCANNING -> label("ble_phase_scanning")
    HomeDeviceDetail.CHOOSING_DEVICE -> label("home_device_awaiting_choice")
    HomeDeviceDetail.SCAN_EMPTY -> label("home_device_scan_empty")
    HomeDeviceDetail.CONNECTING, HomeDeviceDetail.TRYING_DEVICE,
    HomeDeviceDetail.RECONNECTING, HomeDeviceDetail.PERMISSION_GRANTED -> label("ble_phase_connecting")
    HomeDeviceDetail.DISCOVERING -> label("ble_phase_discovering")
    HomeDeviceDetail.CONNECTED_INITIALIZING -> label("ble_phase_connected")
    HomeDeviceDetail.SUBSCRIBING -> label("ble_phase_subscribing")
    HomeDeviceDetail.READY -> label("ble_phase_ready")
    HomeDeviceDetail.RECONNECT_TIMEOUT, HomeDeviceDetail.TIMEOUT -> label("ble_timeout")
    HomeDeviceDetail.PERMISSION_NEEDED -> label("ble_permission")
    HomeDeviceDetail.BLUETOOTH_OFF -> label("ble_disabled")
    HomeDeviceDetail.SCAN_FAILED -> label("ble_scan")
    HomeDeviceDetail.CONNECT_FAILED -> label("ble_connect")
    HomeDeviceDetail.DEVICE_DISCONNECTED, HomeDeviceDetail.CONNECTION_CLOSED -> label("ble_disconnected")
    HomeDeviceDetail.SERVICE_MISSING -> label("ble_service")
    HomeDeviceDetail.SUBSCRIBE_FAILED -> label("ble_subscribe")
    HomeDeviceDetail.WRITE_FAILED -> label("ble_write")
    HomeDeviceDetail.NOT_CONNECTED -> label("ble_not_connected")
    HomeDeviceDetail.INVALID_DEVICE -> label("ble_invalid_device")
    HomeDeviceDetail.OVERFLOW -> label("ble_overflow")
}

@Composable
internal fun IosDevicePanel(services: IosAppServices, presentation: HomeDevicePresentation) {
    val state by services.transport.state.collectAsState()
    val device by services.device.state.collectAsState()
    val found by services.transport.found.collectAsState()
    val busy by services.busy.collectAsState()
    val connectionRequested by services.connectionRequested.collectAsState()
    val scanRound by services.scanRound.collectAsState()
    val errorPhase = presentation.phase == HomeDevicePhase.PERMISSION_DENIED ||
        presentation.phase == HomeDevicePhase.BLUETOOTH_OFF || presentation.phase == HomeDevicePhase.ERROR
    val controlShape = RoundedCornerShape(UiTokens.Sizes.controlCorner)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(UiTokens.Spacing.medium)) {
        Surface(
            Modifier.fillMaxWidth().testTag("device-status-card"),
            shape = RoundedCornerShape(UiTokens.Sizes.corner),
            color = if (presentation.ready) UiTokens.SelectedContainer else UiTokens.Surface,
            border = BorderStroke(1.dp, if (presentation.ready) UiTokens.Primary else UiTokens.CardBorder),
            shadowElevation = 0.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(iosHomeDeviceDetailLabel(presentation.detailStatus),
                    modifier = Modifier.testTag("device-status"), style = MaterialTheme.typography.titleMedium,
                    color = when {
                        errorPhase -> UiTokens.Danger
                        presentation.ready -> UiTokens.OnSelectedContainer
                        else -> UiTokens.OnSurface
                    })
                val name = state.device?.name.orEmpty()
                val address = state.device?.id.orEmpty()
                if (name.isNotBlank() || address.isNotBlank()) {
                    Text(listOf(name, address).filter { it.isNotBlank() }.joinToString(" · "),
                        modifier = Modifier.testTag("device-name"), style = MaterialTheme.typography.bodyMedium,
                        color = UiTokens.SecondaryText)
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = maxWidth < 360.dp || LocalDensity.current.fontScale > 1.3f
            val scan: @Composable (Modifier) -> Unit = { modifier ->
                if (device.phase == LaserDevicePhase.READY) {
                    OutlinedButton(enabled = !busy && device.phase != LaserDevicePhase.READY, onClick = services::scan,
                        shape = controlShape,
                        modifier = modifier.heightIn(min = 48.dp).testTag("device-scan")) { Text(label("scan"), maxLines = 2) }
                } else {
                    Button(enabled = !busy && device.phase != LaserDevicePhase.READY, onClick = services::scan,
                        shape = controlShape,
                        modifier = modifier.heightIn(min = 48.dp).testTag("device-scan")) { Text(label("scan"), maxLines = 2) }
                }
            }
            val disconnect: @Composable (Modifier) -> Unit = { modifier ->
                OutlinedButton(enabled = state.phase != BlePhase.DISCONNECTED || busy || connectionRequested,
                    onClick = services::disconnect, shape = controlShape,
                    modifier = modifier.heightIn(min = 48.dp).testTag("device-disconnect")) { Text(label("disconnect"), maxLines = 2) }
            }
            if (stacked) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    scan(Modifier.fillMaxWidth())
                    disconnect(Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    scan(Modifier.weight(1f))
                    disconnect(Modifier.weight(1f))
                }
            }
        }
        // Only the active scan round may offer candidates; selecting one ends the round and removes the list.
        if (scanRound.outcome == HomeScanOutcome.AWAITING_CHOICE) {
            found.forEachIndexed { index, target ->
                Button(enabled = !busy, onClick = { services.connect(target) }, shape = controlShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = UiTokens.Sizes.touchTarget)
                        .testTag("device-candidate-$index")) {
                    Text(target.name ?: label("bosch_device"), maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun IosMeasurementPanel(services: IosAppServices, platform: IosPlatform) {
    val records by services.measurements.records.collectAsState()
    val device by services.device.state.collectAsState()
    val rows = records.asReversed().map { record ->
        val item = record.measurement
        val operation = record.legacyOperation ?: label(when (item.operation) {
            com.example.boschlaser.shared.bosch.MeasurementOperation.ADD -> "operation_add"
            com.example.boschlaser.shared.bosch.MeasurementOperation.SUBTRACT -> "operation_subtract"
            null -> "operation_distance"
        })
        val total = item.accumulatedMm?.let { label("measurement_total").replace("%1\$s", decimal(it)) }.orEmpty()
        MeasurementRowState(item.id, millimeters(item.valueMm), "${iosTimeLabel(item.timestamp)} · $operation$total")
    }
    var confirmClear by remember { mutableStateOf(false) }
    MeasurementScreen(rows,
        records.lastOrNull()?.let { millimeters(it.measurement.valueMm) }
            ?: label("measurement_distance_empty"), device.phase == LaserDevicePhase.READY,
        MeasurementLabels(label("current_measurement"), label("history"), label("measure"), label("clear"), label("export_csv"),
            label("empty_measurements"), label("delete"), label("undo"), label("pending_delete")),
        moreLabel = { label("more") }, onMeasure = { services.run { services.device.measure() } },
        onClear = { confirmClear = true },
        onDelete = { id -> services.run { services.measurements.delete(id) } }, onExport = {
            services.run {
                val text = StringBuilder()
                MeasurementCsv.write(records, listOf("csv_index", "csv_time", "csv_operation", "csv_mm", "csv_m", "csv_total", "csv_raw").map(::label),
                    time = { it.toString() }, operation = { it.measurement.operation?.name.orEmpty() },
                    decimal = ::fixedDecimal, append = { text.append(it) })
                platform.share(text.toString().encodeToByteArray(), "csv")
            }
        })
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false },
        title = { Text(label("measurement_clear_title")) },
        text = { Text(label("measurement_clear_message")) },
        confirmButton = { TextButton(onClick = {
            confirmClear = false
            services.run { services.measurements.clear() }
        }) { Text(label("clear")) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(label("cancel")) } })
}
