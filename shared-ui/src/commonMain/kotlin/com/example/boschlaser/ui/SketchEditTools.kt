package com.example.boschlaser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun GridSnapControl(enabled: Boolean, label: String, compact: Boolean = false, onChange: (Boolean) -> Unit) {
    Surface(shape = RoundedCornerShape(8.dp)) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = if (compact) 28.dp else 32.dp)
                .toggleable(value = enabled, role = Role.Switch, onValueChange = onChange)
                .semantics { contentDescription = label }
                .padding(horizontal = if (compact) 7.dp else 10.dp, vertical = if (compact) 3.dp else 5.dp),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium)
            CompactSwitch(enabled)
        }
    }
}

/** Small visual switch; the whole label row stays the accessible toggle target. */
@Composable
private fun CompactSwitch(checked: Boolean) {
    val shape = RoundedCornerShape(50)
    val track = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val thumb = if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .size(width = 28.dp, height = 16.dp)
            .clip(shape)
            .background(track)
            .then(if (checked) Modifier else Modifier.border(1.dp, MaterialTheme.colorScheme.outline, shape))
            .padding(2.dp),
    ) {
        Box(
            Modifier
                .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                .size(12.dp)
                .clip(CircleShape)
                .background(thumb),
        )
    }
}
