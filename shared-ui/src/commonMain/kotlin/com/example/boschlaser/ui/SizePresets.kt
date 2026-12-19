package com.example.boschlaser.ui

import androidx.compose.runtime.Composable

@Composable
fun ColumnSizePresets(width: String, depth: String?, onSelect: (String) -> Unit) {
    val widthValue = width.toDoubleOrNull()
    val depthValue = depth?.toDoubleOrNull()
    PresetChipRow(listOf(300, 400, 500, 600).map { size ->
        PresetOption(
            submitted = size.toString(),
            label = if (depth != null) "$size×$size" else size.toString(),
            selected = widthValue == size.toDouble() && (depth == null || depthValue == size.toDouble()),
        )
    }, onSelect)
}

@Composable
fun OpeningWidthPresets(width: String, onSelect: (String) -> Unit) {
    val widthValue = width.toDoubleOrNull()
    PresetChipRow(listOf(800, 900, 1000, 1100, 1200).map { size ->
        PresetOption(size.toString(), size.toString(), widthValue == size.toDouble())
    }, onSelect)
}

@Composable
fun ColumnAnglePresets(angle: String, onSelect: (String) -> Unit) {
    val angleValue = angle.toDoubleOrNull()
    PresetChipRow(listOf(0, 30, 45, 60, 90, 180).map { degrees ->
        PresetOption(degrees.toString(), "$degrees°", angleValue == degrees.toDouble())
    }, onSelect)
}
