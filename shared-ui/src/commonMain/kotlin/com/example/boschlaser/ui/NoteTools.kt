package com.example.boschlaser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.geometry.NoteGeometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Note

data class NotePropertyLabels(
    val title: String,
    val text: String,
    val apply: String,
    val invalid: String,
    val addLeader: String,
    val removeLeader: String,
    val height: String = "",
    val heightHint: String = "",
    val heightInvalid: String = "",
)

/** Selected note editor: text stays single-line and the leader arrow is toggled or dragged on canvas. */
@Composable
fun NotePropertiesPanel(
    note: Note,
    labels: NotePropertyLabels,
    onSave: (String) -> Boolean,
    onSetLeader: (Vec2?) -> Unit,
    showTitle: Boolean = true,
    onSaveHeight: ((Double?) -> Unit)? = null,
) {
    var text by remember(note.id, note.text) { mutableStateOf(note.text) }
    var failed by remember(note.id, note.text) { mutableStateOf(false) }
    var heightText by remember(note.id, note.heightMm) { mutableStateOf(note.heightMm?.toString() ?: "") }
    val focus = LocalFocusManager.current
    val trimmed = text.trim()
    val valid = Note.validText(trimmed)
    val changed = trimmed != note.text
    val parsedHeight = heightText.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()
    val heightValid = heightText.isBlank() || (parsedHeight != null && parsedHeight.isFinite() && parsedHeight > 0.0)
    val heightChanged = onSaveHeight != null && heightValid && parsedHeight != note.heightMm
    val heightError = onSaveHeight != null && !heightValid
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, shadowElevation = 4.dp) {
        CompactPropertyPanel {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(propertyPanelTightSpacing)) {
                if (showTitle) Text(labels.title, style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; failed = false },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(labels.text) },
                    singleLine = true,
                    isError = failed,
                    supportingText = if (failed) ({ Text(labels.invalid) }) else null,
                )
                if (onSaveHeight != null) {
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(labels.height) },
                        placeholder = { Text(labels.heightHint) },
                        singleLine = true,
                        isError = heightError,
                        supportingText = if (heightError) ({ Text(labels.heightInvalid) }) else null,
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (note.leader == null) {
                        TextButton(onClick = { focus.clearFocus(); onSetLeader(NoteGeometry.defaultLeader(note)) }) {
                            Text(labels.addLeader)
                        }
                    } else {
                        TextButton(onClick = { focus.clearFocus(); onSetLeader(null) }) { Text(labels.removeLeader) }
                    }
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    TextButton(
                        enabled = valid && (changed || heightChanged),
                        onClick = {
                            if (changed) failed = !onSave(trimmed)
                            if (!failed && heightChanged) onSaveHeight?.invoke(parsedHeight)
                            if (!failed) focus.clearFocus()
                        },
                    ) { Text(labels.apply) }
                }
            }
        }
    }
}

/** Creation dialog after tapping or dragging in the note tool. */
@Composable
fun NoteTextDialog(
    title: String,
    labels: NotePropertyLabels,
    cancel: String,
    onConfirm: (String) -> Boolean,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val trimmed = text.trim()
    val valid = Note.validText(trimmed)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; failed = false },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(labels.text) },
                    singleLine = true,
                    isError = failed,
                    supportingText = if (failed) ({ Text(labels.invalid) }) else null,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { if (!onConfirm(trimmed)) failed = true }) { Text(labels.apply) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(cancel) } },
    )
}
