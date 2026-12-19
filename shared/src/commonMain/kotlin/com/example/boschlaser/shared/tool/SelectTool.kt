package com.example.boschlaser.shared.tool

import com.example.boschlaser.shared.command.*
import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.editor.*
import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.*
import kotlin.math.*

class SelectTool : SketchTool {
    override fun pointerDown(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        editor.cancelEdit()
        if (editor.state.tool == ToolType.PAN) {
            editor.updateState(editor.state.copy(dragging = false,
                selectionGesture = SelectionGesture(SelectionGestureTarget.Pan, point, context.screenPoint)))
            return ToolUpdate()
        }
        val previousSelection = editor.state.selection
        val previousRoom = editor.state.selectedRoomId
        val doc = editor.document
        val rotation = context.rotationHandleColumnId?.takeIf { doc.columns[it] is RectColumn }
        val dimension = if (!editor.annotationsVisible) null else context.dimensionLabelId?.let { doc.dimensions[it] }
            ?: WallDimensionGeometry.hit(doc, point, context.wallTolerance)
        val driveDimension = dimension?.takeIf { it.id == context.dimensionLabelId }
            ?.let { WallDimensionGeometry.forMovingSelection(it, editor.state.selection) }
        val faceDimension = if (!editor.annotationsVisible) null else (editor.state.selection as? Selection.Wall)?.let { selected ->
            WallDimensionGeometry.forSelectedWall(doc, selected.id).firstOrNull {
                it.id == context.faceDimensionLabelId
            }
        }
        val expandedDimension = if (!editor.annotationsVisible || dimension != null) null else
            context.expandedDimensionLabelId?.let { doc.dimensions[it] }
                ?.let { WallDimensionGeometry.forMovingSelection(it, editor.state.selection) }
        val expandedFaceDimension = if (!editor.annotationsVisible || dimension != null || faceDimension != null) null else
            (editor.state.selection as? Selection.Wall)?.let { selected ->
                WallDimensionGeometry.forSelectedWall(doc, selected.id).firstOrNull {
                    it.id == context.expandedFaceDimensionLabelId
                }
            }
        val hits = editor.hitTestEngine.hitTest(doc, point, HitTestContext(context.endpointTolerance,
            context.openingTolerance, context.columnTolerance, context.wallTolerance,
            (editor.state.selection as? Selection.Wall)?.id,
            linePriority = LinePurpose.CEILING_PROJECTION), editor.roomPlan()).filter {
            editor.annotationsVisible || it !is HitResult.Note
        }
        val lineHits = hits.filterIsInstance<HitResult.Line>()
        val selectedLineHit = lineHits.indexOfFirst { it.lineId == (previousSelection as? Selection.Line)?.id }
        val hit = if (hits.firstOrNull() is HitResult.Line && lineHits.size > 1 && selectedLineHit >= 0)
            lineHits[(selectedLineHit + 1) % lineHits.size]
        else hits.firstOrNull()
        val selectedNote = (previousSelection as? Selection.Note)?.let { doc.notes[it.id] }
        val noteLeader = selectedNote?.leader?.takeIf { Geometry.distance(it, point) <= context.endpointTolerance }
        val noteId = (context.noteId ?: (hit as? HitResult.Note)?.noteId)?.takeIf { editor.annotationsVisible && it in doc.notes }
        val selectedLine = (previousSelection as? Selection.Line)?.let { doc.lines[it.id] }
        val lineControls = selectedLine?.controls
        val lineControl = lineControls?.indices?.minByOrNull { Geometry.distance(lineControls[it], point) }
            ?.takeIf { Geometry.distance(lineControls[it], point) <= context.endpointTolerance }
        val lineEdge = selectedLine?.edgeMidpoints?.indices
            ?.minByOrNull { Geometry.distance(selectedLine.edgeMidpoints[it], point) }
            ?.takeIf { Geometry.distance(selectedLine.edgeMidpoints[it], point) <= context.endpointTolerance &&
                selectedLine.insertedVertex(it) != null }
        val decoration = (previousSelection as? Selection.Decoration)?.let { doc.decorations[it.id] }
        val decorationRotation = decoration?.let {
            val handle = DecorationGeometry.rotationHandle(it, context.viewportScale)
            Geometry.distance(handle,point) <= context.endpointTolerance
        } == true
        val stair = (previousSelection as? Selection.Stair)?.let { doc.stairs[it.id] }
        val stairEndpoint = stair?.let {
            listOf(true to it.origin, false to it.end).minByOrNull { (_, p) -> Geometry.distance(p, point) }
                ?.takeIf { (_, p) -> Geometry.distance(p, point) <= context.endpointTolerance }?.first
        }
        val board = (editor.state.selection as? Selection.Board)?.let { doc.boards[it.id] }
        val boardControl = board?.controls?.indices?.minByOrNull { Geometry.distance(board.controls[it],point) }
            ?.takeIf { Geometry.distance(board.controls[it],point) <= context.endpointTolerance }
        val edge = board?.edgeMidpoints?.indices?.minByOrNull { Geometry.distance(board.edgeMidpoints[it],point) }
            ?.takeIf { Geometry.distance(board.edgeMidpoints[it],point) <= context.endpointTolerance && board.insertedVertex(it) != null }
        val roomId = context.roomLabelId?.takeIf {
            editor.annotationsVisible && it in doc.rooms && rotation == null && context.dimensionLabelId == null && faceDimension == null &&
                !decorationRotation && stairEndpoint == null && boardControl == null && edge == null && lineControl == null && lineEdge == null
        }
        if (roomId != null) {
            val alreadySelected = roomId == previousRoom
            val target = if (alreadySelected) SelectionGestureTarget.Room(roomId) else SelectionGestureTarget.Pan
            if (alreadySelected) editor.beginEdit()
            editor.updateState(editor.state.copy(dragging = false,
                selectionGesture = SelectionGesture(target, point, context.screenPoint,
                    tapRoomId = roomId.takeUnless { alreadySelected })))
            return ToolUpdate()
        }
        if (noteId != null && rotation == null && context.dimensionLabelId == null && faceDimension == null &&
            driveDimension == null && !decorationRotation && stairEndpoint == null && boardControl == null &&
            edge == null && lineControl == null && lineEdge == null && hit !is HitResult.WallEndpoint) {
            val alreadySelected = previousSelection is Selection.Note && previousSelection.id == noteId
            if (alreadySelected) {
                editor.beginEdit()
                val target = if (noteLeader != null) SelectionGestureTarget.NoteLeader(noteId)
                    else SelectionGestureTarget.Note(noteId)
                editor.updateState(editor.state.copy(dragging = false,
                    selectionGesture = SelectionGesture(target, point, context.screenPoint)))
                return ToolUpdate()
            }
            editor.updateState(editor.state.copy(dragging = false,
                selectionGesture = SelectionGesture(SelectionGestureTarget.Pan, point, context.screenPoint,
                    selectOnTap = true, tapSelection = Selection.Note(noteId))))
            return ToolUpdate()
        }
        val expandedTap = when {
            rotation != null || decorationRotation || stairEndpoint != null || boardControl != null || edge != null ||
                lineControl != null || lineEdge != null -> null
            hit is HitResult.WallEndpoint -> null
            expandedDimension != null -> expandedDimension
            expandedFaceDimension != null -> expandedFaceDimension
            else -> null
        }
        if (expandedTap != null) {
            // The invisible enlarged region only compensates for taps: dragging beyond the threshold pans.
            editor.updateState(editor.state.copy(dragging = false,
                selectionGesture = SelectionGesture(SelectionGestureTarget.Pan, point, context.screenPoint,
                    tapFaceDimension = expandedTap)))
            return ToolUpdate()
        }
        val target = when {
            decorationRotation -> SelectionGestureTarget.DecorationRotation(decoration!!.id)
            stairEndpoint != null -> SelectionGestureTarget.StairEndpoint(stair!!.id, stairEndpoint)
            boardControl != null -> SelectionGestureTarget.BoardVertex(board.id, boardControl)
            edge != null -> SelectionGestureTarget.BoardEdge(board.id, edge)
            lineControl != null -> SelectionGestureTarget.LineVertex(selectedLine!!.id, lineControl)
            lineEdge != null -> SelectionGestureTarget.LineEdge(selectedLine!!.id, lineEdge)
            rotation != null -> {
                editor.select(Selection.Column(rotation))
                SelectionGestureTarget.ColumnRotation(rotation)
            }
            driveDimension != null -> SelectionGestureTarget.FaceDimension(driveDimension)
            dimension != null && (context.dimensionLabelId == dimension.id || hit !is HitResult.WallEndpoint) -> {
                editor.select(Selection.Dimension(dimension.id))
                SelectionGestureTarget.Dimension(dimension.id)
            }
            faceDimension != null -> SelectionGestureTarget.FaceDimension(faceDimension)
            hit is HitResult.WallEndpoint -> {
                editor.select(Selection.Wall(hit.wallId))
                SelectionGestureTarget.WallEndpoint(hit.wallId,
                    hit.endpoint == com.example.boschlaser.shared.topology.WallEndpoint.START)
            }
            else -> {
                editor.select(when (hit) {
                    is HitResult.Decoration -> Selection.Decoration(hit.decorationId)
                    is HitResult.Stair -> Selection.Stair(hit.stairId)
                    is HitResult.Board -> Selection.Board(hit.boardId)
                    is HitResult.Floor -> Selection.Floor(hit.floorId)
                    is HitResult.Opening -> Selection.Opening(hit.openingId)
                    is HitResult.Column -> Selection.Column(hit.columnId)
                    is HitResult.Wall -> Selection.Wall(hit.wallId)
                    is HitResult.Note -> Selection.Note(hit.noteId)
                    is HitResult.Line -> Selection.Line(hit.lineId)
                    else -> null
                })
                when (val selection = editor.state.selection) {
                    is Selection.Note -> SelectionGestureTarget.Note(selection.id)
                    is Selection.Decoration -> SelectionGestureTarget.Decoration(selection.id)
                    is Selection.Stair -> SelectionGestureTarget.Stair(selection.id)
                    is Selection.Board -> SelectionGestureTarget.Board(selection.id)
                    is Selection.Floor -> SelectionGestureTarget.Pan
                    is Selection.Wall -> SelectionGestureTarget.WallBody(selection.id)
                    is Selection.Column -> SelectionGestureTarget.Column(selection.id)
                    is Selection.Opening -> SelectionGestureTarget.Opening(selection.id)
                    is Selection.Dimension -> SelectionGestureTarget.Dimension(selection.id)
                    is Selection.Line -> SelectionGestureTarget.Line(selection.id)
                    null -> SelectionGestureTarget.Pan
                }
            }
        }
        // A newly hit entity is only selected on release. Its first drag navigates.
        val tapSelection = editor.state.selection
        val selectOnTap = tapSelection != previousSelection || tapSelection == null
        val effectiveTarget = if (selectOnTap) SelectionGestureTarget.Pan else target
        if (selectOnTap) {
            editor.select(previousSelection)
            editor.updateState(editor.state.copy(selectedRoomId = previousRoom))
        }
        if (effectiveTarget != SelectionGestureTarget.Pan && effectiveTarget !is SelectionGestureTarget.FaceDimension) editor.beginEdit()
        if (effectiveTarget is SelectionGestureTarget.BoardEdge) {
            doc.boards[effectiveTarget.id]?.insertedVertex(effectiveTarget.index)?.let { editor.preview(UpdateBoardCommand(it)) }
        }
        if (effectiveTarget is SelectionGestureTarget.LineEdge) {
            doc.lines[effectiveTarget.id]?.insertedVertex(effectiveTarget.index)
                ?.let { editor.preview(UpdateLineGeometryCommand(it.id, it.vertices, it.closed)) }
        }
        editor.updateState(editor.state.copy(selectedBoardVertex = when (effectiveTarget) {
            is SelectionGestureTarget.BoardVertex -> effectiveTarget.index
            is SelectionGestureTarget.BoardEdge -> effectiveTarget.index + 1
            else -> null
        }, selectedLineVertex = when (effectiveTarget) {
            is SelectionGestureTarget.LineVertex -> effectiveTarget.index
            is SelectionGestureTarget.LineEdge -> effectiveTarget.index + 1
            else -> null
        }, dragging = false,
            selectionGesture = SelectionGesture(effectiveTarget, point, context.screenPoint,
                selectOnTap = selectOnTap, tapSelection = tapSelection)))
        return ToolUpdate()
    }
    override fun pointerMove(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        val gesture = editor.state.selectionGesture ?: return ToolUpdate()
        val screenDelta = context.screenPoint - gesture.lastScreen
        val delta = point - gesture.lastWorld
        if (hypot(screenDelta.x, screenDelta.y) > context.dragThreshold) editor.updateState(editor.state.copy(dragging = true))
        if (gesture.target == SelectionGestureTarget.Pan) {
            if (!editor.state.dragging) return ToolUpdate()
            editor.updateState(editor.state.copy(selectionGesture = gesture.copy(
                lastWorld = point - screenDelta * (1.0 / context.viewportScale), lastScreen = context.screenPoint)))
            return ToolUpdate(panBy = screenDelta)
        }
        if (!editor.state.dragging) {
            // Keep the down position until the threshold is crossed. Small move events
            // must accumulate, and the first preview must include the full displacement.
            return ToolUpdate()
        }
        val doc = editor.renderDocument
        var magnifier: Vec2? = point
        when (val target = gesture.target) {
            is SelectionGestureTarget.Room -> {
                editor.previewRoomMove(target.id, point - gesture.startWorld)
                magnifier = null
            }
            is SelectionGestureTarget.BoardEdge -> {
                val original = editor.document.boards[target.id]?.insertedVertex(target.index) ?: return cancelMissingTarget(editor)
                val proposed = original.vertices[target.index+1] + (point - gesture.startWorld)
                val snap = editor.snapEngine.boardVertex(editor.document,proposed,context.snapTolerance,context.gridStep,target.id,
                    original.vertices.filterIndexed { i, _ -> i != target.index+1 })
                original.editedControl(target.index+1, snap.point)?.let { editor.preview(UpdateBoardCommand(it)) }
                editor.updateState(editor.state.copy(snap = snap))
                magnifier = editor.renderDocument.boards[target.id]?.vertices?.getOrNull(target.index+1)
            }
            is SelectionGestureTarget.BoardVertex -> {
                val original = editor.document.boards[target.id] ?: return cancelMissingTarget(editor)
                val proposed = original.controls[target.index] + (point - gesture.startWorld)
                val snap = editor.snapEngine.boardVertex(editor.document,proposed,context.snapTolerance,context.gridStep,target.id,
                    original.controls.filterIndexed { i, _ -> i != target.index })
                original.editedControl(target.index, snap.point)?.let { editor.preview(UpdateBoardCommand(it)) }
                editor.updateState(editor.state.copy(snap = snap))
                magnifier = editor.renderDocument.boards[target.id]?.controls?.getOrNull(target.index)
            }
            is SelectionGestureTarget.StairEndpoint -> {
                val original = editor.document.stairs[target.id] ?: return cancelMissingTarget(editor)
                val endpoint = if (target.start) original.origin else original.end
                val proposed = endpoint + (point - gesture.startWorld)
                val accepted = context.gridStep?.let { editor.snapEngine.grid(proposed, it) } ?: proposed
                original.movedEndpoint(target.start, accepted)?.let { editor.preview(UpdateStairCommand(it)) }
                val preview = editor.renderDocument.stairs[target.id] ?: return cancelMissingTarget(editor)
                magnifier = if (target.start) preview.origin else preview.end
            }
            is SelectionGestureTarget.Decoration -> {
                val original = editor.document.decorations[target.id] ?: return cancelMissingTarget(editor)
                val proposed = original.center + (point - gesture.startWorld)
                val accepted = context.gridStep?.let { editor.snapEngine.grid(proposed, it) } ?: proposed
                editor.preview(UpdateDecorationCommand(original.copy(center = accepted)))
                magnifier = null
            }
            is SelectionGestureTarget.DecorationRotation -> {
                val original = editor.document.decorations[target.id] ?: return cancelMissingTarget(editor)
                val initial = atan2(gesture.startWorld.y-original.center.y, gesture.startWorld.x-original.center.x)
                val current = atan2(point.y-original.center.y, point.x-original.center.x)
                val rotation = original.rotation + (current-initial)*180.0/PI
                editor.preview(UpdateDecorationCommand(original.copy(rotation = (rotation%360.0+360.0)%360.0)))
                magnifier = null
            }
            is SelectionGestureTarget.Stair -> {
                val stair = doc.stairs[target.id] ?: return cancelMissingTarget(editor)
                editor.preview(UpdateStairCommand(stair.copy(origin = stair.origin + delta)))
                magnifier = null
            }
            is SelectionGestureTarget.Board -> {
                val board = doc.boards[target.id] ?: return cancelMissingTarget(editor)
                editor.preview(UpdateBoardCommand(board.copy(vertices = board.vertices.map { it + delta })))
                magnifier = null
            }
            is SelectionGestureTarget.Note -> {
                val original = editor.document.notes[target.id] ?: return cancelMissingTarget(editor)
                editor.preview(UpdateNoteCommand(NoteGeometry.translated(original, point - gesture.startWorld)))
                magnifier = null
            }
            is SelectionGestureTarget.NoteLeader -> {
                val original = editor.document.notes[target.id] ?: return cancelMissingTarget(editor)
                editor.preview(UpdateNoteCommand(original.copy(leader = point)))
                magnifier = point
            }
            is SelectionGestureTarget.LineEdge -> {
                val original = editor.document.lines[target.id]?.insertedVertex(target.index) ?: return cancelMissingTarget(editor)
                val proposed = original.vertices[target.index + 1] + (point - gesture.startWorld)
                val accepted = context.gridStep?.let { editor.snapEngine.grid(proposed, it) } ?: proposed
                original.editedControl(target.index + 1, accepted)
                    ?.let { editor.preview(UpdateLineGeometryCommand(original.id, it.vertices, it.closed)) }
                magnifier = editor.renderDocument.lines[target.id]?.controls?.getOrNull(target.index + 1)
            }
            is SelectionGestureTarget.LineVertex -> {
                val original = editor.document.lines[target.id] ?: return cancelMissingTarget(editor)
                if (target.index !in original.controls.indices) return cancelMissingTarget(editor)
                val proposed = original.controls[target.index] + (point - gesture.startWorld)
                val accepted = context.gridStep?.let { editor.snapEngine.grid(proposed, it) } ?: proposed
                original.editedControl(target.index, accepted)
                    ?.let { editor.preview(UpdateLineGeometryCommand(original.id, it.vertices, it.closed)) }
                magnifier = editor.renderDocument.lines[target.id]?.controls?.getOrNull(target.index)
            }
            is SelectionGestureTarget.Line -> {
                val original = editor.document.lines[target.id] ?: return cancelMissingTarget(editor)
                editor.preview(TranslateLineCommand(original.id, point - gesture.lastWorld))
                magnifier = null
            }
            is SelectionGestureTarget.FaceDimension -> magnifier = null
            is SelectionGestureTarget.Dimension -> {
                val dimension = doc.dimensions[target.id] ?: return cancelMissingTarget(editor)
                editor.preview(SketchCommand { it.copy(dimensions = it.dimensions +
                    (dimension.id to dimension.copy(position = dimension.position + delta))) })
                magnifier = null
            }
            is SelectionGestureTarget.ColumnRotation -> {
                val rotation = doc.columns[target.id] as? RectColumn ?: return cancelMissingTarget(editor)
                val angle = ((atan2(point.y - rotation.center.y, point.x - rotation.center.x) * 180.0 / PI + 90.0) / 15.0).roundToInt() * 15.0
                editor.preview(UpdateColumnCommand(rotation.copy(rotationDegrees = (angle % 360.0 + 360.0) % 360.0)))
                magnifier = null
            }
            is SelectionGestureTarget.WallEndpoint -> {
                val wall = doc.walls[target.id] ?: return cancelMissingTarget(editor)
                val pointOnGrid = context.gridStep?.let { editor.snapEngine.grid(point, it) } ?: point
                editor.preview(MoveWallEndpointCommand(wall.id, target.start, pointOnGrid, editor.detachMultiWayEndpoints))
                val updated = editor.renderDocument.walls.getValue(wall.id)
                magnifier = if (target.start) updated.start else updated.end
            }
            is SelectionGestureTarget.WallBody -> {
                val wall = doc.walls[target.id] ?: return cancelMissingTarget(editor)
                editor.preview(MoveWallCommand(wall.id, delta))
            }
            is SelectionGestureTarget.Column -> {
                val column = doc.columns[target.id] ?: return cancelMissingTarget(editor)
                // Snapping affects presentation, never the next move's unsnapped position.
                // Use the original center and cumulative pointer motion so small moves can escape.
                val original = editor.document.columns[target.id] ?: return cancelMissingTarget(editor)
                val proposed = original.center + (point - gesture.startWorld)
                val snap = editor.snapEngine.columnCenter(doc, column, proposed, context.columnSnapTolerance)
                val moved = when (column) { is RectColumn -> column.copy(center = snap.point); is CircularColumn -> column.copy(center = snap.point) }
                editor.preview(UpdateColumnCommand(moved))
                magnifier = snap.point
                editor.updateState(editor.state.copy(snap = snap))
            }
            is SelectionGestureTarget.Opening -> {
                val opening = doc.openings[target.id] ?: return cancelMissingTarget(editor)
                val line = WallGeometry.referenceLine(doc.walls.getValue(opening.hostWallId))
                val length = Geometry.length(line)
                val offset = (Geometry.parameter(point, line) * length).coerceIn(opening.width / 2.0, length - opening.width / 2.0)
                editor.preview(UpdateOpeningCommand(opening.copy(offset = offset)))
                val accepted = editor.renderDocument.openings.getValue(opening.id)
                val centerLine = WallGeometry.build(editor.renderDocument.walls.getValue(accepted.hostWallId)).centerLine
                magnifier = centerLine.start + Geometry.normalize(centerLine.end - centerLine.start) * accepted.offset
            }
            SelectionGestureTarget.Pan -> Unit
        }
        editor.updateState(editor.state.copy(magnifierTarget = magnifier,
            selectionGesture = gesture.copy(lastWorld = point, lastScreen = context.screenPoint)))
        return ToolUpdate()
    }
    override fun pointerUp(editor: SketchEditor, point: Vec2, context: PointerContext): ToolUpdate {
        val gesture = editor.state.selectionGesture
        if (gesture?.target is SelectionGestureTarget.Room) pointerMove(editor, point, context)
        val wasDragging = editor.state.dragging
        val tapped = gesture?.selectOnTap == true && !wasDragging
        val faceDimension = (editor.state.selectionGesture?.target as? SelectionGestureTarget.FaceDimension)
            ?.takeUnless { editor.state.dragging }?.dimension
            ?: gesture?.tapFaceDimension?.takeUnless { wasDragging }
        val changed = if ((editor.state.dragging || editor.state.selectionGesture?.target is SelectionGestureTarget.BoardEdge ||
                editor.state.selectionGesture?.target is SelectionGestureTarget.LineEdge) &&
            editor.state.selectionGesture?.target != SelectionGestureTarget.Pan) editor.commitEdit() else { editor.cancelEdit(); false }
        cancel(editor)
        if (tapped) editor.select(gesture?.tapSelection)
        if (gesture?.tapRoomId != null && Geometry.distance(gesture.lastScreen, context.screenPoint) <= context.dragThreshold &&
            !wasDragging) editor.selectRoom(gesture.tapRoomId)
        return ToolUpdate(changed, editFaceDimension = faceDimension)
    }
    private fun cancelMissingTarget(editor: SketchEditor): ToolUpdate {
        cancel(editor)
        return ToolUpdate()
    }

    override fun cancel(editor: SketchEditor) {
        if (editor.state.selectionGesture?.target is SelectionGestureTarget.BoardEdge)
            editor.updateState(editor.state.copy(selectedBoardVertex = null))
        if (editor.state.selectionGesture?.target is SelectionGestureTarget.LineEdge)
            editor.updateState(editor.state.copy(selectedLineVertex = null))
        editor.cancelEdit()
        editor.updateState(editor.state.copy(dragging = false, snap = null, magnifierTarget = null, selectionGesture = null))
    }
}
