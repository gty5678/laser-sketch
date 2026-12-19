package com.example.boschlaser.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.boschlaser.shared.model.BoardFill
import com.example.boschlaser.shared.model.BoardShape
import com.example.boschlaser.shared.model.ColumnFill
import com.example.boschlaser.shared.model.DoorStyle
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.WallAlignment
import com.example.boschlaser.shared.model.WallFill

data class SketchContextLabels(
    val actionLabels: Map<SketchContextActionId, String> = emptyMap(),
    val actionDescriptions: Map<SketchContextActionId, String> = emptyMap(),
    val more: String = "More",
    val referenceLine: String = "",
    val alignmentLabels: List<String> = emptyList(),
    val wallFillLabels: List<String> = emptyList(),
    val columnFillLabels: List<String> = emptyList(),
    val boardFillLabels: List<String> = emptyList(),
    val shapeLabels: List<String> = emptyList(),
    val doorStyleLabels: Map<DoorStyle, String> = emptyMap(),
    val wallSingle: String = "",
    val wallContinuous: String = "",
    val objectMenu: String = "",
    val deleteVertexMinimum: String = "",
    val deleteVertexInvalid: String = "",
    val finish: String = "",
    val finishDescription: String = "",
    val exit: String = "",
    val exitDescription: String = "",
    val wallThicknessTitle: String = "",
    val wallThicknessApply: String = "",
    val wallThicknessInvalid: String = "",
    val widthTitle: String = "",
    val widthInvalid: String = "",
    val columnWidthTitle: String = "",
    val columnDepthTitle: String = "",
    val columnSizeInvalid: String = "",
    val angleTitle: String = "",
    val angleInvalid: String = "",
    val apply: String = "",
    val cancel: String = "",
) {
    fun actionLabel(id: SketchContextActionId): String = actionLabels[id] ?: id.name
    fun actionDescription(id: SketchContextActionId): String = actionDescriptions[id] ?: actionLabel(id)
}

data class SketchContextState(
    val model: SketchContextRowModel,
    val contextKey: String = "",
    val displayLabels: Map<SketchContextActionId, String> = emptyMap(),
    val wallContinuous: Boolean = true,
    val wallAlignment: WallAlignment = WallAlignment.CENTER,
    val wallFill: WallFill = WallFill.BLANK,
    val columnCircular: Boolean = false,
    val columnFill: ColumnFill = ColumnFill.BLACK,
    val doorStyle: DoorStyle = DoorStyle.SINGLE,
    val boardShape: BoardShape = BoardShape.RECTANGLE,
    val boardFill: BoardFill = BoardFill.WHITE,
    val floorFill: BoardFill = BoardFill.WOOD,
    val ceilingShape: LineShape = LineShape.POLYGON,
    val wallThicknessMm: Double = 240.0,
    val openingWidthMm: Double = 900.0,
    val columnWidthMm: Double = 400.0,
    val columnDepthMm: Double = 400.0,
    val columnRotationDegrees: Double = 0.0,
    val angularDimension: Boolean = false,
    val objectMenuDeleteLabel: String = "",
    val deleteVertexReason: String = "",
    val objectMenuIdentity: String = "",
)

class SketchContextCallbacks(
    val onContinuousChange: (Boolean) -> Unit = {},
    val onWallThicknessChange: (Double) -> Boolean = { false },
    val onWallControlLineChange: (WallAlignment) -> Unit = {},
    val onWallFillChange: (WallFill) -> Unit = {},
    val onStraighten: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onDeleteVertex: () -> Unit = {},
    val onProperties: () -> Unit = {},
    val onObjectMenuDelete: () -> Unit = {},
    val onOpeningWidthChange: (Double) -> Boolean = { false },
    val onDoorStyleChange: (DoorStyle) -> Unit = {},
    val onFlipHinge: () -> Unit = {},
    val onFlipSide: () -> Unit = {},
    val onColumnShapeChange: (Boolean) -> Unit = {},
    val onColumnSizeChange: (Double, Double) -> Boolean = { _, _ -> false },
    val onColumnAngleChange: (Double) -> Boolean = { false },
    val onColumnFillChange: (ColumnFill) -> Unit = {},
    val onBoardShapeChange: (BoardShape) -> Unit = {},
    val onBoardFillChange: (BoardFill) -> Unit = {},
    val onFloorFillChange: (BoardFill) -> Unit = {},
    val onCeilingShapeChange: (LineShape) -> Unit = {},
    val onAngularDimensionChange: (Boolean) -> Unit = {},
    val onFinish: () -> Unit = {},
    val onExit: () -> Unit = {},
)

