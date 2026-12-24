package com.example.boschlaser.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Maximum height for the temporary bottom input panel, keeping its actions inside the screen. */
val LocalSketchBottomEditorMaxHeight = staticCompositionLocalOf<Dp?> { null }

/** Host-provided resources keep platform appearance separate from page arrangement. */
data class SketchScreenStyle(
    val toolbarBackground: Color,
    val toolbarElevation: Dp,
    val propertyHorizontalMargin: Dp,
    val propertyGap: Dp,
    val commandBarHeight: Dp = 48.dp,
    val contextRowHeight: Dp = 48.dp,
    val mainToolbarHeight: Dp = 56.dp,
)

class SketchFloatingDelete(
    val identity: String,
    val label: String,
    val vertex: Boolean = false,
    val enabled: Boolean = true,
    val reason: String = "",
    val onDelete: (String) -> Unit,
)

fun SketchContextState.floatingDelete(labels: SketchContextLabels, callbacks: SketchContextCallbacks): SketchFloatingDelete? {
    val id = model.floatingDeleteId ?: return null
    val vertex = id == SketchContextActionId.DELETE_VERTEX
    return SketchFloatingDelete(objectMenuIdentity, labels.actionDescription(id), vertex, model.deleteEnabled,
        deleteVertexReason, if (vertex) callbacks.onDeleteVertex else callbacks.onObjectMenuDelete)
}

class ScaleBarBounds {
    private val originX = mutableIntStateOf(0)
    private val originY = mutableIntStateOf(0)
    private val rawToolbarBottom = mutableIntStateOf(0)
    private val rawControlsTop = mutableIntStateOf(0)
    private val rootWidth = mutableIntStateOf(0)
    private val rootHeight = mutableIntStateOf(0)
    private val gridHeight = mutableIntStateOf(0)

    internal val rootWidthPx: Int get() = rootWidth.intValue
    internal val rootHeightPx: Int get() = rootHeight.intValue
    internal val toolbarBottomPx: Int get() = rawToolbarBottom.intValue - originY.intValue
    internal val controlsTopPx: Int get() = rawControlsTop.intValue - originY.intValue
    internal val bottomOverlayTopPx: Int get() = controlsTopPx
    internal val gridHeightPx: Int get() = gridHeight.intValue

    internal fun updateOrigin(x: Int, y: Int) {
        originX.updateIfChanged(x)
        originY.updateIfChanged(y)
    }

    internal fun updateRoot(width: Int, height: Int) {
        rootWidth.updateIfChanged(width)
        rootHeight.updateIfChanged(height)
    }

    internal fun updateTopBottom(bottom: Int) {
        rawToolbarBottom.updateIfChanged(bottom)
    }

    internal fun updateGrid(rect: Rect) {
        gridHeight.updateIfChanged(rect.height.roundToInt())
        rawControlsTop.updateIfChanged(rect.top.roundToInt())
    }

    internal fun updateBottomOverlay(rect: Rect) {
        gridHeight.updateIfChanged(rect.height.roundToInt())
        rawControlsTop.updateIfChanged(rect.top.roundToInt())
    }

    internal fun snapshot(): SketchOverlayLayout = SketchOverlayLayout(
        rootWidthPx, rootHeightPx, toolbarBottomPx, bottomOverlayTopPx,
    )
}

