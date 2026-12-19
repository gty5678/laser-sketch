package com.example.boschlaser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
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
import com.example.boschlaser.shared.model.RoomLabel
import com.example.boschlaser.shared.model.RoomUnit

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
    onDelete: (() -> Unit)? = null,
) {
    val draft = rememberRoomPropertyDraft(target)
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, shadowElevation = 4.dp) {
        CompactPropertyPanel {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(propertyPanelTightSpacing)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(labels.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (onDelete != null && target.label != null) {
                        IconButton(onClick = onDelete, modifier = Modifier.semantics {
                            contentDescription = labels.delete
                        }) { DrawingIcon("delete") }
                    }
                }
                RoomPropertyFields(target, draft, labels, liveSave = onSave)
            }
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
            val draft = rememberRoomPropertyDraft(target)
            val focus = LocalFocusManager.current
            Column(verticalArrangement = Arrangement.spacedBy(propertyPanelTightSpacing)) {
                RoomPropertyFields(target, draft, labels)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    draft.saved?.let { TextButton(onClick = { focus.clearFocus(); onDelete(it.id); onDismiss() }) { Text(labels.delete) } }
                    TextButton(
                        enabled = draft.canApply,
                        onClick = {
                            if (draft.submit { name, unit -> onSave(name, unit).also { if (it) onDismiss() } }) focus.clearFocus()
                        },
                    ) { Text(labels.apply) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(cancel) } },
    )
}

private class RoomPropertyDraft(saved: RoomLabel?, initialUnit: RoomUnit) {
    var saved by mutableStateOf(saved)
        private set
    var initialUnit by mutableStateOf(initialUnit)
        private set
    var name by mutableStateOf(saved?.name.orEmpty())
    var unit by mutableStateOf(initialUnit)
    var failed by mutableStateOf(false)
    var unitsOpen by mutableStateOf(false)
    val canApply: Boolean
        get() = name.isNotBlank() && name.length <= RoomLabel.MAX_NAME_LENGTH &&
            (name.trim() != saved?.name || unit != initialUnit)

    fun submit(onSave: (String, RoomUnit) -> Boolean): Boolean {
        val applied = onSave(name, unit)
        failed = !applied
        return applied
    }

    fun saveIfChanged(onSave: (String, RoomUnit) -> Boolean): Boolean {
        val trimmed = name.trim()
        if (trimmed == saved?.name && unit == initialUnit) {
            failed = false
            return true
        }
        if (trimmed.isEmpty() || trimmed.length > RoomLabel.MAX_NAME_LENGTH || trimmed.any { it.isISOControl() }) {
            failed = true
            return false
        }
        val applied = onSave(trimmed, unit)
        if (applied) {
            saved = saved?.copy(name = trimmed, unit = unit)
            initialUnit = unit
        }
        failed = !applied
        return applied
    }
}

@Composable
private fun rememberRoomPropertyDraft(target: RoomEdit): RoomPropertyDraft {
    val saved = target.label
    val initialUnit = saved?.unit ?: RoomUnit.METERS
    return remember(saved?.id, saved?.name, initialUnit) { RoomPropertyDraft(saved, initialUnit) }
}

@Composable
private fun RoomPropertyFields(
    target: RoomEdit,
    draft: RoomPropertyDraft,
    labels: RoomPropertyLabels,
    liveSave: ((String, RoomUnit) -> Boolean)? = null,
) {
    val focus = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(propertyPanelTightSpacing)) {
        if (target.region == null) Text(labels.unresolved, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft.name,
                onValueChange = { value ->
                    draft.name = value
                    draft.failed = false
                    if (liveSave != null) draft.saveIfChanged(liveSave)
                },
                modifier = Modifier.weight(1f),
                label = { Text(labels.name) },
                singleLine = true,
                isError = draft.failed,
                supportingText = if (draft.failed) ({ Text(labels.invalid) }) else null,
            )
            Box {
                TextButton(onClick = { focus.clearFocus(); draft.unitsOpen = true },
                    modifier = Modifier.semantics { contentDescription = labels.unit }) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(labels.unit, style = MaterialTheme.typography.labelSmall)
                        Text(draft.unit.areaSymbol)
                    }
                }
                DropdownMenu(expanded = draft.unitsOpen, onDismissRequest = { draft.unitsOpen = false }) {
                    RoomUnit.entries.forEach { option ->
                        DropdownMenuItem(text = { Text(option.areaSymbol) }, onClick = {
                            draft.unit = option
                            draft.unitsOpen = false
                            if (liveSave != null) draft.saveIfChanged(liveSave)
                        })
                    }
                }
            }
        }
    }
}
