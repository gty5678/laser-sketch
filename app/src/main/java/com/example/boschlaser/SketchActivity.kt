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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.example.boschlaser.shared.editor.ToolType
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import com.example.boschlaser.ui.SketchTopCommandBar
import com.example.boschlaser.ui.SketchMainToolbar
import com.example.boschlaser.ui.SketchChromeLabels
import com.example.boschlaser.ui.SketchContextControls
import com.example.boschlaser.ui.SketchContextLabels
import com.example.boschlaser.ui.SketchContextState
import com.example.boschlaser.ui.SketchContextCallbacks
import com.example.boschlaser.ui.SketchUiCommand
import com.example.boschlaser.ui.SketchContextActionId
import com.example.boschlaser.ui.SketchContextKind
import com.example.boschlaser.ui.SketchContextRowModel
import com.example.boschlaser.ui.sketchTopModeModel
import com.example.boschlaser.ui.sketchMainToolbarModel
import com.example.boschlaser.ui.sketchToolsMenuModel
import com.example.boschlaser.ui.sketchSnapModel
import com.example.boschlaser.ui.sketchContextRowModel
import com.example.boschlaser.ui.sketchActionMenuIdentity
import com.example.boschlaser.ui.sketchDeleteControls
import androidx.compose.foundation.layout.fillMaxWidth
import com.example.boschlaser.shared.model.CircularColumn
import com.example.boschlaser.shared.model.RectColumn
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt

