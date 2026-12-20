@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.boschlaser.ui

import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import com.example.boschlaser.shared.annotation.*
import com.example.boschlaser.shared.annotation.Annotation as Mark
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.measurement.MeasurementAcquisitionOutcome
import com.example.boschlaser.shared.measurement.MeasurementConnectionPhase
import com.example.boschlaser.shared.model.Project
import platform.Foundation.*
import platform.UIKit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

/** Formal export draws the full decoded source image first, then confirmed annotations only. */
internal fun renderAnnotatedPhotoExport(source: ImageBitmap, document: AnnotationDocument,
    style: AnnotationSceneStyle, painter: AnnotationTextPainter, labels: AnnotationSceneLabels): ByteArray {
    val width = source.width
    val height = source.height
    val output = ImageBitmap(width, height)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(output), Size(width.toFloat(), height.toFloat())) {
        drawImage(source)
        drawAnnotationScene(document, PhotoDrawingViewport(0.0, 0.0, width.toDouble(), height.toDouble()),
            maxOf(1.0, width / 500.0), AnnotationSceneState(), style, painter, labels,
            showControls = false, showPreviews = false)
    }
    return png(output)
}

private var iosAnnotationEditorSession = 0L

@Composable
internal fun IosAnnotation(project: Project, assetId: String, platform: IosPlatform, services: IosAppServices, isNewPhoto: Boolean,
    save: (AnnotationDocument, Boolean) -> Unit) {
    val editor = remember { AnnotationEditor(project.annotations.getValue(assetId)).apply {
        setMode(AnnotationMode.MOVE)
    } }
    val editorSession = remember { ++iosAnnotationEditorSession }
    var pageSession by remember { mutableLongStateOf(1L) }
    var loaded by remember { mutableStateOf(false) }
    val image by produceState<ImageBitmap?>(null, assetId) {
        value = withContext(Dispatchers.Default) { runCatching { decodePhoto(services.store.asset(project, assetId)) }.getOrNull() }
        loaded = true
    }
    val bitmap = image
    if (bitmap == null) {
        Column(Modifier.safeDrawingPadding()) {
            if (loaded) Text(label("photo_error")) else CircularProgressIndicator()
            TextButton(onClick = { save(editor.document, true) }) { Text(label("back")) }
        }
        return
    }
    val density = LocalDensity.current.density.toDouble()
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val painter = rememberIosTextPainter()
    val defaults = services.preferences
    var continuous by remember { mutableStateOf(defaults.boolForKey("annotationContinuous")) }
    var revision by remember { mutableIntStateOf(0) }
    var viewportState by remember { mutableStateOf(PhotoViewportState()) }
    var magnifier by remember { mutableStateOf<Vec2?>(null) }
    var propertiesOpen by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<AnnotationPropertyDraft?>(null) }
    var notice by remember { mutableStateOf(AnnotationNoticeState()) }
    var waitState by remember { mutableStateOf(AnnotationMeasurementWaitState()) }
    var measurementError by remember { mutableStateOf<String?>(null) }
    val records by services.measurements.records.collectAsState()
    val deviceStatus by services.acquisition.status.collectAsState()
    val overflowCount by services.acquisition.overflowCount.collectAsState()
    val photoSize = Vec2(bitmap.width.toDouble(), bitmap.height.toDouble())
    val style = remember(colors) { AnnotationSceneStyle(AnnotationControlStyle(colors.primary, colors.surface, colors.tertiary), colors.surface.copy(alpha = 225 / 255f), colors.primary) }
    val labels = remember { AnnotationSceneLabels(label("text_placeholder"), { label("angle_value").replace("%s", it) }) }
    val units = AnnotationPropertyUnits(
        (0..2).map { label(listOf("unit_mm", "unit_cm", "unit_m")[it]) },
        (0..2).map { label(listOf("unit_mm2", "unit_cm2", "unit_m2")[it]) },
    )
    val recent = remember(records) {
        records.asReversed().take(3).map {
            AnnotationRecentMeasurement(it.measurement.id, millimeters(it.measurement.valueMm), it.measurement.valueMm)
        }
    }
    fun update() { revision++ }

    fun cancelWait() {
        waitState = cancelAnnotationMeasurementWait(waitState)
        measurementError = null
    }
    fun discardDraft() {
        propertiesOpen = false
        draft = null
        cancelWait()
        focus.clearFocus()
    }
    fun cancelTransient() {
        editor.cancelEdit(); editor.cancelDimension(); magnifier = null
        discardDraft()
        waitState = clearAnnotationMeasurementWait()
        measurementError = null
    }
    fun updateMark(mark: Mark): Boolean = editor.execute(UpdateAnnotationCommand(mark))
    fun fillDraftMeasurement(valueMm: Double) {
        val current = draft ?: return
        if (current.original !is DimensionAnnotation) return
        draft = current.withMeasurement(valueMm, decimal(valueMm))
        measurementError = null
    }
    fun waitErrorText(error: DimensionWaitError): String = when (error) {
        DimensionWaitError.SAVE_FAILED -> label("wait_save_failed")
        DimensionWaitError.INVALID_VALUE -> label("wait_invalid_value")
        DimensionWaitError.BUFFER_OVERFLOW -> label("wait_overflow")
    }
    fun handleWaitUpdate(update: AnnotationMeasurementWaitUpdate) {
        val value = update.receivedValueMm
        if (value != null) {
            if (draft != null && draft?.original is DimensionAnnotation) {
                fillDraftMeasurement(value)
                notice = AnnotationNoticeState(AnnotationNoticeKind.APPLIED, label("measurement_received_confirm"))
            } else {
                cancelWait()
            }
            update()
            return
        }
        val error = update.error
        if (error != null) {
            val message = waitErrorText(error)
            measurementError = message
            notice = AnnotationNoticeState(AnnotationNoticeKind.ERROR, message)
            update()
        }
    }
    fun mode(value: AnnotationMode) {
        if (editor.state.mode == value) return
        propertiesOpen = false; draft = null; cancelWait(); focus.clearFocus()
        editor.setMode(value)
        notice = AnnotationNoticeState()
        update()
    }
    fun created() {
        if (!continuous) {
            editor.setMode(AnnotationMode.MOVE, preserveSelection = true)
            notice = AnnotationNoticeState(AnnotationNoticeKind.CREATED, label("annotation_created"))
        } else notice = AnnotationNoticeState()
        propertiesOpen = false
        focus.clearFocus()
        update()
    }
    fun startMeasurementWait() {
        val current = draft ?: return
        val dimension = current.original as? DimensionAnnotation ?: return
        val status = services.acquisition.status.value
        if (status.phase != MeasurementConnectionPhase.READY || status.session <= 0L) {
            measurementError = label("wait_unavailable")
            update()
            return
        }
        val key = annotationMeasurementKey(project.manifest.projectId, assetId, current.annotationId,
            editorSession, status.session, services.acquisition.currentSequence())
        waitState = startAnnotationMeasurementWait(key, records.map { it.measurement.id },
            services.acquisition.overflowCount.value)
        measurementError = if (waitState.waiting) null else label("wait_unavailable")
        update()
    }
    fun useRecent(item: AnnotationRecentMeasurement) {
        fillDraftMeasurement(item.valueMm)
        cancelWait()
        notice = AnnotationNoticeState(AnnotationNoticeKind.APPLIED, label("measurement_received_confirm"))
        update()
    }
    fun onDraftChange(updated: AnnotationPropertyDraft) {
        val old = draft ?: return
        if (updated.quantityText != old.quantityText || updated.unitIndex != old.unitIndex) {
            cancelWait()
        }
        draft = updated
        update()
    }
    fun openProperties() {
        val selected = editor.state.selection?.annotationId?.let { editor.document.annotations[it] } ?: return
        propertiesOpen = true
        cancelWait()
        draft = newAnnotationDraft(selected, AnnotationDraftBinding(selected.id, pageSession), units)
        notice = AnnotationNoticeState()
        update()
    }
    fun applyDraft() {
        val current = draft ?: return
        val result = applyAnnotationPropertyDraft(editor, current, editor.state.selection?.annotationId, pageSession, units)
        when (result) {
            AnnotationDraftApplyResult.APPLIED, AnnotationDraftApplyResult.UNCHANGED -> {
                propertiesOpen = false; draft = null; cancelWait(); focus.clearFocus()
                notice = AnnotationNoticeState()
            }
            AnnotationDraftApplyResult.REJECTED -> notice = AnnotationNoticeState(AnnotationNoticeKind.ERROR, label("invalid_value"))
        }
        update()
    }
    fun selectedMark(): Mark? = editor.state.selection?.annotationId?.let { editor.document.annotations[it] }
    fun selectedPoint(): Int? = editor.state.selection?.pointIndex
    fun chromeLabels(): AnnotationEditorLabels = AnnotationEditorLabels(
        toolLabels = mapOf(
            AnnotationMode.MOVE to label("annotation_move"),
            AnnotationMode.DIMENSION to label("annotation_dimension"),
            AnnotationMode.TEXT to label("annotation_text"),
            AnnotationMode.ANGLE to label("annotation_angle"),
            AnnotationMode.AREA to label("annotation_area"),
        ),
        toolDescriptions = mapOf(
            AnnotationMode.MOVE to label("annotation_move"),
            AnnotationMode.DIMENSION to label("annotation_dimension"),
            AnnotationMode.TEXT to label("annotation_text"),
            AnnotationMode.ANGLE to label("annotation_angle"),
            AnnotationMode.AREA to label("annotation_area"),
        ),
        toolHints = mapOf(
            AnnotationMode.MOVE to label("annotation_move_mode_hint"),
            AnnotationMode.DIMENSION to label("annotation_dimension_mode_hint"),
            AnnotationMode.TEXT to label("annotation_text_mode_hint"),
            AnnotationMode.ANGLE to label("annotation_angle_mode_hint"),
            AnnotationMode.AREA to label("annotation_area_mode_hint"),
        ),
        selectionLabels = mapOf(
            AnnotationKind.DIMENSION to label("annotation_dimension"),
            AnnotationKind.TEXT to label("annotation_text"),
            AnnotationKind.ANGLE to label("annotation_angle"),
            AnnotationKind.AREA to label("annotation_area"),
        ),
        waitingMeasurement = label("annotation_waiting_measurement"),
        anglePoints = { label("angle_points").replace("%s", it.toString()) },
        areaPoints = { label("area_points").replace("%s", it.toString()) },
        back = label("save_back"),
        undo = label("undo"),
        redo = label("redo"),
        more = label("annotation_more"),
        share = label("share_image"),
        saveAlbum = label("save_album"),
        help = label("help"),
        helpMessage = label("annotation_help_message"),
        statusDetail = label("status_detail"),
        close = label("close"),
        properties = label("properties"),
        deleteSelected = label("delete"),
        finish = label("finish"),
        cancel = label("cancel"),
        placement = label("placement"),
        single = label("single"),
        continuous = label("continuous"),
    )
    fun propertyLabels(current: AnnotationPropertyDraft): AnnotationPropertyPanelLabels = AnnotationPropertyPanelLabels(
        title = when (current.original) {
            is DimensionAnnotation -> label("dimension")
            is TextAnnotation -> label("annotation_text")
            is AngleAnnotation -> label("angle")
            is AreaAnnotation -> label("annotation_area")
        },
        apply = label("apply"),
        cancel = label("cancel"),
        textHint = label("annotation_text_input"),
        angleHint = label("annotation_angle_input"),
        degree = label("degree"),
        distanceHint = label("annotation_distance_input"),
        areaHint = label("annotation_area_input"),
        distanceUnit = label("annotation_distance_unit"),
        areaUnit = label("annotation_area_unit"),
        style = AnnotationStyleLabels(label("text_size"), listOf("small", "medium", "large").map(::label),
            label("white_background"), label("line_width"), listOf("thin", "medium", "thick").map(::label)),
        color = label("color"),
        customColor = CustomColorLabels(label("custom_color"), label("color_hex"), label("color_wheel"),
            label("color_brightness"), label("apply_color"), label("cancel")),
        receiveNextMeasurement = label("receive_measurement"),
        cancelWaiting = label("cancel_measurement"),
        useLast = label("annotation_use_last"),
        recentMeasurements = label("annotation_recent_measurements"),
        deletePoint = label("delete_point"),
        insertPoint = label("insert_point"),
    )
    fun currentProjection(): AnnotationChromeProjection {
        val selected = selectedMark()
        return projectAnnotationChrome(AnnotationChromeInput(
            mode = editor.state.mode,
            selectionKind = selected?.kind,
            pendingAreaPoints = editor.state.creation.areaPoints.size,
            pendingAnglePoints = editor.state.creation.anglePoints.size,
            dimensionPlacementActive = editor.state.creation.dimension != null,
            waitingForMeasurement = waitState.waiting,
            notice = notice,
            continuousPlacement = continuous,
            dragActive = editor.state.drag != null,
            propertyPanelOpen = propertiesOpen,
            propertyDraftDirty = draft?.hasChanges(units) == true,
            canUndoDocument = editor.canUndo,
            canRedoDocument = editor.canRedo,
            strings = chromeLabels().chromeStrings(),
        ))
    }
    fun undoAction() {
        when (currentProjection().undoAction) {
            AnnotationUndoAction.DISCARD_DRAFT -> { discardDraft(); update() }
            AnnotationUndoAction.CANCEL_GESTURE -> {
                editor.cancelEdit(); editor.cancelDimension(); magnifier = null
                notice = AnnotationNoticeState(); update()
            }
            AnnotationUndoAction.PENDING_POINT -> {
                editor.undoPendingCreation(); magnifier = null; notice = AnnotationNoticeState(); update()
            }
            AnnotationUndoAction.HISTORY -> {
                if (editor.undo()) { magnifier = null; notice = AnnotationNoticeState(); update() }
            }
            AnnotationUndoAction.NONE -> Unit
        }
    }
    fun redoAction() {
        val projection = currentProjection()
        if (!projection.canRedo) return
        if (editor.redo()) { magnifier = null; notice = AnnotationNoticeState(); update() }
    }
    val latestSave by rememberUpdatedState(save)
    LaunchedEffect(services.acquisition) {
        services.acquisition.outcomes.collect { outcome: MeasurementAcquisitionOutcome ->
            val updateValue = onAnnotationMeasurementOutcome(waitState, outcome)
            waitState = updateValue.state
            handleWaitUpdate(updateValue)
        }
    }
    LaunchedEffect(deviceStatus.phase, deviceStatus.session) {
        if (waitState.waiting) {
            val key = waitState.key
            if (deviceStatus.phase != MeasurementConnectionPhase.READY || key?.connectionSession != deviceStatus.session) {
                waitState = cancelAnnotationMeasurementWait(waitState)
                measurementError = null
                notice = AnnotationNoticeState(AnnotationNoticeKind.ERROR, label("wait_target_invalid"))
                update()
            }
        }
    }
    LaunchedEffect(overflowCount) {
        if (waitState.waiting) {
            val updateValue = onAnnotationMeasurementOverflow(waitState, overflowCount)
            waitState = updateValue.state
            handleWaitUpdate(updateValue)
        }
    }
    DisposableEffect(editor) {
        val token = NSNotificationCenter.defaultCenter.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) {
            editor.cancelEdit(); editor.cancelDimension(); magnifier = null
            propertiesOpen = false; draft = null; waitState = clearAnnotationMeasurementWait(); measurementError = null
            latestSave(editor.document, false)
        }
        onDispose { NSNotificationCenter.defaultCenter.removeObserver(token); editor.cancelEdit(); editor.cancelDimension() }
    }
    revision
    val selected = selectedMark()
    val projection = currentProjection()
    val editorLabels = chromeLabels()
    fun export(): ByteArray = renderAnnotatedPhotoExport(bitmap, editor.document, style, painter, labels)
    AnnotationScreen(colors.surfaceVariant,
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
        topBar = {
            AnnotationTopBar(
                mode = editor.state.mode,
                projection = projection,
                labels = editorLabels,
                onBack = { cancelTransient(); update(); latestSave(editor.document, true) },
                onUndo = ::undoAction,
                onRedo = ::redoAction,
                onShare = { services.run { platform.share(export(), "png") } },
                onSaveAlbum = { services.run { platform.savePhoto(export()) {
                    notice = AnnotationNoticeState(if (it) AnnotationNoticeKind.INFO else AnnotationNoticeKind.ERROR,
                        label(if (it) "photo_saved" else "photo_error")); update()
                } } },
            )
        },
        contextBar = if (projection.showContext) {
            {
                AnnotationBottomContext(
                    projection = projection,
                    labels = editorLabels,
                    continuousPlacement = continuous,
                    onContinuousPlacementChange = { continuous = it; defaults.setBool(it, "annotationContinuous") },
                    onProperties = ::openProperties,
                    onDeleteSelected = {
                        selected?.let { editor.execute(DeleteAnnotationCommand(it.id)) }
                        propertiesOpen = false; draft = null; cancelWait(); update()
                    },
                    onFinish = {
                        if (editor.state.mode == AnnotationMode.AREA) {
                            if (editor.finishArea(uuid(), colors.primary.toArgb())) created()
                            else { notice = AnnotationNoticeState(AnnotationNoticeKind.ERROR, label("area_minimum")); update() }
                        } else mode(AnnotationMode.MOVE)
                    },
                    onCancelPlacement = { mode(AnnotationMode.MOVE) },
                )
            }
        } else null,
        canvas = {
            AnnotationCanvas(snapshot = { size ->
                revision
                val photoViewport = viewportState.viewport()
                AnnotationCanvasSnapshot(editor.renderDocument, photoViewport,
                    AnnotationSceneState(setOfNotNull(editor.state.selection?.annotationId), editor.state.selection?.pointIndex ?: -1,
                        editor.state.creation.dimension?.let { DimensionAnnotation("preview", it.start, it.end, "", colors.primary.toArgb()) },
                        editor.state.creation.anglePoints, editor.state.creation.areaPoints),
                    style, labels, colors.surfaceVariant, label("photo_error"), 16.0 * density, colors.onSurface.toArgb(),
                    PhotoMagnifierStyle(colors.surface, colors.outline, colors.primary, 2f, 1f, 8f), magnifier)
            }, painter = painter, drawPhoto = { target ->
                drawImage(bitmap, dstOffset = IntOffset(target.left.toInt(), target.top.toInt()), dstSize = IntSize(target.width.toInt(), target.height.toInt()))
            }, modifier = Modifier.fillMaxSize().semantics {
                revision
                contentDescription = label("annotation_counts").replace("%s", editor.document.annotations.size.toString())
            }.onSizeChanged {
                val size = Vec2(it.width.toDouble(), it.height.toDouble())
                viewportState = if (viewportState.canvasSize.x <= 0.0 || viewportState.canvasSize.y <= 0.0)
                    PhotoViewportState.fit(size, photoSize)
                else viewportState.refit(size, photoSize)
            }.pointerInput(editor) {
                val touchSlop = viewConfiguration.touchSlop.toDouble()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    focus.clearFocus()
                    if (propertiesOpen || draft != null) {
                        propertiesOpen = false; draft = null; cancelWait()
                    }
                    val initialViewport = viewportState.viewport() ?: return@awaitEachGesture
                    val startViewport = viewportState
                    fun screen(change: PointerInputChange) = Vec2(change.position.x.toDouble(), change.position.y.toDouble())
                    fun photo(point: Vec2, viewport: PhotoDrawingViewport = initialViewport) = viewport.photo(point)
                    fun inside(viewport: PhotoDrawingViewport, point: Vec2) =
                        point.x >= viewport.left && point.x <= viewport.left + viewport.width &&
                            point.y >= viewport.top && point.y <= viewport.top + viewport.height
                    val downScreen = screen(down)
                    val downInside = inside(initialViewport, downScreen)
                    val startMode = editor.state.mode
                    val hit = AnnotationHitTest(editor.renderDocument, Vec2(initialViewport.width, initialViewport.height),
                        AnnotationHitTolerances(14 * density, 24 * density, 20 * density, 20 * density, 14 * density))
                    val target = if (startMode == AnnotationMode.MOVE && downInside)
                        hit.pick(photo(downScreen), editor.state.selection) else null
                    val armed = target != null && target.annotationId == editor.state.selection?.annotationId
                    var pendingTap = target.takeIf { startMode == AnnotationMode.MOVE && !armed }
                    var armedTarget = target.takeIf { armed }
                    if (armedTarget != null && editor.beginDrag(target!!, photo(downScreen))) {
                        if (armedTarget!!.pointIndex != null) magnifier = downScreen
                    } else if (startMode == AnnotationMode.DIMENSION && downInside) {
                        editor.beginDimension(photo(downScreen))
                    }
                    update()
                    var released = false
                    var multiTouch = false
                    var navigated = false
                    var navCentroid: Vec2? = null
                    var navDistance = 0.0
                    fun centroid(points: List<Vec2>): Vec2 =
                        Vec2(points.sumOf { it.x } / points.size, points.sumOf { it.y } / points.size)
                    fun avgDistance(points: List<Vec2>, center: Vec2): Double =
                        points.sumOf { hypot(it.x - center.x, it.y - center.y) } / points.size
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }.map { screen(it) }
                            if (!multiTouch && pressed.size > 1) {
                                multiTouch = true; navigated = true
                                armedTarget = null; pendingTap = null
                                if (editor.state.drag != null) editor.cancelEdit()
                                editor.cancelDimension()
                                magnifier = null
                                val center = centroid(pressed)
                                navCentroid = center; navDistance = avgDistance(pressed, center)
                                update()
                            } else if (multiTouch) {
                                if (pressed.isNotEmpty()) {
                                    val previous = navCentroid
                                    val center = centroid(pressed)
                                    val distance = avgDistance(pressed, center)
                                    if (previous != null) {
                                        viewportState = if (pressed.size >= 2 && navDistance > 1e-6 && distance > 1e-6)
                                            twoPointerNavigationUpdate(previous, center, navDistance, distance, viewportState)
                                        else viewportState.panBy(center - previous)
                                    }
                                    navCentroid = center; navDistance = distance; magnifier = null; update()
                                }
                                event.changes.forEach { it.consume() }
                                continue
                            } else if (navigated) {
                                if (pressed.isNotEmpty()) {
                                    val center = centroid(pressed)
                                    navCentroid?.let { previous -> viewportState = viewportState.panBy(center - previous) }
                                    navCentroid = center; update()
                                }
                                event.changes.forEach { it.consume() }
                                continue
                            } else {
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change != null) {
                                    if (change.changedToUpIgnoreConsumed()) {
                                        val point = screen(change)
                                        when (startMode) {
                                            AnnotationMode.MOVE -> {
                                                if (armedTarget != null) {
                                                    val drag = editor.state.drag
                                                    val dragging = drag?.started == true
                                                    if (!dragging && drag?.kind == AnnotationKind.AREA && drag.target.pointIndex == null && target != null) {
                                                        hit.areaEdgeAt(target.annotationId, photo(point))?.let { edge ->
                                                            editor.tapAreaEdge(target.annotationId, edge, (NSProcessInfo.processInfo.systemUptime * 1000).toLong(), 300)
                                                        }
                                                    }
                                                    editor.commitEdit()
                                                } else if (pendingTap != null) {
                                                    editor.select(pendingTap)
                                                    if (pendingTap.pointIndex == null &&
                                                        editor.renderDocument.annotations[pendingTap.annotationId]?.kind == AnnotationKind.AREA) {
                                                        hit.areaEdgeAt(pendingTap.annotationId, photo(point))?.let { edge ->
                                                            editor.tapAreaEdge(pendingTap.annotationId, edge, (NSProcessInfo.processInfo.systemUptime * 1000).toLong(), 300)
                                                        }
                                                    }
                                                } else {
                                                    editor.select(null)
                                                }
                                            }
                                            AnnotationMode.DIMENSION -> if (downInside && editor.state.creation.dimension != null) {
                                                if (editor.finishDimension(photo(point), Vec2(initialViewport.width, initialViewport.height), 12 * density,
                                                        uuid(), "", colors.primary.toArgb())) created()
                                            }
                                            AnnotationMode.TEXT -> if (downInside && inside(initialViewport, point)) {
                                                if (editor.placeText(photo(point), uuid(), "", colors.primary.toArgb())) created()
                                            }
                                            AnnotationMode.ANGLE -> if (downInside && inside(initialViewport, point)) {
                                                when (val result = editor.placeAnglePoint(photo(point), uuid(), colors.primary.toArgb())) {
                                                    is AnnotationPlacementResult.Created -> created()
                                                    is AnnotationPlacementResult.Pending -> {
                                                        notice = AnnotationNoticeState(AnnotationNoticeKind.STEP,
                                                            label("angle_points").replace("%s", result.pointCount.toString()))
                                                    }
                                                    else -> notice = AnnotationNoticeState(AnnotationNoticeKind.ERROR, label("invalid_value"))
                                                }
                                            }
                                            AnnotationMode.AREA -> if (downInside && inside(initialViewport, point)) {
                                                editor.appendAreaPoint(photo(point))
                                                val count = editor.state.creation.areaPoints.size
                                                notice = AnnotationNoticeState(AnnotationNoticeKind.STEP,
                                                    label("area_points").replace("%s", count.toString()))
                                            }
                                        }
                                        magnifier = null; released = true; update()
                                    } else if (change.pressed) {
                                        val currentScreen = screen(change)
                                        if (startMode == AnnotationMode.DIMENSION) {
                                            editor.updateDimension(photo(currentScreen)); magnifier = currentScreen; update()
                                        } else if (startMode == AnnotationMode.MOVE && armedTarget != null) {
                                            if (editor.dragTo(photo(currentScreen), Vec2(initialViewport.width, initialViewport.height), touchSlop)) {
                                                magnifier = currentScreen; update()
                                            }
                                        } else if (hypot(currentScreen.x - downScreen.x, currentScreen.y - downScreen.y) > touchSlop) {
                                            navigated = true
                                            viewportState = startViewport.panBy(currentScreen - downScreen)
                                            navCentroid = currentScreen; update()
                                        } else update()
                                    }
                                }
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                        if (multiTouch || navigated) {
                            // Navigation-only sequence: no selection, creation or drag is committed.
                        }
                    } finally {
                        if (!released && !multiTouch && !navigated) { editor.cancelEdit(); editor.cancelDimension() }
                        magnifier = null; update()
                    }
                }
            })
        },
        bottomBar = {
            AnnotationBottomTools(editor.state.mode, editorLabels, onTool = ::mode)
        },
        bottomInput = if (projection.showBottomInput && draft != null) {
            {
                val current = draft!!
                AnnotationPropertyPanel(
                    draft = current,
                    units = units,
                    labels = propertyLabels(current),
                    colorOptions = remember { iosPalette() },
                    onDraftChange = ::onDraftChange,
                    onApply = ::applyDraft,
                    onCancel = { discardDraft(); update() },
                    measurementState = if (current.original is DimensionAnnotation) {
                        AnnotationMeasurementPanelState(waitState.waiting, label("annotation_waiting_measurement"), measurementError)
                    } else null,
                    recentMeasurements = recent,
                    onStartMeasurementWait = ::startMeasurementWait,
                    onCancelMeasurementWait = { cancelWait(); update() },
                    onUseMeasurement = ::useRecent,
                    areaPointIndex = if (current.original is AreaAnnotation) selectedPoint() else null,
                    onDeleteAreaPoint = {
                        val index = selectedPoint()
                        val mark = selected
                        if (index == null || mark !is AreaAnnotation) update()
                        else {
                            if (!editor.execute(DeleteAreaPointCommand(mark.id, index))) {
                                notice = AnnotationNoticeState(AnnotationNoticeKind.ERROR, label("area_minimum"))
                                update()
                            } else {
                                val area = editor.document.annotations[mark.id] as AreaAnnotation
                                editor.select(AnnotationSelectionTarget(mark.id, minOf(index, area.points.lastIndex)))
                                discardDraft(); update()
                            }
                        }
                    },
                    onInsertAreaPoint = {
                        val index = selectedPoint()
                        val mark = selected
                        if (index == null || mark !is AreaAnnotation) update()
                        else {
                            if (!editor.execute(InsertAreaMidpointCommand(mark.id, index))) {
                                notice = AnnotationNoticeState(AnnotationNoticeKind.ERROR, label("invalid_value"))
                                update()
                            } else {
                                editor.select(AnnotationSelectionTarget(mark.id, index + 1))
                                discardDraft(); update()
                            }
                        }
                    },
                    onUnitRejected = { notice = AnnotationNoticeState(AnnotationNoticeKind.ERROR, label("invalid_value")); update() },
                )
            }
        } else null,
    )
}
