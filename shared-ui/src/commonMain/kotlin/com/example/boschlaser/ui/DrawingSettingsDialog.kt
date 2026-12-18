package com.example.boschlaser.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import com.example.boschlaser.shared.model.AnnotationStyle

data class DrawingSettingsLabels(val title: String, val grid: String, val gridHint: String,
    val magnifier: String, val magnifierHint: String, val apply: String, val cancel: String,
    val automaticDimensions: String, val gridError: String, val magnifierError: String,
    val shadow: String = "", val lightDirection: String = "", val lightAltitude: String = "",
    val cutHeight: String = "", val cutHeightError: String = "",
    val drawingScale: String = "", val annotationHeights: String = "",
    val dimensionTextHeight: String = "", val noteTextHeight: String = "",
    val roomNameHeight: String = "", val roomAreaHeight: String = "",
    val paperHeightInvalid: String = "", val showAnnotations: String,
    val ceilingShadow: String = "")

private fun paperSizeText(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

/** No platform preference access; the host validates and applies all submitted drafts together. */
@Composable
fun DrawingSettingsDialog(initialGrid: String, initialMagnifier: String, initialAutomaticDimensions: Boolean,
    labels: DrawingSettingsLabels, onApply: (String, String, Boolean, Boolean) -> Unit, onDismiss: () -> Unit,
    initialShowAnnotations: Boolean = true,
    initialLighting: com.example.boschlaser.shared.geometry.PlanLighting = com.example.boschlaser.shared.geometry.PlanLighting(),
    onLighting: (com.example.boschlaser.shared.geometry.PlanLighting) -> Unit = {},
    initialDrawingScale: Double = AnnotationStyle.DEFAULT_DRAWING_SCALE,
    initialAnnotationStyle: AnnotationStyle = AnnotationStyle(),
    onAnnotationSettings: (Double, AnnotationStyle) -> Unit = { _, _ -> },
    initialCeilingShadow: Boolean = true,
    onCeilingShadow: (Boolean) -> Unit = {}) {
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
    var showAnnotations by remember { mutableStateOf(initialShowAnnotations) }
    var ceilingShadow by remember { mutableStateOf(initialCeilingShadow) }
    var automaticDimensions by remember { mutableStateOf(initialAutomaticDimensions) }
    var drawingScale by remember { mutableStateOf(initialDrawingScale) }
    var dimensionTextHeight by remember { mutableStateOf(paperSizeText(initialAnnotationStyle.dimensionTextHeightMm)) }
    var noteTextHeight by remember { mutableStateOf(paperSizeText(initialAnnotationStyle.noteTextHeightMm)) }
    var roomNameHeight by remember { mutableStateOf(paperSizeText(initialAnnotationStyle.roomNameHeightMm)) }
    var roomAreaHeight by remember { mutableStateOf(paperSizeText(initialAnnotationStyle.roomAreaHeightMm)) }
    val dimensionHeightFocus = remember { FocusRequester() }
    val noteHeightFocus = remember { FocusRequester() }
    val roomNameHeightFocus = remember { FocusRequester() }
    val roomAreaHeightFocus = remember { FocusRequester() }
    fun validPaper(text: String): Double? = text.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val dimensionHeight = validPaper(dimensionTextHeight)
    val noteHeight = validPaper(noteTextHeight)
    val roomNameHeightValue = validPaper(roomNameHeight)
    val roomAreaHeightValue = validPaper(roomAreaHeight)
    val dimensionHeightInvalid = dimensionHeight == null
    val noteHeightInvalid = noteHeight == null
    val roomNameHeightInvalid = roomNameHeightValue == null
    val roomAreaHeightInvalid = roomAreaHeightValue == null
    val showPaperHeights = labels.dimensionTextHeight.isNotBlank() || labels.noteTextHeight.isNotBlank() ||
        labels.roomNameHeight.isNotBlank() || labels.roomAreaHeight.isNotBlank()
    AlertDialog(onDismissRequest = onDismiss, title = { Text(labels.title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().toggleable(value = showAnnotations, role = Role.Switch,
                onValueChange = { showAnnotations = it }), verticalAlignment = Alignment.CenterVertically) {
                Text(labels.showAnnotations, modifier = Modifier.weight(1f))
                Switch(checked = showAnnotations, onCheckedChange = null)
            }
            Row(Modifier.fillMaxWidth().toggleable(value = automaticDimensions, enabled = showAnnotations, role = Role.Switch,
                onValueChange = { automaticDimensions = it }), verticalAlignment = Alignment.CenterVertically) {
                Text(labels.automaticDimensions, modifier = Modifier.weight(1f))
                Switch(checked = automaticDimensions, enabled = showAnnotations, onCheckedChange = null)
            }
            if (labels.drawingScale.isNotBlank()) Text(labels.drawingScale)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                AnnotationStyle.DRAWING_SCALE_PRESETS.forEach { preset ->
                    FilterChip(selected = drawingScale == preset, onClick = { drawingScale = preset },
                        label = { Text(formatDrawingScale(preset)) },
                        modifier = Modifier.semantics { contentDescription = "${labels.drawingScale} ${formatDrawingScale(preset)}" })
                }
            }
            if (showPaperHeights) {
                if (labels.annotationHeights.isNotBlank()) Text(labels.annotationHeights)
                OutlinedTextField(value = dimensionTextHeight, onValueChange = { dimensionTextHeight = it },
                    label = { Text(labels.dimensionTextHeight) }, singleLine = true,
                    isError = submitted && dimensionHeightInvalid,
                    supportingText = if (submitted && dimensionHeightInvalid) ({ Text(labels.paperHeightInvalid) }) else null,
                    modifier = Modifier.focusRequester(dimensionHeightFocus).semantics { contentDescription = labels.dimensionTextHeight },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(value = noteTextHeight, onValueChange = { noteTextHeight = it },
                    label = { Text(labels.noteTextHeight) }, singleLine = true,
                    isError = submitted && noteHeightInvalid,
                    supportingText = if (submitted && noteHeightInvalid) ({ Text(labels.paperHeightInvalid) }) else null,
                    modifier = Modifier.focusRequester(noteHeightFocus).semantics { contentDescription = labels.noteTextHeight },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(value = roomNameHeight, onValueChange = { roomNameHeight = it },
                    label = { Text(labels.roomNameHeight) }, singleLine = true,
                    isError = submitted && roomNameHeightInvalid,
                    supportingText = if (submitted && roomNameHeightInvalid) ({ Text(labels.paperHeightInvalid) }) else null,
                    modifier = Modifier.focusRequester(roomNameHeightFocus).semantics { contentDescription = labels.roomNameHeight },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(value = roomAreaHeight, onValueChange = { roomAreaHeight = it },
                    label = { Text(labels.roomAreaHeight) }, singleLine = true,
                    isError = submitted && roomAreaHeightInvalid,
                    supportingText = if (submitted && roomAreaHeightInvalid) ({ Text(labels.paperHeightInvalid) }) else null,
                    modifier = Modifier.focusRequester(roomAreaHeightFocus).semantics { contentDescription = labels.roomAreaHeight },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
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
            if (labels.ceilingShadow.isNotBlank()) {
                Row(Modifier.fillMaxWidth().toggleable(value = ceilingShadow, role = Role.Switch,
                    onValueChange = { ceilingShadow = it }), verticalAlignment = Alignment.CenterVertically) {
                    Text(labels.ceilingShadow, modifier = Modifier.weight(1f))
                    Switch(checked = ceilingShadow, onCheckedChange = null)
                }
            }
            Text("${labels.lightDirection} ${direction.toInt()}°")
            androidx.compose.material3.Slider(direction, { direction = it }, valueRange = 0f..360f)
            Text("${labels.lightAltitude} ${altitude.toInt()}°")
            androidx.compose.material3.Slider(altitude, { altitude = it }, valueRange = 10f..90f)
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
    }, confirmButton = { TextButton(onClick = {
        submitted = true
        when {
            cutInvalid -> cutFocus.requestFocus()
            gridInvalid -> gridFocus.requestFocus()
            magnifierInvalid -> magnifierFocus.requestFocus()
            dimensionHeightInvalid -> dimensionHeightFocus.requestFocus()
            noteHeightInvalid -> noteHeightFocus.requestFocus()
            roomNameHeightInvalid -> roomNameHeightFocus.requestFocus()
            roomAreaHeightInvalid -> roomAreaHeightFocus.requestFocus()
            else -> {
                onLighting(com.example.boschlaser.shared.geometry.PlanLighting(shadow, direction.toDouble(), altitude.toDouble(), cutHeight.toDouble()))
                val style = initialAnnotationStyle.copy(
                    dimensionTextHeightMm = dimensionHeight!!,
                    noteTextHeightMm = noteHeight!!,
                    roomNameHeightMm = roomNameHeightValue!!,
                    roomAreaHeightMm = roomAreaHeightValue!!,
                )
                onAnnotationSettings(drawingScale, style)
                onCeilingShadow(ceilingShadow)
                onApply(grid.text, magnifier.text, automaticDimensions, showAnnotations)
            }
        }
    }) { Text(labels.apply) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(labels.cancel) } })
}
