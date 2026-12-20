package com.example.boschlaser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class EditorMoreAction(
    val id: String,
    val label: String,
    val iconName: String? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * Shared 48 dp top command bar: back, current tool + concise status, undo, redo and more.
 * Status is structural; a long value can be opened through [onStatusClick] without changing text.
 */
@Composable
fun EditorTopCommandBar(
    title: String,
    status: String,
    backLabel: String,
    undoLabel: String,
    redoLabel: String,
    moreLabel: String,
    canUndo: Boolean,
    canRedo: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    moreActions: List<EditorMoreAction>,
    modifier: Modifier = Modifier,
    onStatusClick: (() -> Unit)? = null,
    statusDialogTitle: String = "",
    closeLabel: String = "",
    iconName: String? = null,
) {
    var moreOpen by remember { mutableStateOf(false) }
    var statusOpen by remember { mutableStateOf(false) }
    Surface(modifier.fillMaxWidth().testTag("editor-top-command-bar"),
        color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp).semantics { contentDescription = backLabel }) {
                DrawingIcon("back", Modifier.size(24.dp))
            }
            Row(Modifier.weight(1f).height(48.dp)
                .then(if (onStatusClick != null) Modifier.clickable(role = Role.Button) { onStatusClick() } else Modifier)
                .padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (iconName != null) {
                    DrawingIcon(iconName, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface)
                    if (status.isNotBlank()) {
                        Text(status, modifier = Modifier.testTag("annotation-status")
                            .semantics { contentDescription = status },
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            IconButton(enabled = canUndo, onClick = onUndo,
                modifier = Modifier.size(48.dp).semantics { contentDescription = undoLabel }) {
                DrawingIcon("undo", Modifier.size(22.dp))
            }
            IconButton(enabled = canRedo, onClick = onRedo,
                modifier = Modifier.size(48.dp).semantics { contentDescription = redoLabel }) {
                DrawingIcon("undo", Modifier.size(22.dp).graphicsLayer { scaleX = -1f })
            }
            Box(Modifier.size(48.dp)) {
                IconButton(enabled = moreActions.isNotEmpty(), onClick = { moreOpen = true },
                    modifier = Modifier.size(48.dp).semantics { contentDescription = moreLabel }) {
                    DrawingIcon("more_vert", Modifier.size(22.dp))
                }
                DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                    moreActions.forEach { action ->
                        DropdownMenuItem(
                            enabled = action.enabled,
                            text = { Text(action.label) },
                            leadingIcon = action.iconName?.let { name -> { DrawingIcon(name, Modifier.size(20.dp)) } },
                            onClick = { moreOpen = false; action.onClick() },
                            modifier = Modifier.semantics { contentDescription = action.label },
                        )
                    }
                }
            }
        }
    }
    if (statusOpen) {
        AlertDialog(onDismissRequest = { statusOpen = false }, title = { Text(statusDialogTitle) },
            text = { Text(status, modifier = Modifier.testTag("annotation-status-detail")) },
            confirmButton = { TextButton(onClick = { statusOpen = false }) { Text(closeLabel.ifBlank { statusDialogTitle }) } })
    }
}

data class EditorBottomTool(
    val id: String,
    val label: String,
    val description: String,
    val iconName: String,
    val selected: Boolean,
    val enabled: Boolean = true,
)

/** Shared fixed-height bottom toolbar; callers provide visible cells directly (no horizontal scroll). */
@Composable
fun EditorBottomToolbar(
    tools: List<EditorBottomTool>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxWidth().testTag("editor-bottom-toolbar"),
        color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            tools.forEach { tool ->
                EditorBottomToolCell(
                    label = tool.label,
                    description = tool.description,
                    iconName = tool.iconName,
                    selected = tool.selected,
                    enabled = tool.enabled,
                    modifier = Modifier.weight(1f).height(56.dp),
                    onClick = { onSelect(tool.id) },
                )
            }
        }
    }
}

@Composable
fun EditorBottomToolCell(
    label: String,
    description: String,
    iconName: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.clip(RoundedCornerShape(0.dp))
            .clickable(enabled = enabled, role = Role.Tab, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                this.selected = selected
            }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(width = 36.dp, height = 26.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center) {
            DrawingIcon(iconName, Modifier.size(22.dp))
        }
        Spacer(Modifier.height(2.dp))
        Text(label, color = if (selected) activeColor else inactiveColor,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 11.sp, lineHeight = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
