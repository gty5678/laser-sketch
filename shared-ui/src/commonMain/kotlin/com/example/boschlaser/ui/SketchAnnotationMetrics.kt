package com.example.boschlaser.ui

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.paperToScreenPx

/**
 * Minimum on-screen paper text height in canvas pixels before display-only culling.
 * Kept in canvas pixels so culling follows the viewport's physical pixel scale on every density.
 */
const val ANNOTATION_MIN_TEXT_HEIGHT_PX = 5.0

/** Paper text height maps to the font em size in screen pixels through drawing scale and viewport. */
internal fun paperTextStyle(base: TextStyle, paperHeightMm: Double, document: SketchDocument,
    viewport: Viewport, density: Density): TextStyle {
    val pixels = document.paperToScreenPx(paperHeightMm, viewport.scale)
    val scale = density.density * (density.fontScale.takeIf { it > 0f } ?: 1f)
    val fontSize = (pixels / scale).toFloat().sp
    return base.copy(fontSize = fontSize)
}

/** Culling is display-only; selected/editing labels stay visible at their true paper size. */
internal fun annotationTextVisible(paperHeightMm: Double, document: SketchDocument, viewport: Viewport,
    forceVisible: Boolean = false): Boolean {
    if (forceVisible) return true
    return document.paperToScreenPx(paperHeightMm, viewport.scale) >= ANNOTATION_MIN_TEXT_HEIGHT_PX
}

internal fun paperScreenPx(paperMm: Double, document: SketchDocument, viewport: Viewport): Double =
    document.paperToScreenPx(paperMm, viewport.scale)
