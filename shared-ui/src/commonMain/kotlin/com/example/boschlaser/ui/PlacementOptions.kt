package com.example.boschlaser.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Placement content only; the enclosing AnnotationContextBar owns the stable combined height. */
@Composable
fun PlacementOptions(visible: Boolean, continuous: Boolean, label: String, singleLabel: String,
    continuousLabel: String, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    if (!visible) return
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        FilterChip(selected = !continuous, onClick = { onChange(false) }, label = { Text(singleLabel, maxLines = 1) },
            modifier = Modifier.semantics { contentDescription = singleLabel },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimary))
        FilterChip(selected = continuous, onClick = { onChange(true) }, label = { Text(continuousLabel, maxLines = 1) },
            modifier = Modifier.semantics { contentDescription = continuousLabel },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimary))
    }
}
