@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.boschlaser.ui

import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
    LaunchedEffect(propertyIdentity) {
        propertyResetKey++
        properties = propertyIdentity != null && editor.state.tool == ToolType.SELECT &&
            editor.state.selection !is Selection.Dimension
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
    val selectedRoomForLayout = editor.state.selectedRoomId != null && editor.state.tool == ToolType.SELECT
    val showEditToolbar = sketchEditToolbarVisible(editor.state.tool, selectedRoomForLayout, hasDimensionControls = false)
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        SketchScreen(showProperties = selectedRoom != null || ((properties || propertyPresent) && editor.state.tool == ToolType.SELECT &&
                editor.state.selection != null && editor.state.selection !is Selection.Dimension),
            topInset = 0.dp, bottomInset = 0.dp,
            style = SketchScreenStyle(colors.surface, 2.dp, 48.dp,
                12.dp, 12.dp, 6.dp, 12.dp, 6.dp),
            showEditToolbar = showEditToolbar,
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
            }, toolbar = {
                SketchToolbar(editor.state.tool, listOf(ToolType.SELECT, ToolType.PAN, ToolType.WALL,
                    ToolType.RECT_COLUMN, ToolType.CIRCLE_COLUMN, ToolType.DOOR, ToolType.WINDOW,
                    ToolType.BOARD, ToolType.STAIR, ToolType.DIMENSION, ToolType.NOTE, ToolType.LINE, ToolType.ROOM)
                    .map { SketchToolItem(it, label(it.name.lowercase())) }, label("save_back"), label("settings"),
                    onBack = { editor.cancelPointer(); save(editor.document, true) }, onSettings = { settings = true }, onTool = ::tool,
                    backIcon = { DrawingIcon("back") }, settingsIcon = { DrawingIcon("settings") },
                    shareLabel = label("share"), pngLabel = label("export_png"), cadLabel = label("export_dxf"),
                    onSharePng = { services.run { platform.share(sketchPng(editor.document, style, measurer, lighting, ceilingShadow), "png") } },
                    onShareCad = { services.run { platform.share(com.example.boschlaser.shared.export.sketchDxf(editor.document, lighting.cutHeight).encodeToByteArray(), "dxf") } },
                    shareIcon = { DrawingIcon("share") },
                    toolIcon = { DrawingIcon(if (it == ToolType.RECT_COLUMN || it == ToolType.CIRCLE_COLUMN) "column" else if (it == ToolType.LINE) "ceiling" else it.name.lowercase()) })
            }, editToolbar = {
                if (editor.state.selectedRoomId != null && editor.state.tool == ToolType.SELECT) {
                    Unit
                } else when (editor.state.tool) {
                    ToolType.STAIR -> StairTools(editor.placement.stair, ::label) {
                        editor.placement = editor.placement.copy(stair = it); update()
                    }
                    ToolType.BOARD -> BoardTools(
                        if (editor.placement.boardFloor) BoardToolType.FLOOR else editor.placement.boardShape.toBoardToolType(),
                        if (editor.placement.boardFloor) editor.placement.floorFill else editor.placement.boardFill,
                        listOf(label("board_rectangle"), label("board_polygon"), label("board_circle"), label("floor")),
                        listOf(label("board_white"), label("board_grid"), label("board_wood")),
                        { type ->
                            editor.cancelPointer()
                            editor.placement = if (type == BoardToolType.FLOOR) editor.placement.copy(boardFloor = true)
                            else editor.placement.copy(boardFloor = false, boardShape = type.toBoardShape() ?: BoardShape.RECTANGLE)
                            update()
                        },
                        { fill ->
                            editor.placement = if (editor.placement.boardFloor) editor.placement.copy(floorFill = fill)
                            else editor.placement.copy(boardFill = fill)
                            update()
                        })
                    ToolType.WALL -> DrawingWallTools(editor.placement.alignment, label("control_line"), lineLabels, label("wall_thickness"),
                        { editor.placement = editor.placement.copy(alignment = it); update() }, { creation = "wall" }, editor.placement.wallFill,
                        listOf(label("wall_fill_blank"), label("wall_fill_hatch"), label("wall_fill_black")),
                        { editor.placement = editor.placement.copy(wallFill = it); update() },
                        editor.continuousWallDrawing, label("wall_drawing_single"), label("wall_drawing_continuous"),
                        { editor.continuousWallDrawing = it; update() })
                    ToolType.RECT_COLUMN, ToolType.CIRCLE_COLUMN -> ColumnPropertyTools(editor.placement.columnFill,
                        listOf(label("column_fill_white"), label("column_fill_black")),
                        listOfNotNull("${label("column_size")} ${decimal(editor.placement.columnWidth)} × ${decimal(editor.placement.columnDepth)}",
                            if (editor.state.tool == ToolType.RECT_COLUMN) "${label("rotation")} ${decimal(editor.placement.columnRotation)}°" else null),
                        { editor.placement = editor.placement.copy(columnFill = it); update() },
                        { creation = if (it == 0) "column_size" else "column_angle" })
                    ToolType.DOOR -> Row {
                        TextButton(onClick = { creation = "door" }) { Text(label("width")) }
                        ScrollableTools(Modifier) { doorLabels.forEach { (value, text) -> FilterChip(editor.placement.doorStyle == value,
                            { editor.placement = editor.placement.copy(doorStyle = value); update() }, label = { Text(text) }) } }
                    }
                    ToolType.WINDOW -> CreationPropertyTools(listOf(label("width"))) { creation = "window" }
                    ToolType.DIMENSION, ToolType.PAN, ToolType.ROOM, ToolType.NOTE -> Unit
                    ToolType.LINE -> CeilingShapeTools(editor.placement.ceilingShape,
                        listOf(label("board_rectangle"), label("board_polygon"), label("board_circle"))) { shape ->
                        editor.cancelPointer()
                        editor.placement = editor.placement.copy(ceilingShape = shape)
                        update()
                    }
                    else -> {
                        val wallEdit = editor.state.wallEditSession
                        val perpendicularActive = wallEdit?.operation == WallEditOperation.PERPENDICULAR
                        SketchEditTools(wallEdit?.operation == WallEditOperation.TRIM,
                            wallEdit?.operation == WallEditOperation.EXTEND, label("trim"), label("extend"),
                            { editor.startWallEdit(WallEditOperation.TRIM); update() },
                            { editor.startWallEdit(WallEditOperation.EXTEND); update() },
                            { DrawingIcon("join_walls") }, { DrawingIcon("extend_wall") },
                            perpendicularActive = perpendicularActive,
                            perpendicularLabel = label(if (perpendicularActive) "perpendicular_cancel" else "perpendicular"),
                            onPerpendicular = {
                                if (perpendicularActive) editor.stopWallEdit()
                                else editor.startWallEdit(WallEditOperation.PERPENDICULAR)
                                notice = null
                                update()
                            },
                            perpendicularIcon = { DrawingIcon("perpendicular_wall") },
                            leadingTools = {
                                if (editor.state.tool == ToolType.SELECT) {
                                    BoxSelectionButton(box != null, label("box_select")) {
                                        editor.setBoxSelectionEnabled(it); notice = null; update()
                                    }
                                }
                            }, additionalTools = {
                                TextButton(onClick = { tool(ToolType.SPLIT) }) { Text(label("split")) }
                                TextButton(onClick = { tool(ToolType.MEASURE) }) { Text(label("measure")) }
                            })
                    }
                }
            }, actions = {
                val deleteControls = sketchDeleteControls(editor.document, editor.state.selection,
                    editor.state.selectedBoardVertex, editor.state.selectedLineVertex,
                    editor.state.boxSelection != null, editor.state.boxSelection?.selected?.size ?: 0,
                    editor.state.selectedRoomId, editor.state.tool, allowWholeDeleteWhilePlacing = true)
                val menuIdentity = sketchActionMenuIdentity(project.manifest.projectId, editor.state)
                var objectMenuOpen by remember { mutableStateOf(false) }
                var objectMenuTarget by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(menuIdentity) {
                    objectMenuOpen = false
                    objectMenuTarget = null
                }
                val wholeDeleteLabel = label(when (deleteControls.wholeDeleteKind) {
                    WholeDeleteKind.BOARD -> "delete_whole_board"
                    WholeDeleteKind.CEILING -> "delete_whole_ceiling"
                    else -> "delete"
                })
                Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp) {
                    Row {
                        IconButton(enabled = editor.canUndo || editor.state.wallAnchor != null || editor.state.preview != null || editor.state.dimensionFirst != null,
                            onClick = { notice = null; editor.undoPlacement(); update() }, modifier = Modifier.semantics { contentDescription = label("undo") }) { DrawingIcon("undo") }
                        IconButton(enabled = editor.canRedo, onClick = { notice = null; editor.redo(); update() },
                            modifier = Modifier.semantics { contentDescription = label("redo") }) { DrawingIcon("undo", Modifier.graphicsLayer { scaleX = -1f }) }
                        if (deleteControls.showWholeDelete) {
                            if (deleteControls.wholeInObjectMenu) {
                                Box {
                                    IconButton(onClick = {
                                        objectMenuTarget = menuIdentity
                                        objectMenuOpen = true
                                    }, modifier = Modifier.semantics { contentDescription = label("object_menu") }) { DrawingIcon("more_vert") }
                                    DropdownMenu(expanded = objectMenuOpen, onDismissRequest = {
                                        objectMenuOpen = false
                                        objectMenuTarget = null
                                    }) {
                                        DropdownMenuItem(text = { Text(wholeDeleteLabel) }, onClick = {
                                            val opened = objectMenuTarget
                                            objectMenuOpen = false
                                            objectMenuTarget = null
                                            if (opened != null) {
                                                val live = editor.state
                                                val liveIdentity = sketchActionMenuIdentity(project.manifest.projectId, live)
                                                val liveControls = sketchDeleteControls(editor.document, live.selection,
                                                    live.selectedBoardVertex, live.selectedLineVertex, live.boxSelection != null,
                                                    live.boxSelection?.selected?.size ?: 0, live.selectedRoomId, live.tool,
                                                    allowWholeDeleteWhilePlacing = true)
                                                if (sketchMenuWholeDeleteAllowed(opened, liveIdentity, liveControls)) delete()
                                            }
                                        })
                                    }
                                }
                            } else IconButton(onClick = ::delete,
                                modifier = Modifier.semantics { contentDescription = label("delete") }) { DrawingIcon("delete") }
                        }
                        if (editor.state.tool != ToolType.SELECT || editor.state.wallEditSession != null) IconButton(onClick = {
                            val result = if (editor.state.tool == ToolType.LINE) editor.finishLinePlacement() else editor.finishBoardPlacement()
                            if (result.failure != null) apply(result) else tool(ToolType.SELECT)
                        },
                            modifier = Modifier.semantics { contentDescription = label("finish") }) { DrawingIcon("confirm") }
                        IconButton(onClick = { services.run { platform.savePhoto(sketchPng(editor.document, style, measurer, lighting, ceilingShadow)) { notice = label(if (it) "photo_saved" else "photo_error") } } },
                            modifier = Modifier.semantics { contentDescription = label("save_album") }) { DrawingIcon("save") }
                        IconButton(onClick = { helpVisible = true },
                            modifier = Modifier.semantics { contentDescription = label("help") }) { DrawingIcon("info") }
                    }
                }
            }, selectionActions = {
                val selected = editor.state.selection
                val wall = (selected as? Selection.Wall)?.let { editor.document.walls[it.id] }
                val stair = (selected as? Selection.Stair)?.let { editor.document.stairs[it.id] }
                val opening = (selected as? Selection.Opening)?.let { editor.document.openings[it.id] }
                val deleteControls = sketchDeleteControls(editor.document, selected,
                    editor.state.selectedBoardVertex, editor.state.selectedLineVertex,
                    editor.state.boxSelection != null, editor.state.boxSelection?.selected?.size ?: 0,
                    editor.state.selectedRoomId, editor.state.tool, allowWholeDeleteWhilePlacing = true)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = androidx.compose.ui.Alignment.End) {
                BoardVertexAction(deleteControls.showVertexDelete, deleteControls.vertexDeleteEnabled,
                    label("board_delete_vertex"), {
                        val changed = if (selected is Selection.Board) editor.deleteSelectedBoardVertex()
                        else if (selected is Selection.Line) editor.deleteSelectedLineVertex() else false
                        if (changed) update()
                    }, { DrawingIcon("delete_point") }, disabledReason = when (deleteControls.vertexDeleteBlock) {
                        VertexDeleteBlock.MINIMUM_VERTICES -> label("board_delete_vertex_minimum")
                        VertexDeleteBlock.INVALID_OUTLINE -> label("board_delete_vertex_invalid")
                        else -> ""
                    })
                val actionTarget = when {
                    wall != null -> SelectionActionTarget.WALL
                    stair != null -> SelectionActionTarget.STAIR
                    opening?.type == OpeningType.DOOR -> SelectionActionTarget.DOOR
                    else -> SelectionActionTarget.NONE
                }
                SelectionActions(actionTarget,
                    label(if (actionTarget == SelectionActionTarget.STAIR) "straighten_stair" else "straighten"),
                    label("flip_hinge"), label("flip_side"),
                    { if (wall != null) accept(StraightenWallCommand(wall.id, editor.wallFreeEndpointIsStart(wall.id)))
                        else stair?.let { accept(StraightenStairCommand(it.id)) } },
                    { opening?.let { accept(ChangeOpeningPropertiesCommand(it.id, it.width, flipHinge = true)) } },
                    { opening?.let { accept(ChangeOpeningPropertiesCommand(it.id, it.width, flip = true)) } },
                    { DrawingIcon("straighten") }, { DrawingIcon("flip_vertical") }, { DrawingIcon("flip_horizontal") },
                    showProperties = propertyIdentity != null && editor.state.tool == ToolType.SELECT &&
                        editor.state.selection !is Selection.Dimension && editor.state.selectedRoomId == null &&
                        !properties && !propertyPresent,
                    propertiesLabel = label("properties"),
                    onShowProperties = { properties = true },
                    propertiesIcon = { DrawingIcon("settings") })
                }
            }, gridSnap = {
                SketchBottomControls(snap, label("grid_snap"), together, label("move_together"),
                    { snap = it; defaults.setBool(it, "gridSnap") }, { together = it; defaults.setBool(it, "moveTogether"); update() })
            }, properties = {
                if (selectedRoom != null) {
                    RoomPropertiesPanel(selectedRoom, roomLabels,
                        { name, unit -> editor.saveRoom(selectedRoom, name, unit).also { if (it) update() } })
                } else SketchPropertySheet(properties, propertyResetKey, true, when (editor.state.selection) {
                        is Selection.Wall -> label("wall_properties")
                        is Selection.Line -> label("line_properties")
                        else -> label("properties")
                    },
                    SketchPropertySheetStyle(colors.surface, colors.onSurface, 16.sp, 12.dp, 12.dp, 12.dp, 8.dp, 56.dp),
                    LocalViewConfiguration.current.touchSlop, { properties = false; focus.clearFocus() }, { propertyPresent = it },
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
