package com.example.boschlaser.ui

import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp

/** Maximum height available to a property sheet; provided by the screen in root pixels. */
internal val LocalSketchPropertyMaxHeight = compositionLocalOf<Dp?> { null }

/** Root-coordinate bounds of overlays used by the screen and the magnifier placement. */
data class SketchOverlayLayout(
    val rootWidth: Int,
    val rootHeight: Int,
    val toolbarBottom: Int,
    val bottomOverlayTop: Int,
)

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
    return MagnifierPlacementArea(sketchUsableRect(layout))
}

internal fun sketchScreenLayout(rootWidth: Int, rootHeight: Int, toolbarBottom: Int,
    bottomOverlayTop: Int): SketchOverlayLayout =
    SketchOverlayLayout(rootWidth, rootHeight, toolbarBottom, bottomOverlayTop)

/** Overlay containers use this so taps in their empty areas cannot fall through to the canvas. */
internal fun Modifier.consumeSketchOverlayPointer(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Final)
        }
    }
}
