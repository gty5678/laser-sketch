package com.example.boschlaser.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.command.*
import com.example.boschlaser.shared.editor.*
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.model.Column as SketchColumn

internal fun field(value: Double) = decimal(value).let { TextFieldValue(it, TextRange(it.length)) }
internal val lineLabels get() = listOf("center_line", "inner_line", "outer_line").map(::label)
internal val doorLabels get() = DoorStyle.entries.associateWith { label("door_${it.name.lowercase()}") }

@Composable
internal fun IosNumberDialog(title: String, initial: List<Pair<String, Double>>, apply: (List<Double>) -> Boolean, dismiss: () -> Unit) {
    val values = remember { initial.map { field(it.second) }.toMutableStateList() }
    var invalid by remember { mutableStateOf(false) }
    fun submit() {
        val parsed = values.map { it.text.toDoubleOrNull() }
        invalid = parsed.any { it == null || !it.isFinite() } || !apply(parsed.filterNotNull())
        if (!invalid) dismiss()
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = {
        Column {
            initial.forEachIndexed { index, item -> OutlinedTextField(values[index], { values[index] = it; invalid = false },
                label = { Text(label(item.first)) }, singleLine = true, isError = invalid)
                if (item.first == "rotation") ColumnAnglePresets(values[index].text) { selected ->
                    values[index] = TextFieldValue(selected, TextRange(0, selected.length))
                    submit()
                }
                if (item.first == "wall_thickness") WallThicknessPresets(values[index].text) { selected ->
                    values[index] = TextFieldValue(selected, TextRange(0, selected.length))
                    submit()
                }
            }
            val widthIndex = initial.indexOfFirst { it.first == "width" || it.first == "diameter" }
            val depthIndex = initial.indexOfFirst { it.first == "depth" }
            if (widthIndex >= 0) {
                val select: (String) -> Unit = { selected ->
                    val draft = TextFieldValue(selected, TextRange(0, selected.length))
                    values[widthIndex] = draft
                    if (depthIndex >= 0) values[depthIndex] = draft
                    submit()
                }
                if (depthIndex >= 0 || initial[widthIndex].first == "diameter") {
                    ColumnSizePresets(values[widthIndex].text, values.getOrNull(depthIndex)?.text, select)
                } else OpeningWidthPresets(values[widthIndex].text, select)
            }
            if (invalid) Text(label("invalid_value"), color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { TextButton(onClick = { submit() }) { Text(label("apply")) } }, dismissButton = { TextButton(onClick = dismiss) { Text(label("cancel")) } })
}

@Composable
internal fun IosSketchProperties(editor: SketchEditor, accept: (SketchCommand) -> Boolean, update: () -> Unit) {
    val selection = editor.state.selection
    val document = editor.document
    Column(verticalArrangement = Arrangement.spacedBy(propertyPanelRowSpacing)) {
        when (selection) {
            is Selection.Decoration -> document.decorations[selection.id]?.let { item ->
                DecorationTools(item, ::label) { accept(UpdateDecorationCommand(it)) }
            }
            is Selection.Stair -> document.stairs[selection.id]?.let { stair ->
                StairTools(stair, ::label) { accept(UpdateStairCommand(it)) }
            }
            is Selection.Board -> document.boards[selection.id]?.let { board ->
                BoardTools(board.shape.toBoardToolType(), board.fill, listOf(label("board_rectangle"), label("board_polygon"), label("board_circle")), listOf(label("board_white"), label("board_grid"), label("board_wood")), { accept(UpdateBoardCommand(board.withShape(it.toBoardShape() ?: board.shape))) },
                    { accept(UpdateBoardCommand(board.copy(fill = it))) })
                if (board.shape == BoardShape.POLYGON) {
                    Text(label("board_vertex_hint"))
                }
            }
            is Selection.Floor -> document.floors[selection.id]?.let { floor ->
                BoardTools(null, floor.fill, emptyList(), listOf(label("board_white"), label("board_grid"), label("board_wood")), {},
                    { accept(UpdateFloorCommand(floor.copy(fill = it))) })
            }
            is Selection.Wall -> document.walls[selection.id]?.let { wall ->
                IosElevation(wall.id, wall.height, accept)
                var thicknessVisible by remember(wall.id) { mutableStateOf(false) }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    TextButton(onClick = { thicknessVisible = true }) {
                        Text("${label("wall_thickness")} ${decimal(wall.thickness)}")
                    }
                    WallFillPicker(wall.fill, listOf(label("wall_fill_blank"), label("wall_fill_hatch"),
                        label("wall_fill_black"))) { accept(ChangeWallFillCommand(wall.id, it)) }
                }
                if (thicknessVisible) IosNumberDialog(label("wall_thickness"), listOf("wall_thickness" to wall.thickness),
                    { accept(ChangeWallThicknessCommand(wall.id, it[0])) }, { thicknessVisible = false })
            }
            is Selection.Column -> document.columns[selection.id]?.let { column ->
                val width = when (column) { is RectColumn -> column.width; is CircularColumn -> column.diameter }
                val rectangle = column as? RectColumn
                var property by remember(column.id) { mutableStateOf<Int?>(null) }
                ColumnPropertyTools(column.fill, listOf(label("column_fill_white"), label("column_fill_black")),
                    listOfNotNull(
                        if (rectangle == null) "${label("diameter")} ${decimal(width)}"
                        else "${label("column_size")} " + label("length_mm").replace("%s", "${decimal(width)} × ${decimal(rectangle.depth)}"),
                        rectangle?.let { "${label("rotation")} ${decimal(it.rotationDegrees)}°" }),
                    { accept(ChangeColumnFillCommand(column.id, it)) }, { property = it })
                property?.let { editing ->
                    val initial = if (editing == 0) {
                        if (rectangle == null) listOf("diameter" to width)
                        else listOf("width" to width, "depth" to rectangle.depth)
                    } else listOf("rotation" to (rectangle?.rotationDegrees ?: 0.0))
                    IosNumberDialog(label(if (editing == 0) "column_size" else "rotation"), initial,
                        { values -> accept(if (editing == 0) ResizeColumnCommand(column.id, values[0], values.getOrElse(1) { values[0] })
                            else RotateColumnCommand(column.id, values[0])) }, { property = null })
                }
            }
            is Selection.Opening -> document.openings[selection.id]?.let { opening ->
                if (opening.type != OpeningType.DOOR) IosOpeningProperties(opening, accept)
            }
            is Selection.Line -> document.lines[selection.id]?.let { line ->
                LinePropertiesPanel(line,
                    LinePropertyLabels(label("element_height"), label("invalid_value"),
                        label("apply"), label("cancel")),
                    formatHeight = ::millimeters,
                    onUpdateHeight = { heightMm ->
                        if (heightMm == line.heightMm) true
                        else editor.updateLineHeight(line.id, heightMm).also { if (it) update() }
                    },
                    shapeLabels = listOf(label("board_rectangle"), label("board_polygon"), label("board_circle")),
                    onUpdateShape = { shape ->
                        if (shape == line.shape) true else accept(UpdateLineShapeCommand(line.id, shape))
                    })
                if (line.shape == LineShape.POLYGON && line.closed) {
                    Text(label("board_vertex_hint"))
                }
            }
            is Selection.Note -> document.notes[selection.id]?.let { note ->
                NotePropertiesPanel(note,
                    NotePropertyLabels(label("note_properties"), label("note_text"), label("apply"),
                        label("note_invalid"), label("note_add_leader"), label("note_remove_leader"),
                        label("note_height"), label("note_height_hint"), label("note_height_invalid")),
                    onSave = { text -> editor.updateNote(note.id, text).also { if (it) update() } },
                    onSetLeader = { leader -> editor.setNoteLeader(note.id, leader); update() },
                    onSaveHeight = { height -> editor.updateNoteHeight(note.id, height).also { if (it) update() } })
            }
            else -> Unit
        }
    }
}

@Composable
internal fun IosOpeningProperties(opening: Opening, accept: (SketchCommand) -> Boolean) {
    IosElevation(opening.id, opening.height, accept)
    var widthVisible by remember(opening.id) { mutableStateOf(false) }
    TextButton(onClick = { widthVisible = true }) { Text("${label("width")} ${decimal(opening.width)}") }
    if (widthVisible) IosNumberDialog(label("width"), listOf("width" to opening.width),
        { accept(ChangeOpeningPropertiesCommand(opening.id, it[0])) }, { widthVisible = false })
    if (opening.type == OpeningType.DOOR) {
        var styleVisible by remember(opening.id) { mutableStateOf(false) }
        TextButton(onClick = { styleVisible = true }) { Text(doorLabels.getValue(opening.doorStyle)) }
        if (styleVisible) AlertDialog(onDismissRequest = { styleVisible = false }, confirmButton = {},
            dismissButton = { TextButton(onClick = { styleVisible = false }) { Text(label("cancel")) } },
            text = { DoorStylePicker(opening.doorStyle, doorLabels) {
                if (accept(ChangeDoorStyleCommand(opening.id, it))) styleVisible = false
            } })
    }
}

@Composable
private fun IosElevation(id: String, height: Double, accept: (SketchCommand) -> Boolean) {
    var visible by remember(id) { mutableStateOf(false) }
    TextButton(onClick = { visible = true }) { Text("${label("element_height")} ${decimal(height)}") }
    if (visible) IosNumberDialog(label("element_height"), listOf("element_height" to height),
        { accept(ChangeElevationCommand(id, it[0])) }, { visible = false })
}
