package com.example.boschlaser

import com.example.boschlaser.shared.geometry.RoomEdit
import com.example.boschlaser.ui.BoardToolType
import com.example.boschlaser.ui.toBoardShape
import com.example.boschlaser.ui.toBoardToolType
import com.example.boschlaser.ui.RoomPropertiesDialog
import com.example.boschlaser.ui.RoomPropertiesPanel
import com.example.boschlaser.ui.RoomPropertyLabels
import com.example.boschlaser.shared.editor.WallEditOperation
import com.example.boschlaser.shared.editor.WallEditSession
import com.example.boschlaser.shared.editor.WallEditUpdate
import com.example.boschlaser.shared.command.WallEditStatus

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.os.Bundle
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.example.boschlaser.ui.CreationPropertyTools
import com.example.boschlaser.ui.DrawingWallTools
import androidx.compose.material3.AlertDialog
import com.example.boschlaser.ui.WallControlLinePicker
import com.example.boschlaser.ui.DrawingSettingsDialog
import com.example.boschlaser.ui.DrawingSettingsLabels
import com.example.boschlaser.shared.model.WallAlignment
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.TextButton
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.dimensionResource
import com.example.boschlaser.ui.SketchScreen
import com.example.boschlaser.ui.SketchScreenStyle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalDensity
import com.example.boschlaser.ui.SketchPropertySheet
import com.example.boschlaser.ui.SketchPropertySheetStyle
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.boschlaser.ui.NumberProperty
import com.example.boschlaser.ui.NotePropertiesPanel
import com.example.boschlaser.ui.NotePropertyLabels
import com.example.boschlaser.ui.NoteTextDialog
import com.example.boschlaser.ui.LinePropertiesPanel
import com.example.boschlaser.ui.LinePropertyLabels
import com.example.boschlaser.ui.CeilingShapeTools
import com.example.boschlaser.ui.ColumnSizeProperty
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.colorResource
import com.example.boschlaser.ui.SketchToolbar
import com.example.boschlaser.ui.SketchToolItem
import com.example.boschlaser.ui.SketchToolButtons
import com.example.boschlaser.ui.SketchEditTools
import com.example.boschlaser.ui.SketchBottomControls
import com.example.boschlaser.ui.EditorActions
import com.example.boschlaser.ui.SelectionActions
import com.example.boschlaser.ui.SelectionActionTarget
import com.example.boschlaser.shared.editor.ToolType
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt

class SketchActivity : AppCompatActivity() {
    private var angularDimension by mutableStateOf(false)
    companion object {
        const val EXTRA_PROJECT_ID = "sketch_project_id"
        const val EXTRA_MEASUREMENTS_MM = "sketch_measurements_mm"
        private const val PREFS_NAME = "sketch_settings"
        private const val PREF_GRID_DISPLAY_STEP_MM = "grid_display_step_mm"
        private const val PREF_MAGNIFIER_ZOOM = "magnifier_zoom"
        private const val PREF_ANNOTATIONS = "show_annotations"
        private const val PREF_AUTOMATIC_DIMENSIONS = "show_automatic_dimensions"
        private const val PREF_CEILING_SHADOW = "show_ceiling_shadow"
    }

    private lateinit var sketchView: SketchView
    private var propertyPanelPresent by mutableStateOf(false)
    private var selectedBoardVertex by mutableStateOf<Int?>(null)
    private var selectedLineVertex by mutableStateOf<Int?>(null)
    private var propertyPanelResetKey by mutableIntStateOf(0)
    private var propertyPanelIdentity: String? = null
    private var propertyRefreshTick by mutableIntStateOf(0)
    private var animatePropertyDismiss by mutableStateOf(false)
    private var propertySelection by mutableStateOf<SketchSelection?>(null)
    private var propertyPanelVisible by mutableStateOf(false)
    private var boxSelectionActive by mutableStateOf(false)
    private var selectionActionTarget by mutableStateOf(SelectionActionTarget.NONE)
    private var gridSnapEnabled by mutableStateOf(true)
    private var projectId: String? = null
    private var settingsVisible by mutableStateOf(false)
    private var roomEdit by mutableStateOf<com.example.boschlaser.shared.geometry.RoomEdit?>(null)
    private var noteDraft by mutableStateOf<com.example.boschlaser.shared.tool.NoteDraft?>(null)
    private var ceilingShadowVisible by mutableStateOf(true)
    private var selectedRoom by mutableStateOf<RoomEdit?>(null)
    private var editingFaceDimension by mutableStateOf<com.example.boschlaser.shared.model.WallDimension?>(null)
    private var settingsGrid = ""
    private var settingsMagnifier = ""
    private var settingsAutomaticDimensions = true
    private var detachMultiWayEndpoints by mutableStateOf(true)
    private var currentMode by mutableStateOf(SketchMode.SELECT)
    private var creationProperty by mutableStateOf<Int?>(null)
    private var creationSettingsRevision by mutableIntStateOf(0)
    private var drawingColumnFill by mutableStateOf(com.example.boschlaser.shared.model.ColumnFill.BLACK)
    private var continuousWallDrawing by mutableStateOf(true)
    private var drawingFill by mutableStateOf(com.example.boschlaser.shared.model.WallFill.BLANK)
    private var drawingThickness by mutableStateOf(240f)
    private var drawingThicknessVisible by mutableStateOf(false)
    private var drawingControlLine by mutableStateOf(SketchWallControlLine.CENTER)
    private var wallEditSession by mutableStateOf<WallEditSession?>(null)
    private val joinWallsActive get() = wallEditSession?.operation == WallEditOperation.TRIM
    private val extendWallActive get() = wallEditSession?.operation == WallEditOperation.EXTEND
    private val perpendicularWallActive get() = wallEditSession?.operation == WallEditOperation.PERPENDICULAR
    private var systemBottomInset by mutableIntStateOf(0)
    private var systemTopInset by mutableIntStateOf(0)
    private enum class GuidanceNoticeKind { SAVE_FAILURE, TOOL_FAILURE, WALL_EDIT_FAILURE }
    private data class GuidanceNotice(val kind: GuidanceNoticeKind, val message: String)
    private var guidanceNotice by mutableStateOf<GuidanceNotice?>(null)
    private var guidanceRevision by mutableIntStateOf(0)
    private var helpVisible by mutableStateOf(false)