private sealed interface SketchContextEdit {
    data class WallThickness(val initial: Double) : SketchContextEdit
    data class OpeningWidth(val initial: Double) : SketchContextEdit
    data class ColumnSize(val width: Double, val depth: Double, val circular: Boolean) : SketchContextEdit
    data class ColumnAngle(val initial: Double) : SketchContextEdit
}

private fun numberText(value: Double): String = when {
    value.isFinite() && value == value.toLong().toDouble() -> value.toLong().toString()
    else -> value.toString()
}

private data class SketchRowItem(val id: String, val content: @Composable () -> Unit)

private val LocalSketchOverflowDismiss = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
fun SketchContextControls(
    state: SketchContextState,
    labels: SketchContextLabels,
    callbacks: SketchContextCallbacks,
    modifier: Modifier = Modifier,
    extraParameterContent: (@Composable () -> Unit)? = null,
) {
    val model = state.model
    if (!model.visible) return

    var edit by remember(state.contextKey) { mutableStateOf<SketchContextEdit?>(null) }
    var alignmentOpen by remember(state.contextKey) { mutableStateOf(false) }
    var doorStyleOpen by remember(state.contextKey) { mutableStateOf(false) }
    LaunchedEffect(state.contextKey) {
        alignmentOpen = false
        doorStyleOpen = false
    }

    fun display(id: SketchContextActionId): String =
        state.displayLabels[id] ?: labels.actionLabel(id)

    fun editWallThickness() {
        edit = SketchContextEdit.WallThickness(state.wallThicknessMm)
    }
    fun editOpeningWidth() {
        edit = SketchContextEdit.OpeningWidth(state.openingWidthMm)
    }
    fun editColumnSize() {
        edit = SketchContextEdit.ColumnSize(state.columnWidthMm, state.columnDepthMm, state.columnCircular)
    }
    fun editColumnAngle() {
        edit = SketchContextEdit.ColumnAngle(state.columnRotationDegrees)
    }

    @Composable
    fun QuickActionChip(
        id: SketchContextActionId?,
        text: String,
        description: String,
        selected: Boolean = false,
        enabled: Boolean = true,
        destructive: Boolean = false,
        onClick: () -> Unit,
    ) {
        SketchActionChip(text, description, selected, enabled, destructive, onClick)
    }

    val optionalItems = buildList<SketchRowItem> {
        model.actions.forEach { action ->
            if (!action.visible || action.id == SketchContextActionId.FINISH) return@forEach
            val id = action.id
            when (id) {
                SketchContextActionId.WALL_CONTINUOUS -> add(SketchRowItem("continuous") {
                    QuickActionChip(null, if (state.wallContinuous) labels.wallContinuous else labels.wallSingle,
                        labels.actionDescription(id), enabled = action.enabled) {
                        callbacks.onContinuousChange(!state.wallContinuous)
                    }
                })
                SketchContextActionId.WALL_THICKNESS -> add(SketchRowItem("thickness") {
                    val value = display(id)
                    QuickActionChip(id, value, value.ifBlank { labels.actionDescription(id) }, enabled = action.enabled) {
                        editWallThickness()
                    }
                })
                SketchContextActionId.WALL_CONTROL_LINE -> add(SketchRowItem("control-line") {
                    val value = state.displayLabels[id] ?: labels.alignmentLabels.getOrNull(when (state.wallAlignment) {
                        WallAlignment.CENTER -> 0
                        WallAlignment.LEFT -> 1
                        WallAlignment.RIGHT -> 2
                    }) ?: labels.actionLabel(id)
                    QuickActionChip(id, value, "${labels.referenceLine} $value", enabled = action.enabled) {
                        alignmentOpen = true
                    }
                })
                SketchContextActionId.WALL_FILL -> add(SketchRowItem("wall-fill") {
                    Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                        WallFillPicker(state.wallFill, labels.wallFillLabels) { callbacks.onWallFillChange(it) }
                    }
                })
                SketchContextActionId.STRAIGHTEN -> add(SketchRowItem("straighten") {
                    QuickActionChip(id, labels.actionLabel(id), labels.actionDescription(id), enabled = action.enabled) {
                        callbacks.onStraighten()
                    }
                })
                SketchContextActionId.DELETE -> add(SketchRowItem("delete") {
                    QuickActionChip(id, labels.actionLabel(id), labels.actionDescription(id),
                        enabled = action.enabled, destructive = true) { callbacks.onDelete() }
                })
                SketchContextActionId.DELETE_VERTEX -> add(SketchRowItem("delete-vertex") {
                    val description = if (!action.enabled && state.deleteVertexReason.isNotBlank())
                        "${labels.actionDescription(id)} ${state.deleteVertexReason}" else labels.actionDescription(id)
                    QuickActionChip(id, labels.actionLabel(id), description,
                        enabled = action.enabled, destructive = true) { callbacks.onDeleteVertex() }
                })
                SketchContextActionId.PROPERTIES -> add(SketchRowItem("properties") {
                    QuickActionChip(id, labels.actionLabel(id), labels.actionDescription(id), enabled = action.enabled) {
                        callbacks.onProperties()
                    }
                })
                SketchContextActionId.OBJECT_MENU -> add(SketchRowItem("object-menu") {
                    SketchObjectMenuChip(labels.objectMenu, state.objectMenuDeleteLabel, state.objectMenuIdentity) {
                        callbacks.onObjectMenuDelete()
                    }
                })
                SketchContextActionId.WIDTH -> add(SketchRowItem("width") {
                    val value = display(id)
                    QuickActionChip(id, value, value.ifBlank { labels.actionDescription(id) }, enabled = action.enabled) {
                        editOpeningWidth()
                    }
                })
                SketchContextActionId.DOOR_STYLE -> add(SketchRowItem("door-style") {
                    val value = display(id)
                    QuickActionChip(id, value, value.ifBlank { labels.actionDescription(id) }, enabled = action.enabled) {
                        doorStyleOpen = true
                    }
                })
                SketchContextActionId.FLIP_HINGE -> add(SketchRowItem("flip-hinge") {
                    QuickActionChip(id, labels.actionLabel(id), labels.actionDescription(id), enabled = action.enabled) {
                        callbacks.onFlipHinge()
                    }
                })
                SketchContextActionId.FLIP_SIDE -> add(SketchRowItem("flip-side") {
                    QuickActionChip(id, labels.actionLabel(id), labels.actionDescription(id), enabled = action.enabled) {
                        callbacks.onFlipSide()
                    }
                })
                SketchContextActionId.COLUMN_SHAPE_SQUARE, SketchContextActionId.COLUMN_SHAPE_ROUND -> add(SketchRowItem(id.name) {
                    QuickActionChip(id, labels.actionLabel(id), labels.actionDescription(id),
                        selected = action.selected, enabled = action.enabled) {
                        callbacks.onColumnShapeChange(id == SketchContextActionId.COLUMN_SHAPE_ROUND)
                    }
                })
                SketchContextActionId.COLUMN_SIZE -> add(SketchRowItem("column-size") {
                    val value = display(id)
                    QuickActionChip(id, value, value.ifBlank { labels.actionDescription(id) }, enabled = action.enabled) {
                        editColumnSize()
                    }
                })
                SketchContextActionId.COLUMN_ANGLE -> add(SketchRowItem("column-angle") {
                    val value = display(id)
                    QuickActionChip(id, value, value.ifBlank { labels.actionDescription(id) }, enabled = action.enabled) {
                        editColumnAngle()
                    }
                })
                SketchContextActionId.COLUMN_FILL -> add(SketchRowItem("column-fill") {
                    Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                        ColumnFillPicker(state.columnFill, labels.columnFillLabels) { callbacks.onColumnFillChange(it) }
                    }
                })
                SketchContextActionId.BOARD_SHAPE_RECT, SketchContextActionId.BOARD_SHAPE_POLYGON,
                SketchContextActionId.BOARD_SHAPE_CIRCLE -> add(SketchRowItem(id.name) {
                    val shape = when (id) {
                        SketchContextActionId.BOARD_SHAPE_POLYGON -> BoardShape.POLYGON
                        SketchContextActionId.BOARD_SHAPE_CIRCLE -> BoardShape.CIRCLE
                        else -> BoardShape.RECTANGLE
                    }
                    QuickActionChip(id, labels.shapeLabels.getOrElse(shape.ordinal) { labels.actionLabel(id) },
                        labels.actionDescription(id), selected = action.selected, enabled = action.enabled) {
                        callbacks.onBoardShapeChange(shape)
                    }
                })
                SketchContextActionId.CEILING_SHAPE_RECT, SketchContextActionId.CEILING_SHAPE_POLYGON,
                SketchContextActionId.CEILING_SHAPE_CIRCLE -> add(SketchRowItem(id.name) {
                    val shape = when (id) {
                        SketchContextActionId.CEILING_SHAPE_POLYGON -> LineShape.POLYGON
                        SketchContextActionId.CEILING_SHAPE_CIRCLE -> LineShape.CIRCLE
                        else -> LineShape.RECTANGLE
                    }
                    QuickActionChip(id, labels.shapeLabels.getOrElse(shape.ordinal) { labels.actionLabel(id) },
                        labels.actionDescription(id), selected = action.selected, enabled = action.enabled) {
                        callbacks.onCeilingShapeChange(shape)
                    }
                })
                SketchContextActionId.BOARD_FILL -> add(SketchRowItem("board-fill") {
                    Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                        BoardFillSwitch(state.boardFill, labels.boardFillLabels, "board-fill-switch",
                            callbacks.onBoardFillChange)
                    }
                })
                SketchContextActionId.FLOOR_FILL -> add(SketchRowItem("floor-fill") {
                    Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                        BoardFillSwitch(state.floorFill, labels.boardFillLabels, "board-fill-switch",
                            callbacks.onFloorFillChange)
                    }
                })
                SketchContextActionId.DIMENSION_LINEAR -> add(SketchRowItem("dim-linear") {
                    QuickActionChip(id, labels.actionLabel(id), labels.actionDescription(id),
                        selected = !state.angularDimension, enabled = action.enabled) {
                        callbacks.onAngularDimensionChange(false)
                    }
                })
                SketchContextActionId.DIMENSION_ANGLE -> add(SketchRowItem("dim-angle") {
                    QuickActionChip(id, labels.actionLabel(id), labels.actionDescription(id),
                        selected = state.angularDimension, enabled = action.enabled) {
                        callbacks.onAngularDimensionChange(true)
                    }
                })
                SketchContextActionId.FINISH -> Unit
            }
        }
    }

    val finishItem = if (model.finishVisible) SketchRowItem("finish") {
        val label = if (model.exitOnly) labels.exit else labels.finish
        val description = if (model.exitOnly) labels.exitDescription else labels.finishDescription
        SketchFinishChip(label, description, model.finishEnabled, exit = model.exitOnly) {
            if (model.exitOnly) callbacks.onExit() else callbacks.onFinish()
        }
    } else null

    Surface(modifier.fillMaxWidth().testTag("sketch-context-row"),
        color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            if (model.kind == SketchContextKind.PARAM_STAIR && extraParameterContent != null) {
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                        extraParameterContent()
                    }
                    optionalItems.forEach { item -> key(item.id) { item.content() } }
                    finishItem?.let { item -> key(item.id) { item.content() } }
                }
            } else {
                SketchAdaptiveRow(
                    optional = optionalItems,
                    fixedEnd = listOfNotNull(finishItem),
                    moreLabel = labels.more,
                )
            }
        }
    }

    val currentEdit = edit
    if (currentEdit != null) {
        when (currentEdit) {
            is SketchContextEdit.WallThickness -> SketchWallThicknessDialog(
                currentEdit.initial, labels,
                onApply = { value ->
                    val ok = callbacks.onWallThicknessChange(value)
                    if (ok) edit = null
                    ok
                },
                onDismiss = { edit = null },
            )
            is SketchContextEdit.OpeningWidth -> SketchOpeningWidthDialog(
                currentEdit.initial, labels,
                onApply = { value ->
                    val ok = callbacks.onOpeningWidthChange(value)
                    if (ok) edit = null
                    ok
                },
                onDismiss = { edit = null },
            )
            is SketchContextEdit.ColumnSize -> SketchColumnSizeDialog(
                currentEdit.width, currentEdit.depth, currentEdit.circular, labels,
                onApply = { width, depth ->
                    val ok = callbacks.onColumnSizeChange(width, depth)
                    if (ok) edit = null
                    ok
                },
                onDismiss = { edit = null },
            )
            is SketchContextEdit.ColumnAngle -> SketchColumnAngleDialog(
                currentEdit.initial, labels,
                onApply = { value ->
                    val ok = callbacks.onColumnAngleChange(value)
                    if (ok) edit = null
                    ok
                },
                onDismiss = { edit = null },
            )
        }
    }

    if (alignmentOpen) {
        AlertDialog(
            onDismissRequest = { alignmentOpen = false },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { alignmentOpen = false }) { Text(labels.cancel) } },
            title = { Text(labels.referenceLine) },
            text = {
                WallControlLinePicker(state.wallAlignment, labels.referenceLine, labels.alignmentLabels,
                    showLabel = false) { selected ->
                    callbacks.onWallControlLineChange(selected)
                    alignmentOpen = false
                }
            },
        )
    }
    if (doorStyleOpen) {
        AlertDialog(
            onDismissRequest = { doorStyleOpen = false },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { doorStyleOpen = false }) { Text(labels.cancel) } },
            title = { Text(labels.actionLabel(SketchContextActionId.DOOR_STYLE)) },
            text = {
                DoorStylePicker(state.doorStyle, labels.doorStyleLabels) { selected ->
                    callbacks.onDoorStyleChange(selected)
                    doorStyleOpen = false
                }
            },
        )
    }
}

