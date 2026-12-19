package com.example.boschlaser.ui

import androidx.compose.runtime.Composable

/** Millimetre presets submit through the host’s normal validation. */
@Composable
fun WallThicknessPresets(value: String, onSelect: (String) -> Unit) {
    val current = value.toDoubleOrNull()
    PresetChipRow(listOf(50, 60, 100, 120, 200, 240, 300).map { thickness ->
        PresetOption(thickness.toString(), thickness.toString(), current == thickness.toDouble())
    }, onSelect)
}
