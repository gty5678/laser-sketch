package com.example.boschlaser

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.boschlaser.platform.AndroidPhotoCodec
import com.example.boschlaser.shared.annotation.Annotation as CoreAnnotation
import com.example.boschlaser.shared.annotation.AnnotationKind
import com.example.boschlaser.shared.annotation.AngleAnnotation
import com.example.boschlaser.shared.annotation.AreaAnnotation
import com.example.boschlaser.shared.annotation.DimensionAnnotation
import com.example.boschlaser.shared.annotation.TextAnnotation
import com.example.boschlaser.shared.annotation.PhotoCorrection
import com.example.boschlaser.shared.measurement.MeasurementConnectionPhase
import com.example.boschlaser.shared.measurement.MeasurementRecord
import com.example.boschlaser.ui.AnnotationBottomContext
import com.example.boschlaser.ui.AnnotationBottomTools
import com.example.boschlaser.ui.AnnotationChromeInput
import com.example.boschlaser.ui.AnnotationDraftApplyResult
import com.example.boschlaser.ui.AnnotationEditorLabels
import com.example.boschlaser.ui.DimensionWaitError
import com.example.boschlaser.ui.AnnotationMeasurementKey
import com.example.boschlaser.ui.AnnotationMeasurementPanelState
import com.example.boschlaser.ui.AnnotationMeasurementWaitUpdate
import com.example.boschlaser.ui.AnnotationNoticeKind
import com.example.boschlaser.ui.AnnotationNoticeState
import com.example.boschlaser.ui.AnnotationPropertyDraft
import com.example.boschlaser.ui.AnnotationPropertyPanel
import com.example.boschlaser.ui.AnnotationPropertyPanelLabels
import com.example.boschlaser.ui.AnnotationRecentMeasurement
import com.example.boschlaser.ui.AnnotationScreen
import com.example.boschlaser.ui.AnnotationStyleLabels
import com.example.boschlaser.ui.AnnotationTopBar
import com.example.boschlaser.ui.ColorOption
import com.example.boschlaser.ui.CustomColorLabels
import com.example.boschlaser.ui.annotationMeasurementKey
import com.example.boschlaser.ui.appLightColorScheme
import com.example.boschlaser.ui.chromeStrings
import com.example.boschlaser.ui.projectAnnotationChrome
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

class AnnotationActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_MEASUREMENTS_MM = "measurements_mm"
        const val EXTRA_PROJECT_ID = "annotation_project_id"
        const val EXTRA_PHOTO_ASSET_ID = "annotation_photo_asset_id"
        private const val STATE_LOADING_IMAGE = "annotation_loading_image"
        private const val STATE_PENDING_PROJECT = "annotation_pending_project"
        const val EXTRA_START_SOURCE = "start_source"
        const val SOURCE_CAMERA = "camera"
        const val SOURCE_GALLERY = "gallery"
        private const val STATE_IMAGE_URI = "annotation_image_uri"
        private const val STATE_CAMERA_URI = "annotation_camera_uri"
        private const val STATE_PROJECT_ID = "annotation_project_id_state"
        private const val STATE_CONTINUOUS_PLACEMENT = "annotation_continuous_placement"
    }

    private var correctionImage by mutableStateOf<Bitmap?>(null)
    private var correctionResult: CompletableDeferred<PhotoCorrection?>? = null

    private lateinit var annotationView: ImageAnnotationView
    internal val pageState by lazy { AnnotationPageState(quantityUnits(false), quantityUnits(true)) }
    private var cameraUri: Uri? = null
    private var currentImageUri: Uri? = null
    private var currentProjectId: String? = null
    private var currentPhotoAssetId: String? = null
    private var projectLoaded = false
    private var loadingNewImage = false
    private var pendingPhotoProjectId: String? = null
    private var imageJob: Job? = null
    private var editorRevision by mutableStateOf(0)
    private var editorNotice by mutableStateOf(AnnotationNoticeState())
    private var selectionProjection by mutableStateOf<AnnotationSelection?>(null)
    private var editorSession = 1L
    private val projectServices by lazy { ProjectServices.get(this) }
    private val initialMeasurementValues by lazy {
        intent.getFloatArrayExtra(EXTRA_MEASUREMENTS_MM)?.map { it.toDouble() }.orEmpty().asReversed()
    }
    private val measurementScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var measurementJob: Job? = null
    private val measurementServices by lazy { MeasurementServices.get(this) }
    private val measurementService by lazy { measurementServices.service }

    private val galleryLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            loadImage(uri)
        } else {
            editorNotice = AnnotationNoticeState(AnnotationNoticeKind.INFO,
                getString(R.string.annotation_no_image_selected))
        }
    }

    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = cameraUri
        if (success && uri != null) loadImage(uri) else toast(getString(R.string.annotation_no_photo_taken))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        buildInterface()
        pageState.continuousPlacement = savedInstanceState?.getBoolean(STATE_CONTINUOUS_PLACEMENT) ?: false
        currentProjectId = if (savedInstanceState?.getBoolean(STATE_LOADING_IMAGE) == true) null else
            savedInstanceState?.getString(STATE_PROJECT_ID) ?: intent.getStringExtra(EXTRA_PROJECT_ID)
        pendingPhotoProjectId = savedInstanceState?.getString(STATE_PENDING_PROJECT)
        currentPhotoAssetId = savedInstanceState?.getString(EXTRA_PHOTO_ASSET_ID) ?: intent.getStringExtra(EXTRA_PHOTO_ASSET_ID)
        measurementScope.launch {
            projectServices.migrationNotices.collect { pending ->
                if (pending) { toast(getString(R.string.project_migration_notice)); projectServices.acknowledgeMigrationNotice() }
            }
        }
        cameraUri = savedInstanceState?.getString(STATE_CAMERA_URI)?.let(Uri::parse)
        val restoredImageUri = savedInstanceState?.getString(STATE_IMAGE_URI)?.let(Uri::parse)
        if (savedInstanceState?.getBoolean(STATE_LOADING_IMAGE) == true) currentImageUri = restoredImageUri
        when {
            currentProjectId != null -> loadProject(currentProjectId!!)
            restoredImageUri != null -> loadImage(restoredImageUri)
            savedInstanceState == null -> {
                annotationView.post {
                    when (intent.getStringExtra(EXTRA_START_SOURCE)) {
                        SOURCE_CAMERA -> takePhoto()
                        SOURCE_GALLERY -> openGallery()
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        currentImageUri?.let { outState.putString(STATE_IMAGE_URI, it.toString()) }
        cameraUri?.let { outState.putString(STATE_CAMERA_URI, it.toString()) }
        if (!loadingNewImage) currentProjectId?.let { outState.putString(STATE_PROJECT_ID, it) }
        currentPhotoAssetId?.let { outState.putString(EXTRA_PHOTO_ASSET_ID, it) }
        outState.putBoolean(STATE_LOADING_IMAGE, loadingNewImage)
        pendingPhotoProjectId?.let { outState.putString(STATE_PENDING_PROJECT, it) }
        outState.putBoolean(STATE_CONTINUOUS_PLACEMENT, pageState.continuousPlacement)
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        if (::annotationView.isInitialized) annotationView.cancelGesture()
        pageState.closeProperties()
        pageState.cancelMeasurementWait()
        finishDistanceEditing()
        saveProject()
        super.onPause()
    }

    private fun saveProject() {
        if (!projectLoaded || !annotationView.hasImage()) return
        val id = currentProjectId ?: return
        val assetId = currentPhotoAssetId ?: return
        try {
            val pending = projectServices.saveAnnotation(id, assetId, annotationView.snapshotDocument())
            measurementScope.launch {
                try { pending.await() }
                catch (failure: CancellationException) { throw failure }
                catch (_: Exception) { projectServices.acknowledgeError(); toast(getString(R.string.project_storage_failed)) }
            }
        } catch (_: Exception) { toast(getString(R.string.project_storage_failed)) }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    override fun onStart() {
        super.onStart()
        measurementJob = measurementScope.launch {
            measurementService.records.collect {
                handleMeasurementSnapshot(measurementService.newestFirst())
            }
        }
    }

    override fun onStop() {
        measurementJob?.cancel()
        measurementJob = null
        super.onStop()
    }

    private fun annotationLabels(): AnnotationEditorLabels = AnnotationEditorLabels(
        toolLabels = mapOf(
            AnnotationMode.MOVE to getString(R.string.annotation_tool_select),
            AnnotationMode.DIMENSION to getString(R.string.annotation_tool_dimension),
            AnnotationMode.TEXT to getString(R.string.annotation_tool_text),
            AnnotationMode.ANGLE to getString(R.string.annotation_tool_angle),
            AnnotationMode.AREA to getString(R.string.annotation_tool_area),
        ),
        toolDescriptions = mapOf(
            AnnotationMode.MOVE to getString(R.string.annotation_tool_move),
            AnnotationMode.DIMENSION to getString(R.string.annotation_tool_dimension),
            AnnotationMode.TEXT to getString(R.string.annotation_tool_text),
            AnnotationMode.ANGLE to getString(R.string.annotation_tool_angle),
            AnnotationMode.AREA to getString(R.string.annotation_tool_area),
        ),
        toolHints = mapOf(
            AnnotationMode.MOVE to getString(R.string.annotation_move_mode_hint),
            AnnotationMode.DIMENSION to getString(R.string.annotation_dimension_mode_hint),
            AnnotationMode.TEXT to getString(R.string.annotation_text_mode_hint),
            AnnotationMode.ANGLE to getString(R.string.annotation_angle_mode_hint),
            AnnotationMode.AREA to getString(R.string.annotation_area_mode_hint),
        ),
        selectionLabels = mapOf(
            AnnotationKind.DIMENSION to getString(R.string.annotation_tool_dimension),
            AnnotationKind.TEXT to getString(R.string.annotation_tool_text),
            AnnotationKind.ANGLE to getString(R.string.annotation_tool_angle),
            AnnotationKind.AREA to getString(R.string.annotation_tool_area),
        ),
        waitingMeasurement = getString(R.string.annotation_waiting_measurement),
        anglePoints = { getString(R.string.annotation_angle_points_status, it) },
        areaPoints = { getString(R.string.annotation_area_pending, it) },
        back = getString(R.string.annotation_back),
        undo = getString(R.string.annotation_undo),
        redo = getString(R.string.annotation_redo),
        more = getString(R.string.annotation_more),
        share = getString(R.string.annotation_share),
        saveAlbum = getString(R.string.annotation_save_gallery),
        help = getString(R.string.annotation_help),
        helpMessage = getString(R.string.annotation_help_message),
        statusDetail = getString(R.string.annotation_status_detail),
        close = getString(R.string.annotation_status_close),
        properties = getString(R.string.annotation_properties),
        deleteSelected = getString(R.string.annotation_delete_selected),
        finish = getString(R.string.annotation_finish),
        cancel = getString(R.string.action_cancel),
        placement = getString(R.string.annotation_placement_mode),
        single = getString(R.string.annotation_placement_single),
        continuous = getString(R.string.annotation_placement_continuous),
    )

    private fun propertyLabels(draft: AnnotationPropertyDraft): AnnotationPropertyPanelLabels {
        val original = draft.original
        val title = when (original) {
            is DimensionAnnotation -> getString(R.string.annotation_dimension_properties)
            is TextAnnotation -> getString(R.string.annotation_tool_text)
            is AngleAnnotation -> getString(R.string.annotation_tool_angle)
            is AreaAnnotation -> getString(R.string.annotation_tool_area)
        }
        return AnnotationPropertyPanelLabels(
            title = title,
            apply = getString(R.string.annotation_apply),
            cancel = getString(R.string.action_cancel),
            textHint = getString(R.string.annotation_text_input),
            angleHint = getString(R.string.annotation_angle_input),
            degree = getString(R.string.annotation_degree),
            distanceHint = getString(R.string.annotation_distance_input),
            areaHint = getString(R.string.annotation_area_input),
            distanceUnit = getString(R.string.annotation_distance_unit),
            areaUnit = getString(R.string.annotation_area_unit),
            style = AnnotationStyleLabels(
                getString(R.string.annotation_style_size),
                resources.getStringArray(R.array.annotation_style_sizes).toList(),
                getString(R.string.annotation_style_background),
                getString(R.string.annotation_style_thickness),
                resources.getStringArray(R.array.annotation_style_thicknesses).toList(),
            ),
            color = getString(R.string.annotation_style_color),
            customColor = CustomColorLabels(
                getString(R.string.annotation_custom_color), getString(R.string.annotation_color_hex),
                getString(R.string.annotation_color_wheel), getString(R.string.annotation_color_brightness),
                getString(R.string.annotation_color_apply), getString(R.string.annotation_color_cancel)),
            receiveNextMeasurement = getString(R.string.annotation_wait_measurement),
            cancelWaiting = getString(R.string.annotation_cancel_waiting),
            useLast = getString(R.string.annotation_use_last),
            recentMeasurements = getString(R.string.annotation_recent_measurements),
            deletePoint = getString(R.string.annotation_delete_area_point),
            insertPoint = getString(R.string.annotation_insert_area_point),
        )
    }

    private fun colorOptions(): List<ColorOption> = listOf(
        ColorOption(resources.getColor(R.color.annotation_color_red, theme), getString(R.string.annotation_color_red)),
        ColorOption(resources.getColor(R.color.annotation_tool_active, theme), getString(R.string.annotation_color_green)),
        ColorOption(resources.getColor(R.color.annotation_color_blue, theme), getString(R.string.annotation_color_blue)),
        ColorOption(resources.getColor(R.color.annotation_color_orange, theme), getString(R.string.annotation_color_orange)),
        ColorOption(resources.getColor(R.color.annotation_color_black, theme), getString(R.string.annotation_color_black)),
    )

    private fun buildInterface() {
        annotationView = ImageAnnotationView(this).apply {
            onMessage = { notice ->
                editorNotice = AnnotationNoticeState(
                    if (notice.error) AnnotationNoticeKind.ERROR else AnnotationNoticeKind.INFO, notice.text)
                if (notice.showToast) toast(notice.text)
                editorRevision++
            }
            onSelectionChanged = { selection -> showSelection(selection) }
            onAnnotationCreated = { mode -> handleAnnotationCreated(mode) }
            onCanvasTouched = {
                finishDistanceEditing()
                if (pageState.propertiesOpen) {
                    pageState.closeProperties()
                    editorRevision++
                }
            }
            onManipulationStarted = {
                finishDistanceEditing()
                if (pageState.propertiesOpen) {
                    pageState.closeProperties()
                    editorRevision++
                }
            }
            onEditorChanged = { editorRevision++ }
        }
        updateRecentMeasurements(availableMeasurements())

        val root = FrameLayout(this).apply {
            setPadding(0, 0, 0, dp(10))
            setBackgroundColor(Color.WHITE)
        }
        root.addView(ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MaterialTheme(colorScheme = appLightColorScheme()) {
                    val correcting = correctionImage
                    if (correcting != null) {
                        val previewSource = remember(correcting) {
                            val scale = minOf(1.0, 700.0 / maxOf(correcting.width, correcting.height))
                            if (scale < 1) Bitmap.createScaledBitmap(correcting, maxOf(2, (correcting.width * scale).toInt()), maxOf(2, (correcting.height * scale).toInt()), true) else correcting
                        }
                        androidx.compose.ui.window.Dialog(onDismissRequest = {}, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false)) {
                            MaterialTheme {
                                androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                                    com.example.boschlaser.ui.PhotoCorrectionScreen(correcting.asImageBitmap(),
                                        com.example.boschlaser.ui.PhotoCorrectionLabels(
                                            getString(R.string.photo_correction_title), getString(R.string.photo_correction_hint),
                                            getString(R.string.photo_correction_lens), getString(R.string.photo_correction_reset),
                                            getString(R.string.photo_correction_original), getString(R.string.photo_correction_apply),
                                            getString(R.string.photo_correction_error), getString(R.string.photo_correction_horizontal),
                                            getString(R.string.photo_correction_vertical), getString(R.string.photo_correction_rotation),
                                            getString(R.string.photo_correction_quad), getString(R.string.photo_correction_manual),
                                            getString(R.string.photo_correction_edit), getString(R.string.photo_correction_preview),
                                            getString(R.string.photo_correction_width), getString(R.string.photo_correction_height),
                                            getString(R.string.photo_correction_drag), getString(R.string.photo_correction_invalid),
                                            getString(R.string.photo_correction_dimensions)),
                                        render = { settings, maximum -> withContext(Dispatchers.Default) {
                                            val result = correctBitmap(previewSource, settings, maximum)
                                            result.asImageBitmap()
                                        } }, onDone = { correctionResult?.complete(it) })
                                }
                            }
                        }
                    }
                    val revision = editorRevision
                    val acquisitionStatus by measurementServices.acquisition.status.collectAsState()
                    val overflowCount by measurementServices.acquisition.overflowCount.collectAsState()
                    LaunchedEffect(measurementServices.acquisition) {
                        measurementServices.acquisition.outcomes.collect { outcome ->
                            handleAcquisitionOutcome(outcome)
                        }
                    }
                    LaunchedEffect(acquisitionStatus.phase, acquisitionStatus.session) {
                        if (pageState.waitingForMeasurement) {
                            val key = pageState.measurementWait.key
                            if (acquisitionStatus.phase != MeasurementConnectionPhase.READY ||
                                key?.connectionSession != acquisitionStatus.session) {
                                pageState.cancelMeasurementWait()
                                editorNotice = AnnotationNoticeState(AnnotationNoticeKind.ERROR,
                                    getString(R.string.sketch_wait_target_invalid))
                                editorRevision++
                            }
                        }
                    }
                    LaunchedEffect(overflowCount) {
                        if (pageState.waitingForMeasurement) handleMeasurementUpdate(pageState.onMeasurementOverflow(overflowCount))
                    }
                    val labels = remember { annotationLabels() }
                    val selectedAnnotation = annotationView.selectedCoreAnnotation()
                    val draft = pageState.propertyDraft
                    val projection = projectAnnotationChrome(AnnotationChromeInput(
                        mode = pageState.mode,
                        selectionKind = selectedAnnotation?.kind,
                        pendingAreaPoints = annotationView.editorState().creation.areaPoints.size,
                        pendingAnglePoints = annotationView.editorState().creation.anglePoints.size,
                        dimensionPlacementActive = annotationView.editorState().creation.dimension != null,
                        waitingForMeasurement = pageState.waitingForMeasurement,
                        notice = editorNotice,
                        continuousPlacement = pageState.continuousPlacement,
                        dragActive = annotationView.editorState().drag != null,
                        propertyPanelOpen = pageState.propertiesOpen,
                        propertyDraftDirty = draft?.hasChanges(pageState.units) == true,
                        canUndoDocument = annotationView.canUndo(),
                        canRedoDocument = annotationView.canRedo(),
                        strings = labels.chromeStrings(),
                    ))
                    // Reference revision so editor-driven changes repaint chrome state.
                    @Suppress("UNUSED_VARIABLE") val observedRevision = revision
                    AnnotationScreen(
                        background = colorResource(R.color.white),
                        modifier = Modifier.fillMaxSize(),
                        topBar = {
                            AnnotationTopBar(
                                mode = pageState.mode,
                                projection = projection,
                                labels = labels,
                                onBack = { finish() },
                                onUndo = ::undoAction,
                                onRedo = ::redoAction,
                                onShare = ::shareToWeChat,
                                onSaveAlbum = ::saveToGallery,
                            )
                        },
                        contextBar = if (projection.showContext) {
                            {
                                AnnotationBottomContext(
                                    projection = projection,
                                    labels = labels,
                                    continuousPlacement = pageState.continuousPlacement,
                                    onContinuousPlacementChange = { pageState.continuousPlacement = it; editorRevision++ },
                                    onProperties = ::openProperties,
                                    onDeleteSelected = ::deleteSelectedAnnotation,
                                    onFinish = ::finishCurrentPlacement,
                                    onCancelPlacement = { setEditorMode(AnnotationMode.MOVE) },
                                )
                            }
                        } else null,
                        canvas = { AndroidView(factory = { annotationView }, modifier = Modifier.fillMaxSize()) },
                        bottomBar = {
                            AnnotationBottomTools(pageState.mode, labels, onTool = { setEditorMode(it) })
                        },
                        bottomInput = if (projection.showBottomInput && draft != null) {
                            {
                                AnnotationPropertyPanel(
                                    draft = draft,
                                    units = pageState.units,
                                    labels = propertyLabels(draft),
                                    colorOptions = colorOptions(),
                                    onDraftChange = ::onPropertyDraftChange,
                                    onApply = ::applyPropertyDraft,
                                    onCancel = ::cancelPropertyDraft,
                                    measurementState = if (draft.original is DimensionAnnotation) {
                                        AnnotationMeasurementPanelState(
                                            waiting = pageState.waitingForMeasurement,
                                            waitingLabel = getString(R.string.annotation_waiting_measurement),
                                            errorText = pageState.measurementError,
                                        )
                                    } else null,
                                    recentMeasurements = pageState.recentMeasurements,
                                    onStartMeasurementWait = ::startMeasurementWait,
                                    onCancelMeasurementWait = { pageState.cancelMeasurementWait(); editorRevision++ },
                                    onUseMeasurement = ::useRecentMeasurement,
                                    areaPointIndex = if (draft.original is AreaAnnotation) annotationView.selectedPointIndex() else null,
                                    onDeleteAreaPoint = ::deleteSelectedAreaPoint,
                                    onInsertAreaPoint = ::insertSelectedAreaPoint,
                                    onUnitRejected = { toast(getString(R.string.annotation_unit_invalid)) },
                                )
                            }
                        } else null,
                    )
                }
            }
        }, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        applyWindowInsets(root)
    }

    private fun showSelection(selection: AnnotationSelection?) {
        selectionProjection = selection
        if (!::annotationView.isInitialized) return
        val selectedId = annotationView.selectedCoreAnnotation()?.id
        val openId = pageState.propertyDraft?.annotationId
        if (pageState.propertiesOpen && (selectedId == null || openId != selectedId)) {
            pageState.closeProperties()
            finishDistanceEditing()
        }
        editorRevision++
    }

    private fun quantityUnits(area: Boolean) = resources.getStringArray(
        if (area) R.array.annotation_area_units else R.array.annotation_distance_units).toList()

    private fun setEditorMode(mode: AnnotationMode, preserveSelection: Boolean = false) {
        val changed = pageState.mode != mode
        if (pageState.propertiesOpen) {
            pageState.closeProperties()
            finishDistanceEditing()
        }
        pageState.cancelMeasurementWait()
        pageState.mode = mode
        annotationView.setMode(mode, preserveSelection)
        if (changed) editorNotice = AnnotationNoticeState()
        editorRevision++
    }

    private fun finishCurrentPlacement() {
        if (pageState.mode == AnnotationMode.AREA) {
            annotationView.finishArea()
        } else {
            setEditorMode(AnnotationMode.MOVE, preserveSelection = true)
        }
    }

    private fun handleAnnotationCreated(mode: AnnotationMode) {
        if (!pageState.completePlacement(mode)) {
            editorNotice = AnnotationNoticeState()
            editorRevision++
            return
        }
        setEditorMode(AnnotationMode.MOVE, preserveSelection = true)
        editorNotice = AnnotationNoticeState(AnnotationNoticeKind.CREATED,
            getString(R.string.annotation_single_placement_completed_hint))
        editorRevision++
    }

    private fun undoAction() {
        val draft = pageState.propertyDraft
        val projection = projectAnnotationChrome(AnnotationChromeInput(
            mode = pageState.mode,
            selectionKind = annotationView.selectedCoreAnnotation()?.kind,
            pendingAreaPoints = annotationView.editorState().creation.areaPoints.size,
            pendingAnglePoints = annotationView.editorState().creation.anglePoints.size,
            dimensionPlacementActive = annotationView.editorState().creation.dimension != null,
            waitingForMeasurement = pageState.waitingForMeasurement,
            notice = editorNotice,
            continuousPlacement = pageState.continuousPlacement,
            dragActive = annotationView.editorState().drag != null,
            propertyPanelOpen = pageState.propertiesOpen,
            propertyDraftDirty = draft?.hasChanges(pageState.units) == true,
            canUndoDocument = annotationView.canUndo(),
            canRedoDocument = annotationView.canRedo(),
            strings = annotationLabels().chromeStrings(),
        ))
        when (projection.undoAction) {
            com.example.boschlaser.ui.AnnotationUndoAction.DISCARD_DRAFT -> {
                cancelPropertyDraft()
            }
            com.example.boschlaser.ui.AnnotationUndoAction.CANCEL_GESTURE -> {
                annotationView.cancelGesture()
                editorNotice = AnnotationNoticeState()
            }
            com.example.boschlaser.ui.AnnotationUndoAction.PENDING_POINT -> {
                annotationView.undo()
                editorNotice = AnnotationNoticeState()
            }
            com.example.boschlaser.ui.AnnotationUndoAction.HISTORY -> {
                annotationView.undo()
                editorNotice = AnnotationNoticeState()
            }
            com.example.boschlaser.ui.AnnotationUndoAction.NONE -> Unit
        }
        editorRevision++
    }

    private fun redoAction() {
        if (pageState.propertiesOpen || pageState.waitingForMeasurement) return
        if (annotationView.redo()) {
            editorNotice = AnnotationNoticeState()
            editorRevision++
        }
    }

    private fun openProperties() {
        val selected = annotationView.selectedCoreAnnotation()
        if (pageState.mode != AnnotationMode.MOVE || selected == null) {
            toast(getString(R.string.annotation_selection_required))
            return
        }
        pageState.openProperties(selected)
        editorRevision++
    }

    private fun cancelPropertyDraft() {
        pageState.closeProperties()
        finishDistanceEditing()
        editorRevision++
    }

    private fun onPropertyDraftChange(updated: AnnotationPropertyDraft) {
        val old = pageState.propertyDraft ?: return
        if (updated.quantityText != old.quantityText || updated.unitIndex != old.unitIndex) {
            if (pageState.waitingForMeasurement) pageState.cancelMeasurementWait()
            pageState.measurementError = null
        }
        pageState.updateDraft(updated)
        editorRevision++
    }

    private fun applyPropertyDraft() {
        val selectedId = annotationView.selectedCoreAnnotation()?.id
        val result = pageState.applyDraft(annotationView.snapshotDocument(), selectedId) { draft, session ->
            annotationView.applyPropertyDraft(draft, session, pageState.units)
        }
        when (result) {
            AnnotationDraftApplyResult.APPLIED, AnnotationDraftApplyResult.UNCHANGED -> {
                finishDistanceEditing()
                editorNotice = AnnotationNoticeState()
            }
            AnnotationDraftApplyResult.REJECTED -> toast(getString(R.string.annotation_apply_failed))
            null -> Unit
        }
        editorRevision++
    }

    private fun deleteSelectedAnnotation() {
        if (!annotationView.deleteSelected()) {
            toast(getString(R.string.annotation_selection_required))
        }
        editorRevision++
    }

    private fun deleteSelectedAreaPoint() {
        if (!annotationView.deleteSelectedAreaPoint()) {
            toast(getString(R.string.annotation_area_point_delete_failed))
        } else {
            pageState.closeProperties()
            finishDistanceEditing()
        }
        editorRevision++
    }

    private fun insertSelectedAreaPoint() {
        if (!annotationView.insertSelectedAreaPoint()) {
            toast(getString(R.string.annotation_area_point_delete_failed))
        } else {
            pageState.closeProperties()
            finishDistanceEditing()
        }
        editorRevision++
    }

    private fun startMeasurementWait() {
        val draft = pageState.propertyDraft
        val annotation = draft?.original as? DimensionAnnotation
        val projectId = currentProjectId
        val assetId = currentPhotoAssetId
        val status = measurementServices.acquisition.status.value
        if (draft == null || annotation == null || projectId == null || assetId == null ||
            status.phase != MeasurementConnectionPhase.READY || status.session <= 0L) {
            pageState.measurementError = getString(R.string.sketch_measurement_wait_unavailable)
            editorRevision++
            return
        }
        val key: AnnotationMeasurementKey = annotationMeasurementKey(
            projectId, assetId, draft.annotationId, editorSession, status.session,
            measurementServices.acquisition.currentSequence())
        val knownIds = measurementService.newestFirst().map { it.measurement.id }
        pageState.startMeasurementWait(key, knownIds, measurementServices.acquisition.overflowCount.value)
        pageState.measurementError = if (pageState.waitingForMeasurement) null
        else getString(R.string.sketch_measurement_wait_unavailable)
        editorRevision++
    }

    private fun useRecentMeasurement(item: AnnotationRecentMeasurement) {
        if (!pageState.fillDraftWithMeasurement(item.valueMm, formatAnnotationMillimeters(item.valueMm))) return
        pageState.cancelMeasurementWait()
        pageState.measurementError = null
        editorNotice = AnnotationNoticeState(AnnotationNoticeKind.APPLIED,
            getString(R.string.sketch_measurement_received))
        editorRevision++
    }

    private fun handleAcquisitionOutcome(outcome: com.example.boschlaser.shared.measurement.MeasurementAcquisitionOutcome) {
        val update = pageState.onMeasurementOutcome(outcome,
            measurementServices.acquisition.overflowCount.value)
        handleMeasurementUpdate(update)
    }

    private fun handleMeasurementUpdate(update: AnnotationMeasurementWaitUpdate) {
        val value = update.receivedValueMm
        if (value != null) {
            val display = formatAnnotationMillimeters(value)
            if (pageState.fillDraftWithMeasurement(value, display)) {
                pageState.measurementError = null
                editorNotice = AnnotationNoticeState(AnnotationNoticeKind.APPLIED,
                    getString(R.string.sketch_measurement_received))
            } else {
                pageState.cancelMeasurementWait()
            }
            editorRevision++
            return
        }
        val error = update.error
        if (error != null) {
            val message = waitErrorText(error)
            pageState.measurementError = message
            editorNotice = AnnotationNoticeState(AnnotationNoticeKind.ERROR, message)
            editorRevision++
        }
    }

    private fun waitErrorText(error: DimensionWaitError): String = when (error) {
        DimensionWaitError.SAVE_FAILED -> getString(R.string.sketch_measurement_wait_save_failed)
        DimensionWaitError.INVALID_VALUE -> getString(R.string.sketch_measurement_wait_invalid_value)
        DimensionWaitError.BUFFER_OVERFLOW -> getString(R.string.sketch_measurement_wait_overflow)
    }

    private fun selectMarkColor(color: Int) {
        pageState.updateColor(color) { annotationView.updateSelectedColor(it) }
    }

    private fun dismissSelectionPanel() {
        if (!pageState.propertiesOpen) return
        finishDistanceEditing()
        pageState.closeProperties()
        editorRevision++
    }

    private fun finishDistanceEditing() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(window.decorView.windowToken, 0)
    }

    private fun updateRecentMeasurements(values: List<AnnotationRecentMeasurement>) {
        pageState.updateRecentMeasurements(values)
    }

    private fun handleMeasurementSnapshot(records: List<MeasurementRecord>) {
        updateRecentMeasurements(recentMeasurementsFrom(records))
    }

    private fun applyRecentMeasurement(index: Int) {
        pageState.recentMeasurements.getOrNull(index)?.let(::useRecentMeasurement)
    }

    override fun onDestroy() {
        measurementScope.cancel()
        super.onDestroy()
    }

    private fun availableMeasurements(): List<AnnotationRecentMeasurement> =
        recentMeasurementsFrom(measurementService.newestFirst())

    private fun recentMeasurementsFrom(records: List<MeasurementRecord>): List<AnnotationRecentMeasurement> {
        val fromRecords = records.take(3).map {
            AnnotationRecentMeasurement(it.measurement.id,
                "${formatAnnotationMillimeters(it.measurement.valueMm)} mm", it.measurement.valueMm)
        }
        if (fromRecords.isNotEmpty()) return fromRecords
        return initialMeasurementValues.take(3).mapIndexed { index, value ->
            AnnotationRecentMeasurement("intent-$index", "${formatAnnotationMillimeters(value)} mm", value)
        }
    }

    private fun shareToWeChat() {
        val result = annotationView.exportBitmap() ?: run {
            toast(getString(R.string.annotation_photo_required))
            return
        }
        editorNotice = AnnotationNoticeState(AnnotationNoticeKind.INFO, getString(R.string.annotation_share_preparing))
        Thread {
            val sharedUri = runCatching {
                val directory = File(cacheDir, "shared").apply { mkdirs() }
                val file = File(directory, "LaserSketch-share.png")
                FileOutputStream(file).use { stream ->
                    check(result.compress(Bitmap.CompressFormat.PNG, 100, stream))
                }
                FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            }
            result.recycle()
            runOnUiThread {
                sharedUri.onSuccess { uri ->
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri(getString(R.string.annotation_share_clip_label), uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        setPackage("com.tencent.mm")
                    }
                    try {
                        startActivity(shareIntent)
                        editorNotice = AnnotationNoticeState(AnnotationNoticeKind.INFO,
                            getString(R.string.annotation_share_select_wechat))
                    } catch (_: ActivityNotFoundException) {
                        editorNotice = AnnotationNoticeState(AnnotationNoticeKind.ERROR,
                            getString(R.string.annotation_share_wechat_missing))
                        toast(getString(R.string.annotation_share_install_wechat))
                    }
                }.onFailure {
                    editorNotice = AnnotationNoticeState(AnnotationNoticeKind.ERROR,
                        getString(R.string.annotation_share_generation_error, it.message))
                    toast(getString(R.string.annotation_share_generation_failed))
                }
            }
        }.start()
    }

    private fun saveToGallery() {
        val result = annotationView.exportBitmap() ?: run {
            toast(getString(R.string.annotation_photo_required))
            return
        }
        editorNotice = AnnotationNoticeState(AnnotationNoticeKind.INFO, getString(R.string.annotation_gallery_saving))
        Thread {
            var imageUri: Uri? = null
            val saved = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "LaserSketch-${fileTime()}.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LaserSketch")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                imageUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error(getString(R.string.annotation_gallery_create_failed))
                contentResolver.openOutputStream(imageUri!!)?.use { stream ->
                    check(result.compress(Bitmap.CompressFormat.PNG, 100, stream))
                } ?: error(getString(R.string.annotation_gallery_write_failed))
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                contentResolver.update(imageUri!!, values, null, null)
            }
            result.recycle()
            if (saved.isFailure) imageUri?.let { contentResolver.delete(it, null, null) }
            runOnUiThread {
                saved.onSuccess {
                    editorNotice = AnnotationNoticeState(AnnotationNoticeKind.INFO,
                        getString(R.string.annotation_gallery_saved_hint))
                    toast(getString(R.string.annotation_gallery_saved))
                }.onFailure {
                    editorNotice = AnnotationNoticeState(AnnotationNoticeKind.ERROR,
                        getString(R.string.annotation_gallery_error, it.message))
                    toast(getString(R.string.annotation_gallery_failed))
                }
            }
        }.start()
    }

    private fun takePhoto() {
        val directory = File(cacheDir, "camera").apply { mkdirs() }
        val file = File.createTempFile("glm-photo-", ".jpg", directory)
        cameraUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        cameraLauncher.launch(cameraUri)
    }

    private fun openGallery() {
        editorNotice = AnnotationNoticeState(AnnotationNoticeKind.INFO, getString(R.string.annotation_choose_photo_hint))
        galleryLauncher.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            },
        )
    }

    private fun loadImage(uri: Uri) {
        annotationView.cancelGesture()
        pageState.closeProperties()
        pageState.cancelMeasurementWait()
        saveProject()
        imageJob?.cancel()
        val reservedId = if (currentImageUri == uri) pendingPhotoProjectId else null
        pendingPhotoProjectId = reservedId ?: java.util.UUID.randomUUID().toString()
        val newProjectId = requireNotNull(pendingPhotoProjectId)
        currentImageUri = uri
        loadingNewImage = true
        projectLoaded = false
        annotationView.isEnabled = false
        showSelection(null)
        editorNotice = AnnotationNoticeState(AnnotationNoticeKind.INFO, getString(R.string.project_photo_loading))
        imageJob = measurementScope.launch {
            var bitmap: Bitmap? = null
            var transferred = false
            try {
                bitmap = withContext(Dispatchers.IO) { AndroidPhotoCodec.read(contentResolver, uri) }
                val result = CompletableDeferred<PhotoCorrection?>()
                correctionResult = result
                correctionImage = bitmap
                val settings = try { result.await() } finally { correctionImage = null; correctionResult = null }
                if (settings != null) {
                    val original = requireNotNull(bitmap)
                    bitmap = withContext(Dispatchers.Default) { correctBitmap(original, settings, 3000) }
                    original.recycle()
                }
                val jpeg = withContext(Dispatchers.IO) { AndroidPhotoCodec.jpeg(requireNotNull(bitmap)) }
                val image = requireNotNull(bitmap)
                val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
                val project = projectServices.createAnnotation(getString(R.string.project_photo_default_name, date), jpeg, image.width, image.height, newProjectId).await()
                val photo = projectServices.loadAnnotation(project.manifest.projectId).await() ?: throw NoSuchElementException()
                val storedImage = withContext(Dispatchers.IO) {
                    val stored = AndroidPhotoCodec.decode(photo.bytes) ?: throw IllegalArgumentException()
                    bitmap?.recycle()
                    bitmap = stored
                    stored
                }
                val document = photo.project.annotations.getValue(photo.assetId)
                pendingPhotoProjectId = null
                currentProjectId = project.manifest.projectId
                currentPhotoAssetId = document.photoAssetId
                editorSession += 1
                pageState.resetSession()
                annotationView.setBitmap(storedImage)
                annotationView.restoreDocument(document)
                setEditorMode(AnnotationMode.MOVE)
                editorNotice = AnnotationNoticeState(AnnotationNoticeKind.INFO, getString(R.string.project_photo_created))
                transferred = true
                projectLoaded = true
                loadingNewImage = false
                annotationView.isEnabled = true
                editorRevision++
            } catch (failure: CancellationException) { throw failure }
            catch (_: Exception) {
                loadingNewImage = false
                pendingPhotoProjectId = null
                projectLoaded = currentProjectId != null && currentPhotoAssetId != null && annotationView.hasImage()
                annotationView.isEnabled = true
                currentImageUri = null
                projectServices.acknowledgeError()
                editorNotice = AnnotationNoticeState(AnnotationNoticeKind.ERROR,
                    getString(R.string.project_photo_read_failed))
                toast(getString(R.string.project_photo_read_failed))
                editorRevision++
            } finally { if (!transferred) bitmap?.recycle() }
        }
    }

    private fun loadProject(projectId: String) {
        annotationView.cancelGesture()
        pageState.closeProperties()
        pageState.cancelMeasurementWait()
        imageJob?.cancel()
        loadingNewImage = false
        projectLoaded = false
        annotationView.isEnabled = false
        editorNotice = AnnotationNoticeState(AnnotationNoticeKind.INFO, getString(R.string.project_photo_opening))
        imageJob = measurementScope.launch {
            var bitmap: Bitmap? = null
            var transferred = false
            try {
                val photo = projectServices.loadAnnotation(projectId, currentPhotoAssetId).await() ?: throw NoSuchElementException()
                withContext(Dispatchers.IO) { bitmap = AndroidPhotoCodec.decode(photo.bytes) ?: throw IllegalArgumentException() }
                currentProjectId = photo.project.manifest.projectId
                currentPhotoAssetId = photo.assetId
                editorSession += 1
                pageState.resetSession()
                annotationView.setBitmap(requireNotNull(bitmap))
                annotationView.restoreDocument(photo.project.annotations.getValue(photo.assetId))
                setEditorMode(AnnotationMode.MOVE)
                editorNotice = AnnotationNoticeState(AnnotationNoticeKind.INFO,
                    getString(R.string.project_photo_opened, photo.project.manifest.name))
                transferred = true
                projectLoaded = true
                annotationView.isEnabled = true
                editorRevision++
            } catch (failure: CancellationException) { throw failure }
            catch (_: Exception) { projectServices.acknowledgeError(); toast(getString(R.string.project_open_failed)); finish() }
            finally { if (!transferred) bitmap?.recycle() }
        }
    }

    private suspend fun correctBitmap(image: Bitmap, settings: PhotoCorrection, maximum: Int): Bitmap {
        val correctionContext = currentCoroutineContext()
        val scale = minOf(1.0, maximum.toDouble() / maxOf(image.width, image.height))
        val source = if (scale < 1) Bitmap.createScaledBitmap(image, maxOf(2, (image.width * scale).toInt()), maxOf(2, (image.height * scale).toInt()), true) else image
        try {
            val pixels = IntArray(source.width * source.height)
            source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
            val result = com.example.boschlaser.shared.annotation.correctPhoto(pixels, source.width, source.height, settings, maximum, checkCancelled = { correctionContext.ensureActive() })
            return Bitmap.createBitmap(result.pixels, result.width, result.height, Bitmap.Config.ARGB_8888)
        } finally { if (source !== image) source.recycle() }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun applyWindowInsets(root: android.view.View) {
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, max(dp(10), bars.bottom))
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    private fun fileTime(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
}
