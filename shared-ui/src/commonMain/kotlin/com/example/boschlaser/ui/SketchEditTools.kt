package com.example.boschlaser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Multi-wall picking and geometry stay in the editor; these controls expose only intent. */
@Composable
fun SketchEditTools(joinActive: Boolean, extendActive: Boolean, joinLabel: String, extendLabel: String,
    onJoin: () -> Unit, onExtend: () -> Unit,
    joinIcon: @Composable () -> Unit, extendIcon: @Composable () -> Unit,
    perpendicularActive: Boolean = false,
    perpendicularLabel: String? = null,
    onPerpendicular: () -> Unit = {},
    perpendicularIcon: @Composable () -> Unit = {},
    leadingTools: @Composable () -> Unit = {},
    additionalTools: @Composable () -> Unit = {}) {
    Surface {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            leadingTools()
            SketchEditToggle(joinActive, joinLabel, { onJoin() }, joinIcon)
            SketchEditToggle(extendActive, extendLabel, { onExtend() }, extendIcon)
            if (perpendicularLabel != null) {
                SketchEditToggle(perpendicularActive, perpendicularLabel, { onPerpendicular() }, perpendicularIcon)
            }
            additionalTools()
        }
    }
}

@Composable
fun BoxSelectionButton(active: Boolean, label: String, onChange: (Boolean) -> Unit) {
    SketchEditToggle(active, label, onChange) { DrawingIcon("box_select") }
}

@Composable
private fun SketchEditToggle(checked: Boolean, label: String, onCheckedChange: (Boolean) -> Unit,
    icon: @Composable () -> Unit) {
    IconToggleButton(checked = checked, onCheckedChange = onCheckedChange,
        modifier = Modifier.semantics { contentDescription = label },
        colors = IconButtonDefaults.iconToggleButtonColors(checkedContainerColor = MaterialTheme.colorScheme.primary,
            checkedContentColor = MaterialTheme.colorScheme.onPrimary),
        content = icon)
}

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

@Composable
fun SketchBottomControls(gridEnabled: Boolean, gridLabel: String, moveTogether: Boolean, nodeLabel: String,
    onGridChange: (Boolean) -> Unit, onNodeChange: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        GridSnapControl(gridEnabled, gridLabel, compact = true, onChange = onGridChange)
        GridSnapControl(moveTogether, nodeLabel, compact = true, onChange = onNodeChange)
    }
}
