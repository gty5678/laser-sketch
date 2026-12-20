package com.example.boschlaser.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.model.AnnotationStyle

data class DrawingSettingsLabels(
    val title: String, val grid: String, val gridHint: String,
    val magnifier: String, val magnifierHint: String, val apply: String, val cancel: String,
    val automaticDimensions: String, val gridError: String, val magnifierError: String,
    val shadow: String = "", val lightDirection: String = "", val lightAltitude: String = "",
    val cutHeight: String = "", val cutHeightError: String = "",
    val drawingScale: String = "", val annotationHeights: String = "",
    val dimensionTextHeight: String = "", val noteTextHeight: String = "",
    val roomNameHeight: String = "", val roomAreaHeight: String = "",
    val paperHeightInvalid: String = "", val showAnnotations: String,
    val ceilingShadow: String = "",
    val groupDrawing: String = "", val groupAnnotation: String = "", val groupLighting: String = "",
    val summaryDrawing: String = "", val summaryAnnotation: String = "", val summaryLighting: String = "",
    val onLabel: String = "", val offLabel: String = "",
)

private enum class SettingsGroup { DRAWING, ANNOTATION, LIGHTING }

private fun paperSizeText(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

/** No platform preference access; all groups validate together and apply or cancel atomically. */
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
    var expandedGroups by remember { mutableStateOf(setOf(SettingsGroup.DRAWING)) }
    var grid by remember { mutableStateOf(TextFieldValue(initialGrid, TextRange(0, initialGrid.length))) }
    var magnifier by remember { mutableStateOf(TextFieldValue(initialMagnifier)) }
    var showAnnotations by remember { mutableStateOf(initialShowAnnotations) }
    var automaticDimensions by remember { mutableStateOf(initialAutomaticDimensions) }
    var drawingScale by remember { mutableStateOf(initialDrawingScale) }
    var dimensionTextHeight by remember { mutableStateOf(paperSizeText(initialAnnotationStyle.dimensionTextHeightMm)) }
    var noteTextHeight by remember { mutableStateOf(paperSizeText(initialAnnotationStyle.noteTextHeightMm)) }
    var roomNameHeight by remember { mutableStateOf(paperSizeText(initialAnnotationStyle.roomNameHeightMm)) }
    var roomAreaHeight by remember { mutableStateOf(paperSizeText(initialAnnotationStyle.roomAreaHeightMm)) }
    var cutHeight by remember { mutableStateOf(initialLighting.cutHeight.toString().removeSuffix(".0")) }
    var shadow by remember { mutableStateOf(initialLighting.enabled) }
    var direction by remember { mutableStateOf(initialLighting.azimuth.toFloat()) }
    var altitude by remember { mutableStateOf(initialLighting.altitude.toFloat()) }
    var directionChanged by remember { mutableStateOf(false) }
    var altitudeChanged by remember { mutableStateOf(false) }
    var ceilingShadow by remember { mutableStateOf(initialCeilingShadow) }
    var submitted by remember { mutableStateOf(false) }

    val gridFocus = remember { FocusRequester() }
    val magnifierFocus = remember { FocusRequester() }
    val dimensionHeightFocus = remember { FocusRequester() }
    val noteHeightFocus = remember { FocusRequester() }
    val roomNameHeightFocus = remember { FocusRequester() }
    val roomAreaHeightFocus = remember { FocusRequester() }
    val cutFocus = remember { FocusRequester() }
    val gridInvalid = grid.text.toDoubleOrNull()?.let { !it.isFinite() || it !in 10.0..2000.0 } ?: true
    val magnifierInvalid = magnifier.text.toDoubleOrNull()?.let { !it.isFinite() || it !in 1.0..8.0 } ?: true
    fun validPaper(text: String): Double? = text.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val dimensionHeight = validPaper(dimensionTextHeight)
    val noteHeight = validPaper(noteTextHeight)
    val roomNameHeightValue = validPaper(roomNameHeight)
    val roomAreaHeightValue = validPaper(roomAreaHeight)
    val dimensionHeightInvalid = dimensionHeight == null
    val noteHeightInvalid = noteHeight == null
    val roomNameHeightInvalid = roomNameHeightValue == null
    val roomAreaHeightInvalid = roomAreaHeightValue == null
    val cutInvalid = cutHeight.toDoubleOrNull()?.let { !it.isFinite() || it <= 0.0 || it > 100000.0 } ?: true
    val showPaperHeights = labels.dimensionTextHeight.isNotBlank() || labels.noteTextHeight.isNotBlank() ||
        labels.roomNameHeight.isNotBlank() || labels.roomAreaHeight.isNotBlank()
    val onOff = { value: Boolean -> if (value) labels.onLabel else labels.offLabel }
    val drawingSummary = labels.summaryDrawing.replace("%1\$s", grid.text).replace("%2\$s", magnifier.text)
    val annotationSummary = labels.summaryAnnotation.replace("%1\$s", formatDrawingScale(drawingScale))
        .replace("%2\$s", onOff(showAnnotations))
    val lightingSummary = labels.summaryLighting.replace("%1\$s", cutHeight).replace("%2\$s", onOff(shadow))
    var pendingFocus by remember { mutableStateOf<FocusRequester?>(null) }
    val scrollState = rememberScrollState()
    LaunchedEffect(pendingFocus) {
        val target = pendingFocus ?: return@LaunchedEffect
        withFrameNanos { }
        runCatching { target.requestFocus() }
        pendingFocus = null
    }
    fun toggle(group: SettingsGroup) {
        expandedGroups = if (group in expandedGroups) expandedGroups - group else expandedGroups + group
    }
    @Composable
    fun GroupHeader(group: SettingsGroup, title: String, summary: String) {
        val expanded = group in expandedGroups
        Column(Modifier.fillMaxWidth().clickable { toggle(group) }
            .semantics { contentDescription = title }.padding(vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(if (expanded) "−" else "+", style = MaterialTheme.typography.titleMedium)
            }
            if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    AlertDialog(onDismissRequest = onDismiss, title = { Text(labels.title) }, text = {
        Column(Modifier.verticalScroll(scrollState)) {
            GroupHeader(SettingsGroup.DRAWING,
                labels.groupDrawing.ifBlank { labels.title }, drawingSummary)
            if (SettingsGroup.DRAWING in expandedGroups) {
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

            GroupHeader(SettingsGroup.ANNOTATION,
                labels.groupAnnotation.ifBlank { labels.showAnnotations }, annotationSummary)
            if (SettingsGroup.ANNOTATION in expandedGroups) {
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
            }

            GroupHeader(SettingsGroup.LIGHTING,
                labels.groupLighting.ifBlank { labels.shadow }, lightingSummary)
            if (SettingsGroup.LIGHTING in expandedGroups) {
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
                Slider(direction, { direction = it; directionChanged = true }, valueRange = 0f..360f)
                Text("${labels.lightAltitude} ${altitude.toInt()}°")
                Slider(altitude, { altitude = it; altitudeChanged = true }, valueRange = 10f..90f)
            }
        }
    }, confirmButton = { TextButton(onClick = {
        submitted = true
        val errors = mutableListOf<Pair<SettingsGroup, FocusRequester>>()
        if (gridInvalid) errors += SettingsGroup.DRAWING to gridFocus
        if (magnifierInvalid) errors += SettingsGroup.DRAWING to magnifierFocus
        if (dimensionHeightInvalid) errors += SettingsGroup.ANNOTATION to dimensionHeightFocus
        if (noteHeightInvalid) errors += SettingsGroup.ANNOTATION to noteHeightFocus
        if (roomNameHeightInvalid) errors += SettingsGroup.ANNOTATION to roomNameHeightFocus
        if (roomAreaHeightInvalid) errors += SettingsGroup.ANNOTATION to roomAreaHeightFocus
        if (cutInvalid) errors += SettingsGroup.LIGHTING to cutFocus
        if (errors.isNotEmpty()) {
            expandedGroups = expandedGroups + errors.map { it.first }
            pendingFocus = errors.first().second
        } else {
            onLighting(com.example.boschlaser.shared.geometry.PlanLighting(shadow,
                if (directionChanged) direction.toDouble() else initialLighting.azimuth,
                if (altitudeChanged) altitude.toDouble() else initialLighting.altitude,
                cutHeight.toDouble()))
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
    }) { Text(labels.apply) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(labels.cancel) } })
}
