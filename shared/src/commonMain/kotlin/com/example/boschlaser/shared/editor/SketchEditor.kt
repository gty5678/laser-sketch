package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.command.AddLineCommand
import com.example.boschlaser.shared.command.AddNoteCommand
import com.example.boschlaser.shared.command.MeasurementBindingPolicy
import com.example.boschlaser.shared.command.CommandManager
import com.example.boschlaser.shared.command.ConvertLinePurposeCommand
import com.example.boschlaser.shared.command.DeleteLineCommand
import com.example.boschlaser.shared.command.DeleteNoteCommand
import com.example.boschlaser.shared.command.SketchCommand
import com.example.boschlaser.shared.command.UpdateLineHeightCommand
import com.example.boschlaser.shared.command.UpdateLineShapeCommand
import com.example.boschlaser.shared.command.UpdateLineStyleCommand
import com.example.boschlaser.shared.command.UpdateNoteCommand
import com.example.boschlaser.shared.model.AnnotationStyle
import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.LineStyle
import com.example.boschlaser.shared.model.MeasurementBinding
import com.example.boschlaser.shared.model.Note
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.SketchLine
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.RoomEdit
import com.example.boschlaser.shared.geometry.RoomPlan
import com.example.boschlaser.shared.geometry.RoomPlanCache
import com.example.boschlaser.shared.geometry.RoomRegion
import com.example.boschlaser.shared.model.RoomLabel
import com.example.boschlaser.shared.model.RoomUnit
import com.example.boschlaser.shared.tool.RoomTool
import com.example.boschlaser.shared.tool.BoxSelectTool
import com.example.boschlaser.shared.tool.ColumnTool
import com.example.boschlaser.shared.tool.OpeningTool
import com.example.boschlaser.shared.tool.PointerContext
import com.example.boschlaser.shared.tool.SelectTool
import com.example.boschlaser.shared.tool.SketchTool
import com.example.boschlaser.shared.tool.ToolUpdate
import com.example.boschlaser.shared.tool.MeasureTool
import com.example.boschlaser.shared.tool.NoteTool
import com.example.boschlaser.shared.tool.SplitTool
import com.example.boschlaser.shared.tool.WallTool
import kotlin.random.Random

