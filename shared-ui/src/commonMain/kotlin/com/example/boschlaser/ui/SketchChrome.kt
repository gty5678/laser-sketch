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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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

/** Host-injected labels for the shared sketch chrome. Command maps use stable command IDs. */
data class SketchChromeLabels(
    val commandLabels: Map<SketchUiCommand, String>,
    val shortCommandLabels: Map<SketchUiCommand, String> = commandLabels,
    val groupLabels: Map<String, String> = emptyMap(),
    val back: String,
    val modeMenu: String,
    val undo: String,
    val redo: String,
    val snap: String,
    val more: String,
    val settings: String,
    val sharePng: String,
    val exportDxf: String,
    val help: String,
    val saveAlbum: String? = null,
    val gridSnap: String,
    val moveTogether: String,
    val snapMenuTitle: String = snap,
) {
    fun command(command: SketchUiCommand): String = commandLabels[command] ?: command.name
    fun shortCommand(command: SketchUiCommand): String = shortCommandLabels[command] ?: command(command)
    fun group(id: String): String = groupLabels[id] ?: id
}

internal fun sketchCommandIconName(command: SketchUiCommand): String = when (command) {
    SketchUiCommand.MAIN_SELECT, SketchUiCommand.MODE_SELECT -> "select"
    SketchUiCommand.MAIN_WALL -> "wall"
    SketchUiCommand.MAIN_DOOR -> "door"
    SketchUiCommand.MAIN_WINDOW -> "window"
    SketchUiCommand.MAIN_DIMENSION -> "dimension"
    SketchUiCommand.MAIN_TOOLS -> "tools_grid"
    SketchUiCommand.MODE_PAN -> "pan"
    SketchUiCommand.MODE_BOX_SELECT -> "box_select"
    SketchUiCommand.MODE_TRIM -> "join_walls"
    SketchUiCommand.MODE_EXTEND -> "extend_wall"
    SketchUiCommand.MODE_PERPENDICULAR -> "perpendicular_wall"
    SketchUiCommand.MODE_SPLIT -> "split"
    SketchUiCommand.MODE_MEASURE -> "measure"
    SketchUiCommand.TOOL_RECT_COLUMN, SketchUiCommand.TOOL_CIRCLE_COLUMN -> "column"
    SketchUiCommand.TOOL_BOARD, SketchUiCommand.TOOL_FLOOR -> "board"
    SketchUiCommand.TOOL_STAIR -> "stair"
    SketchUiCommand.TOOL_ROOM -> "room"
    SketchUiCommand.TOOL_CEILING -> "ceiling"
    SketchUiCommand.TOOL_NOTE -> "note"
    SketchUiCommand.TOOL_ANGLE -> "angle"
    SketchUiCommand.TOOL_DECORATION -> "decoration"
}

