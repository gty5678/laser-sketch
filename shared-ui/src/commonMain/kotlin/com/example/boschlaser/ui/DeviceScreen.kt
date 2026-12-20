package com.example.boschlaser.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Ready means protocol initialization completed; permission and discovery remain host responsibilities. */
data class DeviceScreenState(val status: String, val device: String, val connected: Boolean = false, val canConnectSaved: Boolean = false)
data class DeviceLabels(val title: String, val scan: String, val connectSaved: String, val disconnect: String)

@Composable
fun DeviceScreen(state: DeviceScreenState, labels: DeviceLabels,
    onScan: () -> Unit, onConnectSaved: () -> Unit, onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
    candidates: List<String> = emptyList(),
    onSelectCandidate: (Int) -> Unit = {}) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(Modifier.fillMaxWidth().testTag("device-status-card"),
            shape = RoundedCornerShape(12.dp),
            color = if (state.connected) UiTokens.SelectedContainer else UiTokens.Neutral) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(state.status, modifier = Modifier.testTag("device-status"),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (state.connected) UiTokens.OnSelectedContainer else UiTokens.OnSurface)
                if (state.device.isNotBlank()) {
                    Text(state.device, modifier = Modifier.testTag("device-name"),
                        style = MaterialTheme.typography.bodyMedium, color = UiTokens.SecondaryText)
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = maxWidth < 360.dp || LocalDensity.current.fontScale > 1.3f
            val scan: @Composable (Modifier) -> Unit = { modifier ->
                if (state.connected) {
                    OutlinedButton(onClick = onScan, modifier = modifier.heightIn(min = 48.dp).testTag("device-scan")) {
                        Text(labels.scan, maxLines = 2)
                    }
                } else {
                    Button(onClick = onScan, modifier = modifier.heightIn(min = 48.dp).testTag("device-scan")) {
                        Text(labels.scan, maxLines = 2)
                    }
                }
            }
            val connectSaved: @Composable (Modifier) -> Unit = { modifier ->
                OutlinedButton(onClick = onConnectSaved,
                    enabled = state.canConnectSaved && !state.connected,
                    modifier = modifier.heightIn(min = 48.dp).testTag("device-connect-saved")) {
                    Text(labels.connectSaved, maxLines = 2)
                }
            }
            val disconnect: @Composable (Modifier) -> Unit = { modifier ->
                if (state.connected) {
                    Button(onClick = onDisconnect, enabled = state.connected,
                        modifier = modifier.heightIn(min = 48.dp).testTag("device-disconnect")) {
                        Text(labels.disconnect, maxLines = 2)
                    }
                } else {
                    OutlinedButton(onClick = onDisconnect, enabled = state.connected,
                        modifier = modifier.heightIn(min = 48.dp).testTag("device-disconnect")) {
                        Text(labels.disconnect, maxLines = 2)
                    }
                }
            }
            if (stacked) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    scan(Modifier.fillMaxWidth())
                    connectSaved(Modifier.fillMaxWidth())
                    disconnect(Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    scan(Modifier.weight(1f))
                    connectSaved(Modifier.weight(1f))
                    disconnect(Modifier.weight(1f))
                }
            }
        }
        if (candidates.isNotEmpty()) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                candidates.forEachIndexed { index, label ->
                    OutlinedButton(onClick = { onSelectCandidate(index) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .testTag("device-candidate-$index")) {
                        Text(label, maxLines = 2)
                    }
                }
            }
        }
    }
}