/** Owns the permanent document. Gesture previews are isolated until one atomic commit. */
class SketchEditor(initial: SketchDocument = SketchDocument(), private val historyLimit: Int = 50,
    roomDefaultName: ((Int) -> String)? = null,
    initialBindings: List<MeasurementBinding> = emptyList(),
    private val idFactory: () -> String = { Random.nextBytes(16).joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') } }) {
    private val commands = CommandManager(pruneOrphanedFloors(initial), historyLimit)
    private data class BindingDelta(val before: List<MeasurementBinding>, val after: List<MeasurementBinding>)
    private val bindingUndo = ArrayDeque<BindingDelta>()
    private val bindingRedo = ArrayDeque<BindingDelta>()
    /** Measurement bindings travel with their edit transaction and undo/redo history. */
    var bindings: List<MeasurementBinding> = initialBindings.toList()
        private set
    // Only wall edits can resolve or create warnings for removed floors.
    private val priorFloorWarnings = ArrayDeque<List<Vec2>>()
    private var preview: SketchDocument? = null
    private var previewBindingCommand: SketchCommand? = null
    private val lastMovedWallEndpoints = mutableMapOf<String, Boolean>()

    /** Session preference; translations do not choose between two moving endpoints. */
    fun wallFreeEndpointIsStart(wallId: String): Boolean = lastMovedWallEndpoints[wallId] ?: false

    private fun rememberMovedEndpoints(before: SketchDocument) {
        for ((id, wall) in document.walls) {
            val previous = before.walls[id] ?: continue
            val startMoved = previous.start != wall.start
            val endMoved = previous.end != wall.end
            if (startMoved != endMoved) lastMovedWallEndpoints[id] = startMoved
        }
    }
    val document get() = commands.document
    val renderDocument get() = preview ?: document
    val hasPreview get() = preview != null
    val canUndo get() = commands.canUndo
    val canRedo get() = commands.canRedo
    val snapEngine = SnapEngine()
    val hitTestEngine = HitTestEngine()
    var state = EditorState()
        private set
    private val stairTool = com.example.boschlaser.shared.tool.StairTool()
    var placement = PlacementSettings()
        set(value) {
            if (state.tool == ToolType.BOARD && value.boardFloor != field.boardFloor) cancelPointer()
            if (state.tool == ToolType.LINE && value.ceilingShape != field.ceilingShape) cancelPointer()
            val previous = field.stair
            field = value
            if (state.tool == ToolType.STAIR && previous != value.stair) {
                stairTool.refreshPreview(this, previous, value.stair)
            }
        }
    var continuousWallDrawing: Boolean = true
    private val wallTool = WallTool()
    private val floorTool = com.example.boschlaser.shared.tool.FloorTool()
    private val lineTool = com.example.boschlaser.shared.tool.LineTool()
    private val tools: Map<ToolType, SketchTool> = mapOf(
        ToolType.ROOM to RoomTool(roomDefaultName),
        ToolType.DECORATION to com.example.boschlaser.shared.tool.DecorationTool(),
        ToolType.STAIR to stairTool,
        ToolType.BOARD to com.example.boschlaser.shared.tool.BoardTool(),
        ToolType.SELECT to SelectTool(), ToolType.PAN to SelectTool(), ToolType.WALL to wallTool,
        ToolType.RECT_COLUMN to ColumnTool(false), ToolType.CIRCLE_COLUMN to ColumnTool(true),
        ToolType.DOOR to OpeningTool(false), ToolType.WINDOW to OpeningTool(true),
        ToolType.MEASURE to MeasureTool(), ToolType.SPLIT to SplitTool(),
        ToolType.DIMENSION to com.example.boschlaser.shared.tool.DimensionTool(),
        ToolType.NOTE to NoteTool(),
        ToolType.LINE to lineTool,
    )
    internal fun nextId() = idFactory()

    private val roomPlans = RoomPlanCache()

    fun roomQuantities() = roomPlans.quantities(document)

    internal fun roomPlan() = roomPlans.get(document)

    internal fun roomRegionAt(point: Vec2) = roomPlan().at(point)

    internal fun floorForRegion(region: com.example.boschlaser.shared.geometry.RoomRegion) =
        document.floors.values.firstOrNull { roomPlan().at(it.anchor) === region }

    fun selectedRoom(): RoomEdit? = state.selectedRoomId?.let(::roomForLabel)

    internal fun roomForLabel(id: String): RoomEdit? = roomQuantities().firstOrNull { it.label.id == id }
        ?.let { RoomEdit(it.label.anchor, it.label, it.region) }

    fun selectRoom(id: String) {
        if (!annotationsVisible || id !in document.rooms) return
        select(null)
        state = state.copy(selectedRoomId = id)
    }

    internal fun previewRoomMove(id: String, offset: Vec2) {
        val room = document.rooms[id] ?: return
        val proposed = room.anchor + offset
        val plan = roomPlans.get(document)
        // A label inside a measured region stays in that region; an unclosed label may move
        // anywhere, including into an enclosed region to resume measuring.
        val currentRegion = plan.at(room.anchor)
        if (currentRegion != null && plan.at(proposed) !== currentRegion) return
        preview { current -> current.copy(rooms = current.rooms + (id to room.copy(anchor = proposed))) }
    }

    internal fun roomAt(point: Vec2): RoomEdit? {
        val plan = roomPlans.get(document)
        val region = plan.at(point) ?: return null
        val label = document.rooms.values.firstOrNull { plan.at(it.anchor) === region }
        return RoomEdit(label?.anchor ?: point, label, region)
    }

    fun saveRoom(target: RoomEdit, name: String, unit: RoomUnit? = null): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > RoomLabel.MAX_NAME_LENGTH || trimmed.any { it.isISOControl() }) return false
        val existing = target.label
        val label = if (existing == null) {
            val current = roomAt(target.anchor) ?: return false
            if (current.label != null) return false
            val id = nextId()
            if (id in document.rooms) return false
            RoomLabel(id, trimmed, target.anchor, unit ?: RoomUnit.METERS)
        } else {
            val current = document.rooms[existing.id] ?: return false
            current.copy(name = trimmed, unit = unit ?: current.unit)
        }
        if (document.rooms[label.id] == label) return true
        return execute { it.copy(rooms = it.rooms + (label.id to label)) }
    }

    fun deleteRoom(id: String): Boolean = execute { current ->
        if (id in current.rooms) current.copy(rooms = current.rooms - id) else null
    }

    fun setFloorFill(id: String, fill: com.example.boschlaser.shared.model.BoardFill): Boolean {
        val floor = document.floors[id] ?: return false
        if (floor.fill == fill) return false
        return execute(com.example.boschlaser.shared.command.UpdateFloorCommand(floor.copy(fill = fill)))
    }

    /** Adds a validated note atomically and selects it. Blank or overlong text is rejected. */
    fun addNote(text: String, anchor: Vec2, leader: Vec2? = null): Boolean {
        val trimmed = text.trim()
        if (!Note.validText(trimmed) || !anchor.x.isFinite() || !anchor.y.isFinite()) return false
        if (leader != null && (!leader.x.isFinite() || !leader.y.isFinite())) return false
        val id = nextId()
        if (id in document.notes) return false
        val note = Note(id, trimmed, anchor, leader)
        val changed = execute(AddNoteCommand(note))
        if (changed) select(Selection.Note(id))
        return changed
    }

    fun updateNote(id: String, text: String, leader: Vec2? = document.notes[id]?.leader): Boolean {
        val existing = document.notes[id] ?: return false
        val trimmed = text.trim()
        if (!Note.validText(trimmed)) return false
        if (leader != null && (!leader.x.isFinite() || !leader.y.isFinite())) return false
        return execute(UpdateNoteCommand(existing.copy(text = trimmed, leader = leader)))
    }

    fun setNoteLeader(id: String, leader: Vec2?): Boolean {
        val existing = document.notes[id] ?: return false
        if (leader != null && (!leader.x.isFinite() || !leader.y.isFinite())) return false
        return execute(UpdateNoteCommand(existing.copy(leader = leader)))
    }

    /** Object-level paper height override in millimetres; null returns to the document style default. */
    fun updateNoteHeight(id: String, heightMm: Double?): Boolean {
        val existing = document.notes[id] ?: return false
        if (heightMm != null && !AnnotationStyle.validPaperSize(heightMm)) return false
        if (existing.heightMm == heightMm) return true
        return execute(UpdateNoteCommand(existing.copy(heightMm = heightMm)))
    }

    fun deleteNote(id: String): Boolean = execute(DeleteNoteCommand(id))

    fun addLine(vertices: List<Vec2>, closed: Boolean = false): Boolean {
        if (!SketchLine.valid(vertices, closed)) return false
        if (closed && !SketchLine.validSimplePolygon(vertices)) return false
        val id = nextId()
        if (id in document.lines) return false
        return execute(AddLineCommand(SketchLine(id, vertices, closed, LinePurpose.CEILING_PROJECTION,
            LineStyle.DASHED, shape = LineShape.POLYGON)))
    }

    /** Finish commits the current polygon outline; rectangle/circle drafts need their second tap. */
    fun finishLinePlacement(): com.example.boschlaser.shared.tool.ToolUpdate {
        if (state.tool != ToolType.LINE) return com.example.boschlaser.shared.tool.ToolUpdate()
        if (placement.ceilingShape != LineShape.POLYGON) {
            cancelPointer()
            return com.example.boschlaser.shared.tool.ToolUpdate()
        }
        val points = state.linePoints
        if (points.size < 2) {
            cancelPointer()
            return com.example.boschlaser.shared.tool.ToolUpdate()
        }
        if (!SketchLine.valid(points, false)) return com.example.boschlaser.shared.tool.ToolUpdate(
            failure = com.example.boschlaser.shared.tool.ToolFailure.INVALID_LINE)
        val line = SketchLine(nextId(), points, false, LinePurpose.CEILING_PROJECTION, LineStyle.DASHED,
            shape = LineShape.POLYGON)
        val changed = execute(AddLineCommand(line))
        cancelPointer()
        return com.example.boschlaser.shared.tool.ToolUpdate(changed)
    }

    fun updateLineStyle(id: String, style: LineStyle): Boolean = execute(UpdateLineStyleCommand(id, style))
    /** Sets the ceiling projection height in millimetres; null returns to the 3000 mm default. */
    fun updateLineHeight(id: String, heightMm: Double?): Boolean = execute(UpdateLineHeightCommand(id, heightMm))
    /** Converts a ceiling contour between rectangle, polygon and circle. */
    fun updateLineShape(id: String, shape: LineShape): Boolean = execute(UpdateLineShapeCommand(id, shape))
    fun convertLinePurpose(id: String, purpose: LinePurpose): Boolean = execute(ConvertLinePurposeCommand(id, purpose))
    fun deleteLine(id: String): Boolean = execute(DeleteLineCommand(id))

    fun setAngularDimension(enabled: Boolean) {
        cancelPointer()
        state = state.copy(angularDimension = enabled)
    }

    private val boxSelectTool = BoxSelectTool()
    private val activeTool get() = when {
        state.boxSelection != null -> boxSelectTool
        state.tool == ToolType.BOARD && placement.boardFloor -> floorTool
        else -> tools.getValue(state.tool)
    }

    private fun isHiddenByVisibility(selection: Selection?): Boolean = when (selection) {
        is Selection.Dimension, is Selection.Note -> !annotationsVisible
        else -> false
    }

    var annotationsVisible = true
        set(value) {
            field = value
            if (value) return
            if (state.selection is Selection.Dimension || state.selection is Selection.Note ||
                state.selectedRoomId != null) {
                select(null)
            }
            state.boxSelection?.selected?.let { selected ->
                updateBoxSelection(selected.filterNot { it is Selection.Dimension }.toSet())
            }
        }

    fun setBoxSelectionEnabled(enabled: Boolean) {
        setTool(ToolType.SELECT)
        state = state.copy(selection = null, boxSelection = if (enabled) BoxSelection() else null)
    }

    internal fun updateBoxSelection(selection: Set<Selection>) {
        val after = SelectionManager.deleteAll(selection).apply(document)
        val dependent = if (after == null) emptySet() else buildSet {
            (document.openings.keys - after.openings.keys).mapTo(this) { Selection.Opening(it) }
            (document.dimensions.keys - after.dimensions.keys).mapTo(this) { Selection.Dimension(it) }
            removeAll(selection)
        }
        state = state.copy(boxSelection = BoxSelection(selection, dependent))
    }

    fun deleteSelection(): Boolean {
        val box = state.boxSelection
        if (box == null && state.selection == null) return state.selectedRoomId?.let(::deleteRoom) ?: false
        val command = if (box != null) SelectionManager.deleteAll(box.selected)
            else state.selection?.let(SelectionManager::delete) ?: return false
        return execute(command)
    }

    internal fun updateState(updated: EditorState) { state = updated }
    fun select(selection: Selection?) {
        val valid = SelectionManager.valid(renderDocument, selection)?.takeUnless(::isHiddenByVisibility)
        val board = (valid as? Selection.Board)?.let { renderDocument.boards[it.id] }
        val line = (valid as? Selection.Line)?.let { renderDocument.lines[it.id] }
        state = state.copy(selection = valid, selectedRoomId = null, selectedBoardVertex = state.selectedBoardVertex?.takeIf {
            valid == state.selection && board?.shape == com.example.boschlaser.shared.model.BoardShape.POLYGON && it in board.vertices.indices
        }, selectedLineVertex = state.selectedLineVertex?.takeIf {
            valid == state.selection && line != null && it in line.controls.indices
        })
    }
    /** OK closes the confirmed polygon; incomplete one/two-point drafts are discarded. */
    fun finishBoardPlacement(): com.example.boschlaser.shared.tool.ToolUpdate {
        if (state.tool != ToolType.BOARD || placement.boardFloor) return com.example.boschlaser.shared.tool.ToolUpdate()
        var changed = false
        val points = state.boardPoints
        if (placement.boardShape == com.example.boschlaser.shared.model.BoardShape.POLYGON && points.size >= 3) {
            if (!com.example.boschlaser.shared.model.Board.valid(points)) return com.example.boschlaser.shared.tool.ToolUpdate(
                failure = com.example.boschlaser.shared.tool.ToolFailure.INVALID_BOARD)
            changed = execute(com.example.boschlaser.shared.command.AddBoardCommand(
                com.example.boschlaser.shared.model.Board(nextId(),points,placement.boardFill,placement.boardShape)))
        }
        cancelPointer()
        return com.example.boschlaser.shared.tool.ToolUpdate(changed)
    }
    fun deleteSelectedBoardVertex(): Boolean {
        val selected = state.selection as? Selection.Board ?: return false
        val index = state.selectedBoardVertex ?: return false
        val board = document.boards[selected.id] ?: return false
        val updated = board.removedVertex(index) ?: return false
        val changed = execute(com.example.boschlaser.shared.command.UpdateBoardCommand(updated))
        if (changed) state = state.copy(selectedBoardVertex = null)
        return changed
    }
    fun deleteSelectedLineVertex(): Boolean {
        val selected = state.selection as? Selection.Line ?: return false
        val index = state.selectedLineVertex ?: return false
        val line = document.lines[selected.id] ?: return false
        val updated = line.removedVertex(index) ?: return false
        val changed = execute(com.example.boschlaser.shared.command.UpdateLineGeometryCommand(
            updated.id, updated.vertices, updated.closed))
        if (changed) state = state.copy(selectedLineVertex = null)
        return changed
    }
    fun setTool(tool: ToolType) {
        cancelPointer()
        wallTool.resetChain(this)
        state = state.copy(tool = tool, selectedRoomId = null, selectedBoardVertex = null, selectedLineVertex = null,
            linePoints = emptyList(), linePending = null,
            selection = if (tool == ToolType.SELECT && state.wallEditSession == null) state.selection else null,
            preview = null, snap = null, wallAnchor = null, wallEditSession = null, boxSelection = null)
    }
    fun startWallEdit(operation: WallEditOperation) {
        setTool(ToolType.SELECT)
        state = state.copy(selection = null, wallEditSession = WallEditSession(operation))
    }
    var detachMultiWayEndpoints: Boolean = true
    fun previewWallEdit(point: Vec2, tolerance: Double): Boolean {
        cancelEdit()
        val session = state.wallEditSession ?: return false
        val first = session.first ?: return false
        val second = pickWallForEdit(point, tolerance) ?: return false
        val result = when (session.operation) {
            WallEditOperation.TRIM -> com.example.boschlaser.shared.command.TrimWallCommand(first.wallId, first.point, second, point).plan(document)
            WallEditOperation.EXTEND -> com.example.boschlaser.shared.command.ExtendWallCommand(first.wallId, second, first.point).plan(document)
            WallEditOperation.PERPENDICULAR -> com.example.boschlaser.shared.command.PerpendicularWallCommand(first.wallId, second).plan(document)
        }
        val command = result.command ?: return false
        val updated = command.apply(document) ?: return false
        val removed = if (session.operation == WallEditOperation.PERPENDICULAR) emptyList() else {
            document.walls.values.flatMap { before ->
                val after = updated.walls[before.id] ?: return@flatMap emptyList()
                val line = com.example.boschlaser.shared.geometry.Segment2(before.start, before.end)
                buildList {
                    if (before.start != after.start && com.example.boschlaser.shared.geometry.Geometry.parameter(after.start, line) in 0.0..1.0)
                        add(com.example.boschlaser.shared.geometry.Segment2(before.start, after.start))
                    if (before.end != after.end && com.example.boschlaser.shared.geometry.Geometry.parameter(after.end, line) in 0.0..1.0)
                        add(com.example.boschlaser.shared.geometry.Segment2(after.end, before.end))
                }
            }
        }
        state = state.copy(wallEditRemovedParts = removed, wallEditPreviewing = true)
        val shown = preview(command)
        if (!shown) state = state.copy(wallEditRemovedParts = emptyList(), wallEditPreviewing = false)
        return shown
    }
    fun stopWallEdit() {
        if (state.wallEditSession == null) return
        cancelEdit()
        state = state.copy(selection = null, wallEditSession = null)
    }
    fun pickWallEdit(point: Vec2, tolerance: Double): WallEditUpdate? {
        if (state.wallEditSession == null) return null
        cancelEdit()
        val wallId = pickWallForEdit(point, tolerance) ?: return null
        return applyWallEditPick(wallId, point)
    }
    fun pickWallEdit(wallId: String, point: Vec2): WallEditUpdate? {
        cancelEdit()
        return applyWallEditPick(wallId, point)
    }
    fun resumeWallChain(point: Vec2) { wallTool.resume(this, point) }
    fun pointerDown(point: Vec2, context: PointerContext) = activeTool.pointerDown(this, point, context)
    fun pointerMove(point: Vec2, context: PointerContext) = activeTool.pointerMove(this, point, context)
    fun pointerUp(point: Vec2, context: PointerContext) = activeTool.pointerUp(this, point, context)
    fun cancelPointer() {
        activeTool.cancel(this)
        cancelEdit()
        state = state.copy(magnifierTarget = null, dragging = false)
    }

    /** View navigation interrupts the touch, but keeps the dimension's multi-step creation session. */
    fun interruptPointerForViewportChange() {
        if (state.tool != ToolType.DIMENSION) {
            cancelPointer()
            return
        }
        cancelEdit()
        state = state.copy(snap = null, magnifierTarget = null, dragging = false, dimensionGesture = null)
    }
    /** Read-only availability matching [undoPlacement] for the current tool, draft and history. */
    val canUndoPlacement: Boolean
        get() = when (state.tool) {
            ToolType.SELECT -> state.wallEditSession?.first != null || commands.canUndo
            ToolType.STAIR -> state.stairAnchor != null || commands.canUndo
            ToolType.BOARD -> (!placement.boardFloor && state.boardPoints.isNotEmpty()) || commands.canUndo
            ToolType.WALL -> if (state.wallChainStarts.isNotEmpty()) commands.canUndo else state.wallAnchor != null
            ToolType.MEASURE -> state.preview is SketchPreview.Measurement
            ToolType.DIMENSION -> state.dimensionFirst != null || commands.canUndo
            ToolType.NOTE -> state.preview is SketchPreview.Note || commands.canUndo
            ToolType.LINE -> state.linePoints.isNotEmpty() || state.linePending != null || commands.canUndo
            else -> commands.canUndo
        }

    /** An open edit transaction or drag must never be interrupted by redo. */
    val hasActiveEditTransaction: Boolean
        get() = preview != null || state.dragging || state.selectionGesture != null ||
            state.dimensionGesture != null || state.wallEditSession != null || state.wallEditPreviewing ||
            state.preview != null || state.wallAnchor != null || state.stairAnchor != null ||
            state.boardPoints.isNotEmpty() || state.linePoints.isNotEmpty() || state.linePending != null ||
            state.dimensionFirst != null

    /** Read-only redo availability: history plus no active draft/edit transaction/drag. */
    val canRedoPlacement: Boolean get() = commands.canRedo && !hasActiveEditTransaction

    fun undoPlacement(): Boolean = when (state.tool) {
        ToolType.STAIR -> if (state.stairAnchor != null) { cancelPointer(); true } else undo()
        ToolType.BOARD -> if (!placement.boardFloor && state.boardPoints.isNotEmpty()) {
            val points = state.boardPoints.dropLast(1)
            state = state.copy(boardPoints = points, preview = points.takeIf { it.isNotEmpty() }?.let { SketchPreview.Board(it) })
            true
        } else undo()
        ToolType.WALL -> wallTool.undoPlacement(this)
        ToolType.MEASURE -> {
            val hadMeasurement = state.preview is SketchPreview.Measurement
            cancelPointer()
            hadMeasurement
        }
        ToolType.DIMENSION -> if (state.dimensionFirst != null) { cancelPointer(); true } else undo()
        ToolType.NOTE -> if (state.preview is SketchPreview.Note) { cancelPointer(); true } else undo()
        ToolType.LINE -> if (state.linePoints.isNotEmpty()) {
            val points = state.linePoints.dropLast(1)
            state = state.copy(linePoints = points, linePending = null,
                preview = points.takeIf { it.isNotEmpty() }?.let {
                    SketchPreview.Line(it, purpose = LinePurpose.CEILING_PROJECTION,
                        lineStyle = LineStyle.DASHED, shape = placement.ceilingShape)
                })
            true
        } else if (state.linePending != null) { cancelPointer(); true } else undo()
        else -> undo()
    }

    fun beginEdit() {
        if (preview == null) {
            preview = document
            previewBindingCommand = null
        }
    }
    fun preview(command: SketchCommand): Boolean {
        val current = renderDocument
        val updated = command.apply(current) ?: return false
        if (updated == current) return false
        preview = updated
        previewBindingCommand = command
        return true
    }
    fun commitEdit(): Boolean {
        val approved = preview
        val bindingCommand = previewBindingCommand
        preview = null
        previewBindingCommand = null
        clearSelectionGesture()
        if (approved == null) return false
        val before = document
        val beforeBindings = bindings
        val changed = commands.execute(SketchCommand { approved }) { dropChangedFloors(before, it) }
        if (changed) {
            recordBindingTransition(bindingCommand, beforeBindings, before)
            rememberMovedEndpoints(before)
            updateFloorWarnings(before)
        }
        refreshSelection()
        return changed
    }
    fun cancelEdit() {
        state = state.copy(wallEditRemovedParts = emptyList(), wallEditPreviewing = false)
        preview = null
        previewBindingCommand = null
        clearSelectionGesture()
        refreshSelection()
    }
    private fun refreshSelection() {
        val roomId = state.selectedRoomId?.takeIf { it in document.rooms }
        select(state.selection)
        state = state.copy(selectedRoomId = roomId)
    }
    private fun clearSelectionGesture() {
        if (state.selectionGesture != null) {
            state = state.copy(selectionGesture = null, dragging = false, snap = null, magnifierTarget = null)
        }
    }
    fun execute(command: SketchCommand): Boolean {
        cancelEdit()
        val before = document
        val beforeBindings = bindings
        val changed = commands.execute(command) { dropChangedFloors(before, it) }
        if (changed) {
            recordBindingTransition(command, beforeBindings, before)
            rememberMovedEndpoints(before)
            updateFloorWarnings(before)
            state.boxSelection?.let { box ->
                updateBoxSelection(box.selected.filterTo(mutableSetOf()) { SelectionManager.valid(document, it) != null })
            }
        }
        refreshSelection()
        return changed
    }

    private fun updateFloorWarnings(before: SketchDocument, undoing: Boolean = false) {
        if (before.walls == document.walls) return
        val anchors = if (undoing) {
            priorFloorWarnings.removeLast()
        } else {
            priorFloorWarnings.addLast(state.removedFloorAnchors)
            if (priorFloorWarnings.size > historyLimit) priorFloorWarnings.removeFirst()
            val removed = before.floors.values.filter { it.id !in document.floors }.map { it.anchor }
            (state.removedFloorAnchors + removed).distinct().filter { roomRegionAt(it) == null }
        }
        state = state.copy(
            removedFloorAnchors = anchors,
            failedFloorTap = state.failedFloorTap?.takeIf { roomRegionAt(it) == null },
        )
    }

    /** A floor belongs to the room shape it was placed on; wall edits never spread or revive it. */
    private fun dropChangedFloors(before: SketchDocument, after: SketchDocument): SketchDocument {
        if (after.floors.isEmpty() || before.walls == after.walls) return after
        val oldPlan = roomPlans.get(before)
        val newPlan = roomPlans.get(after)
        val stale = after.floors.values.filter { floor ->
            val old = oldPlan.at(floor.anchor)
            val current = newPlan.at(floor.anchor)
            old == null || current == null || !sameRegion(old, current)
        }.mapTo(mutableSetOf()) { it.id }
        return if (stale.isEmpty()) after else after.copy(floors = after.floors.filterKeys { it !in stale })
    }

    private fun sameRegion(first: RoomRegion, second: RoomRegion): Boolean =
        sameRing(first.outline, second.outline) && first.holes.size == second.holes.size &&
            first.holes.all { hole -> second.holes.any { sameRing(hole, it) } }

    private fun sameRing(first: List<Vec2>, second: List<Vec2>): Boolean {
        val left = normalizedRing(first)
        val right = normalizedRing(second)
        if (left.size != right.size) return false
        if (left.isEmpty()) return true
        return left.indices.any { shift ->
            left.indices.all { index -> Geometry.distance(left[index], right[(index + shift) % right.size]) <= 1e-6 }
        }
    }

    /** Wall edits can split an edge at a new joint without changing the room's shape. */
    private fun normalizedRing(points: List<Vec2>): List<Vec2> {
        var ring = points.toMutableList()
        var changed = true
        while (changed && ring.size > 3) {
            changed = false
            val collapsed = mutableListOf<Vec2>()
            for (index in ring.indices) {
                val previous = ring[(index + ring.size - 1) % ring.size]
                val current = ring[index]
                val next = ring[(index + 1) % ring.size]
                val incoming = current - previous
                val outgoing = next - current
                val cross = incoming.cross(outgoing)
                val scale = kotlin.math.sqrt(incoming.dot(incoming) * outgoing.dot(outgoing))
                if (incoming.dot(outgoing) > 0.0 && kotlin.math.abs(cross) <= 1e-6 * scale) {
                    changed = true
                } else collapsed += current
            }
            ring = collapsed
        }
        return ring
    }

    private fun recordBindingTransition(command: SketchCommand?, beforeBindings: List<MeasurementBinding>,
        beforeDocument: SketchDocument) {
        val after = if (command != null) MeasurementBindingPolicy.after(command, beforeBindings, document)
        else beforeBindings.filter { it.hasTargetIn(document) }
        bindings = after
        bindingUndo.addLast(BindingDelta(beforeBindings, after))
        if (bindingUndo.size > historyLimit) bindingUndo.removeFirst()
        bindingRedo.clear()
    }

    private fun pruneOrphanedFloors(document: SketchDocument): SketchDocument {
        if (document.floors.isEmpty()) return document
        val plan = RoomPlan.from(document.walls.values)
        val orphaned = document.floors.values.filter { plan.at(it.anchor) == null }.mapTo(mutableSetOf()) { it.id }
        return if (orphaned.isEmpty()) document else document.copy(floors = document.floors.filterKeys { it !in orphaned })
    }
    fun undo(): Boolean {
        val session = state.wallEditSession
        if (session?.first == null) return navigateHistory(undoing = true)
        cancelEdit()
        state = state.copy(selection = null, wallEditSession = session.copy(first = null))
        return true
    }
    fun redo(): Boolean {
        if (hasActiveEditTransaction) return false
        return navigateHistory(undoing = false)
    }

    private fun navigateHistory(undoing: Boolean): Boolean {
        cancelEdit()
        val before = document
        val changed = if (undoing) commands.undo() else commands.redo()
        if (changed) {
            val delta = if (undoing) bindingUndo.removeLastOrNull() else bindingRedo.removeLastOrNull()
            if (delta != null) {
                bindings = if (undoing) delta.before else delta.after
                if (undoing) bindingRedo.addLast(delta) else bindingUndo.addLast(delta)
            }
            updateFloorWarnings(before, undoing)
        }
        select(null)
        if (state.boxSelection != null) updateBoxSelection(emptySet())
        return changed
    }
    fun restore(document: SketchDocument, bindings: List<MeasurementBinding> = emptyList()) {
        cancelPointer()
        commands.replace(pruneOrphanedFloors(document))
        this.bindings = bindings.toList()
        bindingUndo.clear()
        bindingRedo.clear()
        priorFloorWarnings.clear()
        lastMovedWallEndpoints.clear()
        wallTool.resetChain(this)
        state = state.copy(failedFloorTap = null, removedFloorAnchors = emptyList(),
            selection = null, selectedRoomId = null, preview = null, wallAnchor = null, wallEditSession = null, boxSelection = null,
            linePoints = emptyList(), linePending = null, selectedLineVertex = null, wallChainStarts = emptyList())
    }
}
