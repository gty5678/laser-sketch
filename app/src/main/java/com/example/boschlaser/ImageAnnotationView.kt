package com.example.boschlaser

import com.example.boschlaser.shared.annotation.*
import com.example.boschlaser.shared.annotation.Annotation as CoreAnnotation
import java.util.UUID
import com.example.boschlaser.platform.AndroidCanvasDrawing
import com.example.boschlaser.platform.AndroidAnnotationTextPainter
import com.example.boschlaser.ui.PhotoMagnifierStyle
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.example.boschlaser.ui.AnnotationSceneState
import com.example.boschlaser.ui.AnnotationSceneStyle
import com.example.boschlaser.ui.AnnotationSceneLabels
import com.example.boschlaser.ui.drawAnnotationScene
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.ui.AnnotationControlStyle
import com.example.boschlaser.ui.PhotoDrawingViewport
import com.example.boschlaser.ui.PhotoViewportState
import com.example.boschlaser.ui.twoPointerNavigationUpdate
import com.example.boschlaser.ui.AnnotationDraftApplyResult
import com.example.boschlaser.ui.AnnotationPropertyDraft
import com.example.boschlaser.ui.AnnotationPropertyUnits
import com.example.boschlaser.ui.applyAnnotationPropertyDraft
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import com.example.boschlaser.ui.AnnotationCanvas
import com.example.boschlaser.ui.AnnotationCanvasSnapshot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.hypot

data class DimensionMark(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val label: String,
    val color: Int = Color.rgb(214, 32, 42),
    val thickness: Int = 1,
)

data class TextMark(
    val x: Float,
    val y: Float,
    val text: String,
    val color: Int = Color.rgb(214, 32, 42),
    val textSize: Int = 1,
    val whiteBackground: Boolean = true,
)

data class AngleMark(
    val vertexX: Float,
    val vertexY: Float,
    val firstX: Float,
    val firstY: Float,
    val secondX: Float,
    val secondY: Float,
    val label: String = "",
    val color: Int = Color.rgb(214, 32, 42),
)

data class AreaPoint(val x: Float, val y: Float)

data class AreaMark(
    val points: List<AreaPoint>,
    val label: String = "",
    val color: Int = Color.rgb(214, 32, 42),
)

typealias AnnotationMode = com.example.boschlaser.shared.annotation.AnnotationMode

sealed class AnnotationSelection {
    data class Dimension(val mark: DimensionMark) : AnnotationSelection()
    data class Text(val mark: TextMark) : AnnotationSelection()
    data class Angle(val mark: AngleMark) : AnnotationSelection()
    data class Area(val mark: AreaMark, val selectedPointIndex: Int) : AnnotationSelection()
}

/** Presentation metadata is explicit; the host never infers behavior from translated text. */
data class AnnotationNotice(val text: String, val showToast: Boolean = false, val error: Boolean = false)

