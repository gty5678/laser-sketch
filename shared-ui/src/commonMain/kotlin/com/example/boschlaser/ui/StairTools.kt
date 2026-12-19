package com.example.boschlaser.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.model.*

internal val stairDimensionFieldKeys = listOf("stair_width", "stair_length", "stair_rise",
    "stair_steps", "stair_landing", "stair_gap", "stair_rotation")

internal fun stairDimensionValues(stair: Stair): List<Double> = listOf(stair.width, stair.length,
    stair.rise, stair.steps.toDouble(), stair.landing, stair.gap, stair.rotation)

/** Shared validation for stair dimensions in both the detail panel and the context dialog. */
internal fun parseStairDimensions(stair: Stair, raw: List<String>): Stair? {
    if (raw.size != stairDimensionFieldKeys.size) return null
    val parsed = raw.map { it.trim().toDoubleOrNull() }
    if (parsed.any { it == null || !it.isFinite() }) return null
    return runCatching {
        val v = parsed.filterNotNull()
        require(v[3] == v[3].toInt().toDouble())
        stair.copy(width = v[0], length = v[1], rise = v[2], steps = v[3].toInt(),
            landing = v[4], gap = v[5], rotation = v[6])
    }.getOrNull()
}

@Composable
fun StairTools(stair: Stair, label: (String) -> String, onChange: (Stair) -> Unit) {
    var dimensions by remember(stair.id) { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        StairShape.entries.forEach { shape ->
            FilterChip(stair.shape == shape, { onChange(stair.copy(shape = shape)) }, { Text(label(if (shape == StairShape.STRAIGHT) "stair_straight" else "stair_return")) })
        }
        if (stair.shape == StairShape.RETURN) FilterChip(stair.mirrored, { onChange(stair.copy(mirrored = !stair.mirrored)) }, { Text(label("stair_mirror")) })
        StairDirection.entries.forEach { direction ->
            FilterChip(stair.direction == direction, { onChange(stair.copy(direction = direction)) }, { Text(label(if (direction == StairDirection.UP) "stair_up" else "stair_down")) })
        }
        TextButton({ dimensions = true }) { Text(label("stair_dimensions")) }
    }
    if (dimensions) {
        val initial = stairDimensionValues(stair)
        val values = remember(stair.id) { initial.map { it.toString() }.toMutableStateList() }
        var invalid by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { dimensions = false }, title = { Text(label("stair_dimensions")) }, text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                stairDimensionFieldKeys.forEachIndexed { i, key ->
                    if (stair.shape == StairShape.RETURN || i !in 4..5) OutlinedTextField(values[i], { values[i] = it; invalid = false },
                        label = { Text(label(key)) }, singleLine = true, isError = invalid)
                }
                if (invalid) Text(label("stair_invalid"), color = MaterialTheme.colorScheme.error)
            }
        }, confirmButton = { TextButton({
            val updated = parseStairDimensions(stair, values)
            invalid = updated == null
            if (updated != null) { onChange(updated); dimensions = false }
        }) { Text(label("stair_apply")) } }, dismissButton = { TextButton({ dimensions = false }) { Text(label("stair_cancel")) } })
    }
}
