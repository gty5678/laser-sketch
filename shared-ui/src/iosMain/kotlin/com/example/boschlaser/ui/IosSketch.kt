@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.boschlaser.ui

import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.boschlaser.shared.command.*
import com.example.boschlaser.shared.editor.*
import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.tool.*
import platform.Foundation.*
import platform.UIKit.*

private fun iosGuidanceText(guidance: SketchGuidance): String? = when (guidance.kind) {
    SketchGuidanceKind.NONE -> null
    SketchGuidanceKind.BOX_DEPENDENT -> label("box_dependent")
        .replace("%1\$d", guidance.selectedCount.toString()).replace("%2\$d", guidance.dependentCount.toString())
    SketchGuidanceKind.BOX_SELECTED -> label("box_selected").replace("%1\$d", guidance.selectedCount.toString())
    SketchGuidanceKind.BOX_HINT -> label("box_hint")
    SketchGuidanceKind.WALL_EDIT_TRIM_PICK_FIRST -> label("trim_pick_first")
    SketchGuidanceKind.WALL_EDIT_TRIM_PICK_SECOND -> label("trim_pick_second")
    SketchGuidanceKind.WALL_EDIT_TRIM_PREVIEW, SketchGuidanceKind.WALL_EDIT_EXTEND_PREVIEW -> label("wall_edit_preview_hint")
    SketchGuidanceKind.WALL_EDIT_EXTEND_PICK_FIRST -> label("extend_pick_first")
    SketchGuidanceKind.WALL_EDIT_EXTEND_PICK_BOUNDARY -> label("extend_pick_boundary")
    SketchGuidanceKind.WALL_EDIT_PERPENDICULAR_PICK_REFERENCE -> label("perpendicular_pick_reference")
    SketchGuidanceKind.WALL_EDIT_PERPENDICULAR_PICK_MOVABLE -> label("perpendicular_pick_movable")
    SketchGuidanceKind.WALL_EDIT_PERPENDICULAR_PREVIEW -> label("perpendicular_preview_hint")
    SketchGuidanceKind.DIMENSION_LINEAR_PICK_FIRST -> label("dimension_hint")
    SketchGuidanceKind.DIMENSION_LINEAR_PICK_SECOND -> label("dimension_pick_second")
    SketchGuidanceKind.DIMENSION_LINEAR_PLACE -> label("dimension_place")
    SketchGuidanceKind.DIMENSION_ANGLE_PICK_FIRST -> label("angle_creation_hint")
    SketchGuidanceKind.DIMENSION_ANGLE_PICK_SECOND -> label("angle_pick_second")
    SketchGuidanceKind.DIMENSION_ANGLE_PLACE -> label("angle_place")
    SketchGuidanceKind.WALL_CHAIN -> label("wall_chain_hint")
    SketchGuidanceKind.MEASURE_START -> label("measure_hint")
    SketchGuidanceKind.MEASURE_END -> label("measure_end_hint")
    SketchGuidanceKind.MEASURE_NEXT -> label("measure_next_hint")
    SketchGuidanceKind.SPLIT -> label("split_hint")
    SketchGuidanceKind.DOOR -> label("place_door_hint")
    SketchGuidanceKind.WINDOW -> label("place_window_hint")
    SketchGuidanceKind.COLUMN -> label("place_column_hint")
    SketchGuidanceKind.BOARD -> label("board_hint")
    SketchGuidanceKind.FLOOR -> label("floor_hint")
    SketchGuidanceKind.STAIR -> label("stair_hint")
    SketchGuidanceKind.ROOM -> label("room_hint")
    SketchGuidanceKind.NOTE -> label("note_hint")
    SketchGuidanceKind.LINE -> label("line_hint")
}

internal fun iosToolFailureKey(failure: ToolFailure): String = when (failure) {
    ToolFailure.INVALID_BOARD -> "board_invalid"
    ToolFailure.ROOM_NOT_ENCLOSED -> "room_not_enclosed"
    ToolFailure.FLOOR_NOT_ENCLOSED -> "floor_not_enclosed"
    ToolFailure.INVALID_LINE -> "line_invalid"
    ToolFailure.INVALID_SPLIT -> "split_invalid"
    ToolFailure.INVALID_DIMENSION -> "dimension_invalid_faces"
}

internal fun iosWallEditFailureKey(status: WallEditStatus, operation: WallEditOperation): String? = when (status) {
    WallEditStatus.SUCCESS -> null
    WallEditStatus.SAME_WALL -> "edit_different_walls"
    WallEditStatus.WALL_NOT_FOUND -> "edit_wall_changed"
    WallEditStatus.PARALLEL -> when (operation) {
        WallEditOperation.TRIM -> "trim_parallel"
        WallEditOperation.EXTEND -> "extend_parallel"
        WallEditOperation.PERPENDICULAR -> "perpendicular_parallel"
    }
    WallEditStatus.ALREADY_REACHES -> "extend_already_reaches"
    WallEditStatus.TARGET_MISSED -> "extend_target_missed"
    WallEditStatus.OPENING_CONFLICT, WallEditStatus.INVALID_LENGTH -> when (operation) {
        WallEditOperation.TRIM -> "trim_opening_conflict"
        WallEditOperation.EXTEND -> "extend_opening_conflict"
        WallEditOperation.PERPENDICULAR -> "perpendicular_conflict"
    }
}

