package com.example.boschlaser.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Host-provided resources keep platform appearance separate from page arrangement. */
data class SketchScreenStyle(
    val toolbarBackground: Color,
    val toolbarElevation: Dp,
    val editToolbarHeight: Dp,
    val actionsEnd: Dp,
    val selectionActionsEnd: Dp,
    val bottomMargin: Dp,
    val propertyHorizontalMargin: Dp,
    val propertyGap: Dp,
    val commandBarHeight: Dp = 48.dp,
    val contextRowHeight: Dp = 48.dp,
    val mainToolbarHeight: Dp = 56.dp,
)

class ScaleBarBounds {
    private val originX = mutableIntStateOf(0)
    private val originY = mutableIntStateOf(0)
    private val rawToolbarBottom = mutableIntStateOf(0)
    private val rawControlsTop = mutableIntStateOf(0)
    private val rootWidth = mutableIntStateOf(0)
    private val rootHeight = mutableIntStateOf(0)
    private val gridHeight = mutableIntStateOf(0)
    private val _actions = mutableStateOf(Rect.Zero)
    private val _selectionActions = mutableStateOf(Rect.Zero)

    private fun relative(rect: Rect) = Rect(
        rect.left - originX.intValue, rect.top - originY.intValue,
        rect.right - originX.intValue, rect.bottom - originY.intValue,
    )

    internal val actions: Rect get() = relative(_actions.value)
    internal val selectionActions: Rect get() = relative(_selectionActions.value)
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

    internal fun updateActions(rect: Rect) {
        if (_actions.value != rect) _actions.value = rect
    }

    internal fun updateSelectionActions(rect: Rect) {
        if (_selectionActions.value != rect) _selectionActions.value = rect
    }

    internal fun snapshot(): SketchOverlayLayout = SketchOverlayLayout(
        rootWidthPx, rootHeightPx, toolbarBottomPx, bottomOverlayTopPx, actions, selectionActions,
    )
}

