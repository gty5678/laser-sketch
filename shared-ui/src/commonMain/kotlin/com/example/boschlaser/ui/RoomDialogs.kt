package com.example.boschlaser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.geometry.RoomEdit
import com.example.boschlaser.shared.geometry.RoomQuantity
import com.example.boschlaser.shared.geometry.RoomRegion
import com.example.boschlaser.shared.geometry.formatRoomNumber
import com.example.boschlaser.shared.model.RoomLabel
import com.example.boschlaser.shared.model.RoomUnit

private fun RoomRegion.displayArea(unit: RoomUnit): String =
    "${formatRoomNumber(unit.area(areaSquareMeters))} ${unit.areaSymbol}"

private fun RoomRegion.displayQuantities(unit: RoomUnit): String =
    "${displayArea(unit)}  ·  ${formatRoomNumber(unit.length(perimeterMeters))} ${unit.symbol}"

data class RoomPropertyLabels(
    val title: String,
    val name: String,
    val unit: String,
    val invalid: String,
    val unresolved: String,
    val apply: String,
    val delete: String,
)

@Composable
fun RoomPropertiesPanel(
    target: RoomEdit,
    labels: RoomPropertyLabels,
    onSave: (String, RoomUnit) -> Boolean,
    onDelete: (String) -> Unit,
) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, shadowElevation = 4.dp) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(labels.title, style = MaterialTheme.typography.titleMedium)
            RoomPropertyEditor(target, labels, onSave, onDelete)
        }
    }
}

@Composable
fun RoomPropertiesDialog(
    target: RoomEdit,
    labels: RoomPropertyLabels,
    cancel: String,
    onSave: (String, RoomUnit) -> Boolean,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(labels.title) },
        text = {
            RoomPropertyEditor(target, labels, { name, unit -> onSave(name, unit).also { if (it) onDismiss() } },
                { onDelete(it); onDismiss() })
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(cancel) } },
    )
}

@Composable
private fun RoomPropertyEditor(
    target: RoomEdit,
    labels: RoomPropertyLabels,
    onSave: (String, RoomUnit) -> Boolean,
    onDelete: (String) -> Unit,
) {
    val saved = target.label
    val initialUnit = saved?.unit ?: RoomUnit.METERS
    var name by remember(saved?.id, saved?.name) { mutableStateOf(saved?.name.orEmpty()) }
    var unit by remember(saved?.id, initialUnit) { mutableStateOf(initialUnit) }
    var failed by remember(saved?.id) { mutableStateOf(false) }
    var unitsOpen by remember(saved?.id) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(target.region?.displayArea(unit) ?: labels.unresolved, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; failed = false },
                modifier = Modifier.weight(1f),
                label = { Text(labels.name) },
                singleLine = true,
                isError = failed,
                supportingText = if (failed) ({ Text(labels.invalid) }) else null,
            )
            Box {
                TextButton(onClick = { focus.clearFocus(); unitsOpen = true },
                    modifier = Modifier.semantics { contentDescription = labels.unit }) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(labels.unit, style = MaterialTheme.typography.labelSmall)
                        Text(unit.areaSymbol)
                    }
                }
                DropdownMenu(expanded = unitsOpen, onDismissRequest = { unitsOpen = false }) {
                    RoomUnit.entries.forEach { option ->
                        DropdownMenuItem(text = { Text(option.areaSymbol) }, onClick = {
                            unit = option
                            unitsOpen = false
                        })
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            saved?.let { TextButton(onClick = { focus.clearFocus(); onDelete(it.id) }) { Text(labels.delete) } }
            TextButton(
                enabled = name.isNotBlank() && name.length <= RoomLabel.MAX_NAME_LENGTH &&
                    (name.trim() != saved?.name || unit != initialUnit),
                onClick = { failed = !onSave(name, unit); if (!failed) focus.clearFocus() },
            ) { Text(labels.apply) }
        }
    }
}

@Composable
fun RoomQuantityDialog(
    rooms: List<RoomQuantity>,
    title: String,
    total: String,
    empty: String,
    unresolved: String,
    close: String,
    onEdit: (RoomEdit) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (rooms.isEmpty()) {
                    Text(empty)
                } else {
                    Text("$total ${formatRoomNumber(rooms.sumOf { it.region?.areaSquareMeters ?: 0.0 })} m²  ·  " +
                        "${formatRoomNumber(rooms.sumOf { it.region?.perimeterMeters ?: 0.0 })} m")
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(rooms, key = { it.label.id }) { room ->
                            TextButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onEdit(RoomEdit(room.label.anchor, room.label, room.region)) },
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(room.label.name)
                                    Text(room.region?.displayQuantities(room.label.unit) ?: unresolved)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(close) } },
    )
}
