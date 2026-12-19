package com.example.boschlaser.ui

import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import com.example.boschlaser.shared.editor.ToolType

/** Maximum height available to a property sheet; provided by the screen in root pixels. */
internal val LocalSketchPropertyMaxHeight = compositionLocalOf<Dp?> { null }

/** One tool state decides whether the secondary tool row exists and how much height it consumes. */
fun sketchEditToolbarVisible(tool: ToolType, hasSelectedRoom: Boolean, hasDimensionControls: Boolean = true): Boolean =
    when (tool) {
        ToolType.SELECT -> !hasSelectedRoom
        ToolType.PAN, ToolType.ROOM, ToolType.NOTE -> false
        ToolType.DIMENSION -> hasDimensionControls
        else -> true
    }

/** Root-coordinate bounds of overlays used by the screen and the magnifier placement. */
data class SketchOverlayLayout(
    val rootWidth: Int,
    val rootHeight: Int,
    val toolbarBottom: Int,
    val bottomOverlayTop: Int,
    val actions: Rect = Rect.Zero,
    val selectionActions: Rect = Rect.Zero,
)

/**
 * Reserves vertical room for top actions and the right-side action column before sizing a
 * property sheet. The default [actionsHeightPx] == null keeps the pre-column formula for callers
 * that have no measured action column.
 */
internal fun sketchPropertyMaxHeightPx(rootHeight: Int, bottomPadding: Int, gap: Int,
    gridHeight: Int, toolbarBottom: Int, topGap: Int,
    actionsHeightPx: Int? = null, selectionHeightPx: Int = 0): Int {
    if (actionsHeightPx == null) {
        return (rootHeight - bottomPadding - gap - gridHeight - toolbarBottom - topGap).coerceAtLeast(0)
    }
    val actionsBottom = toolbarBottom + topGap + actionsHeightPx
    val selectionTop = actionsBottom + topGap
    val reservedTop = maxOf(actionsBottom, selectionTop + selectionHeightPx) + topGap
    return (rootHeight - bottomPadding - gap - gridHeight - reservedTop).coerceAtLeast(0)
}

internal fun MutableIntState.updateIfChanged(value: Int) {
    if (intValue != value) intValue = value
}

internal fun sketchUsableRect(layout: SketchOverlayLayout): Rect {
    if (layout.rootWidth <= 0 || layout.rootHeight <= 0) return Rect.Zero
    val top = layout.toolbarBottom.coerceIn(0, layout.rootHeight)
    val bottom = layout.bottomOverlayTop.takeIf { it > 0 }?.coerceIn(top, layout.rootHeight) ?: layout.rootHeight
    return Rect(0f, top.toFloat(), layout.rootWidth.toFloat(), bottom.toFloat())
}

internal fun sketchUsableRect(bounds: ScaleBarBounds): Rect = sketchUsableRect(bounds.snapshot())

/**
 * Returns null only while the screen layout is not yet measured. A measured screen always returns
 * a placement area (even when its usable height is zero) so the canvas can hide the lens instead of
 * falling back to an unobstructed full-canvas placement.
 */
fun magnifierPlacementFor(bounds: ScaleBarBounds?): MagnifierPlacementArea? {
    if (bounds == null) return null
    val layout = bounds.snapshot()
    if (layout.rootWidth <= 0 || layout.rootHeight <= 0) return null
    val available = sketchUsableRect(layout)
    val obstacles = listOf(bounds.actions, bounds.selectionActions).filter { it.width > 0f && it.height > 0f }
    return MagnifierPlacementArea(available, obstacles)
}

internal fun sketchScreenLayout(rootWidth: Int, rootHeight: Int, toolbarBottom: Int,
    bottomOverlayTop: Int, actions: Rect, selectionActions: Rect): SketchOverlayLayout =
    SketchOverlayLayout(rootWidth, rootHeight, toolbarBottom, bottomOverlayTop, actions, selectionActions)

/** Root coordinates for action buttons: top actions start 8 dp below the actual top overlay edge. */
internal fun sketchActionsOffset(rootWidth: Int, toolbarBottom: Int, actionsWidth: Int, actionsEnd: Int, topGap: Int):
    Pair<Int, Int> = Pair((rootWidth - actionsEnd - actionsWidth).coerceAtLeast(0), toolbarBottom + topGap)

/**
 * Places the right-side action column inside the unobstructed vertical area. When the column
 * overlaps the top action row horizontally it starts below that row; otherwise it is centered in
 * the area between the top overlay and the bottom controls.
 */
internal fun sketchSelectionActionsOffset(rootWidth: Int, rootHeight: Int, toolbarBottom: Int,
    bottomOverlayTop: Int, contentWidth: Int, contentHeight: Int, end: Int,
    actions: Rect = Rect.Zero, gap: Int = 0): Pair<Int, Int> {
    val topBase = toolbarBottom.coerceIn(0, rootHeight)
    val bottom = bottomOverlayTop.takeIf { it > 0 }?.coerceIn(topBase, rootHeight) ?: rootHeight
    val contentLeft = (rootWidth - end - contentWidth).coerceAtLeast(0)
    val overlapsActions = actions.width > 0f && actions.height > 0f &&
        contentLeft < actions.right && contentLeft + contentWidth > actions.left
    val top = if (overlapsActions) maxOf(topBase, actions.bottom.toInt() + gap) else topBase
    val available = (bottom - top).coerceAtLeast(0)
    val y = top + ((available - contentHeight) / 2).coerceAtLeast(0)
    return Pair(contentLeft, y)
}

/** Measured action rectangles avoid one another and the property/snap stack. */
fun sketchActionRectsDisjoint(actions: Rect, selectionActions: Rect, properties: Rect): Boolean =
    !actions.overlaps(selectionActions) && !actions.overlaps(properties) && !selectionActions.overlaps(properties)

/** Overlay containers use this so taps in their empty areas cannot fall through to the canvas. */
internal fun Modifier.consumeSketchOverlayPointer(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Final)
        }
    }
}
