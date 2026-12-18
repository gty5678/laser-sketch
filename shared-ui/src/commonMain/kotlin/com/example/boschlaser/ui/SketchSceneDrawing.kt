package com.example.boschlaser.ui

import com.example.boschlaser.shared.model.WallFaceReference
import com.example.boschlaser.shared.model.WallFaceSide

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.PlacementSettings
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.SketchPreview
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.RoomPlan
import com.example.boschlaser.shared.geometry.WallDimensionGeometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall

data class SketchSceneStyle(
    val grid: GridDrawingStyle,
    val wall: WallDrawingStyle,
    val selectedWall: WallDrawingStyle,
    val opening: OpeningDrawingStyle,
    val selectedOpening: OpeningDrawingStyle,
    val column: ColumnDrawingStyle,
    val controls: WallControlDrawingStyle,
    val selectedControls: WallControlDrawingStyle,
    val label: TextStyle,
    val previewCross: Color,
    val previewCrossWidthPx: Float,
    val measurementLabelOffsetPx: Double,
    val invalidDimensionLabel: String = "",
    val dimension: DimensionDrawingStyle = DimensionDrawingStyle(),
    val formatDimensionValue: ((Double) -> String)? = null,
    val stairUpLabel: String = "",
    val stairDownLabel: String = "",
    val fixedReferenceLabel: String = "",
    val movingReferenceLabel: String = "",
    val openRoomLabel: String = "",
    val duplicateRoomLabel: String = "",
    val note: NoteDrawingStyle = NoteDrawingStyle(),
    val drawingScaleLabel: String = "",
    val linework: LineworkDrawingStyle = LineworkDrawingStyle(),
)

data class SketchSceneOptions(
    val gridStepMm: Double,
    val showGrid: Boolean = true,
    val showSelection: Boolean = true,
    val showColumnRotation: Boolean = true,
    val showColumnCenter: Boolean = false,
    val rotationHandleOffsetPx: Double,
    val showAutomaticDimensions: Boolean = true,
    val showStairDirectionLabels: Boolean = true,
    val showRoomLabels: Boolean = true,
    val lighting: com.example.boschlaser.shared.geometry.PlanLighting = com.example.boschlaser.shared.geometry.PlanLighting(),
    val showNotes: Boolean = true,
    val cullSmallText: Boolean = true,
    val showScaleBar: Boolean = true,
    val scaleBarBounds: ScaleBarBounds? = null,
    val showDimensions: Boolean = true,
    val showStairArrows: Boolean = true,
    /** Ceiling pale-shadow toggle; independent of wall pale shadows. Ceiling geometry is always visible. */
    val showCeilingShadow: Boolean = true,
) {
    fun withAnnotationVisibility(visible: Boolean): SketchSceneOptions = if (visible) this else copy(
        showDimensions = false, showAutomaticDimensions = false, showRoomLabels = false,
        showNotes = false, showStairDirectionLabels = false, showStairArrows = false,
    )
}

/** One rendering order for the screen, magnifier and export. All products are disposable. */
fun DrawScope.drawSketchScene(document: SketchDocument, state: EditorState, placement: PlacementSettings,
    viewport: Viewport, sizePx: Vec2, style: SketchSceneStyle, options: SketchSceneOptions,
    measurer: TextMeasurer, formatWallLength: (Double) -> String) {
    drawSketchScene(document, state, placement, viewport, sizePx, style, options, measurer, formatWallLength, null)
}