class SketchActivity : AppCompatActivity() {
    private var angularDimension by mutableStateOf(false)
    private var uiRevision by mutableIntStateOf(0)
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
    private var gridSnapEnabled by mutableStateOf(true)
    private var projectId: String? = null
    private val editorSession = System.nanoTime()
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
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { handleBack() }
        })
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
                uiRevision++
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
                uiRevision++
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
                uiRevision++
                guidanceNotice = message?.let { GuidanceNotice(GuidanceNoticeKind.TOOL_FAILURE, it) }
            }
            onGuidanceChanged = { guidanceRevision++; uiRevision++ }
            onWallEditSessionChanged = { wallEditSession = it }
            onWallEditUpdated = { handleWallEditUpdate(it) }
            onDimensionPlaced = { this@SketchActivity.setMode(SketchMode.SELECT); uiRevision++ }
            onRoomRequested = { target ->
                val label = target.label
                if (label == null) roomEdit = target else {
                    this@SketchActivity.setMode(SketchMode.SELECT)
                    selectRoom(label.id)
                }
            }
            onFaceDimensionRequested = { editingFaceDimension = it; hideProperties() }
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
                            getString(R.string.sketch_settings_ceiling_shadow),
                            groupDrawing = getString(R.string.sketch_settings_group_drawing),
                            groupAnnotation = getString(R.string.sketch_settings_group_annotation),
                            groupLighting = getString(R.string.sketch_settings_group_lighting),
                            summaryDrawing = getString(R.string.sketch_settings_summary_drawing),
                            summaryAnnotation = getString(R.string.sketch_settings_summary_annotation),
                            summaryLighting = getString(R.string.sketch_settings_summary_lighting),
                            onLabel = getString(R.string.sketch_settings_on),
                            offLabel = getString(R.string.sketch_settings_off)),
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

        @Composable fun CommandBar() {
            val labels = sketchChromeLabels()
            val state = sketchView.editorState()
            SketchTopCommandBar(
                mode = sketchTopModeModel(state, sketchView.boardFloor),
                labels = labels,
                canUndo = sketchView.canUndo(),
                canRedo = sketchView.canRedo(),
                snap = sketchSnapModel(gridSnapEnabled, detachMultiWayEndpoints),
                onBack = ::handleBack,
                onUndo = {
                    guidanceNotice = null
                    if (!sketchView.undoPlacement()) toast(getString(R.string.sketch_undo_empty))
                    uiRevision++
                },
                onRedo = {
                    guidanceNotice = null
                    if (!sketchView.redo()) toast(getString(R.string.sketch_redo_empty))
                    uiRevision++
                },
                onModeCommand = { command ->
                    guidanceNotice = null
                    when (command) {
                        SketchUiCommand.MODE_SELECT -> setMode(SketchMode.SELECT)
                        SketchUiCommand.MODE_PAN -> setMode(SketchMode.PAN)
                        SketchUiCommand.MODE_BOX_SELECT -> {
                            setMode(SketchMode.SELECT)
                            sketchView.setBoxSelectionEnabled(true)
                        }
                        SketchUiCommand.MODE_MEASURE -> setMode(SketchMode.MEASURE)
                        else -> Unit
                    }
                    uiRevision++
                },
                onGridSnapChange = { enabled ->
                    gridSnapEnabled = enabled
                    sketchView.setGridSnapEnabled(enabled)
                    uiRevision++
                },
                onMoveTogetherChange = { moveTogether ->
                    detachMultiWayEndpoints = !moveTogether
                    sketchView.setDetachMultiWayEndpoints(detachMultiWayEndpoints)
                    uiRevision++
                },
                onSettings = { showDrawingSettings(); uiRevision++ },
                onSharePng = { shareSketch(false) },
                onExportDxf = { shareSketch(true) },
                onHelp = { helpVisible = true },
            )
        }

        @Composable fun MainToolbar() {
            val state = sketchView.editorState()
            SketchMainToolbar(
                model = sketchMainToolbarModel(state, sketchView.boardFloor),
                labels = sketchChromeLabels(),
                tools = sketchToolsMenuModel(state, sketchView.boardFloor),
                onCommand = { command ->
                    guidanceNotice = null
                    when (command) {
                        SketchUiCommand.MAIN_SELECT -> setMode(SketchMode.SELECT)
                        SketchUiCommand.MAIN_WALL -> setMode(SketchMode.WALL)
                        SketchUiCommand.MAIN_DOOR -> setMode(SketchMode.DOOR)
                        SketchUiCommand.MAIN_WINDOW -> setMode(SketchMode.WINDOW)
                        SketchUiCommand.MAIN_DIMENSION -> setMode(SketchMode.DIMENSION)
                        SketchUiCommand.TOOL_RECT_COLUMN -> setMode(SketchMode.RECT_COLUMN)
                        SketchUiCommand.TOOL_CIRCLE_COLUMN -> setMode(SketchMode.CIRCLE_COLUMN)
                        SketchUiCommand.TOOL_BOARD -> {
                            sketchView.boardFloor = false
                            setMode(SketchMode.BOARD)
                        }
                        SketchUiCommand.TOOL_FLOOR -> {
                            sketchView.boardFloor = true
                            setMode(SketchMode.BOARD)
                        }
                        SketchUiCommand.TOOL_STAIR -> setMode(SketchMode.STAIR)
                        SketchUiCommand.TOOL_ROOM -> setMode(SketchMode.ROOM)
                        SketchUiCommand.TOOL_CEILING -> setMode(SketchMode.LINE)
                        SketchUiCommand.TOOL_NOTE -> setMode(SketchMode.NOTE)
                        SketchUiCommand.TOOL_ANGLE -> {
                            setMode(SketchMode.DIMENSION)
                            angularDimension = true
                            sketchView.setAngularDimension(true)
                        }
                        SketchUiCommand.MODE_TRIM -> startWallJoinMode()
                        SketchUiCommand.MODE_EXTEND -> startWallExtendMode()
                        SketchUiCommand.MODE_PERPENDICULAR -> startWallPerpendicularMode()
                        SketchUiCommand.MODE_SPLIT -> setMode(SketchMode.SPLIT)
                        else -> Unit
                    }
                    uiRevision++
                },
            )
        }

        @Composable fun ContextRow() {
            val coreState = sketchView.editorState()
            val model = sketchContextRowModel(coreState, sketchView.renderDocument(), sketchView.boardFloor,
                boardShape = sketchView.boardShape, ceilingShape = sketchView.ceilingShape,
                stair = sketchView.placementStair)
            val state = sketchContextState(model)
            val labels = sketchContextLabels(model)
            val callbacks = sketchContextCallbacks(model, state)
            SketchContextControls(
                state = state,
                labels = labels,
                callbacks = callbacks,
            )
        }

        @Composable fun DimensionEditorPanel(
            dimension: com.example.boschlaser.shared.model.WallDimension,
            summary: com.example.boschlaser.ui.DimensionEditSummary,
        ) {
            val services = MeasurementServices.get(this@SketchActivity)
            val records by services.service.records.collectAsStateWithLifecycle()
            val deviceStatus by services.acquisition.status.collectAsStateWithLifecycle()
            val overflowCount by services.acquisition.overflowCount.collectAsStateWithLifecycle()
            val input = remember(dimension) {
                com.example.boschlaser.ui.DimensionInputState(
                    if (summary.angular) summary.currentValueMm.toString() else formatSketchMillimeters(summary.currentValueMm),
                    summary.angular, summary.currentValueMm)
            }
            var waitState by remember(dimension) { mutableStateOf(com.example.boschlaser.ui.DimensionMeasurementWaitState()) }
            val liveDocument = sketchView.snapshotDocument()
            val selection = sketchView.editorState().selection
            val liveTarget = if (!summary.angular && deviceStatus.phase == com.example.boschlaser.shared.measurement.MeasurementConnectionPhase.READY) {
                com.example.boschlaser.ui.dimensionWaitTarget(projectId.orEmpty(), editorSession, liveDocument,
                    dimension, selection, deviceStatus.session)
            } else null
            val movingText = dimensionReferenceText(summary.moving)
            val labels = dimensionInputLabels(summary.angular)
            val recent = if (summary.angular) emptyList() else records.asReversed().take(3).map { record ->
                val text = formatAnnotationMillimeters(record.measurement.valueMm)
                com.example.boschlaser.ui.DimensionRecentValue(record.measurement.id,
                    getString(R.string.measurement_distance, text), text, record.measurement.valueMm)
            }
            val waitPanel = if (summary.angular) null else {
                val errorText = when (waitState.error) {
                    com.example.boschlaser.ui.DimensionWaitError.SAVE_FAILED -> labels.waitSaveFailedLabel
                    com.example.boschlaser.ui.DimensionWaitError.INVALID_VALUE -> labels.waitInvalidValueLabel
                    com.example.boschlaser.ui.DimensionWaitError.BUFFER_OVERFLOW -> labels.waitOverflowLabel
                    null -> null
                }
                com.example.boschlaser.ui.DimensionWaitPanel(
                    waiting = waitState.waiting,
                    enabled = waitState.waiting || (deviceStatus.phase == com.example.boschlaser.shared.measurement.MeasurementConnectionPhase.READY && liveTarget != null),
                    buttonLabel = if (waitState.waiting) labels.cancelWaitLabel else labels.receiveLabel,
                    statusText = when {
                        waitState.waiting -> labels.waitingTargetLabel.replace("%1\$s", movingText)
                        waitState.received != null -> labels.receivedSourceLabel
                        else -> null
                    },
                    hintText = errorText ?: if (!waitState.waiting && deviceStatus.phase != com.example.boschlaser.shared.measurement.MeasurementConnectionPhase.READY)
                        labels.waitUnavailableLabel else null,
                )
            }
            LaunchedEffect(services.acquisition, dimension) {
                services.acquisition.outcomes.collect { outcome ->
                    val current = waitState
                    if (!current.waiting) return@collect
                    val result = com.example.boschlaser.ui.onDimensionWaitOutcome(current, outcome)
                    if (result.state != current) {
                        waitState = result.state
                        result.receivedValueMm?.let { input.replaceText(formatAnnotationMillimeters(it), it) }
                    }
                }
            }
            LaunchedEffect(overflowCount, waitState.waiting) {
                if (waitState.waiting) {
                    val update = com.example.boschlaser.ui.onDimensionWaitOverflow(waitState, overflowCount)
                    if (update.state != waitState) waitState = update.state
                }
            }
            LaunchedEffect(deviceStatus.phase, deviceStatus.session, waitState.waiting) {
                val target = waitState.target
                if (waitState.waiting && target != null &&
                    (deviceStatus.phase != com.example.boschlaser.shared.measurement.MeasurementConnectionPhase.READY ||
                        target.connectionSession != deviceStatus.session)) {
                    waitState = com.example.boschlaser.ui.cancelDimensionWait(waitState)
                }
            }
            LaunchedEffect(liveTarget, waitState.waiting) {
                val target = waitState.target
                if (waitState.waiting && target != null &&
                    deviceStatus.phase == com.example.boschlaser.shared.measurement.MeasurementConnectionPhase.READY &&
                    !com.example.boschlaser.ui.isDimensionWaitTargetCurrent(target, projectId.orEmpty(), editorSession,
                        ready = true, deviceStatus.session, sketchView.snapshotDocument(), dimension, sketchView.editorState().selection)) {
                    waitState = com.example.boschlaser.ui.cancelDimensionWait(waitState)
                    toast(getString(R.string.sketch_wait_target_invalid))
                }
            }
            androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                waitState = com.example.boschlaser.ui.cancelDimensionWait(waitState)
            }
            com.example.boschlaser.ui.DimensionInputPanel(
                state = input,
                labels = labels,
                fixedText = dimensionReferenceText(summary.fixed),
                movingText = movingText,
                onApply = { amount ->
                    val live = sketchView.snapshotDocument()
                    val liveSelection = sketchView.editorState().selection
                    if (editingFaceDimension != dimension ||
                        !com.example.boschlaser.ui.isDimensionEditTargetValid(live, dimension, liveSelection)) false
                    else {
                        val applied = sketchView.applyWallFaceDistance(dimension, amount)
                        if (applied) editingFaceDimension = null
                        applied
                    }
                },
                onDismiss = { editingFaceDimension = null },
                recentValues = recent,
                waitPanel = waitPanel,
                onToggleWait = if (summary.angular) null else ({
                    if (waitState.waiting) {
                        waitState = com.example.boschlaser.ui.cancelDimensionWait(waitState)
                    } else {
                        val target = com.example.boschlaser.ui.dimensionWaitTarget(projectId.orEmpty(), editorSession,
                            sketchView.snapshotDocument(), dimension, sketchView.editorState().selection, deviceStatus.session)
                        if (target != null && deviceStatus.phase == com.example.boschlaser.shared.measurement.MeasurementConnectionPhase.READY) {
                            waitState = com.example.boschlaser.ui.startDimensionWait(target, services.acquisition.currentSequence(),
                                records.map { it.measurement.id }, overflowCount)
                        }
                    }
                }),
                onManualEdit = {
                    if (waitState.waiting || waitState.received != null || waitState.error != null) {
                        waitState = com.example.boschlaser.ui.clearDimensionWait(waitState)
                    }
                },
            )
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
                MaterialTheme(colorScheme = lightColorScheme(
                    primary = colorResource(R.color.sketch_tool_active),
                    onPrimary = colorResource(R.color.white),
                    primaryContainer = colorResource(R.color.sketch_tool_selected_background),
                    onPrimaryContainer = colorResource(R.color.sketch_tool_selected_content),
                    error = colorResource(R.color.editor_action_delete),
                    onError = colorResource(R.color.white),
                    surface = colorResource(R.color.sketch_properties_background),
                    onSurface = colorResource(R.color.sketch_properties_title),
                    surfaceVariant = colorResource(R.color.sketch_tool_neutral),
                    onSurfaceVariant = colorResource(R.color.sketch_properties_title),
                )) {
                    uiRevision
                    guidanceRevision
                    val density = resources.displayMetrics.density
                    val dragging = sketchView.editorState().dragging
                    LaunchedEffect(dragging) {
                        if (dragging) hideProperties()
                    }
                    val contextModel = sketchContextRowModel(sketchView.editorState(), sketchView.renderDocument(),
                        sketchView.boardFloor, boardShape = sketchView.boardShape, ceilingShape = sketchView.ceilingShape,
                        stair = sketchView.placementStair)
                    val showProperties = propertyPanelVisible || propertyPanelPresent
                    val showContext = contextModel.visible && !showProperties
                    val editingDimension = editingFaceDimension
                    val editingSummary = editingDimension?.let { dimension ->
                        val document = sketchView.snapshotDocument()
                        val selection = sketchView.editorState().selection
                        if (com.example.boschlaser.ui.isDimensionEditTargetValid(document, dimension, selection))
                            com.example.boschlaser.ui.dimensionEditSummary(document, dimension, selection)
                        else null
                    }
                    LaunchedEffect(editingDimension, uiRevision, sketchView.editorState().selection) {
                        if (editingDimension != null && editingSummary == null) editingFaceDimension = null
                    }
                    SketchScreen(
                        showProperties = showProperties,
                        topInset = (systemTopInset / density).dp,
                        bottomInset = (systemBottomInset / density).dp,
                        style = screenStyle(),
                        canvas = { bounds ->
                            AndroidView(factory = { sketchView }, modifier = Modifier.fillMaxSize(),
                                update = { it.scaleBarBounds = bounds })
                        },
                        commandBar = { CommandBar() },
                        contextRow = if (showContext) { { ContextRow() } } else null,
                        mainToolbar = { MainToolbar() },
                        guidance = {
                            val guidanceText = guidanceNotice?.message ?: guidanceTextFor(
                                com.example.boschlaser.ui.sketchGuidance(sketchView.editorState(), sketchView.boardFloor))
                            if (guidanceText != null) Text(guidanceText)
                        },
                        properties = {
                            val room = selectedRoom
                            if (room == null) Properties() else {
                                RoomPropertiesPanel(room, roomPropertyLabels(),
                                    { name, unit -> sketchView.saveRoom(room, name, unit) },
                                    onDelete = { room.label?.let { label -> sketchView.deleteRoom(label.id); uiRevision++ } })
                            }
                        },
                        dialogs = { Settings(); RoomDialogs(); NoteCreateDialog(); HelpDialog() },
                        bottomEditor = if (editingDimension != null && editingSummary != null) {
                            { DimensionEditorPanel(editingDimension, editingSummary) }
                        } else null,
                        onBottomEditorOutsidePointer = { cancelDimensionEditing() },
                    )
                }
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
        dimensionResource(R.dimen.sketch_properties_horizontal_margin), dimensionResource(R.dimen.sketch_properties_gap),
    )

    private fun setMode(mode: SketchMode) {
        cancelDimensionEditing()
        if (joinWallsActive) stopWallJoinMode()
        if (extendWallActive) stopWallExtendMode()
        if (perpendicularWallActive) stopWallPerpendicularMode()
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
            com.example.boschlaser.ui.SketchGuidanceKind.WALL_EDIT_TRIM_PREVIEW ->
                getString(R.string.sketch_wall_edit_preview_hint)
            com.example.boschlaser.ui.SketchGuidanceKind.WALL_EDIT_EXTEND_PREVIEW ->
                getString(R.string.sketch_extend_preview_hint)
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
            state.boxSelection != null, state.boxSelection?.selected?.size ?: 0, state.selectedRoomId, state.tool,
            allowWholeDeleteWhilePlacing = true)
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
        if (identityChanged) {
            propertyPanelIdentity = identity
            propertyPanelResetKey++
            animatePropertyDismiss = false
            hideProperties()
        } else {
            if (selection is SketchSelection.Dimension || currentMode != SketchMode.SELECT ||
                selection == null || selectedRoom != null) hideProperties()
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
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(getString(R.string.sketch_selection_gestures_hint))
                        Text(getString(R.string.sketch_pan_hint))
                        Text(getString(R.string.sketch_wall_edit_help))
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

    private fun dimensionInputLabels(angular: Boolean) = com.example.boschlaser.ui.DimensionInputLabels(
        title = getString(if (angular) R.string.sketch_angle_properties else R.string.sketch_dimension_properties),
        valueLabel = getString(if (angular) R.string.sketch_angle_value else R.string.sketch_dimension_value),
        unit = getString(if (angular) R.string.sketch_dimension_unit_degree else R.string.sketch_dimension_unit_mm),
        fixedLabel = getString(R.string.sketch_fixed_reference),
        movingLabel = getString(R.string.sketch_moving_reference),
        rangeLabel = if (angular) getString(R.string.sketch_angle_valid_range) else null,
        applyLabel = getString(R.string.sketch_dimension_apply),
        cancelLabel = getString(R.string.sketch_settings_cancel),
        recentLabel = getString(R.string.sketch_recent_measurements),
        errorInvalid = getString(if (angular) R.string.sketch_angle_invalid else R.string.sketch_dimension_drive_failed),
        errorGeometry = getString(if (angular) R.string.sketch_angle_drive_failed else R.string.sketch_dimension_drive_failed),
        receiveLabel = getString(R.string.sketch_measurement_receive),
        cancelWaitLabel = getString(R.string.sketch_measurement_cancel_wait),
        waitingTargetLabel = getString(R.string.sketch_waiting_measurement_target),
        receivedSourceLabel = getString(R.string.sketch_measurement_received),
        waitUnavailableLabel = getString(R.string.sketch_measurement_wait_unavailable),
        waitSaveFailedLabel = getString(R.string.sketch_measurement_wait_save_failed),
        waitInvalidValueLabel = getString(R.string.sketch_measurement_wait_invalid_value),
        waitOverflowLabel = getString(R.string.sketch_measurement_wait_overflow),
    )

    private fun dimensionReferenceText(summary: com.example.boschlaser.ui.DimensionReferenceSummary): String {
        val entity = getString(when (summary.entity) {
            com.example.boschlaser.ui.DimensionReferenceEntity.WALL -> R.string.sketch_reference_object_wall
            com.example.boschlaser.ui.DimensionReferenceEntity.OPENING -> R.string.sketch_reference_object_opening
            com.example.boschlaser.ui.DimensionReferenceEntity.COLUMN -> R.string.sketch_reference_object_column
        }, summary.ordinal.coerceAtLeast(1))
        val direction = getString(when (summary.direction) {
            com.example.boschlaser.ui.DimensionReferenceDirection.LEFT -> R.string.sketch_reference_left
            com.example.boschlaser.ui.DimensionReferenceDirection.RIGHT -> R.string.sketch_reference_right
            com.example.boschlaser.ui.DimensionReferenceDirection.CENTER -> R.string.sketch_reference_center
            com.example.boschlaser.ui.DimensionReferenceDirection.CONTROL -> R.string.sketch_reference_control
            com.example.boschlaser.ui.DimensionReferenceDirection.START -> R.string.sketch_reference_start
            com.example.boschlaser.ui.DimensionReferenceDirection.END -> R.string.sketch_reference_end
            com.example.boschlaser.ui.DimensionReferenceDirection.TOP -> R.string.sketch_reference_top
            com.example.boschlaser.ui.DimensionReferenceDirection.BOTTOM -> R.string.sketch_reference_bottom
            com.example.boschlaser.ui.DimensionReferenceDirection.CENTER_X -> R.string.sketch_reference_center_x
            com.example.boschlaser.ui.DimensionReferenceDirection.CENTER_Y -> R.string.sketch_reference_center_y
        })
        return getString(R.string.sketch_dimension_reference_format, entity, direction)
    }

    private fun cancelDimensionEditing() {
        editingFaceDimension = null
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
    private fun ColumnProperties(columnId: String) {
        val column = sketchView.renderDocument().columns[columnId] ?: return
        val rectangle = column as? com.example.boschlaser.shared.model.RectColumn
        val columnWidth = rectangle?.width ?: (column as com.example.boschlaser.shared.model.CircularColumn).diameter
        val columnDepth = rectangle?.depth ?: columnWidth
        var property by remember(columnId) { mutableStateOf<Int?>(null) }
        val labels = listOfNotNull(
            if (rectangle == null) getString(R.string.sketch_column_diameter) + " " + formatSketchMillimeters(columnWidth)
            else getString(R.string.sketch_creation_column_size,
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
                        getString(if (rectangle == null) R.string.sketch_column_diameter else R.string.sketch_column_width),
                        getString(R.string.sketch_column_depth),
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


    private fun handleBack() {
        if (editingFaceDimension != null) {
            cancelDimensionEditing()
            return
        }
        if (propertyPanelVisible) {
            hideProperties()
            return
        }
        finish()
    }

    private fun sketchChromeLabels(): SketchChromeLabels = SketchChromeLabels(
        commandLabels = mapOf(
            SketchUiCommand.MAIN_SELECT to getString(R.string.sketch_tool_select),
            SketchUiCommand.MAIN_WALL to getString(R.string.sketch_tool_wall),
            SketchUiCommand.MAIN_DOOR to getString(R.string.sketch_tool_door),
            SketchUiCommand.MAIN_WINDOW to getString(R.string.sketch_tool_window),
            SketchUiCommand.MAIN_DIMENSION to getString(R.string.sketch_tool_dimension),
            SketchUiCommand.MAIN_TOOLS to getString(R.string.sketch_tool_tools),
            SketchUiCommand.MODE_SELECT to getString(R.string.sketch_tool_select),
            SketchUiCommand.MODE_PAN to getString(R.string.sketch_tool_pan),
            SketchUiCommand.MODE_BOX_SELECT to getString(R.string.sketch_box_select),
            SketchUiCommand.MODE_TRIM to getString(R.string.sketch_join),
            SketchUiCommand.MODE_EXTEND to getString(R.string.sketch_extend),
            SketchUiCommand.MODE_PERPENDICULAR to getString(R.string.sketch_perpendicular),
            SketchUiCommand.MODE_SPLIT to getString(R.string.sketch_tool_split),
            SketchUiCommand.MODE_MEASURE to getString(R.string.sketch_tool_measure),
            SketchUiCommand.TOOL_RECT_COLUMN to getString(R.string.sketch_tool_column),
            SketchUiCommand.TOOL_CIRCLE_COLUMN to getString(R.string.sketch_tool_circle_column),
            SketchUiCommand.TOOL_BOARD to getString(R.string.sketch_tool_board),
            SketchUiCommand.TOOL_FLOOR to getString(R.string.sketch_tool_floor),
            SketchUiCommand.TOOL_STAIR to getString(R.string.sketch_tool_stair),
            SketchUiCommand.TOOL_ROOM to getString(R.string.room_tool),
            SketchUiCommand.TOOL_CEILING to getString(R.string.sketch_tool_line),
            SketchUiCommand.TOOL_NOTE to getString(R.string.sketch_tool_note),
            SketchUiCommand.TOOL_ANGLE to getString(R.string.sketch_tool_angle),
            SketchUiCommand.TOOL_DECORATION to getString(R.string.sketch_tool_decoration),
        ),
        shortCommandLabels = mapOf(
            SketchUiCommand.MAIN_SELECT to getString(R.string.sketch_short_select),
            SketchUiCommand.MAIN_WALL to getString(R.string.sketch_short_wall),
            SketchUiCommand.MAIN_DOOR to getString(R.string.sketch_short_door),
            SketchUiCommand.MAIN_WINDOW to getString(R.string.sketch_short_window),
            SketchUiCommand.MAIN_DIMENSION to getString(R.string.sketch_short_dimension),
            SketchUiCommand.MAIN_TOOLS to getString(R.string.sketch_short_tools),
            SketchUiCommand.MODE_SELECT to getString(R.string.sketch_short_select),
            SketchUiCommand.MODE_PAN to getString(R.string.sketch_tool_pan),
            SketchUiCommand.MODE_BOX_SELECT to getString(R.string.sketch_box_select),
            SketchUiCommand.MODE_TRIM to getString(R.string.sketch_short_join),
            SketchUiCommand.MODE_EXTEND to getString(R.string.sketch_short_extend),
            SketchUiCommand.MODE_PERPENDICULAR to getString(R.string.sketch_short_perpendicular),
            SketchUiCommand.MODE_SPLIT to getString(R.string.sketch_short_split),
            SketchUiCommand.MODE_MEASURE to getString(R.string.sketch_short_measure),
            SketchUiCommand.TOOL_RECT_COLUMN to getString(R.string.sketch_short_column),
            SketchUiCommand.TOOL_CIRCLE_COLUMN to getString(R.string.sketch_short_round_column),
            SketchUiCommand.TOOL_BOARD to getString(R.string.sketch_short_board),
            SketchUiCommand.TOOL_FLOOR to getString(R.string.sketch_short_floor),
            SketchUiCommand.TOOL_STAIR to getString(R.string.sketch_short_stair),
            SketchUiCommand.TOOL_ROOM to getString(R.string.sketch_short_room),
            SketchUiCommand.TOOL_CEILING to getString(R.string.sketch_short_ceiling),
            SketchUiCommand.TOOL_NOTE to getString(R.string.sketch_short_note),
            SketchUiCommand.TOOL_ANGLE to getString(R.string.sketch_short_angle),
            SketchUiCommand.TOOL_DECORATION to getString(R.string.sketch_short_decoration),
        ),
        groupLabels = mapOf(
            "wall_edit" to getString(R.string.sketch_tool_group_wall_edit),
            "building" to getString(R.string.sketch_tool_group_building),
            "spaces" to getString(R.string.sketch_tool_group_spaces),
            "projection" to getString(R.string.sketch_tool_group_projection),
            "annotation" to getString(R.string.sketch_tool_group_annotation),
        ),
        back = getString(R.string.sketch_back),
        modeMenu = getString(R.string.sketch_mode_menu),
        undo = getString(R.string.sketch_action_undo),
        redo = getString(R.string.sketch_action_redo),
        snap = getString(R.string.sketch_snap),
        more = getString(R.string.sketch_more_actions),
        settings = getString(R.string.sketch_settings),
        sharePng = getString(R.string.sketch_export_png),
        exportDxf = getString(R.string.sketch_export_dxf),
        help = getString(R.string.sketch_help),
        gridSnap = getString(R.string.sketch_grid_snap),
        moveTogether = getString(R.string.sketch_endpoint_move_together),
        snapMenuTitle = getString(R.string.sketch_snap_menu),
    )

    private fun sketchContextLabels(model: SketchContextRowModel): SketchContextLabels {
        val shapeLabels = listOf(getString(R.string.board_rectangle), getString(R.string.board_polygon), getString(R.string.board_circle))
        val straightenDescription = if (model.kind == SketchContextKind.QUICK_STAIR)
            getString(R.string.sketch_action_straighten_stair) else getString(R.string.sketch_action_straighten)
        val labels = mapOf(
            SketchContextActionId.WALL_CONTINUOUS to getString(R.string.wall_drawing_continuous),
            SketchContextActionId.WALL_THICKNESS to getString(R.string.sketch_wall_thickness),
            SketchContextActionId.WALL_CONTROL_LINE to getString(R.string.wall_control_line_label),
            SketchContextActionId.STRAIGHTEN to getString(R.string.sketch_action_straighten_short),
            SketchContextActionId.DELETE to getString(R.string.sketch_action_delete_short),
            SketchContextActionId.DELETE_VERTEX to getString(R.string.board_delete_vertex),
            SketchContextActionId.PROPERTIES to getString(R.string.sketch_properties_action),
            SketchContextActionId.WIDTH to getString(R.string.sketch_opening_width),
            SketchContextActionId.DOOR_STYLE to getString(R.string.sketch_door_style),
            SketchContextActionId.FLIP_HINGE to getString(R.string.door_flip_left_right),
            SketchContextActionId.FLIP_SIDE to getString(R.string.door_flip_up_down),
            SketchContextActionId.COLUMN_SHAPE_SQUARE to getString(R.string.sketch_column_shape_square),
            SketchContextActionId.COLUMN_SHAPE_ROUND to getString(R.string.sketch_column_shape_round),
            SketchContextActionId.COLUMN_SIZE to getString(R.string.sketch_action_column_size),
            SketchContextActionId.COLUMN_ANGLE to getString(R.string.column_rotation_angle),
            SketchContextActionId.ROOM_NAME to getString(R.string.room_name),
            SketchContextActionId.ROOM_UNIT to getString(R.string.room_unit),
            SketchContextActionId.STAIR_STRAIGHT to getString(R.string.stair_straight),
            SketchContextActionId.STAIR_RETURN to getString(R.string.stair_return),
            SketchContextActionId.STAIR_MIRROR to getString(R.string.stair_mirror),
            SketchContextActionId.STAIR_UP to getString(R.string.stair_up),
            SketchContextActionId.STAIR_DOWN to getString(R.string.stair_down),
            SketchContextActionId.STAIR_DIMENSIONS to getString(R.string.stair_dimensions),
            SketchContextActionId.BOARD_SHAPE_RECT to shapeLabels[0],
            SketchContextActionId.BOARD_SHAPE_POLYGON to shapeLabels[1],
            SketchContextActionId.BOARD_SHAPE_CIRCLE to shapeLabels[2],
            SketchContextActionId.CEILING_SHAPE_RECT to shapeLabels[0],
            SketchContextActionId.CEILING_SHAPE_POLYGON to shapeLabels[1],
            SketchContextActionId.CEILING_SHAPE_CIRCLE to shapeLabels[2],
            SketchContextActionId.DIMENSION_LINEAR to getString(R.string.sketch_dimension_linear),
            SketchContextActionId.DIMENSION_ANGLE to getString(R.string.sketch_dimension_angle),
        )
        val descriptions = labels.toMutableMap()
        descriptions[SketchContextActionId.STRAIGHTEN] = straightenDescription
        descriptions[SketchContextActionId.DELETE] = getString(R.string.sketch_action_delete)
        descriptions[SketchContextActionId.DELETE_VERTEX] = getString(R.string.board_delete_vertex)
        descriptions[SketchContextActionId.PROPERTIES] = getString(R.string.sketch_properties_action)
        descriptions[SketchContextActionId.WIDTH] = getString(R.string.sketch_opening_width)
        descriptions[SketchContextActionId.DOOR_STYLE] = getString(R.string.sketch_door_style)
        descriptions[SketchContextActionId.FLIP_HINGE] = getString(R.string.door_flip_left_right)
        descriptions[SketchContextActionId.FLIP_SIDE] = getString(R.string.door_flip_up_down)
        descriptions[SketchContextActionId.COLUMN_SHAPE_SQUARE] = getString(R.string.sketch_tool_rect_column)
        descriptions[SketchContextActionId.COLUMN_SHAPE_ROUND] = getString(R.string.sketch_tool_circle_column)
        descriptions[SketchContextActionId.DIMENSION_LINEAR] = getString(R.string.sketch_linear_dimension)
        descriptions[SketchContextActionId.DIMENSION_ANGLE] = getString(R.string.sketch_tool_angle)
        return SketchContextLabels(
            actionLabels = labels,
            actionDescriptions = descriptions,
            more = getString(R.string.sketch_context_more),
            referenceLine = getString(R.string.wall_control_line_label),
            alignmentLabels = listOf(getString(R.string.wall_control_line_center),
                getString(R.string.wall_control_line_inner), getString(R.string.wall_control_line_outer)),
            wallFillLabels = listOf(getString(R.string.wall_fill_blank), getString(R.string.wall_fill_hatch), getString(R.string.wall_fill_black)),
            columnFillLabels = listOf(getString(R.string.column_fill_white), getString(R.string.column_fill_black)),
            boardFillLabels = listOf(getString(R.string.board_white), getString(R.string.board_grid), getString(R.string.board_wood)),
            shapeLabels = shapeLabels,
            doorStyleLabels = mapOf(
                com.example.boschlaser.shared.model.DoorStyle.SINGLE to getString(R.string.sketch_door_single),
                com.example.boschlaser.shared.model.DoorStyle.DOUBLE to getString(R.string.sketch_door_double),
                com.example.boschlaser.shared.model.DoorStyle.SLIDING to getString(R.string.sketch_door_sliding),
                com.example.boschlaser.shared.model.DoorStyle.OPENING to getString(R.string.sketch_door_opening),
            ),
            wallSingle = getString(R.string.wall_drawing_single),
            wallContinuous = getString(R.string.wall_drawing_continuous),
            objectMenu = getString(R.string.sketch_object_menu),
            deleteVertexMinimum = getString(R.string.board_delete_vertex_minimum),
            deleteVertexInvalid = getString(R.string.board_delete_vertex_invalid),
            finish = getString(R.string.sketch_action_finish),
            finishDescription = getString(R.string.sketch_action_confirm),
            exit = getString(R.string.sketch_action_exit),
            exitDescription = getString(R.string.sketch_action_exit),
            wallThicknessTitle = getString(R.string.sketch_wall_thickness),
            wallThicknessApply = getString(R.string.sketch_wall_thickness_apply),
            wallThicknessInvalid = getString(R.string.sketch_wall_thickness_invalid),
            widthTitle = getString(R.string.sketch_opening_width),
            widthInvalid = getString(R.string.sketch_opening_width_invalid),
            columnWidthTitle = getString(R.string.sketch_column_width),
            columnDepthTitle = getString(R.string.sketch_column_depth),
            columnDiameterTitle = getString(R.string.sketch_column_diameter),
            columnSizeInvalid = getString(R.string.sketch_column_size_invalid),
            angleTitle = getString(R.string.column_rotation_angle),
            angleInvalid = getString(R.string.column_rotation_invalid),
            roomNameTitle = getString(R.string.room_name),
            roomNameInvalid = getString(R.string.room_invalid),
            roomUnitTitle = getString(R.string.room_unit),
            stairLabels = mapOf(
                "stair_width" to getString(R.string.stair_width),
                "stair_length" to getString(R.string.stair_length),
                "stair_rise" to getString(R.string.stair_rise),
                "stair_steps" to getString(R.string.stair_steps),
                "stair_landing" to getString(R.string.stair_landing),
                "stair_gap" to getString(R.string.stair_gap),
                "stair_rotation" to getString(R.string.stair_rotation),
                "stair_invalid" to getString(R.string.stair_invalid),
            ),
            apply = getString(R.string.sketch_property_apply),
            cancel = getString(R.string.sketch_settings_cancel),
        )
    }

    private fun sketchDoorStyleLabel(style: com.example.boschlaser.shared.model.DoorStyle): String = getString(when (style) {
        com.example.boschlaser.shared.model.DoorStyle.SINGLE -> R.string.sketch_door_single
        com.example.boschlaser.shared.model.DoorStyle.DOUBLE -> R.string.sketch_door_double
        com.example.boschlaser.shared.model.DoorStyle.SLIDING -> R.string.sketch_door_sliding
        com.example.boschlaser.shared.model.DoorStyle.OPENING -> R.string.sketch_door_opening
    })

    private fun sketchContextState(model: SketchContextRowModel): SketchContextState {
        val coreState = sketchView.editorState()
        val coreDoc = sketchView.renderDocument()
        val selection = coreState.selection
        val kind = model.kind
        val display = mutableMapOf<SketchContextActionId, String>()
        val wall = (selection as? com.example.boschlaser.shared.editor.Selection.Wall)?.let { coreDoc.walls[it.id] }
        val opening = (selection as? com.example.boschlaser.shared.editor.Selection.Opening)?.let { coreDoc.openings[it.id] }
        val column = (selection as? com.example.boschlaser.shared.editor.Selection.Column)?.let { coreDoc.columns[it.id] }
        val board = (selection as? com.example.boschlaser.shared.editor.Selection.Board)?.let { coreDoc.boards[it.id] }
        val floor = (selection as? com.example.boschlaser.shared.editor.Selection.Floor)?.let { coreDoc.floors[it.id] }
        val line = (selection as? com.example.boschlaser.shared.editor.Selection.Line)?.let { coreDoc.lines[it.id] }
        val room = coreState.selectedRoomId?.let { coreDoc.rooms[it] }
        if (kind == SketchContextKind.QUICK_ROOM) {
            display[SketchContextActionId.ROOM_NAME] = room?.name.orEmpty()
            display[SketchContextActionId.ROOM_UNIT] = room?.unit?.areaSymbol.orEmpty()
        }
        val wallThickness = if (kind == SketchContextKind.QUICK_WALL) wall?.thickness ?: 240.0
            else sketchView.drawingWallThickness().toDouble()
        display[SketchContextActionId.WALL_THICKNESS] =
            getString(R.string.sketch_drawing_wall_thickness, formatSketchMillimeters(wallThickness))
        val alignment = if (kind == SketchContextKind.QUICK_WALL) wall?.alignment ?: WallAlignment.CENTER
            else when (sketchView.wallControlLine()) {
                SketchWallControlLine.CENTER -> WallAlignment.CENTER
                SketchWallControlLine.INNER -> WallAlignment.LEFT
                SketchWallControlLine.OUTER -> WallAlignment.RIGHT
            }
        val wallFill = if (kind == SketchContextKind.QUICK_WALL) wall?.fill ?: com.example.boschlaser.shared.model.WallFill.BLANK
            else drawingFill
        val circular = if (kind == SketchContextKind.QUICK_COLUMN) column is CircularColumn
            else currentMode == SketchMode.CIRCLE_COLUMN
        val columnWidth = when {
            kind == SketchContextKind.QUICK_COLUMN && column is RectColumn -> column.width
            kind == SketchContextKind.QUICK_COLUMN && column is CircularColumn -> column.diameter
            else -> sketchView.placementColumnWidth
        }
        val columnDepth = when {
            kind == SketchContextKind.QUICK_COLUMN && column is RectColumn -> column.depth
            else -> if (kind == SketchContextKind.QUICK_COLUMN) columnWidth else sketchView.placementColumnDepth
        }
        val columnRotation = when {
            kind == SketchContextKind.QUICK_COLUMN -> (column as? RectColumn)?.rotationDegrees ?: 0.0
            else -> sketchView.placementColumnRotation
        }
        val columnFill = if (kind == SketchContextKind.QUICK_COLUMN) column?.fill ?: com.example.boschlaser.shared.model.ColumnFill.BLACK
            else drawingColumnFill
        display[SketchContextActionId.COLUMN_SIZE] = if (circular)
            getString(R.string.sketch_column_diameter) + " " + formatSketchMillimeters(columnWidth)
        else getString(R.string.sketch_creation_column_size,
            formatSketchMillimeters(columnWidth), formatSketchMillimeters(columnDepth))
        display[SketchContextActionId.COLUMN_ANGLE] = getString(R.string.sketch_creation_column_angle,
            columnRotation.toString().removeSuffix(".0"))
        val openingWidth = when (kind) {
            SketchContextKind.QUICK_DOOR, SketchContextKind.QUICK_WINDOW -> opening?.width ?: 900.0
            SketchContextKind.PARAM_DOOR -> sketchView.placementOpeningWidth(SketchOpeningType.DOOR).toDouble()
            SketchContextKind.PARAM_WINDOW -> sketchView.placementOpeningWidth(SketchOpeningType.WINDOW).toDouble()
            else -> 900.0
        }
        display[SketchContextActionId.WIDTH] = getString(R.string.sketch_creation_opening_width,
            formatSketchMillimeters(openingWidth))
        val doorStyle = if (kind == SketchContextKind.QUICK_DOOR) opening?.doorStyle ?: com.example.boschlaser.shared.model.DoorStyle.SINGLE
            else sketchView.placementDoorStyle
        display[SketchContextActionId.DOOR_STYLE] = sketchDoorStyleLabel(doorStyle)
        val boardShape = if (kind == SketchContextKind.QUICK_BOARD) board?.shape ?: com.example.boschlaser.shared.model.BoardShape.RECTANGLE
            else sketchView.boardShape
        val boardFill = if (kind == SketchContextKind.QUICK_BOARD) board?.fill ?: com.example.boschlaser.shared.model.BoardFill.WHITE
            else sketchView.boardFill
        val floorFill = if (kind == SketchContextKind.QUICK_FLOOR) floor?.fill ?: com.example.boschlaser.shared.model.BoardFill.WOOD
            else sketchView.floorFill
        val boardFillLabels = listOf(getString(R.string.board_white), getString(R.string.board_grid), getString(R.string.board_wood))
        display[SketchContextActionId.BOARD_FILL] = boardFillLabels.getOrElse(boardFill.ordinal) { "" }
        display[SketchContextActionId.FLOOR_FILL] = boardFillLabels.getOrElse(floorFill.ordinal) { "" }
        val ceilingShape = if (kind == SketchContextKind.QUICK_LINE) line?.shape ?: com.example.boschlaser.shared.model.LineShape.POLYGON
            else sketchView.ceilingShape
        val deleteLabel = when (model.wholeDeleteKind) {
            com.example.boschlaser.ui.WholeDeleteKind.BOARD -> getString(R.string.sketch_delete_whole_board)
            com.example.boschlaser.ui.WholeDeleteKind.CEILING -> getString(R.string.sketch_delete_whole_ceiling)
            else -> getString(R.string.sketch_action_delete)
        }
        val vertexReason = when (model.vertexDeleteBlock) {
            com.example.boschlaser.ui.VertexDeleteBlock.MINIMUM_VERTICES -> getString(R.string.board_delete_vertex_minimum)
            com.example.boschlaser.ui.VertexDeleteBlock.INVALID_OUTLINE -> getString(R.string.board_delete_vertex_invalid)
            else -> ""
        }
        val identity = sketchActionMenuIdentity(projectId, coreState)
        return SketchContextState(
            model = model,
            contextKey = "$identity|${currentMode.name}|${sketchView.boardFloor}|${coreState.angularDimension}",
            displayLabels = display,
            wallContinuous = continuousWallDrawing,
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
            roomUnit = room?.unit ?: com.example.boschlaser.shared.model.RoomUnit.METERS,
            stair = sketchView.placementStair,
            ceilingClosed = if (kind == SketchContextKind.QUICK_LINE) line?.closed == true else true,
        )
    }

    private fun sketchContextCallbacks(model: SketchContextRowModel, state: SketchContextState) = SketchContextCallbacks(
        onContinuousChange = { value ->
            continuousWallDrawing = value
            sketchView.setContinuousWallDrawing(value)
            uiRevision++
        },
        onWallThicknessChange = { value ->
            val ok = if (model.kind == SketchContextKind.QUICK_WALL) sketchView.updateSelectedWallThickness(value)
                else sketchView.setDrawingWallThickness(value)
            if (ok) {
                drawingThickness = sketchView.drawingWallThickness()
                guidanceNotice = null
                uiRevision++
            }
            ok
        },
        onWallControlLineChange = { alignment ->
            val line = when (alignment) {
                WallAlignment.CENTER -> SketchWallControlLine.CENTER
                WallAlignment.LEFT -> SketchWallControlLine.INNER
                WallAlignment.RIGHT -> SketchWallControlLine.OUTER
            }
            if (model.kind == SketchContextKind.QUICK_WALL) sketchView.updateSelectedWallControlLine(line)
            else sketchView.setDrawingWallControlLine(line)
            drawingControlLine = sketchView.wallControlLine()
            guidanceNotice = null
            uiRevision++
        },
        onWallFillChange = { fill ->
            if (model.kind == SketchContextKind.QUICK_WALL) sketchView.updateSelectedWallFill(fill)
            else { drawingFill = fill; sketchView.drawingWallFill = fill }
            uiRevision++
        },
        onStraighten = {
            val selection = sketchView.editorState().selection
            if (selection is com.example.boschlaser.shared.editor.Selection.Stair) sketchView.straightenSelectedStair()
            else if (!sketchView.straightenSelectedWall()) toast(getString(R.string.sketch_wall_required))
            uiRevision++
        },
        onDelete = {
            guidanceNotice = null
            if (!sketchView.deleteSelected()) toast(getString(R.string.sketch_selection_required))
            uiRevision++
        },
        onDeleteVertex = {
            val selection = sketchView.editorState().selection
            guidanceNotice = null
            if (selection is com.example.boschlaser.shared.editor.Selection.Board) sketchView.deleteSelectedBoardVertex()
            else sketchView.deleteSelectedLineVertex()
            uiRevision++
        },
        onProperties = {
            animatePropertyDismiss = false
            propertyPanelVisible = true
            uiRevision++
        },
        onObjectMenuDelete = { opened ->
            deleteWholeFromMenu(opened)
            uiRevision++
        },
        onRoomNameChange = { name ->
            val target = sketchView.selectedRoom()
            val ok = target != null && sketchView.saveRoom(target, name, null)
            if (ok) { guidanceNotice = null; uiRevision++ }
            ok
        },
        onRoomUnitChange = { unit ->
            val target = sketchView.selectedRoom()
            val label = target?.label
            val ok = target != null && label != null && sketchView.saveRoom(target, label.name, unit)
            if (ok) { guidanceNotice = null; uiRevision++ }
            ok
        },
        onStairChange = { updated ->
            if (model.kind == SketchContextKind.PARAM_STAIR) {
                sketchView.placementStair = updated
                guidanceNotice = null
                uiRevision++
            }
        },
        onOpeningWidthChange = { value ->
            val ok = when (model.kind) {
                SketchContextKind.QUICK_DOOR, SketchContextKind.QUICK_WINDOW -> sketchView.updateSelectedOpening(value)
                SketchContextKind.PARAM_DOOR -> sketchView.updatePlacementOpeningWidth(SketchOpeningType.DOOR, value.toFloat())
                SketchContextKind.PARAM_WINDOW -> sketchView.updatePlacementOpeningWidth(SketchOpeningType.WINDOW, value.toFloat())
                else -> false
            }
            if (ok) {
                        guidanceNotice = null
                uiRevision++
            }
            ok
        },
        onDoorStyleChange = { style ->
            val ok = if (model.kind == SketchContextKind.QUICK_DOOR) sketchView.updateSelectedDoorStyle(style)
                else {
                    sketchView.updatePlacementDoorStyle(style)
                    true
                }
            if (ok) { guidanceNotice = null; uiRevision++ }
        },
        onFlipHinge = {
            val opening = (sketchView.editorState().selection as? com.example.boschlaser.shared.editor.Selection.Opening)
                ?.let { sketchView.renderDocument().openings[it.id] }
            if (opening != null) sketchView.updateSelectedOpening(opening.width, flipHinge = true)
            uiRevision++
        },
        onFlipSide = {
            val opening = (sketchView.editorState().selection as? com.example.boschlaser.shared.editor.Selection.Opening)
                ?.let { sketchView.renderDocument().openings[it.id] }
            if (opening != null) sketchView.updateSelectedOpening(opening.width, flip = true)
            uiRevision++
        },
        onColumnShapeChange = { circular ->
            setMode(if (circular) SketchMode.CIRCLE_COLUMN else SketchMode.RECT_COLUMN)
            uiRevision++
        },
        onColumnSizeChange = { width, depth ->
            val ok = if (model.kind == SketchContextKind.QUICK_COLUMN) sketchView.updateSelectedColumnSize(width, depth)
                else sketchView.updatePlacementColumnSize(width, depth)
            if (ok) { guidanceNotice = null; uiRevision++ }
            ok
        },
        onColumnAngleChange = { degrees ->
            val ok = if (model.kind == SketchContextKind.QUICK_COLUMN) sketchView.updateSelectedColumnRotation(degrees)
                else sketchView.updatePlacementColumnRotation(degrees)
            if (ok) { guidanceNotice = null; uiRevision++ }
            ok
        },
        onColumnFillChange = { fill ->
            if (model.kind == SketchContextKind.QUICK_COLUMN) sketchView.updateSelectedColumnFill(fill)
            else { drawingColumnFill = fill; sketchView.drawingColumnFill = fill }
            uiRevision++
        },
        onBoardShapeChange = { shape ->
            val id = (sketchView.editorState().selection as? com.example.boschlaser.shared.editor.Selection.Board)?.id
            if (model.kind == SketchContextKind.QUICK_BOARD && id != null) sketchView.setBoardShape(id, shape)
            else { sketchView.boardFloor = false; sketchView.boardShape = shape }
                uiRevision++
        },
        onBoardFillChange = { fill ->
            val id = (sketchView.editorState().selection as? com.example.boschlaser.shared.editor.Selection.Board)?.id
            if (model.kind == SketchContextKind.QUICK_BOARD && id != null) sketchView.setBoardFill(id, fill)
            else sketchView.boardFill = fill
                uiRevision++
        },
        onFloorFillChange = { fill ->
            val id = (sketchView.editorState().selection as? com.example.boschlaser.shared.editor.Selection.Floor)?.id
            if (model.kind == SketchContextKind.QUICK_FLOOR && id != null) sketchView.setFloorFill(id, fill)
            else { sketchView.boardFloor = true; sketchView.floorFill = fill }
                uiRevision++
        },
        onCeilingShapeChange = { shape ->
            val id = (sketchView.editorState().selection as? com.example.boschlaser.shared.editor.Selection.Line)?.id
            if (model.kind == SketchContextKind.QUICK_LINE && id != null) sketchView.setLineShape(id, shape)
            else sketchView.ceilingShape = shape
                uiRevision++
        },
        onAngularDimensionChange = { angular ->
            angularDimension = angular
            sketchView.setAngularDimension(angular)
            guidanceNotice = null
            uiRevision++
        },
        onFinish = {
            guidanceNotice = null
            when (model.kind) {
                SketchContextKind.PARAM_CEILING -> if (sketchView.finishLinePlacement()) setMode(SketchMode.SELECT)
                SketchContextKind.PARAM_BOARD, SketchContextKind.PARAM_FLOOR ->
                    if (sketchView.finishBoardPlacement()) setMode(SketchMode.SELECT)
                else -> setMode(SketchMode.SELECT)
            }
            uiRevision++
        },
        onExit = {
            guidanceNotice = null
            setMode(SketchMode.SELECT)
            uiRevision++
        },
    )

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