    private val measurementScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val projectServices by lazy { ProjectServices.get(this) }
    private var projectLoaded = false
    private var previousOpeningDocument: com.example.boschlaser.shared.model.SketchDocument? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        projectId = savedInstanceState?.getString(EXTRA_PROJECT_ID) ?: intent.getStringExtra(EXTRA_PROJECT_ID)
        detachMultiWayEndpoints = savedInstanceState?.getBoolean("detach_multi_way_endpoints", true) ?: true
        buildInterface()
        sketchView.setDetachMultiWayEndpoints(detachMultiWayEndpoints)
        measurementScope.launch {
            projectServices.migrationNotices.collect { pending ->
                if (pending) { toast(getString(R.string.project_migration_notice)); projectServices.acknowledgeMigrationNotice() }
            }
        }
        val id = projectId
        if (id == null) {
            toast(getString(R.string.sketch_project_missing))
            finish()
        } else {
            sketchView.isEnabled = false
            measurementScope.launch {
                try {
                    val project = projectServices.loadSketch(id).await()
                    if (project == null) { toast(getString(R.string.project_open_failed)); finish() }
                    else {
                        projectId = project.manifest.projectId
                        sketchView.restoreDocument(project.sketch, adoptWallThickness = true)
                        previousOpeningDocument = project.sketch
                        projectLoaded = true
                        sketchView.isEnabled = true
                    }
                } catch (failure: CancellationException) { throw failure }
                catch (_: Exception) { projectServices.acknowledgeError(); toast(getString(R.string.project_open_failed)); finish() }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        projectId?.let { outState.putString(EXTRA_PROJECT_ID, it) }
        outState.putBoolean("detach_multi_way_endpoints", detachMultiWayEndpoints)
        super.onSaveInstanceState(outState)
    }

    override fun onStop() {
        sketchView.cancelGesture()
        saveProject()
        super.onStop()
    }

    override fun onDestroy() {
        measurementScope.cancel()
        super.onDestroy()
    }

    private fun buildInterface() {
        sketchView = SketchView(this).apply {
            val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            planLighting = com.example.boschlaser.shared.geometry.PlanLighting(prefs.getBoolean("planShadow", false),
                prefs.getFloat("lightDirection", 225f).toDouble(), prefs.getFloat("lightAltitude", 45f).toDouble(), prefs.getFloat("cutHeight", 1200f).toDouble())
            onSelectionChanged = {
                selectedRoom = selectedRoom()
                val box = editorState().boxSelection
                boxSelectionActive = box != null
                selectedBoardVertex = editorState().selectedBoardVertex
                selectedLineVertex = editorState().selectedLineVertex
                drawingControlLine = wallControlLine()
                drawingThickness = drawingWallThickness()
                ceilingShadowVisible = sketchView.ceilingShadowVisible
                if (wallEditSession == null) showSelection(it)
            }
            onStateChanged = {
                selectedRoom = selectedRoom()
                val document = snapshotDocument()
                val previous = previousOpeningDocument
                previousOpeningDocument = document
                if (projectLoaded && previous != null &&
                    com.example.boschlaser.shared.geometry.hasEditedOpeningOverlap(previous, document)) {
                    this@SketchActivity.toast(getString(R.string.sketch_openings_overlap_warning))
                }
                ceilingShadowVisible = sketchView.ceilingShadowVisible
                if (!this@SketchActivity.saveProject()) {
                    val message = getString(R.string.sketch_auto_save_failed)
                    this@SketchActivity.toast(message)
                    guidanceNotice = GuidanceNotice(GuidanceNoticeKind.SAVE_FAILURE, message)
                } else if (guidanceNotice?.kind == GuidanceNoticeKind.SAVE_FAILURE) {
                    guidanceNotice = null
                }
            }
            onToolFailure = { message ->
                guidanceNotice = message?.let { GuidanceNotice(GuidanceNoticeKind.TOOL_FAILURE, it) }
            }
            onGuidanceChanged = { guidanceRevision++ }
            onWallEditSessionChanged = { wallEditSession = it }
            onWallEditUpdated = { handleWallEditUpdate(it) }
            onDimensionPlaced = { this@SketchActivity.setMode(SketchMode.SELECT) }
            onRoomRequested = { target ->
                val label = target.label
                if (label == null) roomEdit = target else {
                    this@SketchActivity.setMode(SketchMode.SELECT)
                    selectRoom(label.id)
                }
            }
            onFaceDimensionRequested = { editingFaceDimension = it }
            onNoteRequested = { noteDraft = it }
        }
        @Composable fun Settings() {
            if (settingsVisible) {
                MaterialTheme(colorScheme = lightColorScheme(primary = colorResource(R.color.sketch_tool_active))) {
                    DrawingSettingsDialog(settingsGrid, settingsMagnifier, settingsAutomaticDimensions,
                        DrawingSettingsLabels(getString(R.string.sketch_settings_title), getString(R.string.sketch_settings_grid),
                            getString(R.string.sketch_settings_grid_hint),
                            getString(R.string.sketch_settings_magnifier, SketchView.MIN_MAGNIFIER_ZOOM.toInt(), SketchView.MAX_MAGNIFIER_ZOOM.toInt()),
                            getString(R.string.sketch_settings_magnifier_hint), getString(R.string.sketch_property_apply),
                            getString(R.string.sketch_settings_cancel), getString(R.string.sketch_settings_automatic_dimensions),
                            getString(R.string.sketch_settings_grid_invalid, 10, 2000),
                            getString(R.string.sketch_settings_magnifier_invalid, 1, 8),
                            getString(R.string.plan_shadow), getString(R.string.light_direction), getString(R.string.light_altitude), getString(R.string.cut_height), getString(R.string.element_height_invalid),
                            getString(R.string.sketch_settings_drawing_scale), getString(R.string.sketch_settings_annotation_heights),
                            getString(R.string.sketch_settings_dimension_text_height), getString(R.string.sketch_settings_note_text_height),
                            getString(R.string.sketch_settings_room_name_height), getString(R.string.sketch_settings_room_area_height),
                            getString(R.string.sketch_settings_paper_height_invalid), getString(R.string.sketch_settings_show_annotations),
                            getString(R.string.sketch_settings_ceiling_shadow)),
                        initialShowAnnotations = sketchView.annotationsVisible,
                        initialCeilingShadow = ceilingShadowVisible,
                        onCeilingShadow = { enabled ->
                            ceilingShadowVisible = enabled
                            sketchView.ceilingShadowVisible = enabled
                            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putBoolean(PREF_CEILING_SHADOW, enabled).apply()
                        },
                        onApply = ::applyDrawingSettings, onDismiss = { settingsVisible = false },
                        initialLighting = sketchView.planLighting, onLighting = { lighting ->
                            sketchView.planLighting = lighting
                            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putBoolean("planShadow", lighting.enabled)
                                .putFloat("lightDirection", lighting.azimuth.toFloat()).putFloat("lightAltitude", lighting.altitude.toFloat()).putFloat("cutHeight", lighting.cutHeight.toFloat()).apply()
                        },
                        initialDrawingScale = sketchView.drawingScale(), initialAnnotationStyle = sketchView.annotationStyle(),
                        onAnnotationSettings = { scale, style -> sketchView.updateDrawingSettings(scale, style) })
                }
            }
        }

        @Composable fun Toolbar() {
            MaterialTheme(colorScheme = lightColorScheme(primary = colorResource(R.color.sketch_tool_active))) {
                SketchToolbar(ToolType.valueOf(currentMode.name), listOf(
                    SketchToolItem(ToolType.SELECT, getString(R.string.sketch_tool_select)),
                    SketchToolItem(ToolType.PAN, getString(R.string.sketch_tool_pan)),
                    SketchToolItem(ToolType.WALL, getString(R.string.sketch_tool_wall)),
                    SketchToolItem(ToolType.RECT_COLUMN, getString(R.string.sketch_tool_column)),
                    SketchToolItem(ToolType.DOOR, getString(R.string.sketch_tool_door)),
                    SketchToolItem(ToolType.WINDOW, getString(R.string.sketch_tool_window)),
                    SketchToolItem(ToolType.BOARD, getString(R.string.sketch_tool_board)),
                    SketchToolItem(ToolType.STAIR, getString(R.string.sketch_tool_stair)),
                    SketchToolItem(ToolType.DIMENSION, getString(R.string.sketch_tool_dimension)),
                    SketchToolItem(ToolType.NOTE, getString(R.string.sketch_tool_note)),
                    SketchToolItem(ToolType.LINE, getString(R.string.sketch_tool_line)),
                    SketchToolItem(ToolType.ROOM, getString(R.string.room_tool))),
                    getString(R.string.sketch_back), getString(R.string.sketch_settings),
                    onBack = { finish() }, onSettings = ::showDrawingSettings,
                    onTool = { setMode(SketchMode.valueOf(it.name)) },
                    backIcon = { Icon(painterResource(R.drawable.ic_back), contentDescription = null) },
                    settingsIcon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
                    shareLabel = getString(R.string.sketch_share), pngLabel = getString(R.string.sketch_export_png),
                    cadLabel = getString(R.string.sketch_export_dxf), onSharePng = { shareSketch(false) }, onShareCad = { shareSketch(true) },
                    shareIcon = { Icon(painterResource(R.drawable.ic_share), contentDescription = null) },
                    infoLabel = getString(R.string.sketch_help), onInfo = { helpVisible = true },
                    infoIcon = { Icon(painterResource(R.drawable.ic_info), contentDescription = null) },
                    toolIcon = { tool -> Icon(painterResource(when (tool) {
                        ToolType.DECORATION -> R.drawable.ic_decoration
                        ToolType.STAIR -> R.drawable.ic_stair
                        ToolType.ROOM -> R.drawable.ic_room
                        ToolType.BOARD -> R.drawable.ic_board
                        ToolType.PAN -> R.drawable.ic_pan
                        ToolType.SELECT -> R.drawable.ic_select
                        ToolType.WALL -> R.drawable.ic_wall
                        ToolType.RECT_COLUMN, ToolType.CIRCLE_COLUMN -> R.drawable.ic_column
                        ToolType.DOOR -> R.drawable.ic_door
                        ToolType.WINDOW -> R.drawable.ic_window
                        ToolType.MEASURE -> R.drawable.ic_measure
                        ToolType.SPLIT -> R.drawable.ic_split
                        ToolType.DIMENSION -> R.drawable.ic_dimension
                        ToolType.NOTE -> R.drawable.ic_note
                        ToolType.LINE -> R.drawable.ic_ceiling
                    }), contentDescription = null) })
            }
        }

        @Composable fun EditToolbar() {
            MaterialTheme(colorScheme = lightColorScheme(primary = colorResource(R.color.sketch_tool_active))) {
                if (currentMode == SketchMode.ROOM || (currentMode == SketchMode.SELECT && selectedRoom != null)) {
                    Unit
                } else if (currentMode == SketchMode.DIMENSION) {
                    androidx.compose.foundation.layout.Row {
                        val colors = androidx.compose.material3.IconButtonDefaults.iconToggleButtonColors(
                            checkedContainerColor = MaterialTheme.colorScheme.primary,
                            checkedContentColor = MaterialTheme.colorScheme.onPrimary)
                        androidx.compose.material3.IconToggleButton(checked = !angularDimension,
                            onCheckedChange = { angularDimension = false; sketchView.setAngularDimension(false) },
                            colors = colors) {
                            Icon(painterResource(R.drawable.ic_dimension),
                                contentDescription = getString(R.string.sketch_linear_dimension))
                        }
                        androidx.compose.material3.IconToggleButton(checked = angularDimension,
                            onCheckedChange = { angularDimension = true; sketchView.setAngularDimension(true) },
                            colors = colors) {
                            Icon(painterResource(R.drawable.ic_angle),
                                contentDescription = getString(R.string.sketch_angle_properties))
                        }
                    }
                } else if (currentMode == SketchMode.WALL) {
                    DrawingWallTools(when (drawingControlLine) {
                        SketchWallControlLine.CENTER -> WallAlignment.CENTER
                        SketchWallControlLine.INNER -> WallAlignment.LEFT
                        SketchWallControlLine.OUTER -> WallAlignment.RIGHT
                    }, getString(R.string.wall_control_line_label), listOf(
                        getString(R.string.wall_control_line_center), getString(R.string.wall_control_line_inner),
                        getString(R.string.wall_control_line_outer)),
                        getString(R.string.sketch_drawing_wall_thickness, formatSketchMillimeters(drawingThickness.toDouble())),
                        onAlignment = { alignment ->
                            sketchView.setDrawingWallControlLine(when (alignment) {
                                WallAlignment.CENTER -> SketchWallControlLine.CENTER
                                WallAlignment.LEFT -> SketchWallControlLine.INNER
                                WallAlignment.RIGHT -> SketchWallControlLine.OUTER
                            })
                            drawingControlLine = sketchView.wallControlLine()
                        }, onThickness = { drawingThicknessVisible = true },
                        fill = drawingFill, fillLabels = listOf(getString(R.string.wall_fill_blank),
                            getString(R.string.wall_fill_hatch), getString(R.string.wall_fill_black)),
                        onFill = { drawingFill = it; sketchView.drawingWallFill = it },
                        continuous = continuousWallDrawing, singleLabel = getString(R.string.wall_drawing_single),
                        continuousLabel = getString(R.string.wall_drawing_continuous),
                        onContinuous = { continuousWallDrawing = it; sketchView.setContinuousWallDrawing(it) })
                    if (drawingThicknessVisible) {
                        AlertDialog(onDismissRequest = { drawingThicknessVisible = false },
                            confirmButton = {}, text = {
                                NumberInput(formatSketchMillimeters(drawingThickness.toDouble()),
                                    getString(R.string.sketch_wall_thickness), getString(R.string.sketch_wall_thickness_apply),
                                    errorLabel = getString(R.string.sketch_wall_thickness_invalid), wallThicknessPresets = true) { text ->
                                    val applied = text.toDoubleOrNull()?.let { sketchView.setDrawingWallThickness(it) } == true
                                    if (applied) {
                                        drawingThickness = sketchView.drawingWallThickness()
                                        drawingThicknessVisible = false
                                    }
                                    applied
                                }
                            })
                    }
                } else if (currentMode == SketchMode.LINE) {
                    CeilingControls()
                } else if (currentMode == SketchMode.STAIR) {
                    StairControls()
                } else if (currentMode == SketchMode.BOARD) {
                    BoardControls()
                } else if (currentMode in listOf(SketchMode.RECT_COLUMN, SketchMode.CIRCLE_COLUMN, SketchMode.DOOR, SketchMode.WINDOW)) {
                    CreationTools()
                } else if (currentMode in listOf(SketchMode.SELECT, SketchMode.SPLIT, SketchMode.MEASURE)) {
                    SketchEditTools(joinWallsActive, extendWallActive,
                        getString(if (joinWallsActive) R.string.sketch_join_cancel else R.string.sketch_join),
                        getString(if (extendWallActive) R.string.sketch_extend_cancel else R.string.sketch_extend),
                        onJoin = { if (joinWallsActive) stopWallJoinMode() else startWallJoinMode() },
                        onExtend = { if (extendWallActive) stopWallExtendMode() else startWallExtendMode() },
                        joinIcon = { Icon(painterResource(R.drawable.ic_join_walls), contentDescription = null) },
                        extendIcon = { Icon(painterResource(R.drawable.ic_extend_wall), contentDescription = null) },
                        perpendicularActive = perpendicularWallActive,
                        perpendicularLabel = getString(if (perpendicularWallActive)
                            R.string.sketch_perpendicular_cancel else R.string.sketch_perpendicular),
                        onPerpendicular = {
                            if (perpendicularWallActive) stopWallPerpendicularMode() else startWallPerpendicularMode()
                        },
                        perpendicularIcon = { Icon(painterResource(R.drawable.ic_perpendicular_wall), contentDescription = null) },
                        leadingTools = {
                            if (currentMode == SketchMode.SELECT) {
                                com.example.boschlaser.ui.BoxSelectionButton(boxSelectionActive,
                                    getString(R.string.sketch_box_select)) { enabled ->
                                    guidanceNotice = null
                                    sketchView.setBoxSelectionEnabled(enabled)
                                }
                            }
                        },
                        additionalTools = {
                            SketchToolButtons(ToolType.valueOf(currentMode.name), listOf(
                                SketchToolItem(ToolType.SPLIT, getString(R.string.sketch_tool_split)),
                                SketchToolItem(ToolType.MEASURE, getString(R.string.sketch_tool_measure))),
                                onTool = { setMode(SketchMode.valueOf(it.name)) },
                                toolIcon = { tool -> Icon(painterResource(
                                    if (tool == ToolType.MEASURE) R.drawable.ic_measure else R.drawable.ic_split),
                                    contentDescription = null) })
                        })
                }
            }
        }

        @Composable fun GridSnap() {
            MaterialTheme {
                SketchBottomControls(gridSnapEnabled, getString(R.string.sketch_grid_snap),
                    !detachMultiWayEndpoints,
                    getString(R.string.sketch_endpoint_move_together),
                    onGridChange = { enabled ->
                        gridSnapEnabled = enabled
                        sketchView.setGridSnapEnabled(enabled)
                    }, onNodeChange = { moveTogether ->
                        detachMultiWayEndpoints = !moveTogether
                        sketchView.setDetachMultiWayEndpoints(detachMultiWayEndpoints)
                    })
            }
        }

        @Composable fun PlacementActions() {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = colorResource(R.color.sketch_tool_active),
                secondary = colorResource(R.color.editor_action_neutral),
                error = colorResource(R.color.editor_action_delete),
                onPrimary = colorResource(R.color.white),
                onSecondary = colorResource(R.color.white),
                onError = colorResource(R.color.white),
            )) {
                val controls = deletionControls()
                propertyRefreshTick
                EditorActions(
                    showDelete = controls.showWholeDelete,
                    showConfirm = currentMode != SketchMode.SELECT,
                    undoLabel = getString(R.string.sketch_action_undo),
                    deleteLabel = getString(when (controls.wholeDeleteKind) {
                        com.example.boschlaser.ui.WholeDeleteKind.BOARD -> R.string.sketch_delete_whole_board
                        com.example.boschlaser.ui.WholeDeleteKind.CEILING -> R.string.sketch_delete_whole_ceiling
                        else -> R.string.sketch_action_delete
                    }),
                    confirmLabel = getString(R.string.sketch_action_confirm),
                    onUndo = {
                        guidanceNotice = null
                        if (!sketchView.undoPlacement()) toast(getString(R.string.sketch_undo_empty))
                    },
                    onDelete = {
                        guidanceNotice = null
                        if (!sketchView.deleteSelected()) toast(getString(R.string.sketch_selection_required))
                    },
                    onConfirm = {
                        if (currentMode == SketchMode.LINE) {
                            if (sketchView.finishLinePlacement()) setMode(SketchMode.SELECT)
                        } else if (currentMode != SketchMode.BOARD || sketchView.finishBoardPlacement()) setMode(SketchMode.SELECT)
                    },
                    undoIcon = { Icon(painterResource(R.drawable.ic_undo), null) },
                    deleteIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                    confirmIcon = { Icon(painterResource(R.drawable.ic_confirm), null) },
                    deleteInObjectMenu = controls.wholeInObjectMenu,
                    objectMenuLabel = getString(R.string.sketch_object_menu),
                    objectMenuIdentity = com.example.boschlaser.ui.sketchActionMenuIdentity(projectId, sketchView.editorState()),
                    moreIcon = { Icon(painterResource(R.drawable.ic_more_vert), null) },
                    onDeleteForTarget = { target -> deleteWholeFromMenu(target) },
                )
            }
        }