class ImageAnnotationView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AbstractComposeView(context, attrs) {
    private val renderGeneration = mutableIntStateOf(0)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    }

    private var bitmap: Bitmap? = null
    private val editor = AnnotationEditor().apply { setMode(AnnotationMode.MOVE) }
    private var projectedDocument: AnnotationDocument? = null
    private var projectedState = AnnotationState()
    private fun renderState(): AnnotationState {
        if (projectedDocument !== editor.renderDocument) {
            projectedDocument = editor.renderDocument
            projectedState = editor.renderDocument.toAnnotationState()
        }
        return projectedState
    }
    private val marks get() = renderState().dimensions
    private val textMarks get() = renderState().texts
    private val angleMarks get() = renderState().angles
    private val areaMarks get() = renderState().areas
    private var viewportState = PhotoViewportState()
    private val selectedIndex get() = selectedAnnotationIndex(AnnotationKind.DIMENSION)
    private val selectedTextIndex get() = selectedAnnotationIndex(AnnotationKind.TEXT)
    private val selectedAngleIndex get() = selectedAnnotationIndex(AnnotationKind.ANGLE)
    private var magnifierFocusX: Float? = null
    private var magnifierFocusY: Float? = null
    private val selectedAreaIndex get() = selectedAnnotationIndex(AnnotationKind.AREA)
    private val selectedAreaPointIndex get() = editor.state.selection?.takeIf {
        editor.renderDocument.annotations[it.annotationId]?.kind == AnnotationKind.AREA
    }?.pointIndex ?: -1
    private val mode get() = editor.state.mode
    var onMessage: ((AnnotationNotice) -> Unit)? = null
    var onSelectionChanged: ((AnnotationSelection?) -> Unit)? = null
    var onAnnotationCreated: ((AnnotationMode) -> Unit)? = null
    var onCanvasTouched: (() -> Unit)? = null
    var onManipulationStarted: (() -> Unit)? = null
    var onEditorChanged: (() -> Unit)? = null
    var defaultDimensionLabel: String = ""

    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPainter = AndroidAnnotationTextPainter()
    private val sharedDrawing = AndroidCanvasDrawing()
    private val selectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 188, 212)
        style = Paint.Style.FILL
    }
    private val selectionHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    // Gesture arbitration shared by all tool modes.
    private var gestureActive = false
    private var gestureMode = AnnotationMode.MOVE
    private var activePointerId = -1
    private var downScreen = Vec2(0.0, 0.0)
    private var gestureStartViewport: PhotoViewportState? = null
    private var downInsidePhoto = false
    private var armedDragTarget: AnnotationSelectionTarget? = null
    private var pendingTapTarget: AnnotationSelectionTarget? = null
    private var dragStartedNotified = false
    private var navigated = false
    private var multiTouch = false
    private var navigationPreviousCentroid: Vec2? = null
    private var navigationPreviousDistance = 0.0
    private val touchSlop by lazy { ViewConfiguration.get(context).scaledTouchSlop.toDouble() }

    fun setBitmap(value: Bitmap) {
        bitmap = value
        editor.restore(AnnotationDocument())
        viewportState = PhotoViewportState()
        if (width > 0 && height > 0) syncCanvasSize(Vec2(width.toDouble(), height.toDouble()))
        resetGesture()
        clearSelection()
        resetMagnifier()
        clearPreview()
        notifySelectionChanged()
        requestLayout()
        requestRender()
    }

    fun snapshotState(): AnnotationState = renderState()
    fun snapshotDocument() = editor.document
    fun selectedCoreAnnotation(): CoreAnnotation? =
        editor.state.selection?.annotationId?.let { editor.document.annotations[it] }
    fun selectedPointIndex(): Int? = editor.state.selection?.pointIndex
    internal fun photoToScreen(point: PhotoPoint): SketchPoint {
        currentViewport()?.let { viewport ->
            val screen = viewport.screen(point)
            return SketchPoint(screen.x.toFloat(), screen.y.toFloat())
        }
        return SketchPoint(0f, 0f)
    }

    fun cancelGesture() {
        editor.cancelEdit()
        editor.cancelDimension()
        resetGesture()
        resetMagnifier()
        clearPreview()
        notifySelectionChanged()
        requestRender()
    }

    fun restoreState(state: AnnotationState) = restoreDocument(state.toAnnotationDocument())

    fun restoreDocument(document: AnnotationDocument) {
        editor.restore(document)
        resetGesture()
        clearSelection()
        resetMagnifier()
        clearPreview()
        notifySelectionChanged()
        requestRender()
    }

    fun updateSelectedLabel(label: String): Boolean {
        if (selectedIndex !in marks.indices) return false
        replaceDimension(selectedIndex, marks[selectedIndex].copy(label = label.trim()))
        requestRender()
        return true
    }

    fun setMode(value: AnnotationMode, preserveSelection: Boolean = false) {
        if (mode == value) return
        editor.setMode(value, preserveSelection)
        resetGesture()
        resetMagnifier()
        clearPreview()
        notifySelectionChanged()
        requestRender()
    }

    fun updateSelectedText(text: String): Boolean {
        if (selectedTextIndex !in textMarks.indices) return false
        replaceText(selectedTextIndex, textMarks[selectedTextIndex].copy(text = text))
        requestRender()
        return true
    }

    fun updateSelectedAngleLabel(label: String): Boolean {
        if (selectedAngleIndex !in angleMarks.indices) return false
        replaceAngle(selectedAngleIndex, angleMarks[selectedAngleIndex].copy(label = label.trim()))
        requestRender()
        return true
    }

    fun updateSelectedAreaLabel(label: String): Boolean {
        if (selectedAreaIndex !in areaMarks.indices) return false
        replaceArea(selectedAreaIndex, areaMarks[selectedAreaIndex].copy(label = label.trim()))
        requestRender()
        return true
    }

    fun updateSelectedTextSize(textSize: Int): Boolean {
        if (selectedTextIndex !in textMarks.indices) return false
        replaceText(selectedTextIndex, textMarks[selectedTextIndex].copy(textSize = textSize.coerceIn(0, 2)))
        requestRender()
        return true
    }

    fun updateSelectedTextBackground(enabled: Boolean): Boolean {
        if (selectedTextIndex !in textMarks.indices) return false
        replaceText(selectedTextIndex, textMarks[selectedTextIndex].copy(whiteBackground = enabled))
        requestRender()
        return true
    }

    fun updateSelectedLineThickness(thickness: Int): Boolean {
        if (selectedIndex !in marks.indices) return false
        replaceDimension(selectedIndex, marks[selectedIndex].copy(thickness = thickness.coerceIn(0, 2)))
        requestRender()
        return true
    }

    fun updateSelectedColor(color: Int): Boolean {
        when {
            selectedIndex in marks.indices -> replaceDimension(selectedIndex, marks[selectedIndex].copy(color = color))
            selectedTextIndex in textMarks.indices -> replaceText(selectedTextIndex, textMarks[selectedTextIndex].copy(color = color))
            selectedAngleIndex in angleMarks.indices -> replaceAngle(selectedAngleIndex, angleMarks[selectedAngleIndex].copy(color = color))
            selectedAreaIndex in areaMarks.indices -> replaceArea(selectedAreaIndex, areaMarks[selectedAreaIndex].copy(color = color))
            else -> return false
        }
        requestRender()
        return true
    }

    /** Applies one page-bound property draft to the original annotation; equal values do not write. */
    fun applyPropertyDraft(draft: AnnotationPropertyDraft, pageSession: Long,
        units: AnnotationPropertyUnits): AnnotationDraftApplyResult {
        val result = applyAnnotationPropertyDraft(editor, draft, editor.state.selection?.annotationId,
            pageSession, units)
        if (result == AnnotationDraftApplyResult.APPLIED) {
            notifySelectionChanged()
            requestRender()
        }
        return result
    }

    fun undo(): Boolean {
        if (editor.state.drag != null) {
            editor.cancelEdit()
            resetMagnifier()
            notifySelectionChanged()
            requestRender()
            return true
        }
        if (editor.hasPendingCreation) {
            if (!editor.undoPendingCreation()) return false
            resetMagnifier()
            requestRender()
            return true
        }
        if (!editor.undo()) return false
        resetMagnifier()
        notifySelectionChanged()
        requestRender()
        return true
    }

    fun redo(): Boolean {
        if (editor.state.drag != null || editor.hasPendingCreation) return false
        if (!editor.redo()) return false
        resetMagnifier()
        notifySelectionChanged()
        requestRender()
        return true
    }

    fun canUndo(): Boolean = editor.canUndo || editor.hasPendingCreation || editor.state.drag != null
    fun canRedo(): Boolean = editor.canRedo && editor.state.drag == null && !editor.hasPendingCreation

    fun deleteSelected(): Boolean {
        when {
            selectedIndex in marks.indices -> deleteMark(AnnotationKind.DIMENSION, selectedIndex)
            selectedTextIndex in textMarks.indices -> deleteMark(AnnotationKind.TEXT, selectedTextIndex)
            selectedAngleIndex in angleMarks.indices -> deleteMark(AnnotationKind.ANGLE, selectedAngleIndex)
            selectedAreaIndex in areaMarks.indices -> deleteMark(AnnotationKind.AREA, selectedAreaIndex)
            else -> return false
        }
        clearSelection()
        clearPreview()
        notifySelectionChanged()
        notifyMessage(context.getString(R.string.annotation_deleted_hint))
        requestRender()
        return true
    }

    fun finishArea(): Boolean {
        if (!editor.finishArea(UUID.randomUUID().toString(), context.getColor(R.color.annotation_color_red))) {
            notifyMessage(context.getString(R.string.annotation_area_minimum), showToast = true, error = true)
            return false
        }
        notifySelectionChanged()
        requestRender()
        notifyMessage(context.getString(R.string.annotation_area_created_hint))
        onAnnotationCreated?.invoke(AnnotationMode.AREA)
        return true
    }
    fun insertSelectedAreaPoint(): Boolean {
        val target = editor.state.selection ?: return false
        val area = editor.renderDocument.annotations[target.annotationId] as? AreaAnnotation ?: return false
        val edge = target.pointIndex ?: return false
        if (edge !in area.points.indices) return false
        if (!edit(InsertAreaMidpointCommand(area.id, edge))) return false
        editor.select(AnnotationSelectionTarget(area.id, edge + 1))
        notifySelectionChanged()
        requestRender()
        return true
    }

    fun deleteSelectedAreaPoint(): Boolean {
        val mark = areaMarks.getOrNull(selectedAreaIndex) ?: return false
        if (selectedAreaPointIndex !in mark.points.indices || mark.points.size <= 3) return false
        val target = annotation(AnnotationKind.AREA, selectedAreaIndex) ?: return false
        val pointIndex = selectedAreaPointIndex
        if (!edit(DeleteAreaPointCommand(target.id, pointIndex))) return false
        selectArea(selectedAreaIndex, pointIndex.coerceAtMost(areaMarks[selectedAreaIndex].points.lastIndex))
        notifySelectionChanged()
        notifyMessage(context.getString(R.string.annotation_area_point_deleted_hint))
        requestRender()
        return true
    }

    fun clearMarks() {
        editor.execute(ClearAnnotationsCommand())
        editor.clearPendingArea()
        clearSelection()
        clearPreview()
        notifySelectionChanged()
        requestRender()
    }

    fun hasImage(): Boolean = bitmap != null
    fun hasMarks(): Boolean = marks.isNotEmpty() || textMarks.isNotEmpty() || angleMarks.isNotEmpty() || areaMarks.isNotEmpty()

    fun exportBitmap(): Bitmap? {
        val source = bitmap ?: return null
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawBitmap(source, 0f, 0f, imagePaint)
        val fullRect = RectF(0f, 0f, source.width.toFloat(), source.height.toFloat())
        drawAnnotationsForExport(canvas, fullRect, source.width / 500f)
        return result
    }

    fun exportPreviewBitmap(maxDimension: Int = 720): Bitmap? {
        val source = bitmap ?: return null
        return com.example.boschlaser.platform.renderAnnotationPreview(context, source, editor.document, maxDimension)
    }

    private fun drawAnnotationsForExport(canvas: Canvas, rect: RectF, scale: Float) {
        val style = annotationSceneStyle()
        val labels = annotationSceneLabels()
        sharedDrawing.draw(canvas, drawingDensity()) {
            // Export always uses the confirmed document, never an active drag/edit draft.
            drawAnnotationScene(editor.document, rect.photoViewport(), scale.toDouble(), AnnotationSceneState(),
                style, textPainter, labels, showControls = false, showPreviews = false)
        }
    }

    private fun requestRender() {
        renderGeneration.intValue++
        invalidate()
        onEditorChanged?.invoke()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) syncCanvasSize(Vec2(w.toDouble(), h.toDouble()))
        requestRender()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    override fun Content() {
        AnnotationCanvas(snapshot = { sizePx ->
            renderGeneration.intValue // Observe edits during drawing without rebuilding the host tree.
            syncCanvasSize(sizePx)
            val viewport = viewportState.viewport()
            AnnotationCanvasSnapshot(editor.renderDocument, viewport, drawingSceneState(), annotationSceneStyle(),
                annotationSceneLabels(), androidx.compose.ui.graphics.Color(context.getColor(R.color.white)),
                context.getString(R.string.annotation_photo_empty_hint),
                resources.getDimension(R.dimen.annotation_empty_hint_text_size).toDouble(),
                context.getColor(R.color.annotation_empty_hint_text), photoMagnifierStyle(),
                magnifierFocusX?.let { x -> magnifierFocusY?.let { y -> Vec2(x.toDouble(), y.toDouble()) } })
        }, painter = textPainter, drawPhoto = { viewport ->
            bitmap?.let { source ->
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawBitmap(source, null, RectF(viewport.left.toFloat(), viewport.top.toFloat(),
                        (viewport.left + viewport.width).toFloat(), (viewport.top + viewport.height).toFloat()), imagePaint)
                }
            }
        }, modifier = Modifier.fillMaxWidth()
            .height((resources.getDimension(R.dimen.annotation_canvas_preferred_height) / resources.displayMetrics.density).dp)
            .testTag("annotation-canvas").pointerInteropFilter { onTouchEvent(it) })
    }

    private fun syncCanvasSize(sizePx: Vec2) {
        val source = bitmap ?: return
        if (sizePx.x <= 0.0 || sizePx.y <= 0.0) return
        val photoSize = Vec2(source.width.toDouble(), source.height.toDouble())
        viewportState = if (viewportState.canvasSize.x <= 0.0 || viewportState.canvasSize.y <= 0.0) {
            PhotoViewportState.fit(sizePx, photoSize)
        } else if (viewportState.canvasSize != sizePx || viewportState.photoSize != photoSize) {
            viewportState.refit(sizePx, photoSize)
        } else viewportState
    }

    private fun currentViewport(): PhotoDrawingViewport? {
        val source = bitmap ?: return null
        if (viewportState.canvasSize.x <= 0.0 && width > 0 && height > 0) {
            viewportState = PhotoViewportState.fit(Vec2(width.toDouble(), height.toDouble()),
                Vec2(source.width.toDouble(), source.height.toDouble()))
        }
        return viewportState.viewport()
    }

    // ---- Pointer dispatch ---------------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        if (bitmap == null) return false
        val viewport = currentViewport() ?: return false
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> onGestureDown(event, viewport)
            MotionEvent.ACTION_POINTER_DOWN -> onGesturePointerDown(event)
            MotionEvent.ACTION_MOVE -> onGestureMove(event, viewport)
            MotionEvent.ACTION_POINTER_UP -> onGesturePointerUp(event)
            MotionEvent.ACTION_UP -> onGestureUp(event, viewport)
            MotionEvent.ACTION_CANCEL -> onGestureCancel()
            else -> true
        }
    }

    private fun onGestureDown(event: MotionEvent, viewport: PhotoDrawingViewport): Boolean {
        val screen = Vec2(event.x.toDouble(), event.y.toDouble())
        gestureActive = true
        gestureMode = mode
        activePointerId = event.getPointerId(0)
        downScreen = screen
        gestureStartViewport = viewportState
        downInsidePhoto = viewportContains(viewport, screen)
        armedDragTarget = null
        pendingTapTarget = null
        dragStartedNotified = false
        navigated = false
        multiTouch = false
        navigationPreviousCentroid = null
        navigationPreviousDistance = 0.0
        resetMagnifier()
        if (mode == AnnotationMode.MOVE) {
            onCanvasTouched?.invoke()
            if (!downInsidePhoto) return true
            val target = annotationHitTest(viewport).pick(viewport.photo(screen), editor.state.selection)
            val selectedId = editor.state.selection?.annotationId
            if (target != null && target.annotationId == selectedId) {
                armedDragTarget = target
                if (editor.beginDrag(target, viewport.photo(screen))) {
                    if (target.pointIndex != null) {
                        magnifierFocusX = screen.x.toFloat()
                        magnifierFocusY = screen.y.toFloat()
                    }
                    parent?.requestDisallowInterceptTouchEvent(true)
                    requestRender()
                }
            } else {
                pendingTapTarget = target
            }
            return true
        }
        if (!downInsidePhoto) return false
        onCanvasTouched?.invoke()
        when (mode) {
            AnnotationMode.DIMENSION -> {
                if (!editor.beginDimension(normalizedPhotoPoint(screen, viewport))) return false
                onManipulationStarted?.invoke()
                parent?.requestDisallowInterceptTouchEvent(true)
                requestRender()
            }
            else -> Unit
        }
        return true
    }

    private fun onGesturePointerDown(event: MotionEvent): Boolean {
        if (!gestureActive) return true
        if (!multiTouch) {
            multiTouch = true
            navigated = true
            armedDragTarget = null
            pendingTapTarget = null
            if (editor.state.drag != null) {
                editor.cancelEdit()
                notifySelectionChanged()
            }
            editor.cancelDimension()
            resetMagnifier()
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        resetNavigationAnchor(event, skipIndex = -1)
        requestRender()
        return true
    }

    private fun onGesturePointerUp(event: MotionEvent): Boolean {
        if (!gestureActive) return true
        resetNavigationAnchor(event, skipIndex = event.actionIndex)
        return true
    }

    private fun onGestureMove(event: MotionEvent, viewport: PhotoDrawingViewport): Boolean {
        if (!gestureActive) return false
        if (multiTouch) {
            updateNavigation(event, skipIndex = -1)
            return true
        }
        val index = event.findPointerIndex(activePointerId).takeIf { it >= 0 } ?: 0
        val screen = Vec2(event.getX(index).toDouble(), event.getY(index).toDouble())
        if (navigated) {
            updateNavigation(event, skipIndex = -1)
            return true
        }
        if (gestureMode == AnnotationMode.MOVE) {
            val armed = armedDragTarget
            if (armed != null) {
                val threshold = resources.getDimension(R.dimen.annotation_move_threshold).toDouble()
                val started = editor.dragTo(viewport.photo(screen), Vec2(viewport.width, viewport.height), threshold)
                if (started) {
                    if (!dragStartedNotified) {
                        dragStartedNotified = true
                        onManipulationStarted?.invoke()
                    }
                    if (armed.pointIndex != null) {
                        magnifierFocusX = screen.x.toFloat().coerceIn(viewport.left.toFloat(), (viewport.left + viewport.width).toFloat())
                        magnifierFocusY = screen.y.toFloat().coerceIn(viewport.top.toFloat(), (viewport.top + viewport.height).toFloat())
                    }
                    requestRender()
                }
            } else if (hypot(screen.x - downScreen.x, screen.y - downScreen.y) > touchSlop) {
                navigated = true
                navigationPreviousCentroid = downScreen
                navigationPreviousDistance = 0.0
                viewportState = (gestureStartViewport ?: viewportState).panBy(screen - downScreen)
                navigationPreviousCentroid = screen
                parent?.requestDisallowInterceptTouchEvent(true)
                requestRender()
            }
            return true
        }
        if (gestureMode == AnnotationMode.DIMENSION) {
            if (!editor.updateDimension(normalizedPhotoPoint(screen, viewport))) return true
            magnifierFocusX = screen.x.toFloat().coerceIn(viewport.left.toFloat(), (viewport.left + viewport.width).toFloat())
            magnifierFocusY = screen.y.toFloat().coerceIn(viewport.top.toFloat(), (viewport.top + viewport.height).toFloat())
            requestRender()
            return true
        }
        if (hypot(screen.x - downScreen.x, screen.y - downScreen.y) > touchSlop) {
            navigated = true
            navigationPreviousCentroid = downScreen
            navigationPreviousDistance = 0.0
            viewportState = (gestureStartViewport ?: viewportState).panBy(screen - downScreen)
            navigationPreviousCentroid = screen
            parent?.requestDisallowInterceptTouchEvent(true)
            requestRender()
        }
        return true
    }

    private fun onGestureUp(event: MotionEvent, viewport: PhotoDrawingViewport): Boolean {
        if (!gestureActive) return false
        val index = event.findPointerIndex(activePointerId).takeIf { it >= 0 } ?: 0
        val screen = Vec2(event.getX(index).toDouble(), event.getY(index).toDouble())
        if (multiTouch || navigated) {
            resetGesture()
            resetMagnifier()
            parent?.requestDisallowInterceptTouchEvent(false)
            requestRender()
            return true
        }
        when (gestureMode) {
            AnnotationMode.MOVE -> finishMoveGesture(event, screen, viewport)
            AnnotationMode.DIMENSION -> finishDimensionGesture(screen, viewport)
            AnnotationMode.TEXT, AnnotationMode.ANGLE, AnnotationMode.AREA ->
                if (downInsidePhoto && viewportContains(viewport, screen)) finishPlacementGesture(screen, viewport)
        }
        resetGesture()
        resetMagnifier()
        parent?.requestDisallowInterceptTouchEvent(false)
        requestRender()
        return true
    }

    private fun finishMoveGesture(event: MotionEvent, screen: Vec2, viewport: PhotoDrawingViewport) {
        val armed = armedDragTarget
        if (armed != null) {
            val drag = editor.state.drag
            if (drag?.started == true) {
                val threshold = resources.getDimension(R.dimen.annotation_move_threshold).toDouble()
                editor.dragTo(viewport.photo(screen), Vec2(viewport.width, viewport.height), threshold)
                notifyMessage(moveCompletionMessage(drag))
            } else if (drag?.kind == AnnotationKind.AREA && drag.target.pointIndex == null) {
                addAreaPointOnDoubleTap(screen, event.eventTime)
            }
            editor.commitEdit()
            notifySelectionChanged()
        } else if (pendingTapTarget != null) {
            val tapped = pendingTapTarget!!
            editor.select(tapped)
            notifySelectionChanged()
            if (tapped.pointIndex == null &&
                editor.renderDocument.annotations[tapped.annotationId]?.kind == AnnotationKind.AREA) {
                addAreaPointOnDoubleTap(screen, event.eventTime)
            }
        } else {
            editor.select(null)
            notifySelectionChanged()
        }
    }

    private fun finishDimensionGesture(screen: Vec2, viewport: PhotoDrawingViewport) {
        if (editor.state.creation.dimension == null) return
        val threshold = 12f * resources.displayMetrics.density
        // New dimensions start with an empty label; readings enter a draft only on explicit action.
        if (editor.finishDimension(viewport.photo(screen, clampToPhoto = true),
                Vec2(viewport.width, viewport.height), threshold.toDouble(),
                UUID.randomUUID().toString(), "", context.getColor(R.color.annotation_color_red))) {
            notifySelectionChanged()
            notifyMessage(context.getString(R.string.annotation_dimension_empty_created_hint))
            onAnnotationCreated?.invoke(AnnotationMode.DIMENSION)
        }
        clearPreview()
    }

    private fun finishPlacementGesture(screen: Vec2, viewport: PhotoDrawingViewport) {
        val point = normalizedPhotoPoint(screen, viewport)
        when (gestureMode) {
            AnnotationMode.TEXT -> {
                val created = editor.placeText(point, UUID.randomUUID().toString(),
                    context.getString(R.string.annotation_text_placeholder), context.getColor(R.color.annotation_color_red))
                if (created) notifyMessage(context.getString(R.string.annotation_text_created_hint))
                notifySelectionChanged()
                if (created) onAnnotationCreated?.invoke(AnnotationMode.TEXT)
            }
            AnnotationMode.ANGLE -> {
                val result = editor.placeAnglePoint(point, UUID.randomUUID().toString(),
                    context.getColor(R.color.annotation_color_red))
                when (result) {
                    is AnnotationPlacementResult.Pending -> notifyMessage(if (result.pointCount == 1)
                        context.getString(R.string.annotation_angle_first_point_hint) else context.getString(R.string.annotation_angle_vertex_hint), showToast = true)
                    is AnnotationPlacementResult.Created -> notifyMessage(context.getString(R.string.annotation_angle_created_hint), showToast = true)
                    AnnotationPlacementResult.Rejected -> Unit
                }
                notifySelectionChanged()
                if (result is AnnotationPlacementResult.Created) onAnnotationCreated?.invoke(AnnotationMode.ANGLE)
            }
            AnnotationMode.AREA -> {
                editor.appendAreaPoint(point)
                notifyMessage(context.getString(R.string.annotation_area_pending, editor.state.creation.areaPoints.size))
                notifySelectionChanged()
            }
            else -> Unit
        }
    }

    private fun onGestureCancel(): Boolean {
        if (!gestureActive) return true
        editor.cancelEdit()
        editor.cancelDimension()
        resetGesture()
        resetMagnifier()
        parent?.requestDisallowInterceptTouchEvent(false)
        notifySelectionChanged()
        requestRender()
        return true
    }

    private fun resetGesture() {
        gestureActive = false
        activePointerId = -1
        armedDragTarget = null
        pendingTapTarget = null
        dragStartedNotified = false
        navigated = false
        multiTouch = false
        navigationPreviousCentroid = null
        navigationPreviousDistance = 0.0
        gestureStartViewport = null
    }

    private fun resetNavigationAnchor(event: MotionEvent, skipIndex: Int) {
        val current = pressedPoints(event, skipIndex)
        if (current.isEmpty()) {
            navigationPreviousCentroid = null
            navigationPreviousDistance = 0.0
            return
        }
        navigationPreviousCentroid = centroid(current)
        navigationPreviousDistance = averageDistance(current, navigationPreviousCentroid!!)
    }

    private fun updateNavigation(event: MotionEvent, skipIndex: Int) {
        val current = pressedPoints(event, skipIndex)
        val previous = navigationPreviousCentroid
        if (current.isEmpty()) return
        val nextCentroid = centroid(current)
        val nextDistance = averageDistance(current, nextCentroid)
        if (previous == null) {
            navigationPreviousCentroid = nextCentroid
            navigationPreviousDistance = nextDistance
            return
        }
        viewportState = if (current.size >= 2 && navigationPreviousDistance > 1e-6 && nextDistance > 1e-6) {
            twoPointerNavigationUpdate(previous, nextCentroid, navigationPreviousDistance, nextDistance, viewportState)
        } else {
            viewportState.panBy(nextCentroid - previous)
        }
        navigationPreviousCentroid = nextCentroid
        navigationPreviousDistance = nextDistance
        requestRender()
    }

    private fun pressedPoints(event: MotionEvent, skipIndex: Int): List<Vec2> {
        val result = mutableListOf<Vec2>()
        for (index in 0 until event.pointerCount) {
            if (index == skipIndex) continue
            result += Vec2(event.getX(index).toDouble(), event.getY(index).toDouble())
        }
        return result
    }

    private fun centroid(points: List<Vec2>): Vec2 =
        Vec2(points.sumOf { it.x } / points.size, points.sumOf { it.y } / points.size)

    private fun averageDistance(points: List<Vec2>, center: Vec2): Double =
        points.sumOf { hypot(it.x - center.x, it.y - center.y) } / points.size

    private fun viewportContains(viewport: PhotoDrawingViewport, screen: Vec2): Boolean =
        screen.x >= viewport.left && screen.x <= viewport.left + viewport.width &&
            screen.y >= viewport.top && screen.y <= viewport.top + viewport.height

    private fun dimensionPreview(): DimensionAnnotation? = editor.state.creation.dimension?.let {
        DimensionAnnotation("preview", it.start, it.end, "", context.getColor(R.color.annotation_color_red))
    }

    private fun moveCompletionMessage(drag: AnnotationDrag): String {
        val resource = if (drag.target.pointIndex == null) when (drag.kind) {
            AnnotationKind.DIMENSION -> R.string.annotation_move_dimension
            AnnotationKind.TEXT -> R.string.annotation_move_text
            AnnotationKind.ANGLE -> R.string.annotation_move_angle
            AnnotationKind.AREA -> R.string.annotation_move_area
        } else when (drag.kind) {
            AnnotationKind.DIMENSION -> R.string.annotation_move_dimension_endpoint
            AnnotationKind.ANGLE -> R.string.annotation_move_angle_point
            AnnotationKind.AREA -> R.string.annotation_move_area_point
            AnnotationKind.TEXT -> R.string.annotation_move_text
        }
        return context.getString(resource)
    }

    private fun notifyMessage(text: String, showToast: Boolean = false, error: Boolean = false) {
        onMessage?.invoke(AnnotationNotice(text, showToast, error))
    }

    private fun resetMagnifier() {
        magnifierFocusX = null
        magnifierFocusY = null
    }

    private fun annotation(kind: AnnotationKind, index: Int): CoreAnnotation? =
        editor.renderDocument.annotations.values.filter { it.kind == kind }.getOrNull(index)
    private fun edit(command: AnnotationCommand): Boolean =
        if (editor.hasPreview) editor.preview(command) else editor.execute(command)
    private fun deleteMark(kind: AnnotationKind, index: Int): Boolean =
        annotation(kind, index)?.let { edit(DeleteAnnotationCommand(it.id)) } ?: false
    private fun replaceDimension(index: Int, mark: DimensionMark): Boolean =
        (annotation(AnnotationKind.DIMENSION, index) as? DimensionAnnotation)?.let {
            edit(UpdateAnnotationCommand(it.copy(label = mark.label, colorArgb = mark.color, thicknessPreset = mark.thickness)))
        } ?: false
    private fun replaceText(index: Int, mark: TextMark): Boolean =
        (annotation(AnnotationKind.TEXT, index) as? TextAnnotation)?.let {
            edit(UpdateAnnotationCommand(it.copy(text = mark.text, colorArgb = mark.color, sizePreset = mark.textSize, whiteBackground = mark.whiteBackground)))
        } ?: false
    private fun replaceAngle(index: Int, mark: AngleMark): Boolean =
        (annotation(AnnotationKind.ANGLE, index) as? AngleAnnotation)?.let {
            edit(UpdateAnnotationCommand(it.copy(label = mark.label, colorArgb = mark.color)))
        } ?: false
    private fun replaceArea(index: Int, mark: AreaMark): Boolean =
        (annotation(AnnotationKind.AREA, index) as? AreaAnnotation)?.let {
            edit(UpdateAnnotationCommand(it.copy(label = mark.label, colorArgb = mark.color)))
        } ?: false
    private fun normalizedPhotoPoint(screen: Vec2, viewport: PhotoDrawingViewport) =
        viewport.photo(screen, clampToPhoto = true)

    private fun photoMagnifierStyle() = PhotoMagnifierStyle(
        androidx.compose.ui.graphics.Color(context.getColor(R.color.annotation_magnifier_background)),
        androidx.compose.ui.graphics.Color(context.getColor(R.color.white)), androidx.compose.ui.graphics.Color(selectionPaint.color),
        resources.getDimension(R.dimen.annotation_magnifier_border_width), resources.getDimension(R.dimen.annotation_magnifier_crosshair_width),
        resources.getDimension(R.dimen.annotation_magnifier_crosshair_half_length))

    private fun selectedAnnotationIndex(kind: AnnotationKind): Int {
        val id = editor.state.selection?.annotationId ?: return -1
        return editor.renderDocument.annotations.values.filter { it.kind == kind }.indexOfFirst { it.id == id }
    }

    private fun selectAnnotation(kind: AnnotationKind, index: Int, pointIndex: Int? = null) {
        editor.select(annotation(kind, index)?.let { AnnotationSelectionTarget(it.id, pointIndex) })
    }

    private fun selectArea(index: Int, pointIndex: Int? = null) = selectAnnotation(AnnotationKind.AREA, index, pointIndex)
    private fun clearSelection() = editor.select(null)
    internal fun editorState() = editor.state

    private fun addAreaPointOnDoubleTap(screen: Vec2, atMillis: Long) {
        val viewport = currentViewport() ?: return
        val areaId = editor.state.selection?.annotationId ?: return
        val edgeIndex = annotationHitTest(viewport).areaEdgeAt(areaId, viewport.photo(screen)) ?: return
        when (editor.tapAreaEdge(areaId, edgeIndex, atMillis,
            resources.getInteger(R.integer.annotation_area_edge_double_tap_window_ms).toLong())) {
            AreaEdgeTapResult.INSERTED -> notifyMessage(context.getString(R.string.annotation_area_point_added))
            AreaEdgeTapResult.PENDING -> notifyMessage(context.getString(R.string.annotation_area_point_add_again))
            AreaEdgeTapResult.REJECTED -> Unit
        }
    }

    private fun annotationHitTest(viewport: PhotoDrawingViewport) = AnnotationHitTest(editor.renderDocument,
        Vec2(viewport.width, viewport.height), AnnotationHitTolerances(
            resources.getDimension(R.dimen.annotation_hit_line).toDouble(),
            resources.getDimension(R.dimen.annotation_hit_text).toDouble(),
            resources.getDimension(R.dimen.annotation_hit_control).toDouble(),
            resources.getDimension(R.dimen.annotation_hit_area_vertex).toDouble(),
            resources.getDimension(R.dimen.annotation_hit_area_edge).toDouble()))

    private fun drawingSceneState() = AnnotationSceneState(
        selectedIds = setOfNotNull(editor.state.selection?.annotationId),
        selectedAreaPoint = selectedAreaPointIndex,
        dimensionPreview = dimensionPreview(),
        pendingAngle = editor.state.creation.anglePoints,
        pendingArea = editor.state.creation.areaPoints,
    )

    private fun annotationSceneStyle() = AnnotationSceneStyle(annotationControlStyle(),
        androidx.compose.ui.graphics.Color(context.getColor(R.color.annotation_label_background)),
        androidx.compose.ui.graphics.Color(context.getColor(R.color.annotation_color_red)))
    private fun annotationSceneLabels() = AnnotationSceneLabels(context.getString(R.string.annotation_text_placeholder)) {
        context.getString(R.string.annotation_angle_label, it)
    }

    private fun RectF.photoViewport() = PhotoDrawingViewport(left.toDouble(), top.toDouble(), width().toDouble(), height().toDouble())
    private fun drawingDensity() = Density(resources.displayMetrics.density, resources.configuration.fontScale)
    private fun annotationControlStyle() = AnnotationControlStyle(androidx.compose.ui.graphics.Color(selectionPaint.color),
        androidx.compose.ui.graphics.Color(selectionHaloPaint.color), androidx.compose.ui.graphics.Color(context.getColor(R.color.annotation_selected_vertex)))

    private fun clearPreview() = editor.cancelDimension()

    private fun notifySelectionChanged() {
        val selection = when {
            selectedIndex in marks.indices -> AnnotationSelection.Dimension(marks[selectedIndex])
            selectedTextIndex in textMarks.indices -> AnnotationSelection.Text(textMarks[selectedTextIndex])
            selectedAngleIndex in angleMarks.indices -> AnnotationSelection.Angle(angleMarks[selectedAngleIndex])
            selectedAreaIndex in areaMarks.indices -> AnnotationSelection.Area(
                areaMarks[selectedAreaIndex],
                selectedAreaPointIndex,
            )
            else -> null
        }
        onSelectionChanged?.invoke(selection)
    }
}