@Composable
fun SketchTopCommandBar(
    mode: SketchTopModeModel,
    labels: SketchChromeLabels,
    canUndo: Boolean,
    canRedo: Boolean,
    snap: SketchSnapModel,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onModeCommand: (SketchUiCommand) -> Unit,
    onGridSnapChange: (Boolean) -> Unit,
    onMoveTogetherChange: (Boolean) -> Unit,
    onSettings: () -> Unit,
    onSharePng: () -> Unit,
    onExportDxf: () -> Unit,
    onHelp: () -> Unit,
    onSaveAlbum: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var modeMenuOpen by remember { mutableStateOf(false) }
    var snapMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    val activeLabel = labels.command(mode.active)
    val activeShort = labels.shortCommand(mode.active)
    Surface(modifier.fillMaxWidth().testTag("sketch-top-command-bar"),
        color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack,
                modifier = Modifier.size(48.dp).semantics { contentDescription = labels.back }) {
                DrawingIcon("back", Modifier.size(24.dp))
            }
            Box(Modifier.weight(1f).height(48.dp)) {
                Row(Modifier.fillMaxWidth().height(48.dp).testTag("sketch-mode-menu-button")
                    .clickable(role = Role.Button) { modeMenuOpen = true }
                    .semantics(mergeDescendants = true) {
                        contentDescription = "${labels.modeMenu}: $activeLabel"
                    }
                    .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    DrawingIcon(sketchCommandIconName(mode.active), Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(activeShort, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f))
                    Text("▾", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = modeMenuOpen, onDismissRequest = { modeMenuOpen = false }) {
                    mode.menuItems.forEach { item ->
                        val label = labels.command(item.command)
                        DropdownMenuItem(
                            enabled = item.enabled,
                            text = { Text(label, fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Normal) },
                            leadingIcon = { if (item.selected) DrawingIcon("confirm", Modifier.size(18.dp)) },
                            onClick = {
                                modeMenuOpen = false
                                onModeCommand(item.command)
                            },
                            modifier = Modifier.semantics {
                                contentDescription = label
                                selected = item.selected
                            },
                        )
                    }
                }
            }
            IconButton(enabled = canUndo, onClick = onUndo,
                modifier = Modifier.size(48.dp).semantics { contentDescription = labels.undo }) {
                DrawingIcon("undo", Modifier.size(22.dp))
            }
            IconButton(enabled = canRedo, onClick = onRedo,
                modifier = Modifier.size(48.dp).semantics { contentDescription = labels.redo }) {
                DrawingIcon("undo", Modifier.size(22.dp).graphicsLayer { scaleX = -1f })
            }
            Box(Modifier.size(48.dp)) {
                IconButton(onClick = { snapMenuOpen = true },
                    modifier = Modifier.size(48.dp).semantics { contentDescription = labels.snap }) {
                    Box {
                        DrawingIcon("snap", Modifier.size(22.dp))
                        if (snap.gridEnabled || snap.moveTogetherEnabled) {
                            Box(Modifier.align(Alignment.TopEnd).size(7.dp)
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.primary))
                        }
                    }
                }
                DropdownMenu(expanded = snapMenuOpen, onDismissRequest = { snapMenuOpen = false }) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(labels.snapMenuTitle, style = MaterialTheme.typography.titleSmall)
                        GridSnapControl(snap.gridEnabled, labels.gridSnap, compact = false, onChange = onGridSnapChange)
                        GridSnapControl(snap.moveTogetherEnabled, labels.moveTogether, compact = false, onChange = onMoveTogetherChange)
                    }
                }
            }
            Box(Modifier.size(48.dp)) {
                IconButton(onClick = { moreMenuOpen = true },
                    modifier = Modifier.size(48.dp).semantics { contentDescription = labels.more }) {
                    DrawingIcon("more_vert", Modifier.size(22.dp))
                }
                DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                    @Composable fun item(label: String, action: () -> Unit) {
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = { moreMenuOpen = false; action() },
                            modifier = Modifier.semantics { contentDescription = label },
                        )
                    }
                    item(labels.settings, onSettings)
                    item(labels.sharePng, onSharePng)
                    item(labels.exportDxf, onExportDxf)
                    if (onSaveAlbum != null && labels.saveAlbum != null) item(labels.saveAlbum, onSaveAlbum)
                    item(labels.help, onHelp)
                }
            }
        }
    }
}

@Composable
fun SketchMainToolbar(
    model: SketchMainToolbarModel,
    labels: SketchChromeLabels,
    tools: SketchToolsMenuModel,
    onCommand: (SketchUiCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    var toolsOpen by remember { mutableStateOf(false) }
    Surface(modifier.fillMaxWidth().testTag("sketch-main-toolbar"),
        color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            model.items.forEach { item ->
                SketchMainCell(
                    command = item.command,
                    label = labels.shortCommand(item.command),
                    description = labels.command(item.command),
                    selected = item.selected,
                    enabled = item.enabled,
                    modifier = Modifier.weight(1f).height(56.dp),
                    onClick = { onCommand(item.command) },
                )
            }
            Box(Modifier.weight(1f).height(56.dp)) {
                SketchMainCell(
                    command = model.toolsCommand,
                    label = labels.shortCommand(model.toolsCommand),
                    description = labels.command(model.toolsCommand),
                    selected = model.toolsSelected,
                    enabled = true,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    onClick = { toolsOpen = true },
                )
                DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false },
                    modifier = Modifier.width(264.dp)) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        tools.groups.forEachIndexed { groupIndex, group ->
                            if (groupIndex > 0) {
                                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            }
                            Text(labels.group(group.id),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                            group.items.forEach { item ->
                                val label = labels.command(item.command)
                                DropdownMenuItem(
                                    enabled = item.enabled,
                                    text = { Text(label, fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Normal) },
                                    leadingIcon = { DrawingIcon(sketchCommandIconName(item.command), Modifier.size(20.dp)) },
                                    trailingIcon = { if (item.selected) DrawingIcon("confirm", Modifier.size(18.dp)) },
                                    onClick = {
                                        toolsOpen = false
                                        onCommand(item.command)
                                    },
                                    modifier = Modifier.semantics {
                                        contentDescription = label
                                        selected = item.selected
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SketchMainCell(
    command: SketchUiCommand,
    label: String,
    description: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .clip(RoundedCornerShape(0.dp))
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
            DrawingIcon(sketchCommandIconName(command), Modifier.size(22.dp))
        }
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = if (selected) activeColor else inactiveColor,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 11.sp,
            lineHeight = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