        @Composable fun SelectionTools() {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = colorResource(R.color.sketch_tool_active),
                onPrimary = colorResource(R.color.white),
            )) {
                propertyRefreshTick
                val controls = deletionControls()
                val selectionState = sketchView.editorState().selection
                Column(verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = androidx.compose.ui.Alignment.End) {
                com.example.boschlaser.ui.BoardVertexAction(
                    visible = controls.showVertexDelete,
                    enabled = controls.vertexDeleteEnabled,
                    label = getString(R.string.board_delete_vertex),
                    disabledReason = when (controls.vertexDeleteBlock) {
                        com.example.boschlaser.ui.VertexDeleteBlock.MINIMUM_VERTICES -> getString(R.string.board_delete_vertex_minimum)
                        com.example.boschlaser.ui.VertexDeleteBlock.INVALID_OUTLINE -> getString(R.string.board_delete_vertex_invalid)
                        else -> ""
                    },
                    onDelete = {
                        if (selectionState is com.example.boschlaser.shared.editor.Selection.Board) sketchView.deleteSelectedBoardVertex()
                        else sketchView.deleteSelectedLineVertex()
                    },
                    icon = { Icon(painterResource(R.drawable.ic_delete_point), null) })
                SelectionActions(
                    target = selectionActionTarget,
                    straightenLabel = getString(if (selectionActionTarget == SelectionActionTarget.STAIR)
                        R.string.sketch_action_straighten_stair else R.string.sketch_action_straighten),
                    hingeLabel = getString(R.string.door_flip_left_right),
                    sideLabel = getString(R.string.door_flip_up_down),
                    onStraighten = {
                        if (selectionActionTarget == SelectionActionTarget.STAIR) sketchView.straightenSelectedStair()
                        else if (!sketchView.straightenSelectedWall()) toast(getString(R.string.sketch_wall_required))
                    },
                    onFlipHinge = {
                        sketchView.selectedOpening()?.takeIf { it.type == SketchOpeningType.DOOR }
                            ?.let { sketchView.updateSelectedOpening(it.width, flipHinge = true) }
                    },
                    onFlipSide = {
                        sketchView.selectedOpening()?.takeIf { it.type == SketchOpeningType.DOOR }
                            ?.let { sketchView.updateSelectedOpening(it.width, flip = true) }
                    },
                    straightenIcon = { Icon(painterResource(R.drawable.ic_straighten), null) },
                    hingeIcon = { Icon(painterResource(R.drawable.ic_flip_horizontal), null) },
                    sideIcon = { Icon(painterResource(R.drawable.ic_flip_vertical), null) },
                    showProperties = currentMode == SketchMode.SELECT && selectedRoom == null &&
                        propertySelection != null && propertySelection !is SketchSelection.Dimension &&
                        !propertyPanelVisible && !propertyPanelPresent,
                    propertiesLabel = getString(R.string.sketch_properties_action),
                    onShowProperties = { animatePropertyDismiss = false; propertyPanelVisible = true },
                    propertiesIcon = { Icon(painterResource(R.drawable.ic_settings), null) },
                )
                }
            }
        }

        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).let { preferences ->
            preferences.getFloat(PREF_GRID_DISPLAY_STEP_MM, SketchView.DEFAULT_GRID_DISPLAY_STEP_MM)
                .let { sketchView.setGridDisplayStepMm(it) }
            preferences.getFloat(PREF_MAGNIFIER_ZOOM, SketchView.DEFAULT_MAGNIFIER_ZOOM)
                .let { sketchView.setMagnifierZoom(it) }
            sketchView.annotationsVisible = preferences.getBoolean(PREF_ANNOTATIONS, true)
            sketchView.setShowAutomaticDimensions(preferences.getBoolean(PREF_AUTOMATIC_DIMENSIONS, true))
            ceilingShadowVisible = preferences.getBoolean(PREF_CEILING_SHADOW, true)
            sketchView.ceilingShadowVisible = ceilingShadowVisible
        }
        val root = FrameLayout(this)
        root.addView(ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val density = resources.displayMetrics.density
                val showEditToolbar = com.example.boschlaser.ui.sketchEditToolbarVisible(
                    ToolType.valueOf(currentMode.name), currentMode == SketchMode.SELECT && selectedRoom != null,
                    hasDimensionControls = true)
                SketchScreen(selectedRoom != null || propertyPanelVisible || propertyPanelPresent, (systemTopInset / density).dp, (systemBottomInset / density).dp,
                    screenStyle(), showEditToolbar = showEditToolbar,
                    canvas = { bounds ->
                        AndroidView(factory = { sketchView }, modifier = Modifier.fillMaxSize(),
                            update = { it.scaleBarBounds = bounds })
                    },
                    toolbar = { Toolbar() }, editToolbar = { EditToolbar() },
                    actions = { PlacementActions() }, selectionActions = { SelectionTools() },
                    gridSnap = { GridSnap() },
                    guidance = {
                        guidanceRevision
                        val guidanceText = guidanceNotice?.message ?: guidanceTextFor(
                            com.example.boschlaser.ui.sketchGuidance(sketchView.editorState(), sketchView.boardFloor))
                        if (guidanceText != null) Text(guidanceText)
                    },
                    properties = {
                        val room = selectedRoom
                        if (room == null) Properties() else {
                            MaterialTheme(colorScheme = lightColorScheme(primary = colorResource(R.color.sketch_tool_active))) {
                                RoomPropertiesPanel(room, roomPropertyLabels(),
                                    { name, unit -> sketchView.saveRoom(room, name, unit) })
                            }
                        }
                    },
                    dialogs = { Settings(); FaceDistanceDialog(); RoomDialogs(); NoteCreateDialog(); HelpDialog() })
            }
        }, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            systemTopInset = bars.top
            systemBottomInset = maxOf(bars.bottom, ime.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
        setMode(SketchMode.SELECT)
    }

    @Composable
    private fun screenStyle() = SketchScreenStyle(
        colorResource(R.color.sketch_toolbar_background), dimensionResource(R.dimen.sketch_toolbar_elevation),
        dimensionResource(R.dimen.sketch_edit_toolbar_height),
        dimensionResource(R.dimen.sketch_actions_end),
        dimensionResource(R.dimen.sketch_selection_actions_end),
        dimensionResource(R.dimen.sketch_bottom_margin), dimensionResource(R.dimen.sketch_properties_horizontal_margin),
        dimensionResource(R.dimen.sketch_properties_gap),
    )

    private fun setMode(mode: SketchMode) {
        if (joinWallsActive) stopWallJoinMode()
        if (extendWallActive) stopWallExtendMode()
        if (perpendicularWallActive) stopWallPerpendicularMode()
        creationProperty = null
        drawingThicknessVisible = false
        if (mode != SketchMode.NOTE) noteDraft = null
        currentMode = mode
        guidanceNotice = null
        sketchView.setMode(mode)
        drawingControlLine = sketchView.wallControlLine()
        drawingThickness = sketchView.drawingWallThickness()
        ceilingShadowVisible = sketchView.ceilingShadowVisible
        when (mode) {
            SketchMode.SELECT -> Unit
            else -> hideProperties()
        }
    }

    private fun startWallJoinMode() {
        setMode(SketchMode.SELECT)
        sketchView.startWallEdit(WallEditOperation.TRIM)
        showSelection(null)
    }

    private fun stopWallJoinMode() { guidanceNotice = null; sketchView.stopWallEdit() }

    private fun startWallExtendMode() {
        setMode(SketchMode.SELECT)
        sketchView.startWallEdit(WallEditOperation.EXTEND)
        showSelection(null)
    }

    private fun stopWallExtendMode() { guidanceNotice = null; sketchView.stopWallEdit() }

    private fun startWallPerpendicularMode() {
        setMode(SketchMode.SELECT)
        sketchView.startWallEdit(WallEditOperation.PERPENDICULAR)
        showSelection(null)
    }

    private fun stopWallPerpendicularMode() { guidanceNotice = null; sketchView.stopWallEdit() }

    private fun guidanceTextFor(guidance: com.example.boschlaser.ui.SketchGuidance): String? =
        when (guidance.kind) {
            com.example.boschlaser.ui.SketchGuidanceKind.NONE -> null
            com.example.boschlaser.ui.SketchGuidanceKind.BOX_DEPENDENT ->
                getString(R.string.sketch_box_dependent, guidance.selectedCount, guidance.dependentCount)
            com.example.boschlaser.ui.SketchGuidanceKind.BOX_SELECTED ->
                getString(R.string.sketch_box_selected, guidance.selectedCount)
            com.example.boschlaser.ui.SketchGuidanceKind.BOX_HINT -> getString(R.string.sketch_box_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.WALL_EDIT_TRIM_PICK_FIRST -> getString(R.string.sketch_trim_pick_first)
            com.example.boschlaser.ui.SketchGuidanceKind.WALL_EDIT_TRIM_PICK_SECOND -> getString(R.string.sketch_trim_pick_second)
            com.example.boschlaser.ui.SketchGuidanceKind.WALL_EDIT_TRIM_PREVIEW,
            com.example.boschlaser.ui.SketchGuidanceKind.WALL_EDIT_EXTEND_PREVIEW ->
                getString(R.string.sketch_wall_edit_preview_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.WALL_EDIT_EXTEND_PICK_FIRST -> getString(R.string.sketch_extend_pick_first)
            com.example.boschlaser.ui.SketchGuidanceKind.WALL_EDIT_EXTEND_PICK_BOUNDARY -> getString(R.string.sketch_extend_pick_boundary)
            com.example.boschlaser.ui.SketchGuidanceKind.WALL_EDIT_PERPENDICULAR_PICK_REFERENCE ->
                getString(R.string.sketch_perpendicular_pick_reference)
            com.example.boschlaser.ui.SketchGuidanceKind.WALL_EDIT_PERPENDICULAR_PICK_MOVABLE ->
                getString(R.string.sketch_perpendicular_pick_movable)
            com.example.boschlaser.ui.SketchGuidanceKind.WALL_EDIT_PERPENDICULAR_PREVIEW ->
                getString(R.string.sketch_perpendicular_preview_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.DIMENSION_LINEAR_PICK_FIRST -> getString(R.string.sketch_dimension_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.DIMENSION_LINEAR_PICK_SECOND -> getString(R.string.sketch_dimension_pick_second)
            com.example.boschlaser.ui.SketchGuidanceKind.DIMENSION_LINEAR_PLACE -> getString(R.string.sketch_dimension_place)
            com.example.boschlaser.ui.SketchGuidanceKind.DIMENSION_ANGLE_PICK_FIRST -> getString(R.string.sketch_angle_creation_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.DIMENSION_ANGLE_PICK_SECOND -> getString(R.string.sketch_angle_pick_second)
            com.example.boschlaser.ui.SketchGuidanceKind.DIMENSION_ANGLE_PLACE -> getString(R.string.sketch_angle_place)
            com.example.boschlaser.ui.SketchGuidanceKind.WALL_CHAIN -> getString(R.string.sketch_wall_chain_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.MEASURE_START -> getString(R.string.sketch_measure_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.MEASURE_END -> getString(R.string.sketch_measure_end_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.MEASURE_NEXT -> getString(R.string.sketch_measure_next_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.SPLIT -> getString(R.string.sketch_split_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.DOOR -> getString(R.string.sketch_place_door_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.WINDOW -> getString(R.string.sketch_place_window_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.COLUMN -> getString(R.string.sketch_place_column_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.BOARD -> getString(R.string.board_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.FLOOR -> getString(R.string.floor_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.STAIR -> getString(R.string.stair_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.ROOM -> getString(R.string.room_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.NOTE -> getString(R.string.sketch_note_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.LINE -> getString(R.string.sketch_line_hint)
        }

    private fun handleWallEditUpdate(update: WallEditUpdate) {
        if (update.status == null) return
        val message = when (update.status) {
            null -> return
            WallEditStatus.SUCCESS -> when (update.operation) {
                WallEditOperation.TRIM -> R.string.sketch_trim_success
                WallEditOperation.EXTEND -> R.string.sketch_extend_success
                WallEditOperation.PERPENDICULAR -> R.string.sketch_perpendicular_success
            }
            WallEditStatus.SAME_WALL -> R.string.sketch_edit_different_walls
            WallEditStatus.WALL_NOT_FOUND -> if (update.operation == WallEditOperation.EXTEND)
                R.string.sketch_edit_wall_changed else return
            WallEditStatus.PARALLEL -> when (update.operation) {
                WallEditOperation.TRIM -> R.string.sketch_trim_parallel
                WallEditOperation.EXTEND -> R.string.sketch_extend_parallel
                WallEditOperation.PERPENDICULAR -> R.string.sketch_perpendicular_parallel
            }
            WallEditStatus.ALREADY_REACHES -> R.string.sketch_extend_already_reaches
            WallEditStatus.TARGET_MISSED -> R.string.sketch_extend_target_missed
            WallEditStatus.OPENING_CONFLICT, WallEditStatus.INVALID_LENGTH -> when (update.operation) {
                WallEditOperation.TRIM -> R.string.sketch_trim_opening_conflict
                WallEditOperation.EXTEND -> R.string.sketch_extend_opening_conflict
                WallEditOperation.PERPENDICULAR -> R.string.sketch_perpendicular_conflict
            }
        }
        val text = getString(message)
        toast(text)
        guidanceNotice = if (update.status == WallEditStatus.SUCCESS) null else
            GuidanceNotice(GuidanceNoticeKind.WALL_EDIT_FAILURE, text)
    }

    private fun deleteWholeFromMenu(target: Any?) {
        val opened = target as? String ?: return
        val state = sketchView.editorState()
        val currentIdentity = com.example.boschlaser.ui.sketchActionMenuIdentity(projectId, state)
        val liveControls = com.example.boschlaser.ui.sketchDeleteControls(sketchView.renderDocument(),
            state.selection, state.selectedBoardVertex, state.selectedLineVertex,
            state.boxSelection != null, state.boxSelection?.selected?.size ?: 0, state.selectedRoomId, state.tool)
        if (!com.example.boschlaser.ui.sketchMenuWholeDeleteAllowed(opened, currentIdentity, liveControls)) return
        guidanceNotice = null
        if (!sketchView.deleteSelected()) toast(getString(R.string.sketch_selection_required))
    }

    private fun deletionControls(): com.example.boschlaser.ui.SketchDeleteControls {
        val state = sketchView.editorState()
        return com.example.boschlaser.ui.sketchDeleteControls(sketchView.renderDocument(), state.selection,
            selectedBoardVertex, selectedLineVertex, state.boxSelection != null,
            state.boxSelection?.selected?.size ?: 0, state.selectedRoomId, ToolType.valueOf(currentMode.name))
    }

    private fun SketchSelection?.toCoreSelection(): com.example.boschlaser.shared.editor.Selection? = when (this) {
        null -> null
        is SketchSelection.Decoration -> com.example.boschlaser.shared.editor.Selection.Decoration(id)
        is SketchSelection.Stair -> com.example.boschlaser.shared.editor.Selection.Stair(id)
        is SketchSelection.Board -> com.example.boschlaser.shared.editor.Selection.Board(id)
        is SketchSelection.Floor -> com.example.boschlaser.shared.editor.Selection.Floor(id)
        is SketchSelection.Wall -> com.example.boschlaser.shared.editor.Selection.Wall(wall.id)
        is SketchSelection.Column -> com.example.boschlaser.shared.editor.Selection.Column(column.id)
        is SketchSelection.Opening -> com.example.boschlaser.shared.editor.Selection.Opening(opening.id)
        is SketchSelection.Dimension -> com.example.boschlaser.shared.editor.Selection.Dimension(id)
        is SketchSelection.Note -> com.example.boschlaser.shared.editor.Selection.Note(id)
        is SketchSelection.Line -> com.example.boschlaser.shared.editor.Selection.Line(id)
    }

    private fun propertyIdentityFor(selection: SketchSelection?): String? =
        com.example.boschlaser.ui.sketchPropertyIdentity(projectId, selection.toCoreSelection(),
            selectedRoom?.label?.id)

    private fun showSelection(selection: SketchSelection?) {
        propertyRefreshTick++
        val identity = propertyIdentityFor(selection)
        val identityChanged = identity != propertyPanelIdentity
        propertySelection = selection
        selectionActionTarget = when {
            currentMode != SketchMode.SELECT -> SelectionActionTarget.NONE
            selection is SketchSelection.Wall -> SelectionActionTarget.WALL
            selection is SketchSelection.Stair -> SelectionActionTarget.STAIR
            selection is SketchSelection.Opening && selection.opening.type == SketchOpeningType.DOOR -> SelectionActionTarget.DOOR
            else -> SelectionActionTarget.NONE
        }
        if (identityChanged) {
            propertyPanelIdentity = identity
            propertyPanelResetKey++
            animatePropertyDismiss = false
            if (selection is SketchSelection.Dimension || currentMode != SketchMode.SELECT) {
                hideProperties()
            } else if (selection == null || selectedRoom != null) {
                hideProperties()
            } else propertyPanelVisible = true
        } else {
            if (selection is SketchSelection.Dimension || currentMode != SketchMode.SELECT) hideProperties()
            else if (selection == null) hideProperties()
        }
    }

    @Composable
    private fun DecorationControls(id: String) {
        var revision by remember { mutableStateOf(0) }
        val item = sketchView.renderDocument().decorations[id] ?: return
        key(revision) {
            com.example.boschlaser.ui.DecorationTools(item, { key -> getString(when (key) {
                "decoration_rotate" -> R.string.decoration_rotate
                "decoration_mirror_x" -> R.string.decoration_mirror_x
                "decoration_mirror_y" -> R.string.decoration_mirror_y
                "decoration_size" -> R.string.decoration_size
                "decoration_width" -> R.string.decoration_width
                "decoration_depth" -> R.string.decoration_depth
                "decoration_angle" -> R.string.decoration_angle
                "decoration_invalid" -> R.string.decoration_invalid
                "decoration_apply" -> R.string.decoration_apply
                "decoration_cancel" -> R.string.decoration_cancel
                else -> error(key)
            }) }) { updated ->
                sketchView.setDecoration(updated)
                revision++
            }
        }
    }
    @Composable
    private fun StairControls(id: String? = null) {
        var revision by remember { mutableStateOf(0) }
        val stair = id?.let { sketchView.renderDocument().stairs[it] } ?: sketchView.placementStair
        key(revision) {
            com.example.boschlaser.ui.StairTools(stair, { key -> getString(when (key) {
                "stair_straight" -> R.string.stair_straight
                "stair_return" -> R.string.stair_return
                "stair_up" -> R.string.stair_up
                "stair_down" -> R.string.stair_down
                "stair_mirror" -> R.string.stair_mirror
                "stair_dimensions" -> R.string.stair_dimensions
                "stair_width" -> R.string.stair_width
                "stair_length" -> R.string.stair_length
                "stair_rise" -> R.string.stair_rise
                "stair_steps" -> R.string.stair_steps
                "stair_landing" -> R.string.stair_landing
                "stair_gap" -> R.string.stair_gap
                "stair_rotation" -> R.string.stair_rotation
                "stair_invalid" -> R.string.stair_invalid
                "stair_apply" -> R.string.stair_apply
                "stair_cancel" -> R.string.stair_cancel
                "stair_hint" -> R.string.stair_hint
                else -> error(key)
            }) }) { updated ->
                if (id == null) sketchView.placementStair = updated else sketchView.setStair(updated)
                revision++
            }
        }
    }
    @Composable
    private fun BoardControls(id: String? = null) {
        var revision by remember { mutableStateOf(0) }
        val board = id?.let { sketchView.renderDocument().boards[it] }
        val floorType = id == null && sketchView.boardFloor
        val type = if (floorType) BoardToolType.FLOOR else (board?.shape ?: sketchView.boardShape).toBoardToolType()
        val fill = when {
            id != null -> board?.fill ?: sketchView.boardFill
            floorType -> sketchView.floorFill
            else -> sketchView.boardFill
        }
        val typeLabels = if (id != null) listOf(getString(R.string.board_rectangle), getString(R.string.board_polygon), getString(R.string.board_circle))
            else listOf(getString(R.string.board_rectangle), getString(R.string.board_polygon), getString(R.string.board_circle), getString(R.string.sketch_tool_floor))
        key(revision) {
            com.example.boschlaser.ui.BoardTools(type, fill, typeLabels,
                listOf(getString(R.string.board_white), getString(R.string.board_grid), getString(R.string.board_wood)),
                { selected ->
                    if (id != null) {
                        selected.toBoardShape()?.let { sketchView.setBoardShape(id, it) }
                    } else if (selected == BoardToolType.FLOOR) {
                        sketchView.boardFloor = true
                    } else {
                        sketchView.boardFloor = false
                        selected.toBoardShape()?.let { sketchView.boardShape = it }
                    }
                    revision++
                },
                { selected ->
                    when {
                        id != null -> sketchView.setBoardFill(id, selected)
                        floorType -> sketchView.floorFill = selected
                        else -> sketchView.boardFill = selected
                    }
                    revision++
                })
        }
        if (board?.shape == com.example.boschlaser.shared.model.BoardShape.POLYGON) {
            androidx.compose.material3.Text(getString(R.string.board_vertex_hint))
        }
    }
    @Composable
    private fun CeilingControls() {
        var revision by remember { mutableStateOf(0) }
        key(revision) {
            CeilingShapeTools(sketchView.ceilingShape,
                listOf(getString(R.string.board_rectangle), getString(R.string.board_polygon), getString(R.string.board_circle))) { shape ->
                sketchView.ceilingShape = shape
                revision++
            }
        }
    }
    @Composable
    private fun FloorControls(id: String? = null) {
        var revision by remember { mutableStateOf(0) }
        val fill = id?.let { sketchView.renderDocument().floors[it]?.fill } ?: sketchView.floorFill
        key(revision) {
            com.example.boschlaser.ui.BoardTools(null, fill, emptyList(),
                listOf(getString(R.string.board_white), getString(R.string.board_grid), getString(R.string.board_wood)), {},
                { selected ->
                    if (id == null) sketchView.floorFill = selected else sketchView.setFloorFill(id, selected)
                    revision++
                })
        }
    }
    private fun hideProperties() {
        animatePropertyDismiss = false
        propertyPanelVisible = false
    }

    @Composable
    private fun Properties() {
        propertyRefreshTick
        val selection = propertySelection
        val title = when (selection) {
            is SketchSelection.Decoration -> getString(R.string.sketch_tool_decoration)
            is SketchSelection.Stair -> getString(R.string.sketch_tool_stair)
            is SketchSelection.Board -> getString(R.string.sketch_tool_board)
            is SketchSelection.Floor -> getString(R.string.sketch_tool_floor)
            is SketchSelection.Dimension -> getString(R.string.sketch_dimension_properties)
            is SketchSelection.Note -> getString(R.string.sketch_note_properties)
            is SketchSelection.Line -> getString(R.string.sketch_line_properties)
            is SketchSelection.Wall -> getString(R.string.sketch_wall_properties)
            is SketchSelection.Column -> getString(if (selection.column.type == SketchColumnType.CIRCLE)
                R.string.sketch_circle_properties else R.string.sketch_rectangle_properties)
            is SketchSelection.Opening -> getString(if (selection.opening.type == SketchOpeningType.DOOR)
                R.string.sketch_door_properties else R.string.sketch_window_properties)
            null -> ""
        }
        SketchPropertySheet(propertyPanelVisible, propertyPanelResetKey, animatePropertyDismiss, title,
            propertySheetStyle(), ViewConfiguration.get(this).scaledTouchSlop.toFloat(),
            onDismiss = { animatePropertyDismiss = true; propertyPanelVisible = false },
            onPresenceChanged = { propertyPanelPresent = it },
            headerAccessory = {
                (selection as? SketchSelection.Wall)?.let { WallReferenceLine(it.wall.id) }
                (selection as? SketchSelection.Opening)?.takeIf { it.opening.type == SketchOpeningType.DOOR }?.let {
                    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        OpeningProperties(it.opening.id)
                    }
                }
            }) {
            key(propertyPanelResetKey) {
                when (selection) {
                    is SketchSelection.Decoration -> DecorationControls(selection.id)
                    is SketchSelection.Stair -> StairControls(selection.id)
                    is SketchSelection.Board -> BoardControls(selection.id)
                    is SketchSelection.Floor -> FloorControls(selection.id)
                    is SketchSelection.Dimension -> Unit
                    is SketchSelection.Note -> NoteProperties(selection.id)
                    is SketchSelection.Line -> LineProperties(selection.id)
                    is SketchSelection.Wall -> WallProperties(selection.wall.id)
                    is SketchSelection.Column -> ColumnProperties(selection.column.id)
                    is SketchSelection.Opening -> if (selection.opening.type != SketchOpeningType.DOOR) {
                        OpeningProperties(selection.opening.id)
                    }
                    null -> Unit
                }
            }
        }
    }

    @Composable
    private fun propertySheetStyle() = SketchPropertySheetStyle(
        colorResource(R.color.sketch_properties_background), colorResource(R.color.sketch_properties_title),
        with(LocalDensity.current) { resources.getDimension(R.dimen.sketch_properties_title_size).toSp() },
        dimensionResource(R.dimen.sketch_properties_horizontal_padding), dimensionResource(R.dimen.sketch_properties_top_padding),
        dimensionResource(R.dimen.sketch_properties_bottom_padding), dimensionResource(R.dimen.sketch_properties_elevation),
        dimensionResource(R.dimen.sketch_properties_dismiss_minimum),
    )

    private fun roomPropertyLabels() = RoomPropertyLabels(
        getString(R.string.room_properties), getString(R.string.room_name), getString(R.string.room_unit),
        getString(R.string.room_invalid), getString(R.string.room_unresolved), getString(R.string.sketch_property_apply),
        getString(R.string.sketch_action_delete),
    )

    @Composable
    private fun RoomDialogs() {
        roomEdit?.let { target ->
            RoomPropertiesDialog(target, roomPropertyLabels(), getString(R.string.sketch_settings_cancel),
                { name, unit -> sketchView.saveRoom(target, name, unit) }, sketchView::deleteRoom, { roomEdit = null })
        }
    }

    private fun notePropertyLabels() = NotePropertyLabels(
        getString(R.string.sketch_note_properties), getString(R.string.sketch_note_text),
        getString(R.string.sketch_property_apply), getString(R.string.sketch_note_invalid),
        getString(R.string.sketch_note_add_leader), getString(R.string.sketch_note_remove_leader),
        getString(R.string.sketch_note_height), getString(R.string.sketch_note_height_hint),
        getString(R.string.sketch_note_height_invalid),
    )

    @Composable
    private fun LineProperties(id: String) {
        var revision by remember { mutableStateOf(0) }
        val line = sketchView.renderDocument().lines[id] ?: return
        key(revision) {
            androidx.compose.foundation.layout.Column {
                LinePropertiesPanel(line,
                    LinePropertyLabels(getString(R.string.element_height), getString(R.string.element_height_invalid),
                        getString(R.string.sketch_property_apply), getString(R.string.sketch_settings_cancel)),
                    formatHeight = { value -> getString(R.string.measurement_distance, formatSketchMillimeters(value)) },
                    onUpdateHeight = { heightMm ->
                        sketchView.updateLineHeight(id, heightMm.toString()).also { if (it) revision++ }
                    },
                    shapeLabels = listOf(getString(R.string.board_rectangle), getString(R.string.board_polygon), getString(R.string.board_circle)),
                    onUpdateShape = { shape -> sketchView.setLineShape(id, shape).also { if (it) revision++ } })
                if (line.shape == com.example.boschlaser.shared.model.LineShape.POLYGON && line.closed) {
                    Text(getString(R.string.board_vertex_hint))
                }
            }
        }
    }

    @Composable
    private fun NoteProperties(id: String) {
        var revision by remember { mutableStateOf(0) }
        val note = sketchView.renderDocument().notes[id] ?: return
        key(revision) {
            NotePropertiesPanel(note, notePropertyLabels(),
                onSave = { text -> sketchView.updateNote(id, text).also { if (it) revision++ } },
                onSetLeader = { leader -> sketchView.setNoteLeader(id, leader); revision++ },
                showTitle = false,
                onSaveHeight = { height -> sketchView.updateNoteHeight(id, height).also { if (it) revision++ } })
        }
    }

    @Composable
    private fun HelpDialog() {
        if (!helpVisible) return
        MaterialTheme(colorScheme = lightColorScheme(primary = colorResource(R.color.sketch_tool_active))) {
            AlertDialog(onDismissRequest = { helpVisible = false }, confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { helpVisible = false }) { Text(getString(R.string.sketch_settings_cancel)) }
                }, title = { Text(getString(R.string.sketch_help)) }, text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(getString(R.string.sketch_selection_gestures_hint))
                        Text(getString(R.string.sketch_pan_hint))
                    }
                })
        }
    }

    @Composable
    private fun NoteCreateDialog() {
        val draft = noteDraft ?: return
        MaterialTheme(colorScheme = lightColorScheme(primary = colorResource(R.color.sketch_tool_active))) {
            NoteTextDialog(getString(R.string.sketch_tool_note), notePropertyLabels(), getString(R.string.sketch_settings_cancel),
                onConfirm = { text ->
                    val ok = sketchView.addNote(draft, text)
                    if (ok) {
                        noteDraft = null
                        setMode(SketchMode.SELECT)
                    }
                    ok
                },
                onDismiss = { noteDraft = null })
        }
    }

    @Composable
    private fun FaceDistanceDialog() {
        val dimension = editingFaceDimension ?: return
        var invalidAngle by remember(dimension) { mutableStateOf(false) }
        val records by MeasurementServices.get(this).service.records.collectAsStateWithLifecycle()
        val value = com.example.boschlaser.shared.geometry.WallDimensionGeometry.layout(sketchView.snapshotDocument(), dimension)?.valueMm
            ?: return
        MaterialTheme(colorScheme = lightColorScheme(primary = colorResource(R.color.sketch_tool_active))) {
            com.example.boschlaser.ui.WallFaceDistanceDialog(if (dimension.angular) value.toString() else formatSketchMillimeters(value),
                getString(if (dimension.angular) R.string.sketch_angle_properties else R.string.sketch_dimension_properties), getString(if (dimension.angular) R.string.sketch_angle_hint else if (dimension.first is com.example.boschlaser.shared.model.WallFaceReference &&
                    dimension.second is com.example.boschlaser.shared.model.WallFaceReference && dimension.first.entityId == dimension.second.entityId)
                    R.string.sketch_wall_length_dimension_hint else R.string.sketch_wall_face_drive_hint),
                getString(if (dimension.angular) R.string.sketch_angle_value else R.string.sketch_dimension_value), getString(R.string.sketch_dimension_apply),
                getString(R.string.sketch_settings_cancel), getString(if (dimension.angular) {
                    if (invalidAngle) R.string.sketch_angle_invalid else R.string.sketch_angle_drive_failed
                } else R.string.sketch_dimension_drive_failed),
                onApply = { text ->
                    val requested = text.toDoubleOrNull()
                    invalidAngle = dimension.angular && (requested == null || !requested.isFinite() || requested <= 0.0 || requested >= 180.0)
                    val applied = !invalidAngle && requested != null && sketchView.applyWallFaceDistance(dimension, requested)
                    if (applied) editingFaceDimension = null
                    applied
                }, onDismiss = { editingFaceDimension = null },
                recentMeasurements = if (dimension.angular) emptyList() else records.asReversed().take(3).map { formatSketchMillimeters(it.measurement.valueMm) },
                recentMeasurementsLabel = getString(R.string.sketch_recent_measurements))
        }
    }

    @Composable
    private fun WallReferenceLine(wallId: String) {
        val wall = sketchView.renderDocument().walls[wallId] ?: return
        val alignment = wall.alignment
        if (currentMode != SketchMode.WALL) MaterialTheme(colorScheme = lightColorScheme(primary = colorResource(R.color.sketch_tool_active))) {
            WallControlLinePicker(alignment, getString(R.string.wall_control_line_label), listOf(
                getString(R.string.wall_control_line_center), getString(R.string.wall_control_line_inner),
                getString(R.string.wall_control_line_outer)), showLabel = false) { selected ->
                val controlLine = when (selected) {
                    WallAlignment.CENTER -> SketchWallControlLine.CENTER
                    WallAlignment.LEFT -> SketchWallControlLine.INNER
                    WallAlignment.RIGHT -> SketchWallControlLine.OUTER
                }
                sketchView.updateSelectedWallControlLine(controlLine)
            }
        }
    }

    @Composable
    private fun ElevationProperty(id: String, height: Double, sill: Double? = null) {
        var visible by remember(id) { mutableStateOf(false) }
        androidx.compose.material3.TextButton(onClick = { visible = true }) {
            Text("${getString(R.string.element_height)} ${formatSketchMillimeters(height)}")
        }
        if (visible) AlertDialog(onDismissRequest = { visible = false }, confirmButton = {}, text = {
            NumberInput(formatSketchMillimeters(height), getString(R.string.element_height),
                getString(R.string.sketch_property_apply), errorLabel = getString(R.string.element_height_invalid)) { text ->
                val applied = text.toDoubleOrNull()?.let { sketchView.updateElevation(id, it, sill) } == true
                if (applied) visible = false
                applied
            }
        })
    }

    @Composable
    private fun WallProperties(wallId: String) {
        val wall = sketchView.renderDocument().walls[wallId] ?: return
        ElevationProperty(wall.id, wall.height)
        var thicknessVisible by remember(wallId) { mutableStateOf(false) }
        val thicknessLabel = getString(R.string.sketch_drawing_wall_thickness, formatSketchMillimeters(wall.thickness))
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            androidx.compose.material3.TextButton(onClick = { thicknessVisible = true }) {
                Text(thicknessLabel)
            }
            com.example.boschlaser.ui.WallFillPicker(wall.fill, listOf(getString(R.string.wall_fill_blank),
                getString(R.string.wall_fill_hatch), getString(R.string.wall_fill_black))) {
                sketchView.updateSelectedWallFill(it)
            }
        }
        if (thicknessVisible) {
            AlertDialog(onDismissRequest = { thicknessVisible = false }, confirmButton = {},
                dismissButton = { androidx.compose.material3.TextButton(onClick = { thicknessVisible = false }) {
                    Text(getString(R.string.sketch_settings_cancel))
                } }, text = {
                NumberInput(formatSketchMillimeters(wall.thickness), getString(R.string.sketch_wall_thickness),
                    getString(R.string.sketch_wall_thickness_apply), errorLabel = getString(R.string.sketch_wall_thickness_invalid),
                    wallThicknessPresets = true) { text ->
                    val applied = text.toDoubleOrNull()?.let { sketchView.updateSelectedWallThickness(it) } == true
                    if (applied) thicknessVisible = false
                    applied
                }
            })
        }
    }

    @Composable
    private fun CreationTools() {
        // Reading this revision refreshes summaries after applying creation settings.
        val revision = creationSettingsRevision
        val column = currentMode == SketchMode.RECT_COLUMN || currentMode == SketchMode.CIRCLE_COLUMN
        val circular = currentMode == SketchMode.CIRCLE_COLUMN
        val door = currentMode == SketchMode.DOOR
        val type = if (door) SketchOpeningType.DOOR else SketchOpeningType.WINDOW
        val labels = if (column) listOfNotNull(
            getString(R.string.sketch_creation_column_size,
                formatSketchMillimeters(sketchView.placementColumnWidth),
                formatSketchMillimeters(sketchView.placementColumnDepth)),
            if (!circular) getString(R.string.sketch_creation_column_angle,
                sketchView.placementColumnRotation.toString().removeSuffix(".0")) else null)
        else listOfNotNull(getString(R.string.sketch_creation_opening_width,
            formatSketchMillimeters(sketchView.placementOpeningWidth(type).toDouble())),
            if (door) getString(when (sketchView.placementDoorStyle) {
                com.example.boschlaser.shared.model.DoorStyle.SINGLE -> R.string.sketch_door_single
                com.example.boschlaser.shared.model.DoorStyle.DOUBLE -> R.string.sketch_door_double
                com.example.boschlaser.shared.model.DoorStyle.SLIDING -> R.string.sketch_door_sliding
                com.example.boschlaser.shared.model.DoorStyle.OPENING -> R.string.sketch_door_opening
            }) else null)
        key(revision) {
            if (column) com.example.boschlaser.ui.ColumnPropertyTools(drawingColumnFill,
                listOf(getString(R.string.column_fill_white), getString(R.string.column_fill_black)), labels,
                onFill = { drawingColumnFill = it; sketchView.drawingColumnFill = it },
                onProperty = { creationProperty = it })
            else CreationPropertyTools(labels) { creationProperty = it }
        }
        val property = creationProperty ?: return
        fun applied() { creationSettingsRevision++; creationProperty = null }
        AlertDialog(onDismissRequest = { creationProperty = null }, confirmButton = {},
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { creationProperty = null }) {
                    Text(getString(R.string.sketch_settings_cancel))
                }
            }, text = {
            when {
                column && property == 0 -> {
                    var width by remember { mutableStateOf(TextFieldValue(formatSketchMillimeters(sketchView.placementColumnWidth))) }
                    var depth by remember { mutableStateOf(TextFieldValue(formatSketchMillimeters(sketchView.placementColumnDepth))) }
                    var error by remember { mutableStateOf<String?>(null) }
                    ColumnSizeProperty(width, if (circular) null else depth,
                        getString(R.string.sketch_column_width), getString(R.string.sketch_column_depth),
                        getString(R.string.sketch_property_apply),
                        onWidth = { width = it; error = null }, onDepth = { depth = it; error = null },
                        onApply = {
                            val w = width.text.toDoubleOrNull()
                            val d = if (circular) w else depth.text.toDoubleOrNull()
                            if (w != null && d != null && sketchView.updatePlacementColumnSize(w, d)) applied()
                            else error = getString(R.string.sketch_column_size_invalid)
                        }, error = error)
                }
                column -> NumberInput(sketchView.placementColumnRotation.toString().removeSuffix(".0"),
                    getString(R.string.column_rotation_angle), errorLabel = getString(R.string.column_rotation_invalid), columnAnglePresets = true) {
                    val success = it.toDoubleOrNull()?.let(sketchView::updatePlacementColumnRotation) == true
                    if (success) applied()
                    success
                }
                property == 0 -> NumberInput(formatSketchMillimeters(sketchView.placementOpeningWidth(type).toDouble()),
                    getString(R.string.sketch_opening_width), errorLabel = getString(R.string.sketch_opening_placement_width_invalid), openingWidthPresets = true) {
                    val success = it.toFloatOrNull()?.let { width -> sketchView.updatePlacementOpeningWidth(type, width) } == true
                    if (success) applied()
                    success
                }
                else -> DoorStylePicker(sketchView.placementDoorStyle) {
                    sketchView.updatePlacementDoorStyle(it)
                    applied()
                }
            }
        })
    }

    @Composable
    private fun ColumnProperties(columnId: String) {
        val column = sketchView.renderDocument().columns[columnId] ?: return
        val rectangle = column as? com.example.boschlaser.shared.model.RectColumn
        val columnWidth = rectangle?.width ?: (column as com.example.boschlaser.shared.model.CircularColumn).diameter
        val columnDepth = rectangle?.depth ?: columnWidth
        var property by remember(columnId) { mutableStateOf<Int?>(null) }
        val labels = listOfNotNull(getString(R.string.sketch_creation_column_size,
            formatSketchMillimeters(columnWidth), formatSketchMillimeters(columnDepth)),
            rectangle?.let { getString(R.string.sketch_creation_column_angle, formatSketchMillimeters(it.rotationDegrees)) })
        com.example.boschlaser.ui.ColumnPropertyTools(column.fill,
            listOf(getString(R.string.column_fill_white), getString(R.string.column_fill_black)), labels,
            onFill = { sketchView.updateSelectedColumnFill(it) }, onProperty = { property = it })
        val editing = property ?: return
        AlertDialog(onDismissRequest = { property = null }, confirmButton = {},
            dismissButton = { androidx.compose.material3.TextButton(onClick = { property = null }) {
                Text(getString(R.string.sketch_settings_cancel))
            } }, text = {
                if (editing == 0) {
                    var width by remember { mutableStateOf(TextFieldValue(formatSketchMillimeters(columnWidth))) }
                    var depth by remember { mutableStateOf(TextFieldValue(formatSketchMillimeters(columnDepth))) }
                    var sizeError by remember { mutableStateOf<String?>(null) }
                    ColumnSizeProperty(width, if (rectangle != null) depth else null,
                        getString(R.string.sketch_column_width), getString(R.string.sketch_column_depth),
                        getString(R.string.sketch_property_apply), onWidth = { width = it; sizeError = null }, onDepth = { depth = it; sizeError = null },
                        onApply = {
                            val w = width.text.toDoubleOrNull()
                            val d = if (rectangle != null) depth.text.toDoubleOrNull() else w
                            if (w != null && d != null && sketchView.updateSelectedColumnSize(w, d)) property = null
                            else sizeError = getString(R.string.sketch_column_size_invalid)
                        }, error = sizeError)
                } else if (rectangle != null) {
                    NumberInput(formatSketchMillimeters(rectangle.rotationDegrees),
                        getString(R.string.column_rotation_angle), getString(R.string.column_rotation_apply),
                        errorLabel = getString(R.string.column_rotation_invalid), columnAnglePresets = true) { text ->
                        val success = text.toDoubleOrNull()?.let(sketchView::updateSelectedColumnRotation) == true
                        if (success) property = null
                        success
                    }
                }
            })
    }

    @Composable
    private fun OpeningProperties(openingId: String) {
        val opening = sketchView.renderDocument().openings[openingId] ?: return
        ElevationProperty(opening.id, opening.height)
        if (opening.type == com.example.boschlaser.shared.model.OpeningType.DOOR) {
            var styleVisible by remember(openingId) { mutableStateOf(false) }
            val styleSummary = getString(when (opening.doorStyle) {
                com.example.boschlaser.shared.model.DoorStyle.SINGLE -> R.string.sketch_door_single
                com.example.boschlaser.shared.model.DoorStyle.DOUBLE -> R.string.sketch_door_double
                com.example.boschlaser.shared.model.DoorStyle.SLIDING -> R.string.sketch_door_sliding
                com.example.boschlaser.shared.model.DoorStyle.OPENING -> R.string.sketch_door_opening
            })
            androidx.compose.material3.TextButton(onClick = { styleVisible = true },
                modifier = androidx.compose.ui.Modifier.semantics { contentDescription = styleSummary }) {
                Text(styleSummary)
            }
            if (styleVisible) AlertDialog(onDismissRequest = { styleVisible = false }, confirmButton = {},
                dismissButton = { androidx.compose.material3.TextButton(onClick = { styleVisible = false }) {
                    Text(getString(R.string.sketch_settings_cancel))
                } }, text = {
                    DoorStylePicker(opening.doorStyle) {
                        if (sketchView.updateSelectedDoorStyle(it)) styleVisible = false
                    }
                })
        }
        var widthVisible by remember(openingId) { mutableStateOf(false) }
        val widthSummary = getString(R.string.sketch_creation_opening_width, formatSketchMillimeters(opening.width))
        androidx.compose.material3.TextButton(onClick = { widthVisible = true },
            modifier = androidx.compose.ui.Modifier.semantics { contentDescription = widthSummary }) {
            Text(widthSummary)
        }
        if (widthVisible) AlertDialog(onDismissRequest = { widthVisible = false }, confirmButton = {},
            dismissButton = { androidx.compose.material3.TextButton(onClick = { widthVisible = false }) {
                Text(getString(R.string.sketch_settings_cancel))
            } }, text = {
                NumberInput(formatSketchMillimeters(opening.width), getString(R.string.sketch_opening_width),
                    errorLabel = getString(R.string.sketch_opening_width_invalid), openingWidthPresets = true) { text ->
                    val success = text.toDoubleOrNull()?.let { sketchView.updateSelectedOpening(it) } == true
                    if (success) widthVisible = false
                    success
                }
            })
    }

    private fun shareSketch(cad: Boolean) {
        val document = sketchView.snapshotDocument()
        val bitmap = if (cad) null else sketchView.exportBitmap(transparent = true)
        Thread {
            val result = runCatching {
                val directory = java.io.File(cacheDir, "shared").apply { mkdirs() }
                val file = java.io.File.createTempFile("LaserSketch-", if (cad) ".dxf" else ".png", directory)
                if (cad) file.writeText(com.example.boschlaser.shared.export.sketchDxf(document, sketchView.planLighting.cutHeight))
                else file.outputStream().use { check(bitmap!!.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
                androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            }
            bitmap?.recycle()
            runOnUiThread {
                result.onSuccess { uri ->
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = if (cad) "image/vnd.dxf" else "image/png"
                        putExtra(android.content.Intent.EXTRA_STREAM, uri)
                        clipData = android.content.ClipData.newRawUri(getString(R.string.sketch_share), uri)
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = android.content.Intent.createChooser(send, getString(R.string.sketch_share)).apply {
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try { startActivity(chooser) } catch (_: android.content.ActivityNotFoundException) {
                        toast(getString(R.string.sketch_export_failed))
                    }
                }.onFailure {
                    toast(getString(R.string.sketch_export_failed))
                }
            }
        }.start()
    }

    @Composable
    private fun DoorStylePicker(selected: com.example.boschlaser.shared.model.DoorStyle,
        onSelect: (com.example.boschlaser.shared.model.DoorStyle) -> Unit) {
        com.example.boschlaser.ui.DoorStylePicker(selected, linkedMapOf(
            com.example.boschlaser.shared.model.DoorStyle.SINGLE to getString(R.string.sketch_door_single),
            com.example.boschlaser.shared.model.DoorStyle.DOUBLE to getString(R.string.sketch_door_double),
            com.example.boschlaser.shared.model.DoorStyle.SLIDING to getString(R.string.sketch_door_sliding),
            com.example.boschlaser.shared.model.DoorStyle.OPENING to getString(R.string.sketch_door_opening),
        ), onSelect)
    }

    @Composable
    private fun NumberInput(initialValue: String, label: String, applyLabel: String = getString(R.string.sketch_property_apply),
        errorLabel: String, accessory: @Composable () -> Unit = {}, wallThicknessPresets: Boolean = false, openingWidthPresets: Boolean = false, columnAnglePresets: Boolean = false, onApply: (String) -> Boolean) {
        var draft by remember { mutableStateOf(TextFieldValue(initialValue, TextRange(0, initialValue.length))) }
        var error by remember { mutableStateOf<String?>(null) }
        MaterialTheme(colorScheme = lightColorScheme(primary = colorResource(R.color.sketch_tool_active))) {
            androidx.compose.foundation.layout.Column {
                NumberProperty(draft, label, applyLabel, onValue = { draft = it; error = null },
                    onApply = { error = if (onApply(draft.text)) null else errorLabel }, accessory = accessory, error = error, openingWidthPresets = openingWidthPresets, columnAnglePresets = columnAnglePresets)
                if (wallThicknessPresets) com.example.boschlaser.ui.WallThicknessPresets(draft.text) { selected ->
                    draft = TextFieldValue(selected, TextRange(0, selected.length))
                    error = if (onApply(selected)) null else errorLabel
                }
            }
        }
    }

    private fun showDrawingSettings() {
        val lightingPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        sketchView.planLighting = com.example.boschlaser.shared.geometry.PlanLighting(lightingPrefs.getBoolean("planShadow", false),
            lightingPrefs.getFloat("lightDirection", 225f).toDouble(), lightingPrefs.getFloat("lightAltitude", 45f).toDouble(), lightingPrefs.getFloat("cutHeight", 1200f).toDouble())
        settingsGrid = sketchView.gridDisplayStepMm().toString()
        settingsMagnifier = sketchView.magnifierZoom().toString()
        settingsAutomaticDimensions = sketchView.showAutomaticDimensions()
        ceilingShadowVisible = sketchView.ceilingShadowVisible
        settingsVisible = true
    }

    private fun applyDrawingSettings(grid: String, magnifier: String, automaticDimensions: Boolean, showAnnotations: Boolean) {
        val gridValue = grid.toFloatOrNull()
        val magnifierValue = magnifier.toFloatOrNull()
        if (gridValue == null || gridValue !in SketchView.MIN_GRID_DISPLAY_STEP_MM..SketchView.MAX_GRID_DISPLAY_STEP_MM) {
            toast(getString(R.string.sketch_settings_grid_invalid, SketchView.MIN_GRID_DISPLAY_STEP_MM.toInt(),
                SketchView.MAX_GRID_DISPLAY_STEP_MM.toInt()))
        } else if (magnifierValue == null || magnifierValue !in SketchView.MIN_MAGNIFIER_ZOOM..SketchView.MAX_MAGNIFIER_ZOOM) {
            toast(getString(R.string.sketch_settings_magnifier_invalid, SketchView.MIN_MAGNIFIER_ZOOM.toInt(),
                SketchView.MAX_MAGNIFIER_ZOOM.toInt()))
        } else {
            settingsVisible = false
            sketchView.setGridDisplayStepMm(gridValue)
            sketchView.setMagnifierZoom(magnifierValue)
            sketchView.annotationsVisible = showAnnotations
            sketchView.setShowAutomaticDimensions(automaticDimensions)
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putFloat(PREF_GRID_DISPLAY_STEP_MM, gridValue)
                .putFloat(PREF_MAGNIFIER_ZOOM, magnifierValue)
                .putBoolean(PREF_ANNOTATIONS, showAnnotations)
                .putBoolean(PREF_AUTOMATIC_DIMENSIONS, automaticDimensions)
                .apply()
        }
    }

    private fun saveProject(): Boolean {
        if (!projectLoaded) return true
        val id = projectId ?: return false
        return runCatching {
            val pending = projectServices.saveSketch(id, sketchView.snapshotDocument())
            measurementScope.launch {
                try { pending.await() }
                catch (failure: CancellationException) { throw failure }
                catch (_: Exception) { projectServices.acknowledgeError(); toast(getString(R.string.sketch_auto_save_failed)) }
            }
            true
        }.getOrDefault(false)
    }


    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