@Composable
private fun SketchAdaptiveRow(
    optional: List<SketchRowItem>,
    fixedEnd: List<SketchRowItem>,
    moreLabel: String,
    modifier: Modifier = Modifier,
) {
    var overflowOpen by remember { mutableStateOf(false) }
    val overflowIds = remember { mutableStateOf<List<String>>(emptyList()) }
    val overflowItems = optional.filter { it.id in overflowIds.value }
    Row(modifier.fillMaxWidth().height(48.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        SubcomposeLayout(Modifier.weight(1f).fillMaxHeight()) { constraints ->
            val maxHeight = constraints.maxHeight
            val optionalPlaceables = optional.map { item ->
                subcompose("optional-${item.id}") {
                    Box(Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        contentAlignment = Alignment.Center) {
                        key(item.id) { item.content() }
                    }
                }.first().measure(Constraints(maxHeight = maxHeight))
            }
            val morePlaceable = subcompose("more") {
                SketchOverflowButton(moreLabel, overflowOpen) { overflowOpen = true }
            }.first().measure(Constraints(maxHeight = maxHeight))
            val total = optionalPlaceables.sumOf { it.width }
            val fitsAll = total <= constraints.maxWidth
            val available = if (fitsAll) constraints.maxWidth else constraints.maxWidth - morePlaceable.width
            var used = 0
            var visibleCount = 0
            for (placeable in optionalPlaceables) {
                if (used + placeable.width <= available) {
                    used += placeable.width
                    visibleCount++
                } else break
            }
            val hidden = optional.drop(visibleCount).map { it.id }
            if (hidden != overflowIds.value) overflowIds.value = hidden
            layout(constraints.maxWidth, maxHeight) {
                var x = 0
                optionalPlaceables.take(visibleCount).forEach { placeable ->
                    placeable.placeRelative(x, 0)
                    x += placeable.width
                }
                if (!fitsAll) {
                    morePlaceable.placeRelative(constraints.maxWidth - morePlaceable.width, 0)
                }
            }
        }
        Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            fixedEnd.forEach { item -> key(item.id) { item.content() } }
        }
    }
    if (overflowOpen) {
        Box {
            DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                CompositionLocalProvider(LocalSketchOverflowDismiss provides { overflowOpen = false }) {
                    Column(Modifier.widthIn(min = 180.dp, max = 320.dp).padding(vertical = 4.dp)) {
                        overflowItems.forEach { item ->
                            Box(Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
                                key(item.id) { item.content() }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SketchOverflowButton(label: String, expanded: Boolean, onClick: () -> Unit) {
    Box(Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        .clip(RoundedCornerShape(8.dp))
        .clickable(role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = label }
        .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 12.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
            DrawingIcon("more_vert", Modifier.size(16.dp))
        }
    }
}

@Composable
private fun SketchActionChip(
    text: String,
    description: String,
    selected: Boolean,
    enabled: Boolean,
    destructive: Boolean,
    onClick: () -> Unit,
) {
    val dismissOverflow = LocalSketchOverflowDismiss.current
    val container = when {
        selected -> MaterialTheme.colorScheme.primaryContainer
        else -> Color.Transparent
    }
    val content = when {
        destructive -> MaterialTheme.colorScheme.error
        selected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Box(
        Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(container)
            .clickable(enabled = enabled, role = Role.Button) {
                dismissOverflow()
                onClick()
            }
            .semantics(mergeDescendants = true) {
                contentDescription = description
                this.selected = selected
            }
            .padding(horizontal = 8.dp)
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = content, fontSize = 12.sp, lineHeight = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SketchFinishChip(label: String, description: String, enabled: Boolean, exit: Boolean, onClick: () -> Unit) {
    val dismissOverflow = LocalSketchOverflowDismiss.current
    val background = if (exit) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary
    val foreground = if (exit) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimary
    Box(
        Modifier.defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .clickable(enabled = enabled, role = Role.Button) {
                dismissOverflow()
                onClick()
            }
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(horizontal = 10.dp)
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = foreground, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun SketchObjectMenuChip(label: String, deleteLabel: String, identity: String, onDelete: () -> Unit) {
    val dismissOverflow = LocalSketchOverflowDismiss.current
    var expanded by remember { mutableStateOf(false) }
    var openedIdentity by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(identity) {
        expanded = false
        openedIdentity = null
    }
    Box {
        IconButton(onClick = {
            openedIdentity = identity
            expanded = true
        }, modifier = Modifier.size(48.dp).semantics { contentDescription = label }) {
            DrawingIcon("more_vert", Modifier.size(22.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = {
            expanded = false
            openedIdentity = null
        }) {
            DropdownMenuItem(
                text = { Text(deleteLabel, color = MaterialTheme.colorScheme.error) },
                onClick = {
                    val opened = openedIdentity
                    expanded = false
                    openedIdentity = null
                    if (opened != null && opened == identity) {
                        dismissOverflow()
                        onDelete()
                    }
                },
                modifier = Modifier.semantics { contentDescription = deleteLabel },
            )
        }
    }
}

@Composable
private fun BoardFillSwitch(fill: BoardFill, labels: List<String>, tag: String, onSelect: (BoardFill) -> Unit) {
    BoardSwitch(BoardFill.entries, fill, labels, tag, onSelect) { value, color ->
        val inset = 5.dp.toPx()
        drawRect(Color.White)
        if (value != BoardFill.WHITE) drawBoardPattern(value, 6.dp.toPx().toDouble(), androidx.compose.ui.geometry.Offset.Zero, color)
        drawRect(color, androidx.compose.ui.geometry.Offset(inset, inset),
            androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset),
            style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
    }
}

@Composable
private fun SketchWallThicknessDialog(initial: Double, labels: SketchContextLabels,
    onApply: (Double) -> Boolean, onDismiss: () -> Unit) {
    var draft by remember { mutableStateOf(TextFieldValue(numberText(initial))) }
    var error by remember { mutableStateOf<String?>(null) }
    fun apply(text: String): Boolean {
        val parsed = text.trim().toDoubleOrNull()
        val ok = parsed != null && onApply(parsed)
        error = if (ok) null else labels.wallThicknessInvalid
        return ok
    }
    AlertDialog(onDismissRequest = onDismiss, confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(labels.cancel) } }, text = {
        Column(Modifier.heightIn(max = 420.dp)) {
            NumberProperty(draft, labels.wallThicknessTitle,
                labels.wallThicknessApply.ifBlank { labels.apply },
                onValue = { draft = it; error = null },
                onApply = { apply(draft.text) }, error = error)
            WallThicknessPresets(draft.text) { selected ->
                draft = TextFieldValue(selected, androidx.compose.ui.text.TextRange(0, selected.length))
                apply(selected)
            }
        }
    })
}

@Composable
private fun SketchOpeningWidthDialog(initial: Double, labels: SketchContextLabels,
    onApply: (Double) -> Boolean, onDismiss: () -> Unit) {
    var draft by remember { mutableStateOf(TextFieldValue(numberText(initial))) }
    var error by remember { mutableStateOf<String?>(null) }
    fun apply(text: String): Boolean {
        val parsed = text.trim().toDoubleOrNull()
        val ok = parsed != null && onApply(parsed)
        error = if (ok) null else labels.widthInvalid
        return ok
    }
    AlertDialog(onDismissRequest = onDismiss, confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(labels.cancel) } }, text = {
        NumberProperty(draft, labels.widthTitle, labels.apply,
            onValue = { draft = it; error = null },
            onApply = { apply(draft.text) }, error = error,
            openingWidthPresets = true)
    })
}

@Composable
private fun SketchColumnSizeDialog(width: Double, depth: Double, circular: Boolean, labels: SketchContextLabels,
    onApply: (Double, Double) -> Boolean, onDismiss: () -> Unit) {
    var widthDraft by remember { mutableStateOf(TextFieldValue(numberText(width))) }
    var depthDraft by remember { mutableStateOf(TextFieldValue(numberText(depth))) }
    var error by remember { mutableStateOf<String?>(null) }
    fun apply() {
        val w = widthDraft.text.trim().toDoubleOrNull()
        val d = if (circular) w else depthDraft.text.trim().toDoubleOrNull()
        val ok = w != null && d != null && onApply(w, d)
        error = if (ok) null else labels.columnSizeInvalid
    }
    AlertDialog(onDismissRequest = onDismiss, confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(labels.cancel) } }, text = {
        ColumnSizeProperty(widthDraft, if (circular) null else depthDraft,
            labels.columnWidthTitle, labels.columnDepthTitle, labels.apply,
            onWidth = { widthDraft = it; error = null },
            onDepth = { depthDraft = it; error = null },
            onApply = { apply() }, error = error)
    })
}

@Composable
private fun SketchColumnAngleDialog(initial: Double, labels: SketchContextLabels,
    onApply: (Double) -> Boolean, onDismiss: () -> Unit) {
    var draft by remember { mutableStateOf(TextFieldValue(numberText(initial))) }
    var error by remember { mutableStateOf<String?>(null) }
    fun apply(text: String): Boolean {
        val parsed = text.trim().toDoubleOrNull()
        val ok = parsed != null && onApply(parsed)
        error = if (ok) null else labels.angleInvalid
        return ok
    }
    AlertDialog(onDismissRequest = onDismiss, confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(labels.cancel) } }, text = {
        NumberProperty(draft, labels.angleTitle, labels.apply,
            onValue = { draft = it; error = null },
            onApply = { apply(draft.text) }, error = error,
            columnAnglePresets = true)
    })
}
