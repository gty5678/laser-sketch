package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.model.BoardFill
import com.example.boschlaser.shared.model.BoardShape
import com.example.boschlaser.shared.model.CircularColumn
import com.example.boschlaser.shared.model.ColumnFill
import com.example.boschlaser.shared.model.DoorStyle
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.RectColumn
import com.example.boschlaser.shared.model.WallAlignment
import com.example.boschlaser.shared.model.WallFill
import com.example.boschlaser.shared.model.RoomUnit
import com.example.boschlaser.shared.model.Stair
import com.example.boschlaser.shared.model.StairDirection
import com.example.boschlaser.shared.model.StairShape

internal fun iosChromeLabels(): SketchChromeLabels = SketchChromeLabels(
    commandLabels = mapOf(
        SketchUiCommand.MAIN_SELECT to label("select"),
        SketchUiCommand.MAIN_WALL to label("wall"),
        SketchUiCommand.MAIN_DOOR to label("door"),
        SketchUiCommand.MAIN_WINDOW to label("window"),
        SketchUiCommand.MAIN_DIMENSION to label("dimension"),
        SketchUiCommand.MAIN_TOOLS to label("sketch_tool_tools"),
        SketchUiCommand.MODE_SELECT to label("select"),
        SketchUiCommand.MODE_PAN to label("pan"),
        SketchUiCommand.MODE_BOX_SELECT to label("box_select"),
        SketchUiCommand.MODE_TRIM to label("trim"),
        SketchUiCommand.MODE_EXTEND to label("extend"),
        SketchUiCommand.MODE_PERPENDICULAR to label("perpendicular"),
        SketchUiCommand.MODE_SPLIT to label("split"),
        SketchUiCommand.MODE_MEASURE to label("measure"),
        SketchUiCommand.TOOL_RECT_COLUMN to label("sketch_tool_rect_column"),
        SketchUiCommand.TOOL_CIRCLE_COLUMN to label("sketch_tool_circle_column"),
        SketchUiCommand.TOOL_BOARD to label("board"),
        SketchUiCommand.TOOL_FLOOR to label("floor"),
        SketchUiCommand.TOOL_STAIR to label("stair"),
        SketchUiCommand.TOOL_ROOM to label("room"),
        SketchUiCommand.TOOL_CEILING to label("line"),
        SketchUiCommand.TOOL_NOTE to label("note"),
        SketchUiCommand.TOOL_ANGLE to label("sketch_tool_angle"),
        SketchUiCommand.TOOL_DECORATION to label("decoration"),
    ),
    shortCommandLabels = mapOf(
        SketchUiCommand.MAIN_SELECT to label("select"),
        SketchUiCommand.MAIN_WALL to label("wall"),
        SketchUiCommand.MAIN_DOOR to label("door"),
        SketchUiCommand.MAIN_WINDOW to label("window"),
        SketchUiCommand.MAIN_DIMENSION to label("dimension"),
        SketchUiCommand.MAIN_TOOLS to label("sketch_short_tools"),
        SketchUiCommand.MODE_SELECT to label("select"),
        SketchUiCommand.MODE_PAN to label("pan"),
        SketchUiCommand.MODE_BOX_SELECT to label("box_select"),
        SketchUiCommand.MODE_TRIM to label("sketch_short_join"),
        SketchUiCommand.MODE_EXTEND to label("sketch_short_extend"),
        SketchUiCommand.MODE_PERPENDICULAR to label("sketch_short_perpendicular"),
        SketchUiCommand.MODE_SPLIT to label("sketch_short_split"),
        SketchUiCommand.MODE_MEASURE to label("measure"),
        SketchUiCommand.TOOL_RECT_COLUMN to label("sketch_short_column"),
        SketchUiCommand.TOOL_CIRCLE_COLUMN to label("sketch_short_round_column"),
        SketchUiCommand.TOOL_BOARD to label("board"),
        SketchUiCommand.TOOL_FLOOR to label("floor"),
        SketchUiCommand.TOOL_STAIR to label("stair"),
        SketchUiCommand.TOOL_ROOM to label("room"),
        SketchUiCommand.TOOL_CEILING to label("sketch_short_ceiling"),
        SketchUiCommand.TOOL_NOTE to label("sketch_short_note"),
        SketchUiCommand.TOOL_ANGLE to label("angle"),
        SketchUiCommand.TOOL_DECORATION to label("decoration"),
    ),
    groupLabels = mapOf(
        "wall_edit" to label("sketch_tool_group_wall_edit"),
        "building" to label("sketch_tool_group_building"),
        "spaces" to label("sketch_tool_group_spaces"),
        "projection" to label("sketch_tool_group_projection"),
        "annotation" to label("sketch_tool_group_annotation"),
    ),
    back = label("save_back"),
    modeMenu = label("sketch_mode_menu"),
    undo = label("undo"),
    redo = label("redo"),
    snap = label("sketch_snap"),
    more = label("sketch_more_actions"),
    settings = label("settings"),
    sharePng = label("export_png"),
    exportDxf = label("export_dxf"),
    help = label("help"),
    saveAlbum = label("save_album"),
    gridSnap = label("grid_snap"),
    moveTogether = label("move_together"),
    snapMenuTitle = label("sketch_snap_menu"),
)

