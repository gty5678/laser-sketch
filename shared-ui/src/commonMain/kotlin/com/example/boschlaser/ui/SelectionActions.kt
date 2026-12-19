package com.example.boschlaser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

enum class SelectionActionTarget { NONE, WALL, STAIR, DOOR }

/** Wall and stair selection share straighten; both door flips retain their independent commands. */
@Composable
fun SelectionActions(
    target: SelectionActionTarget,
    straightenLabel: String,
    hingeLabel: String,
    sideLabel: String,
    onStraighten: () -> Unit,
    onFlipHinge: () -> Unit,
    onFlipSide: () -> Unit,
    straightenIcon: @Composable () -> Unit,
    hingeIcon: @Composable () -> Unit,
    sideIcon: @Composable () -> Unit,
    showProperties: Boolean = false,
    propertiesLabel: String = "",
    onShowProperties: () -> Unit = {},
    propertiesIcon: @Composable () -> Unit = {},
) {
    @Composable
    fun action(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
        FloatingActionButton(onClick = onClick, shape = CircleShape,
            modifier = Modifier.size(56.dp).semantics { contentDescription = label },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary, content = icon)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (target) {
            SelectionActionTarget.NONE -> Unit
            SelectionActionTarget.WALL, SelectionActionTarget.STAIR -> action(straightenLabel, onStraighten, straightenIcon)
            SelectionActionTarget.DOOR -> {
                action(hingeLabel, onFlipHinge, hingeIcon)
                action(sideLabel, onFlipSide, sideIcon)
            }
        }
        if (showProperties) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            action(propertiesLabel, onShowProperties, propertiesIcon)
            Text(propertiesLabel, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
        }
    }
}


/** A vertex action occupies the same right-side slot as other selected-object actions. */
@Composable
fun BoardVertexAction(visible: Boolean, enabled: Boolean, label: String, onDelete: () -> Unit,
    icon: @Composable () -> Unit, disabledReason: String = "") {
    if (visible) Column(horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.widthIn(min = 56.dp)) {
        FilledIconButton(onClick = onDelete, enabled = enabled,
            modifier = Modifier.size(56.dp).semantics { contentDescription = label }, shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            content = icon)
        Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
        if (!enabled && disabledReason.isNotBlank()) {
            Text(disabledReason, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
    }
}
