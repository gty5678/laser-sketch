package com.example.boschlaser.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue

data class DrawingSettingsLabels(val title: String, val grid: String, val gridHint: String,
    val magnifier: String, val magnifierHint: String, val apply: String, val cancel: String,
    val automaticDimensions: String, val gridError: String, val magnifierError: String,
    val shadow: String = "", val lightDirection: String = "", val lightAltitude: String = "",
    val cutHeight: String = "", val cutHeightError: String = "")

/** No platform preference access; the host validates and applies all submitted drafts together. */
@Composable
fun DrawingSettingsDialog(initialGrid: String, initialMagnifier: String, initialAutomaticDimensions: Boolean,
    labels: DrawingSettingsLabels, onApply: (String, String, Boolean) -> Unit, onDismiss: () -> Unit,
    initialLighting: com.example.boschlaser.shared.geometry.PlanLighting = com.example.boschlaser.shared.geometry.PlanLighting(),
    onLighting: (com.example.boschlaser.shared.geometry.PlanLighting) -> Unit = {}) {
    var cutHeight by remember { mutableStateOf(initialLighting.cutHeight.toString().removeSuffix(".0")) }
    val cutFocus = remember { FocusRequester() }
    val cutInvalid = cutHeight.toDoubleOrNull()?.let { !it.isFinite() || it <= 0.0 || it > 100000.0 } ?: true
    var shadow by remember { mutableStateOf(initialLighting.enabled) }
    var direction by remember { mutableStateOf(initialLighting.azimuth.toFloat()) }
    var altitude by remember { mutableStateOf(initialLighting.altitude.toFloat()) }
    var grid by remember { mutableStateOf(TextFieldValue(initialGrid, TextRange(0, initialGrid.length))) }
    var magnifier by remember { mutableStateOf(TextFieldValue(initialMagnifier)) }
    val gridFocus = remember { FocusRequester() }
    val magnifierFocus = remember { FocusRequester() }
    var submitted by remember { mutableStateOf(false) }
    val gridInvalid = grid.text.toDoubleOrNull()?.let { !it.isFinite() || it !in 10.0..2000.0 } ?: true
    val magnifierInvalid = magnifier.text.toDoubleOrNull()?.let { !it.isFinite() || it !in 1.0..8.0 } ?: true
    var automaticDimensions by remember { mutableStateOf(initialAutomaticDimensions) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(labels.title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(value = cutHeight, onValueChange = { cutHeight = it },
                label = { Text(labels.cutHeight) }, singleLine = true,
                isError = submitted && cutInvalid,
                supportingText = if (submitted && cutInvalid) ({ Text(labels.cutHeightError) }) else null,
                modifier = Modifier.focusRequester(cutFocus).semantics { contentDescription = labels.cutHeight },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(labels.shadow, Modifier.weight(1f))
                Switch(shadow, { shadow = it })
            }
            Text("${labels.lightDirection} ${direction.toInt()}°")
            androidx.compose.material3.Slider(direction, { direction = it }, valueRange = 0f..360f)
            Text("${labels.lightAltitude} ${altitude.toInt()}°")
            androidx.compose.material3.Slider(altitude, { altitude = it }, valueRange = 10f..90f)
            Row(Modifier.fillMaxWidth().toggleable(value = automaticDimensions, role = Role.Switch,
                onValueChange = { automaticDimensions = it }), verticalAlignment = Alignment.CenterVertically) {
                Text(labels.automaticDimensions, modifier = Modifier.weight(1f))
                Switch(checked = automaticDimensions, onCheckedChange = null)
            }
            OutlinedTextField(value = grid, onValueChange = { grid = it }, label = { Text(labels.grid) },
                placeholder = { Text(labels.gridHint) }, singleLine = true,
                isError = submitted && gridInvalid,
                supportingText = if (submitted && gridInvalid) ({ Text(labels.gridError) }) else null,
                modifier = Modifier.focusRequester(gridFocus).semantics { contentDescription = labels.grid },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(value = magnifier, onValueChange = { magnifier = it }, label = { Text(labels.magnifier) },
                placeholder = { Text(labels.magnifierHint) }, singleLine = true,
                isError = submitted && magnifierInvalid,
                supportingText = if (submitted && magnifierInvalid) ({ Text(labels.magnifierError) }) else null,
                modifier = Modifier.focusRequester(magnifierFocus).semantics { contentDescription = labels.magnifier },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
    }, confirmButton = { TextButton(onClick = { submitted = true; when { cutInvalid -> cutFocus.requestFocus(); gridInvalid -> gridFocus.requestFocus(); magnifierInvalid -> magnifierFocus.requestFocus();
        else -> { onLighting(com.example.boschlaser.shared.geometry.PlanLighting(shadow, direction.toDouble(), altitude.toDouble(), cutHeight.toDouble())); onApply(grid.text, magnifier.text, automaticDimensions) } } }) { Text(labels.apply) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(labels.cancel) } })
}