internal fun iosContextLabels(model: SketchContextRowModel): SketchContextLabels {
    val shapeLabels = listOf(label("board_rectangle"), label("board_polygon"), label("board_circle"))
    val labels = mapOf(
        SketchContextActionId.WALL_CONTINUOUS to label("wall_drawing_continuous"),
        SketchContextActionId.WALL_THICKNESS to label("wall_thickness"),
        SketchContextActionId.WALL_CONTROL_LINE to label("control_line"),
        SketchContextActionId.STRAIGHTEN to label("straighten"),
        SketchContextActionId.DELETE to label("delete"),
        SketchContextActionId.DELETE_VERTEX to label("board_delete_vertex"),
        SketchContextActionId.PROPERTIES to label("properties"),
        SketchContextActionId.WIDTH to label("width"),
        SketchContextActionId.DOOR_STYLE to label("sketch_door_style"),
        SketchContextActionId.FLIP_HINGE to label("sketch_flip_hinge"),
        SketchContextActionId.FLIP_SIDE to label("sketch_flip_side"),
        SketchContextActionId.COLUMN_SHAPE_SQUARE to label("sketch_column_shape_square"),
        SketchContextActionId.COLUMN_SHAPE_ROUND to label("sketch_column_shape_round"),
        SketchContextActionId.COLUMN_SIZE to label("sketch_action_column_size"),
        SketchContextActionId.COLUMN_ANGLE to label("rotation"),
        SketchContextActionId.ROOM_NAME to label("room_name"),
        SketchContextActionId.ROOM_UNIT to label("unit"),
        SketchContextActionId.STAIR_STRAIGHT to label("stair_straight"),
        SketchContextActionId.STAIR_RETURN to label("stair_return"),
        SketchContextActionId.STAIR_MIRROR to label("stair_mirror"),
        SketchContextActionId.STAIR_UP to label("stair_up"),
        SketchContextActionId.STAIR_DOWN to label("stair_down"),
        SketchContextActionId.STAIR_DIMENSIONS to label("stair_dimensions"),
        SketchContextActionId.BOARD_SHAPE_RECT to shapeLabels[0],
        SketchContextActionId.BOARD_SHAPE_POLYGON to shapeLabels[1],
        SketchContextActionId.BOARD_SHAPE_CIRCLE to shapeLabels[2],
        SketchContextActionId.CEILING_SHAPE_RECT to shapeLabels[0],
        SketchContextActionId.CEILING_SHAPE_POLYGON to shapeLabels[1],
        SketchContextActionId.CEILING_SHAPE_CIRCLE to shapeLabels[2],
        SketchContextActionId.DIMENSION_LINEAR to label("sketch_dimension_linear"),
        SketchContextActionId.DIMENSION_ANGLE to label("sketch_dimension_angle"),
    )
    val descriptions = labels.toMutableMap()
    descriptions[SketchContextActionId.STRAIGHTEN] = label(if (model.kind == SketchContextKind.QUICK_STAIR) "straighten_stair" else "straighten")
    descriptions[SketchContextActionId.DELETE] = label("delete")
    descriptions[SketchContextActionId.DELETE_VERTEX] = label("board_delete_vertex")
    descriptions[SketchContextActionId.PROPERTIES] = label("properties")
    descriptions[SketchContextActionId.WIDTH] = label("width")
    descriptions[SketchContextActionId.DOOR_STYLE] = label("sketch_door_style")
    descriptions[SketchContextActionId.FLIP_HINGE] = label("sketch_flip_hinge")
    descriptions[SketchContextActionId.FLIP_SIDE] = label("sketch_flip_side")
    descriptions[SketchContextActionId.COLUMN_SHAPE_SQUARE] = label("sketch_tool_rect_column")
    descriptions[SketchContextActionId.COLUMN_SHAPE_ROUND] = label("sketch_tool_circle_column")
    descriptions[SketchContextActionId.DIMENSION_LINEAR] = label("sketch_dimension_linear")
    descriptions[SketchContextActionId.DIMENSION_ANGLE] = label("sketch_tool_angle")
    return SketchContextLabels(
        actionLabels = labels,
        actionDescriptions = descriptions,
        more = label("sketch_context_more"),
        referenceLine = label("control_line"),
        alignmentLabels = listOf(label("center_line"), label("inner_line"), label("outer_line")),
        wallFillLabels = listOf(label("wall_fill_blank"), label("wall_fill_hatch"), label("wall_fill_black")),
        columnFillLabels = listOf(label("column_fill_white"), label("column_fill_black")),
        boardFillLabels = listOf(label("board_white"), label("board_grid"), label("board_wood")),
        shapeLabels = shapeLabels,
        doorStyleLabels = DoorStyle.entries.associateWith { label("door_${it.name.lowercase()}") },
        wallSingle = label("wall_drawing_single"),
        wallContinuous = label("wall_drawing_continuous"),
        objectMenu = label("sketch_object_menu"),
        deleteVertexMinimum = label("board_delete_vertex_minimum"),
        deleteVertexInvalid = label("board_delete_vertex_invalid"),
        finish = label("sketch_action_finish"),
        finishDescription = label("finish"),
        exit = label("sketch_action_exit"),
        exitDescription = label("sketch_action_exit"),
        wallThicknessTitle = label("wall_thickness"),
        wallThicknessApply = label("apply"),
        wallThicknessInvalid = label("invalid_value"),
        widthTitle = label("width"),
        widthInvalid = label("invalid_value"),
        columnWidthTitle = label("width"),
        columnDepthTitle = label("depth"),
        columnDiameterTitle = label("diameter"),
        columnSizeInvalid = label("invalid_value"),
        angleTitle = label("rotation"),
        angleInvalid = label("invalid_value"),
        roomNameTitle = label("room_name"),
        roomNameInvalid = label("room_invalid"),
        roomUnitTitle = label("unit"),
        stairLabels = mapOf(
            "stair_width" to label("stair_width"),
            "stair_length" to label("stair_length"),
            "stair_rise" to label("stair_rise"),
            "stair_steps" to label("stair_steps"),
            "stair_landing" to label("stair_landing"),
            "stair_gap" to label("stair_gap"),
            "stair_rotation" to label("stair_rotation"),
            "stair_invalid" to label("stair_invalid"),
        ),
        apply = label("apply"),
        cancel = label("cancel"),
    )
}

