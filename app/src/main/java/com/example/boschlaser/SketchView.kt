package com.example.boschlaser

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import com.example.boschlaser.shared.editor.PlacementSettings
import com.example.boschlaser.platform.androidSketchDrawingStyle
import com.example.boschlaser.platform.AndroidCanvasDrawing
import com.example.boschlaser.ui.columnDrawingLayout
import com.example.boschlaser.ui.DimensionLabelKind
import com.example.boschlaser.ui.SketchZoom
import com.example.boschlaser.ui.gridStepForScale
import com.example.boschlaser.ui.SketchCanvas
import com.example.boschlaser.ui.SketchCanvasSnapshot
import com.example.boschlaser.ui.SketchMagnifier
import com.example.boschlaser.ui.MagnifierDrawingStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.example.boschlaser.ui.SketchSceneStyle
import com.example.boschlaser.ui.SketchSceneOptions
import com.example.boschlaser.ui.sketchExportViewport
import com.example.boschlaser.ui.drawSketchScene
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import com.example.boschlaser.shared.editor.WallEditOperation
import com.example.boschlaser.shared.editor.WallEditSession
import com.example.boschlaser.shared.editor.WallEditUpdate
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.editor.SketchPreview
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.SelectionGestureTarget
import com.example.boschlaser.shared.tool.PointerContext

import com.example.boschlaser.shared.command.TrimWallCommand
import com.example.boschlaser.shared.command.ExtendWallCommand
import com.example.boschlaser.shared.command.StraightenWallCommand
import com.example.boschlaser.shared.command.ChangeWallLengthCommand
import com.example.boschlaser.shared.command.ChangeWallThicknessCommand
import com.example.boschlaser.shared.command.ChangeWallAlignmentCommand
import com.example.boschlaser.shared.command.SketchCommand
import com.example.boschlaser.shared.command.WallEditStatus
import com.example.boschlaser.shared.model.WallAnchor
import com.example.boschlaser.shared.model.WallAlignment
import com.example.boschlaser.shared.command.ResizeColumnCommand
import com.example.boschlaser.shared.command.RotateColumnCommand
import com.example.boschlaser.shared.command.ChangeOpeningPropertiesCommand
import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.geometry.ColumnGeometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.editor.Viewport
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class SketchMode { SELECT, PAN, WALL, RECT_COLUMN, CIRCLE_COLUMN, DOOR, WINDOW, MEASURE, SPLIT, DIMENSION, BOARD, STAIR, DECORATION, ROOM, NOTE, LINE }

enum class WallJoinResult { SUCCESS, SAME_WALL, WALL_NOT_FOUND, PARALLEL, OPENING_CONFLICT }

enum class WallExtendResult { SUCCESS, SAME_WALL, WALL_NOT_FOUND, PARALLEL, ALREADY_REACHES, TARGET_MISSED, OPENING_CONFLICT }

sealed class SketchSelection {
    data class Decoration(val id: String) : SketchSelection()
    data class Stair(val id: String) : SketchSelection()
    data class Board(val id: String) : SketchSelection()
    data class Floor(val id: String) : SketchSelection()
    data class Wall(val wall: SketchWall) : SketchSelection()
    data class Column(val column: SketchColumn) : SketchSelection()
    data class Opening(val opening: SketchOpening) : SketchSelection()
    data class Dimension(val id: String) : SketchSelection()
    data class Note(val id: String) : SketchSelection()
    data class Line(val id: String) : SketchSelection()
}

class SketchView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AbstractComposeView(context, attrs) {
    companion object {
        const val DEFAULT_GRID_DISPLAY_STEP_MM = 100f
        const val MIN_GRID_DISPLAY_STEP_MM = 10f
        const val MAX_GRID_DISPLAY_STEP_MM = 2000f
        const val DEFAULT_MAGNIFIER_ZOOM = 2.6f
        const val MIN_MAGNIFIER_ZOOM = 1f
        const val MAX_MAGNIFIER_ZOOM = 8f
        private const val COLUMN_TOUCH_TOLERANCE_DP = 14f
        private const val COLUMN_ROTATION_HANDLE_OFFSET_DP = 32f
        private const val COLUMN_ROTATION_HANDLE_RADIUS_DP = 10f
    }

    internal var scaleBarBounds by androidx.compose.runtime.mutableStateOf<com.example.boschlaser.ui.ScaleBarBounds?>(null)
    private val renderGeneration = mutableIntStateOf(0)
    private val editor = SketchEditor(roomDefaultName = { resources.getString(R.string.room_default_name, it) })
    private val projection = SketchCoreProjection()
    private val walls get() = projection.state(editor.renderDocument).walls
    private val columns get() = projection.state(editor.renderDocument).columns
    private val openings get() = projection.state(editor.renderDocument).openings
    private val mode get() = SketchMode.valueOf(editor.state.tool.name)
    private val selectedWallId get() = (editor.state.selection as? Selection.Wall)?.id
    private val selectedColumnId get() = (editor.state.selection as? Selection.Column)?.id
    private val selectedOpeningId get() = (editor.state.selection as? Selection.Opening)?.id
    private var magnifierZoom = DEFAULT_MAGNIFIER_ZOOM
    private val dragging get() = editor.state.dragging
    private var zoomGesture = false
    private val rotatingColumn get() = editor.state.selectionGesture?.target is SelectionGestureTarget.ColumnRotation
    var placementDoorStyle = com.example.boschlaser.shared.model.DoorStyle.SINGLE
        private set

    fun updatePlacementDoorStyle(style: com.example.boschlaser.shared.model.DoorStyle) {
        placementDoorStyle = style
    }

    internal var placementColumnWidth = 400.0
        private set
    internal var placementColumnDepth = 400.0
        private set
    internal var placementColumnRotation = 0.0
        private set

    internal fun updatePlacementColumnSize(width: Double, depth: Double): Boolean {
        if (!width.isFinite() || !depth.isFinite() || width < 50.0 || depth < 50.0) return false
        placementColumnWidth = width
        placementColumnDepth = depth
        return true
    }

    internal fun updatePlacementColumnRotation(angle: Double): Boolean {
        if (!angle.isFinite()) return false
        placementColumnRotation = ((angle % 360.0) + 360.0) % 360.0
        return true
    }

    private var defaultDoorWidth = 900f
    private var defaultWindowWidth = 1200f
    private var currentWallThickness = 240f
    private var currentWallControlLine = SketchWallControlLine.CENTER
    private var gridSnapEnabled = true
    private var gridDisplayStepMm = DEFAULT_GRID_DISPLAY_STEP_MM
    private var automaticDimensionsVisible = true
    private var scale = .12f
    private var offsetX = 0f
    private var offsetY = 0f
    private var initializedCamera = false
    private var multiTouchScale = false
    private var navigationFocus: Vec2? = null
    private var openingConflictOnLastWallEdit = false

