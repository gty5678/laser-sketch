package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.PlanLighting
import com.example.boschlaser.shared.geometry.PlanShadowGeometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.sketchContentBounds
import com.example.boschlaser.shared.model.SketchDocument
import kotlin.math.max
import kotlin.math.min

/**
 * A platform-independent export camera; no selection, grid or screen camera is serialized.
 * Export framing is decoupled from interactive zoom and never clamps to a fixed minimum scale,
 * so long spans stay fully inside the actual output canvas.
 */
fun sketchExportViewport(document: SketchDocument, sizePx: Vec2,
    lighting: PlanLighting = PlanLighting(), showCeilingShadow: Boolean = true): Viewport =
    framedViewport(document, sizePx, lighting, showCeilingShadow)

private fun framedViewport(document: SketchDocument, sizePx: Vec2, lighting: PlanLighting,
    showCeilingShadow: Boolean): Viewport {
    require(sizePx.x > 0.0 && sizePx.y > 0.0 && sizePx.x.isFinite() && sizePx.y.isFinite())
    val bounds = sketchContentBounds(document)
    val wallShadowHeight = document.walls.values.maxOfOrNull { min(it.height, lighting.cutHeight) } ?: 0.0
    val shadow = if (lighting.enabled) lighting.offset(wallShadowHeight) else Vec2(0.0, 0.0)
    var minimum = Vec2(bounds.min.x + min(0.0, shadow.x), bounds.min.y + min(0.0, shadow.y))
    var maximum = Vec2(bounds.max.x + max(0.0, shadow.x), bounds.max.y + max(0.0, shadow.y))
    if (showCeilingShadow) {
        PlanShadowGeometry.ceilingShadowPolygons(document.lines.values, lighting)
            .forEach { polygon ->
                polygon.forEach { point ->
                    minimum = Vec2(min(minimum.x, point.x), min(minimum.y, point.y))
                    maximum = Vec2(max(maximum.x, point.x), max(maximum.y, point.y))
                }
            }
    }
    // Keep the familiar 90 px margin on normal canvases, shrinking it proportionally for tiny outputs.
    val marginX = min(90.0, sizePx.x * .1)
    val marginY = min(90.0, sizePx.y * .1)
    val spanX = maximum.x - minimum.x
    val spanY = maximum.y - minimum.y
    require(spanX.isFinite() && spanY.isFinite() && spanX >= 0.0 && spanY >= 0.0)
    val scale = min((sizePx.x - marginX * 2.0) / max(1.0, spanX),
        (sizePx.y - marginY * 2.0) / max(1.0, spanY))
    require(scale.isFinite() && scale > 0.0)
    val center = minimum * .5 + maximum * .5
    return Viewport(scale, sizePx * .5 - center * scale)
}

/** Hidden dimensions, room labels and notes must not affect thumbnail framing. */
fun sketchThumbnailDocument(document: SketchDocument): SketchDocument =
    document.copy(dimensions = emptyMap(), rooms = emptyMap(), notes = emptyMap())

/** Keep the same framing at every screen density, with a margin proportional to the card. */
fun sketchThumbnailViewport(document: SketchDocument, sizePx: Vec2): Viewport {
    require(sizePx.x > 0.0 && sizePx.y > 0.0)
    val factor = min(sizePx.x, sizePx.y) / 1000.0
    val viewport = framedViewport(document, sizePx * (1.0 / factor), PlanLighting(), showCeilingShadow = true)
    return Viewport(viewport.scale * factor, viewport.offset * factor)
}

/** Project previews retain geometry while hiding editing and descriptive labels. */
fun sketchThumbnailSceneOptions(): SketchSceneOptions = SketchSceneOptions(
    gridStepMm = 100.0,
    showGrid = false,
    showSelection = false,
    rotationHandleOffsetPx = 0.0,
    showAutomaticDimensions = false,
    showStairDirectionLabels = false,
    showRoomLabels = false,
    showNotes = false,
    cullSmallText = false,
    showScaleBar = false,
)