@Composable
internal fun IosSketch(project: Project, platform: IosPlatform, services: IosAppServices,
    save: (SketchDocument, Boolean) -> Unit) {
    MaterialTheme(colorScheme = lightColorScheme(
        primary = Color(0xFF007A5C), onPrimary = Color.White,
        primaryContainer = Color(0xFFE1F3EC), onPrimaryContainer = Color(0xFF005A42),
        error = Color(0xFFBE3737), onError = Color.White,
        surface = Color.White, onSurface = Color(0xFF191919),
        surfaceVariant = Color(0xFFF1F4F3), onSurfaceVariant = Color(0xFF191919),
        outlineVariant = Color(0xFFD8E0DD),
    )) {
        IosSketchContent(project, platform, services, save)
    }
}

@Composable
private fun IosSketchContent(project: Project, platform: IosPlatform, services: IosAppServices,
    save: (SketchDocument, Boolean) -> Unit) {
    val defaults = services.preferences
    var ceilingShadow by remember { mutableStateOf(defaults.objectForKey("showCeilingShadow") == null || defaults.boolForKey("showCeilingShadow")) }
    val editor = remember {
        SketchEditor(project.sketch, roomDefaultName = { label("room_default_name").replace("%1\$d", it.toString()) }).apply {
            annotationsVisible = defaults.objectForKey("showAnnotations") == null || defaults.boolForKey("showAnnotations")
        }
    }
    var revision by remember { mutableIntStateOf(0) }
    val displayDensity = LocalDensity.current
    val density = displayDensity.density.toDouble()
    val focus = LocalFocusManager.current
    var viewport by remember { mutableStateOf(Viewport(.2 * density, Vec2(30.0, 180.0) * density)) }
    var grid by remember { mutableDoubleStateOf(defaults.doubleForKey("gridStep").takeIf { it in 10.0..2000.0 } ?: 100.0) }
    var zoom by remember { mutableDoubleStateOf(defaults.doubleForKey("magnifierZoom").takeIf { it in 1.0..8.0 } ?: 2.6) }
    var lighting by remember { mutableStateOf(com.example.boschlaser.shared.geometry.PlanLighting(defaults.boolForKey("planShadow"),
        if (defaults.objectForKey("lightDirection") == null) 225.0 else defaults.doubleForKey("lightDirection"),
        if (defaults.objectForKey("lightAltitude") == null) 45.0 else defaults.doubleForKey("lightAltitude"),
        if (defaults.objectForKey("cutHeight") == null) 1200.0 else defaults.doubleForKey("cutHeight"))) }
    var automatic by remember { mutableStateOf(defaults.objectForKey("autoDimensions") == null || defaults.boolForKey("autoDimensions")) }
    var snap by remember { mutableStateOf(defaults.objectForKey("gridSnap") == null || defaults.boolForKey("gridSnap")) }
    var together by remember { mutableStateOf(defaults.boolForKey("moveTogether")) }
    var settings by remember { mutableStateOf(false) }
    var helpVisible by remember { mutableStateOf(false) }
    var properties by remember { mutableStateOf(false) }
    var propertyPresent by remember { mutableStateOf(false) }
    var propertyResetKey by remember { mutableIntStateOf(0) }
    var creation by remember { mutableStateOf<String?>(null) }
    var roomEdit by remember { mutableStateOf<com.example.boschlaser.shared.geometry.RoomEdit?>(null) }
    var dimension by remember { mutableStateOf<WallDimension?>(null) }
    var noteDraft by remember { mutableStateOf<NoteDraft?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val style = iosSketchStyle()
    val measurer = rememberTextMeasurer(cacheSize = 128)
    val colors = MaterialTheme.colorScheme
    fun update() { revision++ }
    fun accept(command: SketchCommand): Boolean {
        val planned = command.apply(editor.document)
        if (planned == null) { notice = label("invalid_value"); return false }
        if (planned != editor.document) editor.execute(command)
        notice = null
        update(); return true
    }
    fun apply(result: ToolUpdate) {
        viewport = viewport.copy(offset = viewport.offset + result.panBy)
        result.editFaceDimension?.let { dimension = it }
        result.editNote?.let { noteDraft = it }
        result.editRoom?.let { target ->
            val room = target.label
            if (room == null) roomEdit = target else {
                focus.clearFocus()
                editor.setTool(ToolType.SELECT)
                editor.selectRoom(room.id)
            }
            notice = null
        }
        if (result.documentChanged && editor.state.tool == ToolType.ROOM) notice = null
        result.failure?.let {
            notice = if (it == ToolFailure.INVALID_DIMENSION && editor.state.angularDimension)
                label("angle_invalid_references") else label(iosToolFailureKey(it))
        }
        update()
    }
    val latestSave by rememberUpdatedState(save)
    DisposableEffect(editor) {
        val token = NSNotificationCenter.defaultCenter.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) {
            editor.cancelPointer(); dimension = null; focus.clearFocus(); update(); latestSave(editor.document, false)
        }
        onDispose { NSNotificationCenter.defaultCenter.removeObserver(token); editor.cancelPointer() }
    }
    revision
    editor.detachMultiWayEndpoints = !together
    val propertyIdentity = sketchPropertyIdentity(project.manifest.projectId, editor.state.selection, editor.state.selectedRoomId)
    LaunchedEffect(propertyIdentity, editor.state.tool, editor.state.boxSelection != null) {
        propertyResetKey++
        properties = false
    }
    fun delete() {
        notice = null
        if (editor.deleteSelection()) update()
    }
    val box = editor.state.boxSelection
    fun tool(type: ToolType) { focus.clearFocus(); editor.setTool(type); notice = null; update() }
    val selectedRoom = editor.selectedRoom()
    val roomLabels = RoomPropertyLabels(label("room_properties"), label("room_name"), label("unit"),
        label("room_invalid"), label("room_unresolved"), label("apply"), label("delete"))
    val noteLabels = NotePropertyLabels(label("note_properties"), label("note_text"), label("apply"),
        label("note_invalid"), label("note_add_leader"), label("note_remove_leader"),
        label("note_height"), label("note_height_hint"), label("note_height_invalid"))
    val contextModel = sketchContextRowModel(editor.state, editor.document, editor.placement.boardFloor,
        boardShape = editor.placement.boardShape, ceilingShape = editor.placement.ceilingShape,
        stair = editor.placement.stair)
    val chromeLabels = iosChromeLabels()
    val contextLabels = iosContextLabels(contextModel)
    val contextState = iosContextState(editor, contextModel, project.manifest.projectId)
    val dragging = editor.state.dragging
    LaunchedEffect(dragging) {
        if (dragging && (properties || propertyPresent)) {
            properties = false
            focus.clearFocus()
        }
    }
    fun updatePlacement(cancelDraft: Boolean = true, transform: (PlacementSettings) -> PlacementSettings): Boolean {
        val updated = runCatching { transform(editor.placement) }.getOrNull() ?: return false
        if (cancelDraft) editor.cancelPointer()
        editor.placement = updated
        notice = null
        update()
        return true
    }
    fun runCornerCommand(command: SketchUiCommand) {
        notice = null
        when (command) {
            SketchUiCommand.MAIN_SELECT -> tool(ToolType.SELECT)
            SketchUiCommand.MAIN_WALL -> tool(ToolType.WALL)
            SketchUiCommand.MAIN_DOOR -> tool(ToolType.DOOR)
            SketchUiCommand.MAIN_WINDOW -> tool(ToolType.WINDOW)
            SketchUiCommand.MAIN_DIMENSION -> tool(ToolType.DIMENSION)
            SketchUiCommand.TOOL_RECT_COLUMN -> tool(ToolType.RECT_COLUMN)
            SketchUiCommand.TOOL_CIRCLE_COLUMN -> tool(ToolType.CIRCLE_COLUMN)
            SketchUiCommand.TOOL_BOARD, SketchUiCommand.TOOL_FLOOR -> {
                editor.cancelPointer()
                editor.placement = editor.placement.copy(boardFloor = command == SketchUiCommand.TOOL_FLOOR)
                tool(ToolType.BOARD)
            }
            SketchUiCommand.TOOL_STAIR -> tool(ToolType.STAIR)
            SketchUiCommand.TOOL_ROOM -> tool(ToolType.ROOM)
            SketchUiCommand.TOOL_CEILING -> tool(ToolType.LINE)
            SketchUiCommand.TOOL_NOTE -> tool(ToolType.NOTE)
            SketchUiCommand.TOOL_ANGLE -> {
                focus.clearFocus()
                editor.setAngularDimension(true)
                editor.setTool(ToolType.DIMENSION)
                notice = null
                update()
            }
            else -> Unit
        }
    }
    val contextCallbacks = SketchContextCallbacks(
        onContinuousChange = { value -> editor.continuousWallDrawing = value; update() },
        onWallThicknessChange = { value ->
            val ok = if (contextModel.kind == SketchContextKind.QUICK_WALL) {
                val wall = (editor.state.selection as? Selection.Wall)?.let { editor.document.walls[it.id] }
                wall != null && accept(ChangeWallThicknessCommand(wall.id, value))
            } else if (value.isFinite() && value in 50.0..1000.0) {
                updatePlacement { it.copy(wallThickness = value) }
            } else false
            if (ok) notice = null
            ok
        },
        onWallControlLineChange = { alignment ->
            if (contextModel.kind == SketchContextKind.QUICK_WALL) {
                val wall = (editor.state.selection as? Selection.Wall)?.let { editor.document.walls[it.id] }
                if (wall != null) accept(ChangeWallAlignmentCommand(wall.id, alignment))
            } else updatePlacement { it.copy(alignment = alignment) }
        },
        onWallFillChange = { fill ->
            if (contextModel.kind == SketchContextKind.QUICK_WALL) {
                val wall = (editor.state.selection as? Selection.Wall)?.let { editor.document.walls[it.id] }
                if (wall != null) accept(ChangeWallFillCommand(wall.id, fill))
            } else updatePlacement { it.copy(wallFill = fill) }
        },
        onStraighten = {
            when (val selection = editor.state.selection) {
                is Selection.Wall -> editor.document.walls[selection.id]?.let { wall ->
                    accept(StraightenWallCommand(wall.id, editor.wallFreeEndpointIsStart(wall.id)))
                }
                is Selection.Stair -> accept(StraightenStairCommand(selection.id))
                else -> Unit
            }
        },
        onDelete = { delete() },
        onDeleteVertex = {
            notice = null
            val selection = editor.state.selection
            val changed = if (selection is Selection.Board) editor.deleteSelectedBoardVertex()
                else if (selection is Selection.Line) editor.deleteSelectedLineVertex() else false
            if (changed) update()
        },
        onProperties = { properties = true; update() },
        onObjectMenuDelete = { opened ->
            val live = editor.state
            val liveIdentity = sketchActionMenuIdentity(project.manifest.projectId, live)
            val liveControls = sketchDeleteControls(editor.document, live.selection,
                live.selectedBoardVertex, live.selectedLineVertex, live.boxSelection != null,
                live.boxSelection?.selected?.size ?: 0, live.selectedRoomId, live.tool,
                allowWholeDeleteWhilePlacing = true)
            if (sketchMenuWholeDeleteAllowed(opened, liveIdentity, liveControls)) delete()
        },
        onRoomNameChange = { name ->
            val target = editor.selectedRoom()
            val ok = target != null && editor.saveRoom(target, name, null)
            if (ok) { notice = null; update() }
            ok
        },
        onRoomUnitChange = { unit ->
            val target = editor.selectedRoom()
            val label = target?.label
            val ok = target != null && label != null && editor.saveRoom(target, label.name, unit)
            if (ok) { notice = null; update() }
            ok
        },
        onStairChange = { updated ->
            if (editor.state.tool == ToolType.STAIR) {
                notice = null
                editor.placement = editor.placement.copy(stair = updated)
                update()
            }
        },
        onOpeningWidthChange = { value ->
            val ok = when (contextModel.kind) {
                SketchContextKind.QUICK_DOOR, SketchContextKind.QUICK_WINDOW -> {
                    val opening = (editor.state.selection as? Selection.Opening)?.let { editor.document.openings[it.id] }
                    opening != null && accept(ChangeOpeningPropertiesCommand(opening.id, value))
                }
                SketchContextKind.PARAM_DOOR -> if (value in 100.0..5000.0) updatePlacement { it.copy(doorWidth = value) } else false
                SketchContextKind.PARAM_WINDOW -> if (value in 100.0..5000.0) updatePlacement { it.copy(windowWidth = value) } else false
                else -> false
            }
            if (!ok && value !in 100.0..5000.0) notice = label("invalid_value")
            ok
        },
        onDoorStyleChange = { style ->
            if (contextModel.kind == SketchContextKind.QUICK_DOOR) {
                val opening = (editor.state.selection as? Selection.Opening)?.let { editor.document.openings[it.id] }
                if (opening != null) accept(ChangeDoorStyleCommand(opening.id, style))
            } else updatePlacement { it.copy(doorStyle = style) }
        },
        onFlipHinge = {
            val opening = (editor.state.selection as? Selection.Opening)?.let { editor.document.openings[it.id] }
            if (opening != null) accept(ChangeOpeningPropertiesCommand(opening.id, opening.width, flipHinge = true))
        },
        onFlipSide = {
            val opening = (editor.state.selection as? Selection.Opening)?.let { editor.document.openings[it.id] }
            if (opening != null) accept(ChangeOpeningPropertiesCommand(opening.id, opening.width, flip = true))
        },
        onColumnShapeChange = { circular ->
            tool(if (circular) ToolType.CIRCLE_COLUMN else ToolType.RECT_COLUMN)
        },
        onColumnSizeChange = { width, depth ->
            val ok = if (contextModel.kind == SketchContextKind.QUICK_COLUMN) {
                val column = (editor.state.selection as? Selection.Column)?.id
                column != null && accept(ResizeColumnCommand(column, width, depth))
            } else if (width >= 50.0 && depth >= 50.0) {
                updatePlacement { it.copy(columnWidth = width, columnDepth = depth) }
            } else false
            if (!ok) notice = label("invalid_value")
            ok
        },
        onColumnAngleChange = { degrees ->
            val ok = if (contextModel.kind == SketchContextKind.QUICK_COLUMN) {
                val column = (editor.state.selection as? Selection.Column)?.id
                column != null && accept(RotateColumnCommand(column, degrees))
            } else updatePlacement { it.copy(columnRotation = degrees) }
            if (!ok) notice = label("invalid_value")
            ok
        },
        onColumnFillChange = { fill ->
            if (contextModel.kind == SketchContextKind.QUICK_COLUMN) {
                val column = (editor.state.selection as? Selection.Column)?.id
                if (column != null) accept(ChangeColumnFillCommand(column, fill))
            } else updatePlacement { it.copy(columnFill = fill) }
        },
        onBoardShapeChange = { shape ->
            if (contextModel.kind == SketchContextKind.QUICK_BOARD) {
                val board = (editor.state.selection as? Selection.Board)?.let { editor.document.boards[it.id] }
                if (board != null) accept(UpdateBoardCommand(board.withShape(shape)))
            } else {
                editor.cancelPointer()
                editor.placement = editor.placement.copy(boardFloor = false, boardShape = shape)
                update()
            }
        },
        onBoardFillChange = { fill ->
            if (contextModel.kind == SketchContextKind.QUICK_BOARD) {
                val board = (editor.state.selection as? Selection.Board)?.let { editor.document.boards[it.id] }
                if (board != null) accept(UpdateBoardCommand(board.copy(fill = fill)))
            } else updatePlacement(cancelDraft = false) { it.copy(boardFill = fill) }
        },
        onFloorFillChange = { fill ->
            if (contextModel.kind == SketchContextKind.QUICK_FLOOR) {
                val floor = (editor.state.selection as? Selection.Floor)?.let { editor.document.floors[it.id] }
                if (floor != null) accept(UpdateFloorCommand(floor.copy(fill = fill)))
            } else updatePlacement { it.copy(boardFloor = true, floorFill = fill) }
        },
        onCeilingShapeChange = { shape ->
            if (contextModel.kind == SketchContextKind.QUICK_LINE) {
                val line = (editor.state.selection as? Selection.Line)?.let { editor.document.lines[it.id] }
                if (line != null) accept(UpdateLineShapeCommand(line.id, shape))
            } else {
                editor.cancelPointer()
                editor.placement = editor.placement.copy(ceilingShape = shape)
                update()
            }
        },
        onAngularDimensionChange = { angular ->
            editor.setAngularDimension(angular)
            notice = null
            update()
        },
        onFinish = {
            notice = null
            when (contextModel.kind) {
                SketchContextKind.PARAM_CEILING -> {
                    val result = editor.finishLinePlacement()
                    if (result.failure != null) apply(result) else tool(ToolType.SELECT)
                }
                SketchContextKind.PARAM_BOARD, SketchContextKind.PARAM_FLOOR -> {
                    val result = editor.finishBoardPlacement()
                    if (result.failure != null) apply(result) else tool(ToolType.SELECT)
                }
                else -> tool(ToolType.SELECT)
            }
        },
        onExit = { tool(ToolType.SELECT) },
    )
    val showProperties = (properties || propertyPresent) && editor.state.tool == ToolType.SELECT &&
        (selectedRoom != null || (editor.state.selection != null && editor.state.selection !is Selection.Dimension))
    val showContext = contextModel.visible && !showProperties
    MaterialTheme(colorScheme = lightColorScheme(
        primary = Color(0xFF007A5C), onPrimary = Color.White,
        primaryContainer = Color(0xFFE1F3EC), onPrimaryContainer = Color(0xFF005A42),
        error = Color(0xFFBE3737), onError = Color.White,
        surface = Color.White, onSurface = Color(0xFF191919),
        surfaceVariant = Color(0xFFF1F4F3), onSurfaceVariant = Color(0xFF191919),
        outlineVariant = Color(0xFFD8E0DD),
    )) {
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        SketchScreen(showProperties = showProperties,
            topInset = 0.dp, bottomInset = 0.dp,
            style = SketchScreenStyle(colors.surface, 2.dp, 12.dp, 6.dp),
            canvas = { bounds ->
                SketchCanvas(snapshot = {
                    revision // Observe editor invalidation in the draw phase, including strongly skipped compositions.
                    SketchCanvasSnapshot(editor.renderDocument, editor.state, editor.placement, viewport, style,
                        SketchSceneOptions(grid, rotationHandleOffsetPx = 30.0 * density, showAutomaticDimensions = automatic, lighting = lighting,
                            scaleBarBounds = bounds, showCeilingShadow = ceilingShadow).withAnnotationVisibility(editor.annotationsVisible), colors.surface,
                        MagnifierDrawingStyle(colors.surface, colors.onSurface.copy(alpha = .2f), colors.outline),
                        editor.state.magnifierTarget?.let { SketchMagnifier(it, zoom) },
                        magnifierPlacementFor(bounds))
                }, formatWallLength = ::millimeters, modifier = Modifier.fillMaxSize().pointerInput(editor, snap) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        notice = null
                        var navigating = false
                        fun point(change: PointerInputChange) = Vec2(change.position.x.toDouble(), change.position.y.toDouble())
                        fun contains(bounds: Rect2?, screen: Vec2) = bounds != null && screen.x in bounds.min.x..bounds.max.x && screen.y in bounds.min.y..bounds.max.y
                        fun labelHit(mark: WallDimension, screen: Vec2): Boolean = contains(sketchDimensionLabelBounds(editor.document, mark, viewport,
                            measurer, style.label, displayDensity, WallDimensionGeometry.forMovingSelection(mark, editor.state.selection) != null, format = ::millimeters), screen)
                        fun context(screen: Vec2, down: Boolean = false, up: Boolean = false): PointerContext {
                            val selectedWall = (editor.state.selection as? Selection.Wall)?.id
                            val selectedColumn = (editor.state.selection as? Selection.Column)?.id
                                ?.let { editor.renderDocument.columns[it] } as? RectColumn
                            val rotation = selectedColumn?.takeIf { editor.state.tool == ToolType.SELECT &&
                                columnDrawingLayout(it, viewport, 30.0 * density).rotationHandle?.let { handle ->
                                    Geometry.distance(handle, screen) <= 18 * density
                                } == true }?.id
                            return PointerContext(screen, 16 * density / viewport.scale, 14 * density / viewport.scale,
                                14 * density / viewport.scale, 16 * density / viewport.scale, 12 * density / viewport.scale,
                                12 * density / viewport.scale, gridStep = if (snap) gridStepForScale(grid, viewport.scale.toFloat()) else null,
                                rotationHandleColumnId = rotation, dragThreshold = viewConfiguration.touchSlop.toDouble(), viewportScale = viewport.scale,
                                dimensionLabelId = if (!editor.annotationsVisible) null else editor.document.dimensions.values.lastOrNull { labelHit(it, screen) }?.id,
                                faceDimensionLabelId = if (editor.annotationsVisible && automatic && selectedWall != null) WallDimensionGeometry.forSelectedWall(editor.document, selectedWall)
                                    .firstOrNull { labelHit(it, screen) }?.id else null,
                                roomLabelId = if (editor.annotationsVisible && ((down && editor.state.tool == ToolType.SELECT && editor.state.boxSelection == null) ||
                                    (up && editor.state.tool == ToolType.ROOM)))
                                    sketchRoomLabelHit(editor.roomQuantities(), editor.renderDocument, viewport, screen, measurer, style, displayDensity,
                                        selectedId = editor.state.selectedRoomId) else null,
                                dimensionPreviewLabelHit = (editor.state.preview as? SketchPreview.Dimension)?.dimension?.let { labelHit(it, screen) } == true,
                                noteId = if (editor.annotationsVisible && editor.state.tool == ToolType.SELECT && editor.state.boxSelection == null)
                                    sketchNoteHit(editor.renderDocument, viewport, screen, measurer, style, displayDensity,
                                        selectedId = (editor.state.selection as? Selection.Note)?.id) else null)
                        }
                        val wallEdit = editor.state.wallEditSession != null
                        var committed = false
                        try {
                            if (!wallEdit) apply(editor.pointerDown(viewport.screenToWorld(point(down)), context(point(down), down = true)))
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.count { it.pressed } >= 2) {
                                    if (!navigating) { editor.interruptPointerForViewportChange(); navigating = true }
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    val anchor = Vec2(centroid.x.toDouble(), centroid.y.toDouble())
                                    val pan = event.calculatePan()
                                    val scale = SketchZoom.ios(viewport.scale * event.calculateZoom(), density)
                                    viewport = Viewport(scale, anchor + Vec2(pan.x.toDouble(), pan.y.toDouble()) - viewport.screenToWorld(anchor) * scale)
                                    update()
                                } else if (!navigating) {
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change != null) {
                                        val screen = point(change); val world = viewport.screenToWorld(screen)
                                        if (change.changedToUpIgnoreConsumed()) {
                                            if (wallEdit) {
                                                val result = editor.pickWallEdit(world, 14 * density / viewport.scale)
                                                val failureKey = result?.status?.takeIf { it != WallEditStatus.SUCCESS }
                                                    ?.let { iosWallEditFailureKey(it, result.operation) }
                                                if (failureKey != null) notice = label(failureKey)
                                                update()
                                            } else apply(editor.pointerUp(world, context(screen, up = true)))
                                            committed = true
                                        } else if (change.pressed) {
                                            if (wallEdit) { editor.previewWallEdit(world, 14 * density / viewport.scale); update() }
                                            else apply(editor.pointerMove(world, context(screen)))
                                        }
                                    }
                                }
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                        } finally {
                            if (!committed && !navigating) { editor.cancelPointer(); notice = null; update() }
                        }
                    }
                })
            },
            commandBar = {
                SketchTopCommandBar(
                    mode = sketchTopModeModel(editor.state, editor.placement.boardFloor),
                    labels = chromeLabels,
                    canUndo = editor.canUndoPlacement,
                    canRedo = editor.canRedoPlacement,
                    snap = sketchSnapModel(snap, editor.detachMultiWayEndpoints),
                    onBack = {
                        if (properties || propertyPresent) {
                            properties = false
                            focus.clearFocus()
                            update()
                        } else {
                            editor.cancelPointer()
                            save(editor.document, true)
                        }
                    },
                    onUndo = {
                        if (editor.canUndoPlacement) { notice = null; editor.undoPlacement(); update() }
                    },
                    onRedo = {
                        if (editor.canRedoPlacement) { notice = null; if (editor.redo()) update() }
                    },
                    onModeCommand = { command ->
                        notice = null
                        when (command) {
                            SketchUiCommand.MODE_SELECT -> tool(ToolType.SELECT)
                            SketchUiCommand.MODE_PAN -> tool(ToolType.PAN)
                            SketchUiCommand.MODE_BOX_SELECT -> {
                                editor.setTool(ToolType.SELECT)
                                editor.setBoxSelectionEnabled(true)
                                update()
                            }
                            SketchUiCommand.MODE_TRIM -> { editor.startWallEdit(WallEditOperation.TRIM); update() }
                            SketchUiCommand.MODE_EXTEND -> { editor.startWallEdit(WallEditOperation.EXTEND); update() }
                            SketchUiCommand.MODE_PERPENDICULAR -> { editor.startWallEdit(WallEditOperation.PERPENDICULAR); update() }
                            SketchUiCommand.MODE_SPLIT -> tool(ToolType.SPLIT)
                            SketchUiCommand.MODE_MEASURE -> tool(ToolType.MEASURE)
                            else -> Unit
                        }
                    },
                    onGridSnapChange = { snap = it; defaults.setBool(it, "gridSnap") },
                    onMoveTogetherChange = { together = it; defaults.setBool(it, "moveTogether"); update() },
                    onSettings = { settings = true },
                    onSharePng = { services.run { platform.share(sketchPng(editor.document, style, measurer, lighting, ceilingShadow), "png") } },
                    onExportDxf = { services.run { platform.share(com.example.boschlaser.shared.export.sketchDxf(editor.document, lighting.cutHeight).encodeToByteArray(), "dxf") } },
                    onHelp = { helpVisible = true },
                    onSaveAlbum = { services.run { platform.savePhoto(sketchPng(editor.document, style, measurer, lighting, ceilingShadow)) { notice = label(if (it) "photo_saved" else "photo_error") } } },
                )
            },
            contextRow = if (showContext) { {
                SketchContextControls(
                    state = contextState,
                    labels = contextLabels,
                    callbacks = contextCallbacks,
                )
            } } else null,
            mainToolbar = {
                SketchMainToolbar(
                    model = sketchMainToolbarModel(editor.state, editor.placement.boardFloor),
                    labels = chromeLabels,
                    tools = sketchToolsMenuModel(editor.state, editor.placement.boardFloor),
                    onCommand = ::runCornerCommand,
                )
            },
            properties = {
                if (selectedRoom != null) {
                    RoomPropertiesPanel(selectedRoom, roomLabels,
                        { name, unit -> editor.saveRoom(selectedRoom, name, unit).also { if (it) update() } },
                        onDelete = { selectedRoom.label?.let { l -> if (editor.deleteRoom(l.id)) update() } })
                } else SketchPropertySheet(properties, propertyResetKey, true, when (editor.state.selection) {
                        is Selection.Wall -> label("wall_properties")
                        is Selection.Line -> label("line_properties")
                        else -> label("properties")
                    },
                    SketchPropertySheetStyle(colors.surface, colors.onSurface, 16.sp, 12.dp, 12.dp, 12.dp, 8.dp, 56.dp),
                    LocalViewConfiguration.current.touchSlop, { properties = false; focus.clearFocus(); update() }, { propertyPresent = it },
                    headerAccessory = {
                        (editor.state.selection as? Selection.Wall)?.let { editor.document.walls[it.id] }?.let { wall ->
                            WallControlLinePicker(wall.alignment, label("control_line"), lineLabels, showLabel = false) {
                                accept(ChangeWallAlignmentCommand(wall.id, it))
                            }
                        }
                        (editor.state.selection as? Selection.Opening)?.let { editor.document.openings[it.id] }
                            ?.takeIf { it.type == OpeningType.DOOR }?.let { opening ->
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { IosOpeningProperties(opening, ::accept) }
                            }
                    },
                    content = { key(propertyResetKey) { IosSketchProperties(editor, ::accept, ::update) } })
            }, guidance = {
                val guidanceText = notice ?: iosGuidanceText(sketchGuidance(editor.state, editor.placement.boardFloor))
                if (guidanceText != null) Text(guidanceText, style = MaterialTheme.typography.bodySmall,
                    maxLines = if (notice != null) 8 else 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }, dialogs = {
                if (helpVisible) AlertDialog(onDismissRequest = { helpVisible = false }, confirmButton = {},
                    dismissButton = { TextButton(onClick = { helpVisible = false }) { Text(label("cancel")) } },
                    title = { Text(label("help")) }, text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(label("sketch_hint"))
                            Text(label("pan_hint"))
                            Text(label("sketch_counts").replace("%w", editor.document.walls.size.toString())
                                .replace("%o", editor.document.openings.size.toString())
                                .replace("%c", editor.document.columns.size.toString()))
                            if (editor.document.dimensions.isNotEmpty()) Text(label("dimension_count")
                                .replace("%s", editor.document.dimensions.size.toString()))
                        }
                    })
                roomEdit?.let { target ->
                    RoomPropertiesDialog(target, roomLabels, label("cancel"),
                        { name, unit -> editor.saveRoom(target, name, unit).also { if (it) update() } },
                        { if (editor.deleteRoom(it)) update() }, { roomEdit = null })
                }
                if (settings) DrawingSettingsDialog(decimal(grid), decimal(zoom), automatic,
                    DrawingSettingsLabels(label("settings"), label("grid_step"), label("grid_range"), label("magnifier"), label("zoom_range"),
                        label("apply"), label("cancel"), label("automatic_dimensions"), label("invalid_value"), label("invalid_value"), label("plan_shadow"), label("light_direction"), label("light_altitude"), label("cut_height"), label("invalid_value"),
                        label("settings_drawing_scale"), label("settings_annotation_heights"),
                        label("settings_dimension_text_height"), label("settings_note_text_height"),
                        label("settings_room_name_height"), label("settings_room_area_height"),
                        label("settings_paper_height_invalid"), label("show_annotations"), label("ceiling_shadow")),
                    { g, z, a, visible ->
                        editor.annotationsVisible = visible
                        defaults.setBool(visible, "showAnnotations")
                        update()
                        grid = g.toDouble(); zoom = z.toDouble(); automatic = a
                        defaults.setDouble(grid, "gridStep"); defaults.setDouble(zoom, "magnifierZoom"); defaults.setBool(a, "autoDimensions"); settings = false
                    }, { settings = false }, initialShowAnnotations = editor.annotationsVisible, initialLighting = lighting, onLighting = {
                        lighting = it; defaults.setBool(it.enabled, "planShadow"); defaults.setDouble(it.azimuth, "lightDirection"); defaults.setDouble(it.altitude, "lightAltitude"); defaults.setDouble(it.cutHeight, "cutHeight")
                    }, initialDrawingScale = editor.document.drawingScale, initialAnnotationStyle = editor.document.annotationStyle,
                    onAnnotationSettings = { scale, style -> accept(UpdateDrawingSettingsCommand(scale, style)) },
                    initialCeilingShadow = ceilingShadow,
                    onCeilingShadow = { value -> ceilingShadow = value; defaults.setBool(value, "showCeilingShadow"); update() })
                creation?.let { kind ->
                    val initial = when (kind) {
                        "wall" -> listOf("wall_thickness" to editor.placement.wallThickness)
                        "door" -> listOf("width" to editor.placement.doorWidth)
                        "window" -> listOf("width" to editor.placement.windowWidth)
                        "column_angle" -> listOf("rotation" to editor.placement.columnRotation)
                        else -> if (editor.state.tool == ToolType.CIRCLE_COLUMN) listOf("diameter" to editor.placement.columnWidth)
                            else listOf("width" to editor.placement.columnWidth, "depth" to editor.placement.columnDepth)
                    }
                    IosNumberDialog(label("creation_properties"), initial, { values ->
                        try {
                            editor.placement = when (kind) {
                                "wall" -> editor.placement.copy(wallThickness = values[0])
                                "door" -> editor.placement.copy(doorWidth = values[0])
                                "window" -> editor.placement.copy(windowWidth = values[0])
                                "column_angle" -> editor.placement.copy(columnRotation = values[0])
                                else -> editor.placement.copy(columnWidth = values[0], columnDepth = values.getOrElse(1) { values[0] }, columnRotation = values.getOrElse(2) { editor.placement.columnRotation })
                            }; update(); true
                        } catch (_: IllegalArgumentException) { false }
                    }, { creation = null })
                }
                noteDraft?.let { draft ->
                    NoteTextDialog(label("note"), noteLabels, label("cancel"), { text ->
                        if (editor.addNote(text, draft.anchor, draft.leader)) {
                            noteDraft = null
                            tool(ToolType.SELECT)
                            update()
                            true
                        } else false
                    }, { noteDraft = null })
                }
                dimension?.let { mark ->
                    val value = WallDimensionGeometry.layout(editor.document, mark)?.valueMm ?: 0.0
                    WallFaceDistanceDialog(decimal(value), label("dimension"), label("dimension_hint"), label("length_mm_input"), label("apply"), label("cancel"),
                        label(if (mark.angular) "angle_drive_failed" else "dimension_drive_failed"),
                        { input -> input.toDoubleOrNull()?.let { amount ->
                            val result = accept(if (mark.id in editor.document.dimensions) DriveWallDimensionCommand(mark.id, amount) else DriveWallFaceDistanceCommand(mark, amount))
                            if (result) dimension = null
                            result
                        } ?: false }, { dimension = null })
                }
            })
    }
    }
}
