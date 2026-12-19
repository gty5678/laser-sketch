package com.example.boschlaser.ui

import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Rect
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

internal fun sketchPropertyMaxHeightPx(rootHeight: Int, bottomPadding: Int, gap: Int,
    gridHeight: Int, toolbarBottom: Int, topGap: Int): Int =
    (rootHeight - bottomPadding - gap - gridHeight - toolbarBottom - topGap).coerceAtLeast(0)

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

fun magnifierPlacementFor(bounds: ScaleBarBounds?): MagnifierPlacementArea? {
    if (bounds == null) return null
    val layout = bounds.snapshot()
    val available = sketchUsableRect(layout)
    if (available.width <= 0f || available.height <= 0f) return null
    val obstacles = listOf(bounds.actions, bounds.selectionActions).filter { it.width > 0f && it.height > 0f }
    return MagnifierPlacementArea(available, obstacles)
}

internal fun sketchScreenLayout(rootWidth: Int, rootHeight: Int, toolbarBottom: Int,
    bottomOverlayTop: Int, actions: Rect, selectionActions: Rect): SketchOverlayLayout =
    SketchOverlayLayout(rootWidth, rootHeight, toolbarBottom, bottomOverlayTop, actions, selectionActions)

/** Root coordinates for action buttons: top actions start 8 dp below the actual top overlay edge. */
internal fun sketchActionsOffset(rootWidth: Int, toolbarBottom: Int, actionsWidth: Int, actionsEnd: Int, topGap: Int):
    Pair<Int, Int> = Pair((rootWidth - actionsEnd - actionsWidth).coerceAtLeast(0), toolbarBottom + topGap)

/** Center the right-side selection actions inside the actually unobstructed vertical area. */
internal fun sketchSelectionActionsOffset(rootWidth: Int, rootHeight: Int, toolbarBottom: Int,
    bottomOverlayTop: Int, contentWidth: Int, contentHeight: Int, end: Int): Pair<Int, Int> {
    val top = toolbarBottom.coerceIn(0, rootHeight)
    val bottom = bottomOverlayTop.takeIf { it > 0 }?.coerceIn(top, rootHeight) ?: rootHeight
    val y = top + ((bottom - top - contentHeight) / 2).coerceAtLeast(0)
    return Pair((rootWidth - end - contentWidth).coerceAtLeast(0), y)
}