/** Panels overlay the full viewport; expanding properties never resizes the sketch canvas. */
@Composable
fun SketchScreen(
    showProperties: Boolean,
    topInset: Dp,
    bottomInset: Dp,
    style: SketchScreenStyle,
    showEditToolbar: Boolean = true,
    canvas: @Composable (ScaleBarBounds) -> Unit,
    toolbar: @Composable () -> Unit,
    editToolbar: @Composable () -> Unit,
    actions: @Composable () -> Unit,
    selectionActions: @Composable () -> Unit,
    gridSnap: @Composable () -> Unit,
    properties: @Composable () -> Unit,
    dialogs: @Composable () -> Unit,
    guidance: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
    commandBar: (@Composable () -> Unit)? = null,
    contextRow: (@Composable () -> Unit)? = null,
    mainToolbar: (@Composable () -> Unit)? = null,
) {
    val newLayout = commandBar != null || contextRow != null || mainToolbar != null
    val bounds = remember { ScaleBarBounds() }
    val density = LocalDensity.current
    val topGapPx = with(density) { 8.dp.roundToPx() }
    val bottomPaddingPx = with(density) { (bottomInset + style.bottomMargin).roundToPx() }
    val bottomInsetPx = with(density) { bottomInset.roundToPx() }
    val gapPx = with(density) { style.propertyGap.roundToPx() }
    val actionsEndPx = with(density) { style.actionsEnd.roundToPx() }
    val selectionEndPx = with(density) { style.selectionActionsEnd.roundToPx() }
    var actionsWidthPx by remember { mutableIntStateOf(0) }
    var actionsHeightPx by remember { mutableIntStateOf(0) }
    var selectionWidthPx by remember { mutableIntStateOf(0) }
    var selectionHeightPx by remember { mutableIntStateOf(0) }
    var topBaseHeightPx by remember { mutableIntStateOf(0) }
    val topInsetPx = with(density) { topInset.roundToPx() }
    val minPropertyHeightPx = if (showProperties) with(density) { 120.dp.roundToPx() } else 0
    val guidanceBudgetPx = if (bounds.rootHeightPx > 0 && bounds.gridHeightPx > 0 && topBaseHeightPx > 0) {
        val available = bounds.rootHeightPx - bottomPaddingPx
        val nonGuidanceNeeded = topGapPx + actionsHeightPx + topGapPx + selectionHeightPx +
            topGapPx + bounds.gridHeightPx + gapPx + minPropertyHeightPx
        (available - (topInsetPx + topBaseHeightPx) - nonGuidanceNeeded).coerceAtLeast(0)
    } else Int.MAX_VALUE
    val guidanceModifier = if (guidanceBudgetPx < bounds.rootHeightPx) {
        Modifier.heightIn(max = with(density) { guidanceBudgetPx.toDp() })
    } else Modifier
    val propertyLimitPx = if (bounds.rootHeightPx > 0 && bounds.gridHeightPx > 0) {
        sketchPropertyMaxHeightPx(bounds.rootHeightPx, bottomPaddingPx, gapPx, bounds.gridHeightPx,
            bounds.toolbarBottomPx, topGapPx, actionsHeightPx, selectionHeightPx)
    } else null
    val newPropertyLimitPx = if (bounds.rootHeightPx > 0 && bounds.toolbarBottomPx > 0) {
        val mainToolbarPx = with(density) { style.mainToolbarHeight.roundToPx() }
        (bounds.rootHeightPx - bottomInsetPx - mainToolbarPx - gapPx - bounds.toolbarBottomPx - topGapPx).coerceAtLeast(0)
    } else null
    val propertyMaxHeight: Dp? = (if (newLayout) newPropertyLimitPx else propertyLimitPx)?.let {
        with(density) { it.toDp() }
    }

    Box(modifier.fillMaxSize()
        .onGloballyPositioned {
            val position = it.positionInRoot()
            bounds.updateOrigin(position.x.roundToInt(), position.y.roundToInt())
        }
        .onSizeChanged { bounds.updateRoot(it.width, it.height) }) {
        Box(Modifier.fillMaxSize()) { canvas(bounds) }
        Surface(Modifier.align(Alignment.TopCenter).fillMaxWidth().testTag("sketch-top-overlay")
            .onGloballyPositioned { bounds.updateTopBottom(it.boundsInRoot().bottom.roundToInt()) }
            .consumeSketchOverlayPointer(),
            color = style.toolbarBackground, shadowElevation = style.toolbarElevation) {
            Column(Modifier.padding(top = topInset)) {
                Box(Modifier.fillMaxWidth().onSizeChanged {
                    if (topBaseHeightPx != it.height) topBaseHeightPx = it.height
                }) {
                    if (newLayout) {
                        Column {
                            if (commandBar != null) {
                                Box(Modifier.fillMaxWidth().height(style.commandBarHeight)) { commandBar() }
                            } else toolbar()
                        }
                    } else {
                        Column {
                            toolbar()
                            if (showEditToolbar) {
                                Box(Modifier.fillMaxWidth().height(style.editToolbarHeight)) { editToolbar() }
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().then(guidanceModifier).testTag("sketch-guidance")) { guidance() }
            }
        }
        if (newLayout) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .onGloballyPositioned { bounds.updateBottomOverlay(it.boundsInRoot()) },
                ) {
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
                        .consumeSketchOverlayPointer()) { mainToolbar?.invoke() }
                    Box(Modifier.fillMaxWidth().height(bottomInset))
                }
            }
        } else {
            Layout(modifier = Modifier.fillMaxSize().padding(bottom = bottomInset + style.bottomMargin),
                content = {
                    Box(Modifier.onGloballyPositioned { bounds.updateGrid(it.boundsInRoot()) }
                        .consumeSketchOverlayPointer()) { gridSnap() }
                    if (showProperties) {
                        CompositionLocalProvider(LocalSketchPropertyMaxHeight provides propertyMaxHeight) {
                            Box(Modifier.fillMaxWidth().padding(horizontal = style.propertyHorizontalMargin).then(
                                if (propertyMaxHeight != null) Modifier.heightIn(max = propertyMaxHeight) else Modifier)
                                .consumeSketchOverlayPointer()) { properties() }
                        }
                    }
                }) { measurables, constraints ->
                // Measure each overlay against the full available height, as in the Android host.
                // Reserving snap-control height first would shrink tall property panels.
                val overlayConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                val grid = measurables[0].measure(overlayConstraints)
                val property = if (showProperties) measurables[1].measure(overlayConstraints) else null
                val propertyOffset = property?.let { it.height + style.propertyGap.roundToPx() } ?: 0
                val gridTop = constraints.maxHeight - propertyOffset - grid.height
                layout(constraints.maxWidth, constraints.maxHeight) {
                    property?.let { it.placeRelative(0, constraints.maxHeight - it.height) }
                    grid.placeRelative((constraints.maxWidth - grid.width) / 2, gridTop)
                }
            }
            Box(Modifier.align(Alignment.TopStart)
                .offset {
                    val (x, y) = sketchActionsOffset(bounds.rootWidthPx, bounds.toolbarBottomPx,
                        actionsWidthPx, actionsEndPx, topGapPx)
                    IntOffset(x, y)
                }
                .onSizeChanged {
                    if (actionsWidthPx != it.width) actionsWidthPx = it.width
                    if (actionsHeightPx != it.height) actionsHeightPx = it.height
                }
                .onGloballyPositioned { bounds.updateActions(it.boundsInRoot()) }
                .consumeSketchOverlayPointer()) { actions() }
            Box(Modifier.align(Alignment.TopStart)
                .offset {
                    val (x, y) = sketchSelectionActionsOffset(bounds.rootWidthPx, bounds.rootHeightPx,
                        bounds.toolbarBottomPx, bounds.bottomOverlayTopPx, selectionWidthPx, selectionHeightPx,
                        selectionEndPx, bounds.actions, topGapPx)
                    IntOffset(x, y)
                }
                .onSizeChanged {
                    if (selectionWidthPx != it.width) selectionWidthPx = it.width
                    if (selectionHeightPx != it.height) selectionHeightPx = it.height
                }
                .onGloballyPositioned { bounds.updateSelectionActions(it.boundsInRoot()) }
                .consumeSketchOverlayPointer()) { selectionActions() }
        }
        dialogs()
    }
}