/** Single sketch layout: full-size canvas, fixed top chrome, optional 48 dp context row and bottom toolbar overlays. */
@Composable
fun SketchScreen(
    showProperties: Boolean,
    topInset: Dp,
    bottomInset: Dp,
    style: SketchScreenStyle,
    canvas: @Composable (ScaleBarBounds) -> Unit,
    properties: @Composable () -> Unit,
    dialogs: @Composable () -> Unit,
    guidance: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
    commandBar: @Composable () -> Unit,
    contextRow: (@Composable () -> Unit)? = null,
    mainToolbar: @Composable () -> Unit,
    bottomEditor: (@Composable () -> Unit)? = null,
    onBottomEditorOutsidePointer: (() -> Unit)? = null,
    floatingDelete: SketchFloatingDelete? = null,
) {
    val bounds = remember { ScaleBarBounds() }
    val density = LocalDensity.current
    val topGapPx = with(density) { 8.dp.roundToPx() }
    val bottomInsetPx = with(density) { bottomInset.roundToPx() }
    val gapPx = with(density) { style.propertyGap.roundToPx() }
    var topBaseHeightPx by remember { mutableIntStateOf(0) }
    val guidanceBudgetPx = if (bounds.rootHeightPx > 0 && bounds.gridHeightPx > 0 && topBaseHeightPx > 0) {
        val available = bounds.rootHeightPx - bottomInsetPx
        val nonGuidanceNeeded = topGapPx + bounds.gridHeightPx + gapPx
        (available - bounds.toolbarBottomPx - nonGuidanceNeeded).coerceAtLeast(0)
    } else Int.MAX_VALUE
    val guidanceModifier = if (guidanceBudgetPx < bounds.rootHeightPx) {
        Modifier.heightIn(max = with(density) { guidanceBudgetPx.toDp() })
    } else Modifier
    val propertyLimitPx = if (bounds.rootHeightPx > 0 && bounds.toolbarBottomPx > 0) {
        val mainToolbarPx = with(density) { style.mainToolbarHeight.roundToPx() }
        (bounds.rootHeightPx - bottomInsetPx - mainToolbarPx - gapPx - bounds.toolbarBottomPx - topGapPx).coerceAtLeast(0)
    } else null
    val propertyMaxHeight: Dp? = propertyLimitPx?.let { with(density) { it.toDp() } }
    val editorMaxHeight: Dp? = if (bounds.rootHeightPx > 0 && bounds.toolbarBottomPx > 0) {
        val available = (bounds.rootHeightPx - bottomInsetPx - bounds.toolbarBottomPx - topGapPx - gapPx).coerceAtLeast(0)
        with(density) { available.toDp() }
    } else null

    Box(modifier.fillMaxSize()
        .onGloballyPositioned {
            val position = it.positionInRoot()
            bounds.updateOrigin(position.x.roundToInt(), position.y.roundToInt())
        }
        .onSizeChanged { bounds.updateRoot(it.width, it.height) }) {
        Box(Modifier.fillMaxSize()) { canvas(bounds) }
        if (bottomEditor != null && onBottomEditorOutsidePointer != null) {
            // Canvas taps outside the temporary input panel cancel the draft without editing the model.
            Box(Modifier.fillMaxSize().pointerInput(bottomEditor, onBottomEditorOutsidePointer) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    onBottomEditorOutsidePointer.invoke()
                }
            })
        }
        if (floatingDelete != null && !showProperties && bottomEditor == null) {
            val rowHeight = if (contextRow == null) 0.dp else style.contextRowHeight
            key(floatingDelete.identity, floatingDelete.vertex) {
                SketchDeleteButton(floatingDelete, Modifier.align(Alignment.BottomEnd)
                    .padding(end = style.propertyHorizontalMargin,
                        bottom = bottomInset + style.mainToolbarHeight + rowHeight + style.propertyGap))
            }
        }
        Surface(Modifier.align(Alignment.TopCenter).fillMaxWidth().testTag("sketch-top-overlay")
            .onGloballyPositioned { bounds.updateTopBottom(it.boundsInRoot().bottom.roundToInt()) }
            .consumeSketchOverlayPointer(),
            color = style.toolbarBackground, shadowElevation = style.toolbarElevation) {
            Column(Modifier.padding(top = topInset)) {
                Box(Modifier.fillMaxWidth().onSizeChanged {
                    if (topBaseHeightPx != it.height) topBaseHeightPx = it.height
                }) {
                    Box(Modifier.fillMaxWidth().height(style.commandBarHeight)) { commandBar() }
                }
                Box(Modifier.fillMaxWidth().then(guidanceModifier).testTag("sketch-guidance")) { guidance() }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .onGloballyPositioned { bounds.updateBottomOverlay(it.boundsInRoot()) },
            ) {
                if (bottomEditor != null) {
                    CompositionLocalProvider(LocalSketchBottomEditorMaxHeight provides editorMaxHeight) {
                        Box(Modifier.fillMaxWidth().consumeSketchOverlayPointer()) { bottomEditor() }
                    }
                } else {
                    if (showProperties) {
                        CompositionLocalProvider(LocalSketchPropertyMaxHeight provides propertyMaxHeight) {
                            Box(Modifier.fillMaxWidth().padding(horizontal = style.propertyHorizontalMargin)
                                .padding(bottom = style.propertyGap)
                                .then(if (propertyMaxHeight != null) Modifier.heightIn(max = propertyMaxHeight) else Modifier)
                                .consumeSketchOverlayPointer()) { properties() }
                        }
                    } else if (contextRow != null) {
                        Box(Modifier.fillMaxWidth().height(style.contextRowHeight)
                            .consumeSketchOverlayPointer()) { contextRow() }
                    }
                    Box(Modifier.fillMaxWidth().height(style.mainToolbarHeight)
                        .consumeSketchOverlayPointer()) { mainToolbar() }
                }
                Box(Modifier.fillMaxWidth().height(bottomInset))
            }
        }
        dialogs()
    }
}

@Composable
private fun SketchDeleteButton(action: SketchFloatingDelete, modifier: Modifier) {
    val description = if (!action.enabled && action.reason.isNotBlank()) "${action.label} ${action.reason}" else action.label
    Surface(
        onClick = { action.onDelete(action.identity) },
        enabled = action.enabled,
        shape = CircleShape,
        shadowElevation = 4.dp,
        color = MaterialTheme.colorScheme.surface,
        contentColor = if (action.enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.testTag("sketch-floating-delete").semantics {
            contentDescription = description
            role = Role.Button
        },
    ) {
        if (action.vertex) {
            Row(Modifier.height(48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                DrawingIcon("delete_point")
                Text(action.label, style = MaterialTheme.typography.labelLarge)
            }
        } else {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { DrawingIcon("delete") }
        }
    }
}