internal fun DrawScope.drawSketchScene(document: SketchDocument, state: EditorState, placement: PlacementSettings,
    viewport: Viewport, sizePx: Vec2, style: SketchSceneStyle, options: SketchSceneOptions,
    measurer: TextMeasurer, formatWallLength: (Double) -> String, geometryCache: SketchWallGeometryCache?) {
    val selection = state.selection.takeIf { options.showSelection }
    val box = state.boxSelection.takeIf { options.showSelection }
    fun highlighted(target: Selection) = target == selection ||
        (box != null && (target in box.selected || target in box.candidates || target in box.dependent))
    if (options.showGrid) drawSketchGrid(viewport, sizePx, options.gridStepMm, style.grid)
    val roomPlan = if (document.floors.isNotEmpty() || (options.showRoomLabels && document.rooms.isNotEmpty()))
        geometryCache?.rooms?.get(document) ?: RoomPlan.from(document.walls.values) else null
    roomPlan?.let { plan ->
        plan.floorRegions(document.floors.values).forEach { item ->
            val region = item.region ?: return@forEach
            val selected = highlighted(Selection.Floor(item.floor.id))
            drawSketchFloor(region, item.floor.fill, viewport,
                if (selected) style.selectedControls.line else style.controls.line, selected)
        }
    }
    document.boards.values.forEach { drawSketchBoard(it.vertices, it.fill, viewport,
        if (highlighted(Selection.Board(it.id))) style.selectedControls.line else style.controls.line, highlighted(Selection.Board(it.id)), it.shape, state.selectedBoardVertex.takeIf { _ -> selection == Selection.Board(it.id) },
        showControls = false) }
    drawPlanShadow(document, viewport, options.lighting, geometryCache?.shadows, options.showCeilingShadow)
    document.decorations.values.forEach { item ->
        drawSketchDecoration(item, viewport, if (highlighted(Selection.Decoration(item.id))) style.selectedControls.line else style.wall.outline,
            if (highlighted(Selection.Decoration(item.id))) style.selectedControls.widthPx else style.wall.outlineWidthPx)
    }
    document.stairs.values.forEach { stair -> drawSketchStair(stair, viewport,
        if (highlighted(Selection.Stair(stair.id))) style.selectedControls.line else style.wall.outline,
        if (highlighted(Selection.Stair(stair.id))) style.selectedControls.widthPx else style.wall.outlineWidthPx, measurer, style.label, if (!options.showStairDirectionLabels) "" else if (stair.direction == com.example.boschlaser.shared.model.StairDirection.UP) style.stairUpLabel else style.stairDownLabel, options.lighting.cutHeight, options.showStairArrows) }
    document.lines.values.forEach { line ->
        if (highlighted(Selection.Line(line.id))) return@forEach
        drawSketchLinework(line, viewport, lineworkColor(style.linework, line.purpose, null),
            lineworkStrokeWidth(style.linework, line.purpose, false), style.linework)
    }
    drawSketchWallNetwork(document, viewport, style.wall, geometryCache)
    if (box != null) document.walls.values.forEach { wall ->
        if (highlighted(Selection.Wall(wall.id))) {
            val polygon = com.example.boschlaser.shared.geometry.WallGeometry.build(wall).polygon
            drawPath(polygonDrawingPath(polygon, viewport), style.selectedControls.line,
                style = Stroke(style.selectedControls.widthPx))
        }
    }
    (selection as? Selection.Wall)?.let { document.walls[it.id] }?.let {
        drawSketchWallControls(it, viewport, true, style.selectedControls)
        val selectedLine = com.example.boschlaser.shared.geometry.WallGeometry.referenceLine(it)
        document.walls.values.filter { other -> other.id != it.id && (
            Geometry.distanceToSegment(other.start, selectedLine) < .1 ||
            Geometry.distanceToSegment(other.end, selectedLine) < .1 ||
            Geometry.distanceToSegment(it.start, com.example.boschlaser.shared.geometry.WallGeometry.referenceLine(other)) < .1 ||
            Geometry.distanceToSegment(it.end, com.example.boschlaser.shared.geometry.WallGeometry.referenceLine(other)) < .1)
        }.forEach { connected -> drawSketchWallControls(connected, viewport, false, style.controls) }
    }
    document.columns.values.forEach {
        drawSketchColumn(it, viewport, highlighted(Selection.Column(it.id)),
            options.showColumnRotation && box == null && state.tool == ToolType.SELECT, options.showColumnCenter,
            options.rotationHandleOffsetPx, style.column)
    }
    document.openings.values.forEach { opening ->
        document.walls[opening.hostWallId]?.let { host ->
            drawSketchOpening(opening, host, viewport,
                if (highlighted(Selection.Opening(opening.id))) style.selectedOpening else style.opening)
        }
    }
    document.lines.values.forEach { line ->
        if (!highlighted(Selection.Line(line.id))) return@forEach
        drawSketchLinework(line, viewport, style.selectedControls.line,
            lineworkStrokeWidth(style.linework, line.purpose, true), style.linework)
    }
    if (options.showRoomLabels && document.rooms.isNotEmpty()) {
        val rooms = roomPlan?.quantities(document.rooms.values) ?: RoomPlan.from(document.walls.values).quantities(document.rooms.values)
        rooms.forEach { quantity ->
            if (!options.showSelection && quantity.region == null) return@forEach
            drawSketchRoom(quantity, document, viewport, options.showSelection && state.selectedRoomId == quantity.label.id,
                measurer, style, options.cullSmallText)
        }
    }
    if (options.showDimensions) document.dimensions.values.forEach {
        val editable = state.tool == ToolType.SELECT && state.wallEditSession == null &&
            WallDimensionGeometry.forMovingSelection(it, selection) != null
        drawSketchDimension(document, it, viewport, style, highlighted(Selection.Dimension(it.id)), measurer,
            style.formatDimensionValue ?: formatWallLength, editable, options.cullSmallText)
    }
    if (options.showNotes) document.notes.values.forEach { note ->
        drawSketchNote(note, document, viewport, options.showSelection && selection == Selection.Note(note.id), measurer, style,
            options.cullSmallText)
    }
    (selection as? Selection.Line)?.let { document.lines[it.id] }
        ?.let { drawSketchLineControls(it, viewport, state.selectedLineVertex, style,
            showEdgeControls = state.tool == ToolType.SELECT) }
    if (state.tool == ToolType.SELECT) {
        (selection as? Selection.Decoration)?.let { document.decorations[it.id] }?.let {
            drawDecorationControls(it, viewport, style.selectedControls)
        }
        (selection as? Selection.Stair)?.let { document.stairs[it.id] }?.let { stair ->
            drawSketchControlPoint(stair.origin, viewport, style.selectedControls.point)
            drawSketchControlPoint(stair.end, viewport, style.selectedControls.point)
        }
    }
    (selection as? Selection.Board)?.let { document.boards[it.id] }?.let {
        drawSketchBoardControls(it.vertices,viewport,style.selectedControls.line,it.shape,state.selectedBoardVertex,
            showEdgeControls = state.tool == ToolType.SELECT)
    }
    box?.window?.let { window ->
        val bounds = window.bounds
        val start = viewport.worldToScreen(bounds.min)
        val end = viewport.worldToScreen(bounds.max)
        val topLeft = Offset(start.x.toFloat(), start.y.toFloat())
        val size = Size((end.x - start.x).toFloat(), (end.y - start.y).toFloat())
        val color = if (window.crossing) Color(0xFF237D46) else Color(0xFF246AC4)
        drawRect(color.copy(alpha = 0.14f), topLeft, size)
        drawRect(color, topLeft, size, style = Stroke(1.5.dp.toPx(),
            pathEffect = if (window.crossing) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null))
    }
    if (options.showScaleBar) drawSketchScaleBar(document, viewport, style, measurer, formatWallLength, options.scaleBarBounds)
    if (!options.showGrid) return
    state.wallEditRemovedParts.forEach { removed ->
        val start = viewport.worldToScreen(removed.start)
        val end = viewport.worldToScreen(removed.end)
        drawLine(style.selectedControls.line, Offset(start.x.toFloat(), start.y.toFloat()),
            Offset(end.x.toFloat(), end.y.toFloat()), style.selectedControls.widthPx,
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
    }
    if (state.tool == ToolType.DIMENSION) {
        // Expose otherwise invisible center axes only while choosing references.
        (if (state.angularDimension) document.walls.keys.map { WallFaceReference(it, WallFaceSide.CONTROL) }
        else WallDimensionGeometry.references(document)).forEach { reference ->
            WallDimensionGeometry.face(document, reference)?.let { line ->
                val start = viewport.worldToScreen(line.start)
                val end = viewport.worldToScreen(line.end)
                drawLine(style.selectedControls.line.copy(alpha = .35f),
                    Offset(start.x.toFloat(), start.y.toFloat()), Offset(end.x.toFloat(), end.y.toFloat()),
                    style.controls.widthPx, pathEffect = style.selectedControls.pathEffect)
            }
        }
    }
    if (options.showAutomaticDimensions && selection is Selection.Wall && state.tool == ToolType.SELECT) {
        WallDimensionGeometry.forSelectedWall(document, selection.id).forEach {
            drawSketchDimension(document, it, viewport, style, true, measurer, style.formatDimensionValue ?: formatWallLength, editable = true, cullSmallText = options.cullSmallText)
        }
    }
    val dimensionReferences = (selection as? Selection.Dimension)?.takeIf { options.showDimensions }?.let { document.dimensions[it.id] }
        ?.let { listOf(it.first, it.second) }
        ?: (state.preview as? SketchPreview.Dimension)?.dimension?.let { listOf(it.first, it.second) }
        ?: listOfNotNull(state.dimensionFirst)
    dimensionReferences.forEachIndexed { index, reference ->
        WallDimensionGeometry.face(document, reference)?.let { edge ->
            val start = viewport.worldToScreen(edge.start)
            val end = viewport.worldToScreen(edge.end)
            drawLine(style.selectedControls.line, Offset(start.x.toFloat(), start.y.toFloat()),
                Offset(end.x.toFloat(), end.y.toFloat()), style.selectedControls.widthPx * 2)
            drawSketchWallLabel(WallLengthLabelLayout((start + end) * .5, 0.0),
                if (index == 0) style.fixedReferenceLabel else style.movingReferenceLabel, measurer, style.label)
        }
    }
    if (state.tool == ToolType.WALL || selection is Selection.Wall) {
        document.walls.values.forEach { drawSketchWallControls(it, viewport, false, style.controls) }
    }
    when (val preview = state.preview) {
        is SketchPreview.Decoration -> drawSketchDecoration(preview.decoration, viewport, style.selectedControls.line, style.selectedControls.widthPx)
        is SketchPreview.Stair -> {
            drawSketchStair(preview.stair, viewport, style.selectedControls.line, style.selectedControls.widthPx, measurer, style.label,
                if (preview.stair.direction == com.example.boschlaser.shared.model.StairDirection.UP) style.stairUpLabel else style.stairDownLabel, options.lighting.cutHeight)
            drawSketchControlPoint(preview.stair.origin, viewport, style.selectedControls.point)
            drawSketchControlPoint(preview.stair.end, viewport, style.selectedControls.point)
        }
        is SketchPreview.Board -> drawSketchBoard(preview.vertices, placement.boardFill, viewport, style.selectedControls.line, true, placement.boardShape)
        is SketchPreview.Dimension -> drawSketchDimension(document, preview.dimension, viewport, style, true, measurer,
            style.formatDimensionValue ?: formatWallLength, cullSmallText = options.cullSmallText)
        is SketchPreview.Measurement -> {
            val start = viewport.worldToScreen(preview.line.start)
            val end = viewport.worldToScreen(preview.line.end)
            drawLine(style.selectedControls.line, Offset(start.x.toFloat(), start.y.toFloat()),
                Offset(end.x.toFloat(), end.y.toFloat()), style.selectedControls.widthPx,
                pathEffect = style.selectedControls.pathEffect)
            drawSketchControlPoint(preview.line.start, viewport, style.selectedControls.point)
            drawSketchControlPoint(preview.line.end, viewport, style.selectedControls.point)
            drawSketchWallLabel(WallLengthLabelLayout((start + end) * .5 + Vec2(0.0, -style.measurementLabelOffsetPx),
                Geometry.length(preview.line)), formatWallLength(Geometry.length(preview.line)), measurer, style.label)
        }
        is SketchPreview.Wall -> {
            if (Geometry.length(preview.line) < 20.0) {
                drawSketchWallStart(preview.line.start, viewport, style.controls.point, style.previewCross, style.previewCrossWidthPx)
            } else {
                val wall = Wall("preview", preview.line.start, preview.line.end, placement.wallThickness, placement.alignment, fill = placement.wallFill)
                drawSketchWallBody(wall, document.walls.values, viewport, style.selectedWall)
                drawSketchWallControls(wall, viewport, true, style.selectedControls)
            }
        }
        is SketchPreview.Column -> if (state.tool == ToolType.RECT_COLUMN || state.tool == ToolType.CIRCLE_COLUMN) {
            drawSketchColumn(preview.column, viewport, true, false, options.showColumnCenter,
                options.rotationHandleOffsetPx, style.column)
            drawSketchControlPoint(preview.column.center, viewport, style.controls.point)
        }
        is SketchPreview.Note -> drawSketchNotePreview(preview, document, viewport, style)
        is SketchPreview.Line -> drawSketchLineworkPreview(preview, viewport, style)
        null -> Unit
    }
    if (state.tool == ToolType.DIMENSION || (state.tool == ToolType.MEASURE && state.preview == null)) {
        state.snap?.let { drawSketchControlPoint(it.point, viewport, style.selectedControls.point) }
    }
}
