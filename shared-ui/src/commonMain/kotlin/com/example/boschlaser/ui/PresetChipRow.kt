package com.example.boschlaser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** One preset chip: [submitted] is handed to the host unchanged, [label] is display-only. */
internal data class PresetOption(val submitted: String, val label: String, val selected: Boolean)

/** Shared visual row for numeric presets; each caller owns option order and selection meaning. */
@Composable
internal fun PresetChipRow(options: List<PresetOption>, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = option.selected, onClick = { onSelect(option.submitted) }, label = { Text(option.label) })
        }
    }
}