    var onSelectionChanged: ((SketchSelection?) -> Unit)? = null
    var onStateChanged: (() -> Unit)? = null
    var onDimensionPlaced: (() -> Unit)? = null
    var onFaceDimensionRequested: ((com.example.boschlaser.shared.model.WallDimension) -> Unit)? = null
    var onWallEditUpdated: ((WallEditUpdate) -> Unit)? = null
    var onWallEditSessionChanged: ((WallEditSession?) -> Unit)? = null
    var onNoteRequested: ((com.example.boschlaser.shared.tool.NoteDraft) -> Unit)? = null
    var onToolFailure: ((String?) -> Unit)? = null
    var onGuidanceChanged: (() -> Unit)? = null

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean = multiTouchScale

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            if (!multiTouchScale) return false
            val old = scale
            scale = SketchZoom.android(scale * detector.scaleFactor)
            val ratio = scale / old
            offsetX = detector.focusX - (detector.focusX - offsetX) * ratio
            offsetY = detector.focusY - (detector.focusY - offsetY) * ratio
            requestRender()
            return true
        }
    })

    private val sharedDrawing = AndroidCanvasDrawing()
    private val wallTextMeasurer by lazy {
        TextMeasurer(createFontFamilyResolver(context.applicationContext),
            Density(resources.displayMetrics.density, resources.configuration.fontScale), LayoutDirection.Ltr, cacheSize = 128)
    }
    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        scaleDetector.isQuickScaleEnabled = false
        setBackgroundColor(Color.WHITE)
        isFocusable = true
        isClickable = true
    }

    fun setAngularDimension(enabled: Boolean) {
        editor.setAngularDimension(enabled)
        requestRender()
        onGuidanceChanged?.invoke()
    }

    fun setMode(value: SketchMode) {
        onToolFailure?.invoke(null)
        val hadAlternateSelection = editor.state.boxSelection != null || editor.state.selectedRoomId != null
        editor.setTool(ToolType.valueOf(value.name))

        if (value != SketchMode.SELECT) clearSelection() else if (hadAlternateSelection || editor.state.selection != null) notifySelection()
        requestRender()
        onGuidanceChanged?.invoke()
    }

    fun setBoxSelectionEnabled(enabled: Boolean) {
        editor.setBoxSelectionEnabled(enabled)
        requestRender()
        notifySelection()
    }

    var ceilingShadowVisible: Boolean = true
        set(value) {
            if (value == field) return
            field = value
            requestRender()
        }

    fun finishLinePlacement(): Boolean {
        val result = editor.finishLinePlacement()
        if (result.failure != null) {
            android.widget.Toast.makeText(context, R.string.sketch_line_invalid, android.widget.Toast.LENGTH_SHORT).show()
            return false
        }
        if (result.documentChanged) onStateChanged?.invoke()
        requestRender()
        notifySelection()
        return true
    }

    fun updateLineHeight(id: String, heightText: String): Boolean {
        val value = heightText.trim().toDoubleOrNull() ?: return false
        if (!com.example.boschlaser.shared.model.SketchLine.validHeight(value)) return false
        val changed = editor.updateLineHeight(id, value)
        if (changed) { requestRender(); onStateChanged?.invoke(); notifySelection() }
        return changed
    }

    fun setLineShape(id: String, shape: com.example.boschlaser.shared.model.LineShape): Boolean {
        val changed = editor.updateLineShape(id, shape)
        if (changed) { requestRender(); onStateChanged?.invoke(); notifySelection() }
        return changed
    }

    fun deleteSelectedLineVertex(): Boolean {
        val changed = editor.deleteSelectedLineVertex()
        if (changed) { requestRender(); onStateChanged?.invoke(); notifySelection() }
        return changed
    }

    fun startWallEdit(operation: WallEditOperation) {
        editor.startWallEdit(operation)
        requestRender()
        notifySelection()
    }

    fun stopWallEdit() {
        editor.stopWallEdit()
        requestRender()
    }

    fun setGridSnapEnabled(enabled: Boolean) {
        gridSnapEnabled = enabled
    }

    fun gridDisplayStepMm(): Float = gridDisplayStepMm

    var annotationsVisible: Boolean
        get() = editor.annotationsVisible
        set(value) {
            if (value == editor.annotationsVisible) return
            editor.annotationsVisible = value
            notifySelection()
            requestRender()
        }

    fun showAutomaticDimensions(): Boolean = automaticDimensionsVisible

    fun setShowAutomaticDimensions(visible: Boolean) {
        automaticDimensionsVisible = visible
        requestRender()
    }

    fun setGridDisplayStepMm(stepMm: Float): Boolean {
        if (!stepMm.isFinite() || stepMm !in MIN_GRID_DISPLAY_STEP_MM..MAX_GRID_DISPLAY_STEP_MM) return false
        gridDisplayStepMm = stepMm
        requestRender()
        return true
    }

    fun snapshotState() = projection.state(editor.renderDocument)
    var planLighting by androidx.compose.runtime.mutableStateOf(com.example.boschlaser.shared.geometry.PlanLighting())

    fun updateElevation(id: String, height: Double, sill: Double? = null): Boolean {
        val applied = editor.execute(com.example.boschlaser.shared.command.ChangeElevationCommand(id, height, sill))
        if (applied) { requestRender(); onStateChanged?.invoke(); notifySelection() }
        return applied
    }

    fun snapshotDocument() = editor.document

    fun snapshotBindings() = editor.bindings

    fun roomQuantities() = editor.roomQuantities()

    fun selectedRoom() = editor.selectedRoom()

    fun selectRoom(id: String) {
        editor.selectRoom(id)
        notifySelection()
        requestRender()
    }

    fun saveRoom(target: com.example.boschlaser.shared.geometry.RoomEdit, name: String,
        unit: com.example.boschlaser.shared.model.RoomUnit? = null): Boolean {
        val previous = editor.document
        if (!editor.saveRoom(target, name, unit)) return false
        if (editor.document !== previous) {
            requestRender()
            onStateChanged?.invoke()
        }
        return true
    }

    fun deleteRoom(id: String) {
        if (editor.deleteRoom(id)) {
            notifySelection()
            requestRender()
            onStateChanged?.invoke()
        }
    }

    fun addNote(draft: com.example.boschlaser.shared.tool.NoteDraft, text: String): Boolean {
        val changed = editor.addNote(text, draft.anchor, draft.leader)
        if (changed) {
            requestRender()
            onStateChanged?.invoke()
            notifySelection()
        }
        return changed
    }

    fun updateNote(id: String, text: String): Boolean {
        val changed = editor.updateNote(id, text)
        if (changed) {
            requestRender()
            onStateChanged?.invoke()
            notifySelection()
        }
        return changed
    }

    fun setNoteLeader(id: String, leader: Vec2?): Boolean {
        val changed = editor.setNoteLeader(id, leader)
        if (changed) {
            requestRender()
            onStateChanged?.invoke()
        }
        return changed
    }

    fun updateNoteHeight(id: String, heightMm: Double?): Boolean {
        val changed = editor.updateNoteHeight(id, heightMm)
        if (changed) {
            requestRender()
            onStateChanged?.invoke()
        }
        return changed
    }

    fun drawingScale(): Double = editor.document.drawingScale
    fun annotationStyle(): com.example.boschlaser.shared.model.AnnotationStyle = editor.document.annotationStyle
    fun updateDrawingSettings(drawingScale: Double, annotationStyle: com.example.boschlaser.shared.model.AnnotationStyle): Boolean {
        val changed = editor.execute(com.example.boschlaser.shared.command.UpdateDrawingSettingsCommand(drawingScale, annotationStyle))
        if (changed) {
            requestRender()
            onStateChanged?.invoke()
        }
        return changed
    }

    var onRoomRequested: ((com.example.boschlaser.shared.geometry.RoomEdit) -> Unit)? = null
    internal fun renderDocument() = editor.renderDocument
    internal fun editorState() = editor.state
    internal fun worldToScreen(point: Vec2) = Viewport(scale.toDouble(), Vec2(offsetX.toDouble(), offsetY.toDouble())).worldToScreen(point)

    fun cancelGesture() {
        onToolFailure?.invoke(null)
        editor.cancelPointer()

        requestRender()
        onGuidanceChanged?.invoke()
    }

    fun restoreDocument(document: com.example.boschlaser.shared.model.SketchDocument, adoptWallThickness: Boolean = false,
        bindings: List<com.example.boschlaser.shared.model.MeasurementBinding> = emptyList()) {
        editor.restore(document, bindings)
        onToolFailure?.invoke(null)
        if (adoptWallThickness) {
            val wall = walls.lastOrNull()
            currentWallThickness = wall?.thickness ?: 240f
            currentWallControlLine = wall?.controlLine ?: SketchWallControlLine.CENTER
        }
        clearSelection()
        requestRender()
    }

    fun magnifierZoom(): Float = magnifierZoom

    fun setMagnifierZoom(value: Float): Boolean {
        if (!value.isFinite() || value !in MIN_MAGNIFIER_ZOOM..MAX_MAGNIFIER_ZOOM) return false
        magnifierZoom = value
        requestRender()
        return true
    }

    fun restoreState(state: SketchState, adoptWallThickness: Boolean = false) {
        editor.restore(projection.restore(state))
        if (adoptWallThickness) {
            currentWallThickness = state.walls.lastOrNull()?.thickness ?: 240f
            currentWallControlLine = state.walls.lastOrNull()?.controlLine ?: SketchWallControlLine.CENTER
        }
        clearSelection()
        requestRender()
    }

    fun undo(): Boolean {
        onToolFailure?.invoke(null)
        if (!editor.undo()) return false
        clearSelection()
        requestRender()
        onStateChanged?.invoke()
        return true
    }

    fun redo(): Boolean {
        if (!editor.canRedoPlacement) return false
        onToolFailure?.invoke(null)
        if (!editor.redo()) return false
        clearSelection()
        requestRender()
        onStateChanged?.invoke()
        return true
    }

    fun canUndo(): Boolean = editor.canUndoPlacement

    fun canRedo(): Boolean = editor.canRedoPlacement

    fun undoPlacement(): Boolean {
        onToolFailure?.invoke(null)
        when (mode) {
            SketchMode.SELECT -> if (editor.state.wallEditSession == null) return undo()
            SketchMode.STAIR, SketchMode.BOARD, SketchMode.WALL, SketchMode.MEASURE,
            SketchMode.DIMENSION, SketchMode.NOTE, SketchMode.LINE -> Unit
            else -> return undo()
        }
        val previous = editor.document
        if (!editor.undoPlacement()) return false

        if (editor.document != previous) { clearSelection(); onStateChanged?.invoke() }
        requestRender()
        onGuidanceChanged?.invoke()
        return true
    }

    fun deleteSelected(): Boolean {
        onToolFailure?.invoke(null)
        val deleted = editor.deleteSelection()
        clearSelection()
        if (deleted) {
            requestRender()
            onStateChanged?.invoke()
        }
        onGuidanceChanged?.invoke()
        return deleted
    }

    fun selectedWall(): SketchWall? = walls.firstOrNull { it.id == selectedWallId }
    internal fun selectedColumn(): SketchColumn? = columns.firstOrNull { it.id == selectedColumnId }

    fun selectedOpening(): SketchOpening? = openings.firstOrNull { it.id == selectedOpeningId }

    internal fun applyDimension(id: String, valueMm: Double): Boolean {
        val dimension = editor.document.dimensions[id] ?: return false
        val oriented = com.example.boschlaser.shared.geometry.WallDimensionGeometry.forMovingSelection(dimension, editor.state.selection) ?: return false
        return applyWallFaceDistance(oriented, valueMm)
    }

    internal fun applyWallFaceDistance(dimension: com.example.boschlaser.shared.model.WallDimension, valueMm: Double): Boolean {
        if (!com.example.boschlaser.shared.geometry.WallDimensionGeometry.matches(dimension.second, editor.state.selection)) return false
        val command = com.example.boschlaser.shared.command.DriveWallFaceDistanceCommand(dimension, valueMm)
        if (command.apply(editor.document) == null) return false
        val changed = editor.execute(command)
        requestRender()
        notifySelection()
        if (changed) onStateChanged?.invoke()
        return true
    }

    fun lastWallEditHadOpeningConflict(): Boolean = openingConflictOnLastWallEdit

    fun joinWallsAtIntersection(
        firstWallId: String,
        firstPickPoint: SketchPoint,
        secondWallId: String,
        secondPickPoint: SketchPoint,
    ): WallJoinResult {
        val command = TrimWallCommand(firstWallId, firstPickPoint.toVec2(), secondWallId, secondPickPoint.toVec2())
        val status = command.plan(editor.renderDocument).status
        val result = when (status) {
            WallEditStatus.SUCCESS -> WallJoinResult.SUCCESS
            WallEditStatus.SAME_WALL -> WallJoinResult.SAME_WALL
            WallEditStatus.WALL_NOT_FOUND -> WallJoinResult.WALL_NOT_FOUND
            WallEditStatus.PARALLEL -> WallJoinResult.PARALLEL
            else -> WallJoinResult.OPENING_CONFLICT
        }
        if (result != WallJoinResult.SUCCESS) return result
        if (!previewWallEdit(command, recordUndo = true)) return WallJoinResult.OPENING_CONFLICT
        editor.select(Selection.Wall(secondWallId))
        notifySelection()
        changed()
        return result
    }

    fun extendWallToWall(
        firstWallId: String,
        targetWallId: String,
        firstPickPoint: SketchPoint? = null,
    ): WallExtendResult {
        val command = ExtendWallCommand(firstWallId, targetWallId, firstPickPoint?.toVec2())
        val status = command.plan(editor.renderDocument).status
        val result = when (status) {
            WallEditStatus.SUCCESS -> WallExtendResult.SUCCESS
            WallEditStatus.SAME_WALL -> WallExtendResult.SAME_WALL
            WallEditStatus.WALL_NOT_FOUND -> WallExtendResult.WALL_NOT_FOUND
            WallEditStatus.PARALLEL -> WallExtendResult.PARALLEL
            WallEditStatus.ALREADY_REACHES -> WallExtendResult.ALREADY_REACHES
            WallEditStatus.TARGET_MISSED -> WallExtendResult.TARGET_MISSED
            else -> WallExtendResult.OPENING_CONFLICT
        }
        if (result != WallExtendResult.SUCCESS) return result
        if (!previewWallEdit(command, recordUndo = true)) return WallExtendResult.OPENING_CONFLICT
        editor.select(Selection.Wall(firstWallId))
        notifySelection()
        changed()
        return result
    }

    fun applySelectedWallLength(lengthMm: Float, moveStart: Boolean): Boolean =
        applySelectedWallLength(lengthMm.toDouble(), moveStart)

    fun applySelectedWallLength(lengthMm: Double, moveStart: Boolean): Boolean {
        openingConflictOnLastWallEdit = false
        if (!lengthMm.isFinite() || lengthMm <= 10.0) return false
        val wall = selectedWall() ?: return false
        val command = ChangeWallLengthCommand(wall.id, lengthMm,
            if (moveStart) WallAnchor.END else WallAnchor.START)
        if (!previewWallEdit(command, recordUndo = true)) return false
        if (mode == SketchMode.WALL) {
            editor.renderDocument.walls[wall.id]?.let { editor.resumeWallChain(it.end) }
        }
        notifySelection()
        changed()
        return true
    }

    fun straightenSelectedWall(moveStart: Boolean? = null): Boolean {
        val wall = selectedWall() ?: return false
        if (!previewWallEdit(StraightenWallCommand(wall.id, moveStart ?: editor.wallFreeEndpointIsStart(wall.id)), recordUndo = true)) return false
        notifySelection()
        changed()
        return true
    }

    fun straightenSelectedStair(): Boolean {
        val selection = editor.state.selection as? Selection.Stair ?: return false
        val changed = editor.execute(com.example.boschlaser.shared.command.StraightenStairCommand(selection.id))
        if (changed) { requestRender(); onStateChanged?.invoke(); notifySelection() }
        return changed
    }

    fun updateSelectedWallFill(fill: com.example.boschlaser.shared.model.WallFill): Boolean {
        val wall = editor.renderDocument.walls[selectedWallId] ?: return false
        if (wall.fill == fill) return true
        if (!previewWallEdit(com.example.boschlaser.shared.command.ChangeWallFillCommand(wall.id, fill), recordUndo = true)) return false
        notifySelection(); changed()
        return true
    }

    fun updateSelectedWallThickness(thicknessMm: Float): Boolean = updateSelectedWallThickness(thicknessMm.toDouble())

    fun updateSelectedWallThickness(thicknessMm: Double): Boolean {
        if (!thicknessMm.isFinite() || thicknessMm !in 50.0..1000.0) return false
        val index = walls.indexOfFirst { it.id == selectedWallId }
        if (index < 0) return false
        val wall = walls[index]
        if (!previewWallEdit(ChangeWallThicknessCommand(wall.id, thicknessMm), recordUndo = true)) return false
        currentWallThickness = thicknessMm.toFloat()
        notifySelection(); changed()
        return true
    }

    internal fun drawingWallThickness(): Float = currentWallThickness

    internal fun setDrawingWallThickness(thicknessMm: Double): Boolean {
        if (mode != SketchMode.WALL || !thicknessMm.isFinite() || thicknessMm !in 50.0..1000.0) return false
        currentWallThickness = thicknessMm.toFloat()
        editor.placement = placementSettings()
        requestRender()
        return true
    }

    internal fun setContinuousWallDrawing(enabled: Boolean) {
        editor.continuousWallDrawing = enabled
    }

    internal fun wallControlLine(): SketchWallControlLine = currentWallControlLine

    internal fun setDrawingWallControlLine(controlLine: SketchWallControlLine) {
        if (mode != SketchMode.WALL) return
        currentWallControlLine = controlLine
        editor.placement = placementSettings()
        requestRender()
    }

    fun updateSelectedWallControlLine(controlLine: SketchWallControlLine): Boolean {
        val index = walls.indexOfFirst { it.id == selectedWallId }
        if (index < 0) return false
        val wall = walls[index]
        val fixedControlEnd = editor.renderDocument.walls.getValue(wall.id).end
        currentWallControlLine = controlLine
        if (mode == SketchMode.WALL) {
            editor.resumeWallChain(fixedControlEnd)
        }
        if (wall.controlLine == controlLine) return true
        val alignment = when (controlLine) {
            SketchWallControlLine.CENTER -> WallAlignment.CENTER
            SketchWallControlLine.INNER -> WallAlignment.LEFT
            SketchWallControlLine.OUTER -> WallAlignment.RIGHT
        }
        if (!previewWallEdit(ChangeWallAlignmentCommand(wall.id, alignment), recordUndo = true)) return false
        notifySelection(); changed()
        return true
    }

    fun updateSelectedColumnSize(width: Float, depth: Float): Boolean =
        updateSelectedColumnSize(width.toDouble(), depth.toDouble())

    fun updateSelectedColumnSize(width: Double, depth: Double): Boolean {
        val id = selectedColumnId ?: return false
        return applyColumnProperty(ResizeColumnCommand(id, width, depth))
    }

    fun updateSelectedColumnRotation(rotationDegrees: Float): Boolean =
        updateSelectedColumnRotation(rotationDegrees.toDouble())

    fun updateSelectedColumnRotation(rotationDegrees: Double): Boolean {
        val id = selectedColumnId ?: return false
        return applyColumnProperty(RotateColumnCommand(id, rotationDegrees))
    }

    private fun applyColumnProperty(command: SketchCommand): Boolean {
        if (command.apply(editor.renderDocument) == null) return false
        beginEdit()
        editor.preview(command)
        notifySelection(); changed()
        return true
    }

    fun updateSelectedOpening(width: Float, flip: Boolean = false, flipHinge: Boolean = false): Boolean {
        if (!width.isFinite()) return false
        val old = editor.renderDocument.openings[selectedOpeningId] ?: return false
        // Legacy flip buttons supply a Float projection; keep the unchanged semantic width exact.
        val exactWidth = if (width == old.width.toFloat()) old.width else width.toDouble()
        return updateSelectedOpening(exactWidth, flip, flipHinge)
    }

    fun updateSelectedOpening(width: Double, flip: Boolean = false, flipHinge: Boolean = false): Boolean {
        val id = selectedOpeningId ?: return false
        val command = ChangeOpeningPropertiesCommand(id, width, flip, flipHinge)
        if (command.apply(editor.renderDocument) == null) return false
        beginEdit()
        editor.preview(command)
        notifySelection(); changed()
        return true
    }

    fun updateSelectedDoorStyle(style: com.example.boschlaser.shared.model.DoorStyle): Boolean {
        val id = selectedOpeningId ?: return false
        val command = com.example.boschlaser.shared.command.ChangeDoorStyleCommand(id, style)
        if (command.apply(editor.renderDocument) == null) return false
        beginEdit()
        editor.preview(command)
        notifySelection(); changed()
        return true
    }

    fun placementOpeningWidth(type: SketchOpeningType): Float =
        if (type == SketchOpeningType.DOOR) defaultDoorWidth else defaultWindowWidth

    fun updatePlacementOpeningWidth(type: SketchOpeningType, width: Float): Boolean {
        if (!width.isFinite() || width < 100f || width > 5000f) return false
        if (type == SketchOpeningType.DOOR) defaultDoorWidth = width else defaultWindowWidth = width
        return true
    }

    fun exportBitmap(widthPx: Int = 1600, heightPx: Int = 1200, transparent: Boolean = false): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (!transparent) canvas.drawColor(Color.WHITE)
        val viewport = sketchExportViewport(editor.renderDocument, Vec2(widthPx.toDouble(), heightPx.toDouble()),
            planLighting, ceilingShadowVisible)
        drawScene(canvas, viewport, false, false, cullSmallText = false)
        return bitmap
    }

    fun exportPreviewBitmap(): Bitmap = exportBitmap(720, 540)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!initializedCamera && w > 0 && h > 0) {
            offsetX = w / 2f
            offsetY = h / 2f
            initializedCamera = true
        }
        requestRender()
    }

    private fun requestRender() {
        onWallEditSessionChanged?.invoke(editor.state.wallEditSession)
        renderGeneration.intValue++
        invalidate()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    override fun Content() {
        SketchCanvas(snapshot = {
            renderGeneration.intValue // Draw-phase observation: geometry edits redraw without rebuilding the host tree.
            val density = Density(resources.displayMetrics.density, resources.configuration.fontScale)
            SketchCanvasSnapshot(editor.renderDocument, editor.state, placementSettings(),
                Viewport(scale.toDouble(), Vec2(offsetX.toDouble(), offsetY.toDouble())), sceneDrawingStyle(density),
                SketchSceneOptions(gridDisplayStepMm.toDouble(), showColumnCenter = dragging && !rotatingColumn,
                    rotationHandleOffsetPx = (COLUMN_ROTATION_HANDLE_OFFSET_DP * density.density).toDouble(),
                    showAutomaticDimensions = automaticDimensionsVisible, lighting = planLighting,
                    scaleBarBounds = scaleBarBounds, showCeilingShadow = ceilingShadowVisible).withAnnotationVisibility(annotationsVisible),
                androidx.compose.ui.graphics.Color(context.getColor(R.color.sketch_canvas_background)),
                MagnifierDrawingStyle(androidx.compose.ui.graphics.Color(context.getColor(R.color.sketch_canvas_background)),
                    androidx.compose.ui.graphics.Color(context.getColor(R.color.sketch_magnifier_shadow)),
                    androidx.compose.ui.graphics.Color(context.getColor(R.color.sketch_magnifier_border))),
                editor.state.magnifierTarget?.let { SketchMagnifier(it, magnifierZoom.toDouble()) },
                com.example.boschlaser.ui.magnifierPlacementFor(scaleBarBounds))
        }, formatWallLength = { resources.getString(R.string.measurement_distance, formatSketchMillimeters(it)) },
            modifier = Modifier.fillMaxSize().testTag("sketch-canvas").pointerInteropFilter { onTouchEvent(it) })
    }

    private fun drawScene(canvas: Canvas, viewport: Viewport, grid: Boolean, selection: Boolean, cullSmallText: Boolean = true) {
        val density = Density(resources.displayMetrics.density, resources.configuration.fontScale)
        val state = editor.state
        val style = sceneDrawingStyle(density)
        val options = SketchSceneOptions(gridDisplayStepMm.toDouble(), grid, selection, true,
            dragging && !rotatingColumn, (COLUMN_ROTATION_HANDLE_OFFSET_DP * density.density).toDouble(),
            showAutomaticDimensions = automaticDimensionsVisible, lighting = planLighting, cullSmallText = cullSmallText,
            showScaleBar = grid, showCeilingShadow = ceilingShadowVisible)
        sharedDrawing.draw(canvas, density) {
            drawSketchScene(editor.renderDocument, state, placementSettings(),
                viewport, Vec2(width.toDouble(), height.toDouble()),
                style, options, wallTextMeasurer) { resources.getString(R.string.measurement_distance, formatSketchMillimeters(it)) }
        }
    }

    internal var drawingColumnFill = com.example.boschlaser.shared.model.ColumnFill.BLACK
        set(value) { field = value; editor.placement = placementSettings(); invalidate() }

    fun updateSelectedColumnFill(fill: com.example.boschlaser.shared.model.ColumnFill): Boolean {
        val id = selectedColumnId ?: return false
        val column = editor.renderDocument.columns[id] ?: return false
        if (column.fill == fill) return true
        if (!previewWallEdit(com.example.boschlaser.shared.command.ChangeColumnFillCommand(id, fill), recordUndo = true)) return false
        notifySelection(); changed()
        return true
    }

    internal var drawingWallFill = com.example.boschlaser.shared.model.WallFill.BLANK
        set(value) { field = value; editor.placement = placementSettings(); invalidate() }

    var placementDecoration = com.example.boschlaser.shared.model.Decoration("placement")
        set(value) { field = value; editor.placement = placementSettings(); requestRender() }
    fun setDecoration(item: com.example.boschlaser.shared.model.Decoration): Boolean {
        val changed = editor.execute(com.example.boschlaser.shared.command.UpdateDecorationCommand(item))
        if (changed) { requestRender(); onStateChanged?.invoke(); notifySelection() }
        return changed
    }
    var placementStair = com.example.boschlaser.shared.model.Stair("placement")
        set(value) { field = value; editor.placement = placementSettings(); requestRender() }
    fun setStair(stair: com.example.boschlaser.shared.model.Stair): Boolean {
        val changed = editor.execute(com.example.boschlaser.shared.command.UpdateStairCommand(stair))
        if (changed) { requestRender(); onStateChanged?.invoke(); notifySelection() }
        return changed
    }
    var boardShape = com.example.boschlaser.shared.model.BoardShape.RECTANGLE
        set(value) { editor.cancelPointer(); field = value; editor.placement = placementSettings(); requestRender() }
    var ceilingShape = com.example.boschlaser.shared.model.LineShape.POLYGON
        set(value) { if (field == value) return; editor.cancelPointer(); field = value; editor.placement = placementSettings(); requestRender() }
    var boardFloor = false
        set(value) { editor.cancelPointer(); field = value; editor.placement = placementSettings(); requestRender() }
    var boardFill = com.example.boschlaser.shared.model.BoardFill.WHITE
        set(value) { field = value; editor.placement = placementSettings(); requestRender() }
    var floorFill = com.example.boschlaser.shared.model.BoardFill.WOOD
        set(value) { field = value; editor.placement = placementSettings(); requestRender() }
    fun setFloorFill(id: String, fill: com.example.boschlaser.shared.model.BoardFill): Boolean {
        if (!editor.setFloorFill(id, fill)) return false
        requestRender(); onStateChanged?.invoke(); notifySelection()
        return true
    }
    fun finishBoardPlacement(): Boolean {
        val result = editor.finishBoardPlacement()
        if (result.failure != null) {
            android.widget.Toast.makeText(context,R.string.board_invalid,android.widget.Toast.LENGTH_SHORT).show()
            return false
        }
        if (result.documentChanged) onStateChanged?.invoke()
        requestRender(); notifySelection()
        return true
    }
    fun deleteSelectedBoardVertex(): Boolean {
        val changed = editor.deleteSelectedBoardVertex()
        if (changed) { requestRender(); onStateChanged?.invoke(); notifySelection() }
        return changed
    }
    fun setBoardShape(id: String, shape: com.example.boschlaser.shared.model.BoardShape): Boolean {
        val board = editor.document.boards[id] ?: return false
        val changed = editor.execute(com.example.boschlaser.shared.command.UpdateBoardCommand(board.withShape(shape)))
        if (changed) { requestRender(); onStateChanged?.invoke(); notifySelection() }
        return changed
    }
    fun setBoardFill(id: String, fill: com.example.boschlaser.shared.model.BoardFill): Boolean {
        val board = editor.document.boards[id] ?: return false
        val changed = editor.execute(com.example.boschlaser.shared.command.UpdateBoardCommand(board.copy(fill = fill)))
        if (changed) { requestRender(); onStateChanged?.invoke(); notifySelection() }
        return changed
    }
    private fun placementSettings() = PlacementSettings(currentWallThickness.toDouble(), when (currentWallControlLine) {
        SketchWallControlLine.CENTER -> WallAlignment.CENTER
        SketchWallControlLine.INNER -> WallAlignment.LEFT
        SketchWallControlLine.OUTER -> WallAlignment.RIGHT
    }, defaultDoorWidth.toDouble(), defaultWindowWidth.toDouble(), placementDoorStyle,
        placementColumnWidth, placementColumnDepth, placementColumnRotation, columnFill = drawingColumnFill, wallFill = drawingWallFill, boardShape = boardShape, boardFloor = boardFloor, boardFill = boardFill, floorFill = floorFill, stair = placementStair, decoration = placementDecoration, ceilingShape = ceilingShape)

    private fun sceneDrawingStyle(density: Density): SketchSceneStyle =
        androidSketchDrawingStyle(context, density, COLUMN_ROTATION_HANDLE_RADIUS_DP * density.density).copy(
            stairUpLabel = context.getString(R.string.stair_up), stairDownLabel = context.getString(R.string.stair_down),
            fixedReferenceLabel = context.getString(R.string.sketch_fixed_reference),
            movingReferenceLabel = context.getString(R.string.sketch_moving_reference),
            drawingScaleLabel = context.getString(R.string.sketch_scale_bar_scale))

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            multiTouchScale = false
            zoomGesture = false
        }
        if (event.pointerCount > 1 || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            multiTouchScale = true
        }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) navigationFocus = null
        if (event.pointerCount > 1) {
            val focus = Vec2((0 until event.pointerCount).sumOf { event.getX(it).toDouble() } / event.pointerCount,
                (0 until event.pointerCount).sumOf { event.getY(it).toDouble() } / event.pointerCount)
            if (event.actionMasked == MotionEvent.ACTION_MOVE) navigationFocus?.let {
                offsetX += (focus.x - it.x).toFloat()
                offsetY += (focus.y - it.y).toFloat()
            }
            navigationFocus = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP) null else focus
        }
        scaleDetector.onTouchEvent(event)
        if (event.pointerCount > 1 || scaleDetector.isInProgress || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            if (!zoomGesture) editor.interruptPointerForViewportChange()
            zoomGesture = true

            requestRender()
            return true
        }
        if (zoomGesture) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                zoomGesture = false

                multiTouchScale = false
                requestRender()
                notifySelection()
            }
            return true
        }
        val world = Viewport(scale.toDouble(), Vec2(offsetX.toDouble(), offsetY.toDouble()))
            .screenToWorld(Vec2(event.x.toDouble(), event.y.toDouble()))
        when (mode) {
            SketchMode.ROOM, SketchMode.NOTE, SketchMode.DECORATION, SketchMode.STAIR, SketchMode.BOARD, SketchMode.LINE -> handlePlacement(event, world)
            SketchMode.WALL -> handlePlacement(event, world)
            SketchMode.RECT_COLUMN, SketchMode.CIRCLE_COLUMN -> handlePlacement(event, world)
            SketchMode.DOOR, SketchMode.WINDOW, SketchMode.MEASURE, SketchMode.SPLIT, SketchMode.DIMENSION -> handlePlacement(event, world)
            SketchMode.PAN -> handleSelect(event, world)
            SketchMode.SELECT -> if (editor.state.wallEditSession != null) handleWallPick(event) else handleSelect(event, world)
        }
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            multiTouchScale = false
        }
        return true
    }

    fun setDetachMultiWayEndpoints(detach: Boolean) { editor.detachMultiWayEndpoints = detach }

    private fun handleWallPick(event: MotionEvent) {
        val point = Viewport(scale.toDouble(), Vec2(offsetX.toDouble(), offsetY.toDouble()))
            .screenToWorld(Vec2(event.x.toDouble(), event.y.toDouble()))
        if (event.actionMasked == MotionEvent.ACTION_DOWN) onToolFailure?.invoke(null)
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            onToolFailure?.invoke(null)
            editor.cancelEdit()
            requestRender()
            onGuidanceChanged?.invoke()
            return
        }
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE) {
            editor.previewWallEdit(point, 20.0 / scale.toDouble())
            requestRender()
            onGuidanceChanged?.invoke()
            return
        }
        if (event.actionMasked != MotionEvent.ACTION_UP) return
        val update = editor.pickWallEdit(point, 20.0 / scale.toDouble())
        requestRender()
        onGuidanceChanged?.invoke()
        if (update == null) return
        notifySelection()
        onWallEditUpdated?.invoke(update)
        if (update.documentChanged) onStateChanged?.invoke()
    }

    private fun handlePlacement(event: MotionEvent, world: Vec2) {
        editor.placement = placementSettings()
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            onToolFailure?.invoke(null)
        }
        val context = pointerContext(event)
        val update = when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> editor.pointerDown(world, context)
            MotionEvent.ACTION_MOVE -> editor.pointerMove(world, context)
            MotionEvent.ACTION_UP -> editor.pointerUp(world, context)
            MotionEvent.ACTION_CANCEL -> { editor.cancelPointer(); null }
            else -> null
        }

        if (update != null) { offsetX += update.panBy.x.toFloat(); offsetY += update.panBy.y.toFloat() }
        update?.editRoom?.let { onRoomRequested?.invoke(it) }
        update?.editNote?.let { onNoteRequested?.invoke(it) }
        val failureMessage = when (update?.failure) {
            com.example.boschlaser.shared.tool.ToolFailure.ROOM_NOT_ENCLOSED -> R.string.room_not_enclosed
            com.example.boschlaser.shared.tool.ToolFailure.FLOOR_NOT_ENCLOSED -> R.string.floor_not_enclosed
            com.example.boschlaser.shared.tool.ToolFailure.INVALID_BOARD -> R.string.board_invalid
            com.example.boschlaser.shared.tool.ToolFailure.INVALID_SPLIT -> R.string.sketch_split_invalid
            com.example.boschlaser.shared.tool.ToolFailure.INVALID_DIMENSION ->
                if (editor.state.angularDimension) R.string.sketch_angle_invalid_references
                else R.string.sketch_dimension_invalid_faces
            com.example.boschlaser.shared.tool.ToolFailure.INVALID_LINE -> R.string.sketch_line_invalid
            null -> null
        }
        if (failureMessage != null) {
            val text = this.context.getString(failureMessage)
            android.widget.Toast.makeText(this.context, text, android.widget.Toast.LENGTH_SHORT).show()
            onToolFailure?.invoke(text)
        }
        if (update?.documentChanged == true) {
            if (editor.state.selection is Selection.Dimension) onDimensionPlaced?.invoke()
            when (val selection = editor.state.selection) {
                is Selection.Decoration -> selectEntity(selection)
                is Selection.Stair -> selectEntity(selection)
                is Selection.Board -> selectEntity(selection)
                is Selection.Floor -> selectEntity(selection)
                is Selection.Wall -> selectWall(selection.id)
                is Selection.Column -> selectColumn(selection.id)
                is Selection.Opening -> selectOpening(selection.id)
                is Selection.Dimension -> selectEntity(selection)
                is Selection.Note -> selectEntity(selection)
                is Selection.Line -> selectEntity(selection)
                null -> clearSelection()
            }
            onStateChanged?.invoke()
        }
        requestRender()
        onGuidanceChanged?.invoke()
    }

    private fun handleSelect(event: MotionEvent, world: Vec2) {
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            onToolFailure?.invoke(null)
        }
        val rotationHandleId = if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            findColumnRotationHandle(event.x, event.y)?.id
        } else null
        val context = pointerContext(event, rotationHandleId)
        val update = when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> editor.pointerDown(world, context)
            MotionEvent.ACTION_MOVE -> editor.pointerMove(world, context)
            MotionEvent.ACTION_UP -> editor.pointerUp(world, context)
            MotionEvent.ACTION_CANCEL -> { editor.cancelPointer(); null }
            else -> null
        }
        if (update != null) { offsetX += update.panBy.x.toFloat(); offsetY += update.panBy.y.toFloat() }

        if (event.actionMasked != MotionEvent.ACTION_MOVE) notifySelection()
        update?.editFaceDimension?.let { onFaceDimensionRequested?.invoke(it) }
        if (update?.documentChanged == true) onStateChanged?.invoke()
        requestRender()
        onGuidanceChanged?.invoke()
    }

    private fun pointerContext(event: MotionEvent, rotationHandleId: String? = null): PointerContext {
        val down = event.actionMasked == MotionEvent.ACTION_DOWN
        val boxUp = editor.state.boxSelection != null && event.actionMasked == MotionEvent.ACTION_UP
        val labelPick = if (down || boxUp) dimensionLabelPick(event.x, event.y, includeTemporary = down) else null
        val exactPermanent = when {
            labelPick == null -> null
            labelPick.expanded && !boxUp -> null
            labelPick.kind == DimensionLabelKind.PERMANENT -> labelPick.id
            else -> null
        }
        val exactTemporary = if (down && labelPick?.expanded == false && labelPick.kind == DimensionLabelKind.TEMPORARY) labelPick.id else null
        val expandedPermanent = if (down && labelPick?.expanded == true && labelPick.kind == DimensionLabelKind.PERMANENT) labelPick.id else null
        val expandedTemporary = if (down && labelPick?.expanded == true && labelPick.kind == DimensionLabelKind.TEMPORARY) labelPick.id else null
        return PointerContext(SketchPoint(event.x, event.y).toVec2(),
            (24f / scale).toDouble(), (20f / scale).toDouble(),
            (COLUMN_TOUCH_TOLERANCE_DP * resources.displayMetrics.density / scale).toDouble(),
            (14f / scale).toDouble(), max(18f / scale, 140f).toDouble(), (12f / scale).toDouble(),
            if (gridSnapEnabled) gridDisplayStepForScale(scale).toDouble() else null,
            rotationHandleColumnId = rotationHandleId, viewportScale = scale.toDouble(),
            dragThreshold = if (editor.state.boxSelection != null || mode == SketchMode.NOTE || mode == SketchMode.STAIR || mode == SketchMode.DIMENSION || (mode == SketchMode.BOARD && boardFloor) || editor.state.selectionGesture?.target is SelectionGestureTarget.Dimension ||
                editor.state.selectionGesture?.target is SelectionGestureTarget.FaceDimension ||
                editor.state.selectionGesture?.target is SelectionGestureTarget.Room || editor.state.selectionGesture?.tapRoomId != null ||
                editor.state.selection is Selection.Note || editor.state.selection is Selection.Floor || editor.state.selectionGesture?.target is SelectionGestureTarget.Note ||
                editor.state.selectionGesture?.target is SelectionGestureTarget.NoteLeader ||
                editor.state.selectionGesture?.tapSelection is Selection.Note || editor.state.selectionGesture?.tapSelection is Selection.Floor ||
                editor.state.selectionGesture?.tapFaceDimension != null)
                android.view.ViewConfiguration.get(this.context).scaledTouchSlop.toDouble() else 2.0,
            dimensionLabelId = exactPermanent,
            faceDimensionLabelId = exactTemporary,
            dimensionPreviewLabelHit = down && hitsDimensionPreviewLabel(event.x, event.y),
            expandedDimensionLabelId = expandedPermanent,
            expandedFaceDimensionLabelId = expandedTemporary,
            roomLabelId = if (annotationsVisible && editor.document.rooms.isNotEmpty() && (
                (down && mode == SketchMode.SELECT && editor.state.boxSelection == null) ||
                    (event.actionMasked == MotionEvent.ACTION_UP && mode == SketchMode.ROOM)))
                findRoomLabel(event.x, event.y) else null,
            noteId = if (annotationsVisible && editor.document.notes.isNotEmpty() && down &&
                mode == SketchMode.SELECT && editor.state.boxSelection == null) findNote(event.x, event.y) else null)
    }

    private fun findRoomLabel(x: Float, y: Float): String? {
        val density = Density(resources.displayMetrics.density, resources.configuration.fontScale)
        val viewport = Viewport(scale.toDouble(), Vec2(offsetX.toDouble(), offsetY.toDouble()))
        return com.example.boschlaser.ui.sketchRoomLabelHit(editor.roomQuantities(), editor.renderDocument, viewport,
            Vec2(x.toDouble(), y.toDouble()), wallTextMeasurer, sceneDrawingStyle(density), density,
            selectedId = editor.state.selectedRoomId)
    }

    private fun findNote(x: Float, y: Float): String? {
        val density = Density(resources.displayMetrics.density, resources.configuration.fontScale)
        val viewport = Viewport(scale.toDouble(), Vec2(offsetX.toDouble(), offsetY.toDouble()))
        return com.example.boschlaser.ui.sketchNoteHit(editor.renderDocument, viewport, Vec2(x.toDouble(), y.toDouble()),
            wallTextMeasurer, sceneDrawingStyle(density), density,
            selectedId = (editor.state.selection as? Selection.Note)?.id)
    }

    private fun hitsDimensionPreviewLabel(x: Float, y: Float): Boolean {
        if (mode != SketchMode.DIMENSION) return false
        val dimension = (editor.state.preview as? SketchPreview.Dimension)?.dimension ?: return false
        val density = Density(resources.displayMetrics.density, resources.configuration.fontScale)
        val style = sceneDrawingStyle(density)
        val geometry = com.example.boschlaser.ui.sketchDimensionLabelGeometry(editor.document, dimension,
            Viewport(scale.toDouble(), Vec2(offsetX.toDouble(), offsetY.toDouble())), wallTextMeasurer,
            style.label, density, editable = true) {
            formatSketchMillimeters(it)
        } ?: return false
        return geometry.hit(Vec2(x.toDouble(), y.toDouble())).expanded != null
    }

    private fun dimensionLabelPick(x: Float, y: Float, includeTemporary: Boolean): com.example.boschlaser.ui.DimensionLabelPick? {
        if (mode != SketchMode.SELECT) return null
        val density = Density(resources.displayMetrics.density, resources.configuration.fontScale)
        val style = sceneDrawingStyle(density)
        val viewport = Viewport(scale.toDouble(), Vec2(offsetX.toDouble(), offsetY.toDouble()))
        val candidates = com.example.boschlaser.ui.dimensionLabelCandidates(editor.document, editor.state.selection,
            editor.state.tool, editor.state.wallEditSession != null, viewport, wallTextMeasurer, style.label, density,
            { formatSketchMillimeters(it) }, annotationsVisible, automaticDimensionsVisible && includeTemporary)
        return com.example.boschlaser.ui.pickDimensionLabel(candidates, Vec2(x.toDouble(), y.toDouble()))
    }

    private fun previewWallEdit(command: SketchCommand, recordUndo: Boolean): Boolean {
        openingConflictOnLastWallEdit = false
        if (command.apply(editor.renderDocument) == null) {
            openingConflictOnLastWallEdit = true
            return false
        }
        if (recordUndo) beginEdit()
        editor.preview(command)
        return true
    }

    private fun findColumnRotationHandle(x: Float, y: Float): SketchColumn? {
        if (mode != SketchMode.SELECT) return null
        val column = columns.firstOrNull { it.id == selectedColumnId }
            ?.takeIf { it.type == SketchColumnType.RECTANGLE }
            ?: return null
        val handle = columnRotationHandleScreen(column, scale, offsetX, offsetY)
        val hitRadius = (COLUMN_ROTATION_HANDLE_RADIUS_DP + 10f) * resources.displayMetrics.density
        return column.takeIf { hypot(x - handle.x, y - handle.y) <= hitRadius }
    }

    private fun columnRotationHandleScreen(
        column: SketchColumn,
        drawingScale: Float,
        ox: Float,
        oy: Float,
    ): SketchPoint {
        val entity = editor.renderDocument.columns[column.id]?.takeIf { columns.firstOrNull { it.id == column.id } == column }
            ?: column.toCoreColumn()
        val layout = columnDrawingLayout(entity, Viewport(drawingScale.toDouble(), Vec2(ox.toDouble(), oy.toDouble())),
            (COLUMN_ROTATION_HANDLE_OFFSET_DP * resources.displayMetrics.density).toDouble())
        return (layout.rotationHandle ?: layout.center).toSketchPoint()
    }

    private fun gridDisplayStepForScale(drawingScale: Float): Float =
        gridStepForScale(gridDisplayStepMm.toDouble(), drawingScale).toFloat()

    internal fun selectEntity(selection: Selection?) {
        editor.select(selection)
        notifySelection()
        requestRender()
    }

    private fun selectWall(id: String) = selectEntity(Selection.Wall(id))
    private fun selectColumn(id: String) = selectEntity(Selection.Column(id))
    private fun selectOpening(id: String) = selectEntity(Selection.Opening(id))
    private fun clearSelection(notify: Boolean = true) {
        editor.select(null)
        if (notify) notifySelection()
        requestRender()
    }

    private fun notifySelection() {
        onGuidanceChanged?.invoke()
        onSelectionChanged?.invoke(when {
            editor.state.selection is Selection.Decoration -> SketchSelection.Decoration(editor.state.selection!!.id)
            editor.state.selection is Selection.Stair -> SketchSelection.Stair(editor.state.selection!!.id)
            editor.state.selection is Selection.Board -> SketchSelection.Board(editor.state.selection!!.id)
            editor.state.selection is Selection.Floor -> SketchSelection.Floor(editor.state.selection!!.id)
            editor.state.selection is Selection.Dimension -> SketchSelection.Dimension(editor.state.selection!!.id)
            editor.state.selection is Selection.Note -> SketchSelection.Note(editor.state.selection!!.id)
            editor.state.selection is Selection.Line -> SketchSelection.Line(editor.state.selection!!.id)
            selectedWallId != null -> selectedWall()?.let(SketchSelection::Wall)
            selectedColumnId != null -> columns.firstOrNull { it.id == selectedColumnId }?.let(SketchSelection::Column)
            selectedOpeningId != null -> openings.firstOrNull { it.id == selectedOpeningId }?.let(SketchSelection::Opening)
            else -> null
        })
    }

    private fun beginEdit() = editor.beginEdit()

    private fun changed() {
        val committed = editor.commitEdit()
        requestRender()
        if (committed) onStateChanged?.invoke()
    }

}