internal fun iosContextState(editor: SketchEditor, model: SketchContextRowModel, projectId: String): SketchContextState {
    val coreState = editor.state
    val coreDoc = editor.document
    val placement = editor.placement
    val selection = coreState.selection
    val kind = model.kind
    val display = mutableMapOf<SketchContextActionId, String>()
    val wall = (selection as? Selection.Wall)?.let { coreDoc.walls[it.id] }
    val opening = (selection as? Selection.Opening)?.let { coreDoc.openings[it.id] }
    val column = (selection as? Selection.Column)?.let { coreDoc.columns[it.id] }
    val board = (selection as? Selection.Board)?.let { coreDoc.boards[it.id] }
    val floor = (selection as? Selection.Floor)?.let { coreDoc.floors[it.id] }
    val line = (selection as? Selection.Line)?.let { coreDoc.lines[it.id] }
    val room = coreState.selectedRoomId?.let { coreDoc.rooms[it] }
    if (kind == SketchContextKind.QUICK_ROOM) {
        display[SketchContextActionId.ROOM_NAME] = room?.name.orEmpty()
        display[SketchContextActionId.ROOM_UNIT] = room?.unit?.areaSymbol.orEmpty()
    }
    val wallThickness = if (kind == SketchContextKind.QUICK_WALL) wall?.thickness ?: 240.0 else placement.wallThickness
    display[SketchContextActionId.WALL_THICKNESS] = millimeters(wallThickness)
    val alignment = if (kind == SketchContextKind.QUICK_WALL) wall?.alignment ?: WallAlignment.CENTER else placement.alignment
    val wallFill = if (kind == SketchContextKind.QUICK_WALL) wall?.fill ?: WallFill.BLANK else placement.wallFill
    val circular = if (kind == SketchContextKind.QUICK_COLUMN) column is CircularColumn
        else coreState.tool == ToolType.CIRCLE_COLUMN
    val columnWidth = when {
        kind == SketchContextKind.QUICK_COLUMN && column is RectColumn -> column.width
        kind == SketchContextKind.QUICK_COLUMN && column is CircularColumn -> column.diameter
        else -> placement.columnWidth
    }
    val columnDepth = if (kind == SketchContextKind.QUICK_COLUMN && column is RectColumn) column.depth
        else if (kind == SketchContextKind.QUICK_COLUMN) columnWidth else placement.columnDepth
    val columnRotation = if (kind == SketchContextKind.QUICK_COLUMN) (column as? RectColumn)?.rotationDegrees ?: 0.0
        else placement.columnRotation
    val columnFill = if (kind == SketchContextKind.QUICK_COLUMN) column?.fill ?: ColumnFill.BLACK else placement.columnFill
    display[SketchContextActionId.COLUMN_SIZE] = if (circular)
        "${label("diameter")} ${decimal(columnWidth)}"
    else label("length_mm").replace("%s", "${decimal(columnWidth)} × ${decimal(columnDepth)}")
    display[SketchContextActionId.COLUMN_ANGLE] = "${decimal(columnRotation)}°"
    val openingWidth = when (kind) {
        SketchContextKind.QUICK_DOOR, SketchContextKind.QUICK_WINDOW -> opening?.width ?: 900.0
        SketchContextKind.PARAM_DOOR -> placement.doorWidth
        SketchContextKind.PARAM_WINDOW -> placement.windowWidth
        else -> 900.0
    }
    display[SketchContextActionId.WIDTH] = millimeters(openingWidth)
    val doorStyle = if (kind == SketchContextKind.QUICK_DOOR) opening?.doorStyle ?: DoorStyle.SINGLE else placement.doorStyle
    display[SketchContextActionId.DOOR_STYLE] = doorLabels.getValue(doorStyle)
    val boardShape = if (kind == SketchContextKind.QUICK_BOARD) board?.shape ?: BoardShape.RECTANGLE else placement.boardShape
    val boardFill = if (kind == SketchContextKind.QUICK_BOARD) board?.fill ?: BoardFill.WHITE else placement.boardFill
    val floorFill = if (kind == SketchContextKind.QUICK_FLOOR) floor?.fill ?: BoardFill.WOOD else placement.floorFill
    val fillLabels = listOf(label("board_white"), label("board_grid"), label("board_wood"))
    display[SketchContextActionId.BOARD_FILL] = fillLabels.getOrElse(boardFill.ordinal) { "" }
    display[SketchContextActionId.FLOOR_FILL] = fillLabels.getOrElse(floorFill.ordinal) { "" }
    val ceilingShape = if (kind == SketchContextKind.QUICK_LINE) line?.shape ?: LineShape.POLYGON else placement.ceilingShape
    val deleteLabel = when (model.wholeDeleteKind) {
        WholeDeleteKind.BOARD -> label("sketch_delete_whole_board")
        WholeDeleteKind.CEILING -> label("sketch_delete_whole_ceiling")
        else -> label("delete")
    }
    val vertexReason = when (model.vertexDeleteBlock) {
        VertexDeleteBlock.MINIMUM_VERTICES -> label("board_delete_vertex_minimum")
        VertexDeleteBlock.INVALID_OUTLINE -> label("board_delete_vertex_invalid")
        else -> ""
    }
    val identity = sketchActionMenuIdentity(projectId, coreState)
    return SketchContextState(
        model = model,
        contextKey = "$identity|${coreState.tool}|${placement.boardFloor}|${coreState.angularDimension}",
        displayLabels = display,
        wallContinuous = editor.continuousWallDrawing,
        wallAlignment = alignment,
        wallFill = wallFill,
        columnCircular = circular,
        columnFill = columnFill,
        doorStyle = doorStyle,
        boardShape = boardShape,
        boardFill = boardFill,
        floorFill = floorFill,
        ceilingShape = ceilingShape,
        wallThicknessMm = wallThickness,
        openingWidthMm = openingWidth,
        columnWidthMm = columnWidth,
        columnDepthMm = columnDepth,
        columnRotationDegrees = columnRotation,
        angularDimension = coreState.angularDimension,
        objectMenuDeleteLabel = deleteLabel,
        deleteVertexReason = vertexReason,
        objectMenuIdentity = identity,
        roomName = room?.name.orEmpty(),
        roomUnit = room?.unit ?: RoomUnit.METERS,
        stair = placement.stair,
        ceilingClosed = if (kind == SketchContextKind.QUICK_LINE) line?.closed == true else true,
    )
}
