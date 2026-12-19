package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.*
import kotlin.math.*

/** Screen-space highlight appearance for editable dimensions; paper geometry comes from AnnotationStyle. */
data class DimensionDrawingStyle(val activeWidthPx: Float = 2f, val activeTickWidthPx: Float = 3f)

data class DimensionTextPlacement(val center: Vec2, val rotationDegrees: Float, val bounds: Rect2)

/** Horizontal text above the line; vertical text on its left, heading left. */
fun dimensionTextPlacement(line: Segment2, textSize: Vec2, gap: Double, padding: Vec2): DimensionTextPlacement {
    var angle = atan2(line.end.y - line.start.y, line.end.x - line.start.x)
    if (angle >= PI / 2.0) angle -= PI
    if (angle < -PI / 2.0) angle += PI
    val direction = Vec2(cos(angle), sin(angle))
    val anchor = if (Geometry.length(line) < textSize.x + gap * 2.0) {
        val outer = if (line.end.dot(direction) >= line.start.dot(direction)) line.end else line.start
        outer + direction * (textSize.x / 2.0 + gap)
    } else (line.start + line.end) * .5
    val center = anchor + Vec2(direction.y, -direction.x) * (textSize.y / 2.0 + gap)
    val half = textSize * .5 + padding
    val extent = Vec2(abs(direction.x) * half.x + abs(direction.y) * half.y,
        abs(direction.y) * half.x + abs(direction.x) * half.y)
    return DimensionTextPlacement(center, (angle * 180.0 / PI).toFloat(), Rect2(center - extent, center + extent))
}

fun dimensionLabelStyle(style: TextStyle, editable: Boolean): TextStyle =
    style.copy(fontWeight = if (editable) FontWeight.Bold else FontWeight.Normal)

private fun dimensionLabelText(dimension: WallDimension, layout: WallDimensionLayout, format: (Double) -> String): String =
    if (dimension.angular) (round(layout.valueMm * 100.0) / 100.0).toString() + "°" else format(layout.valueMm)

private fun dimensionLabelTextStyle(document: SketchDocument, viewport: Viewport, labelStyle: TextStyle,
    density: Density, editable: Boolean): TextStyle = paperTextStyle(
    dimensionLabelStyle(labelStyle, editable), document.annotationStyle.dimensionTextHeightMm, document, viewport, density)

/** True rotated text rectangle, exact 4 dp touch region and editable expanded fallback region. */
fun sketchDimensionLabelGeometry(document: SketchDocument, dimension: WallDimension, viewport: Viewport,
    measurer: TextMeasurer, labelStyle: TextStyle, density: Density, editable: Boolean = false,
    format: (Double) -> String): DimensionLabelHitGeometry? {
    val layout = WallDimensionGeometry.layout(document, dimension) ?: return null
    if (!annotationTextVisible(document.annotationStyle.dimensionTextHeightMm, document, viewport, editable)) return null
    val style = dimensionLabelTextStyle(document, viewport, labelStyle, density, editable)
    val measured = measurer.measure(dimensionLabelText(dimension, layout, format), style, softWrap = false, maxLines = 1, density = density)
    val gap = paperScreenPx(document.annotationStyle.dimensionTextGapMm, document, viewport)
    val text = dimensionTextPlacement(dimensionTextLine(layout, viewport),
        Vec2(measured.size.width.toDouble(), measured.size.height.toDouble()), gap, Vec2(0.0, 0.0))
    return dimensionLabelHitGeometry(RotatedLabelRegion(text.center, text.rotationDegrees,
        Vec2(measured.size.width.toDouble(), measured.size.height.toDouble())), density.density, editable)
}

/** Legacy axis-aligned bounds of the exact hit rectangle; hit testing uses rotated regions directly. */
fun sketchDimensionLabelBounds(document: SketchDocument, dimension: WallDimension, viewport: Viewport,
    measurer: TextMeasurer, labelStyle: TextStyle, density: Density, editable: Boolean = false,
    format: (Double) -> String): Rect2? =
    sketchDimensionLabelGeometry(document, dimension, viewport, measurer, labelStyle, density, editable, format)
        ?.exact?.axisAlignedBounds()

/** Thin continuous dimensions, medium 45-degree ticks and transparent text above the line. */
fun DrawScope.drawSketchDimension(document: SketchDocument, dimension: WallDimension, viewport: Viewport,
    style: SketchSceneStyle, selected: Boolean, measurer: TextMeasurer, format: (Double) -> String,
    editable: Boolean = false, cullSmallText: Boolean = true) {
    val layout = WallDimensionGeometry.layout(document, dimension)
    val paper = document.annotationStyle
    if (layout == null) {
        if (!annotationTextVisible(paper.dimensionTextHeightMm, document, viewport, selected || editable || !cullSmallText)) return
        val label = paperTextStyle(dimensionLabelStyle(style.label, false), paper.dimensionTextHeightMm, document, viewport, this)
        drawSketchWallLabel(WallLengthLabelLayout(viewport.worldToScreen(dimension.position), 0.0),
            style.invalidDimensionLabel, measurer, label)
        return
    }
    val start = viewport.worldToScreen(layout.line.start)
    val end = viewport.worldToScreen(layout.line.end)
    if (Geometry.distance(start, end) < 1.0) return
    val appearance = style.dimension
    val direction = Geometry.normalize(end - start)
    val normal = Vec2(-direction.y, direction.x)
    val color = if (selected || editable) style.selectedControls.line else style.label.color
    val paperLineWidth = paperScreenPx(paper.dimensionLineWidthMm, document, viewport).toFloat()
    val paperTickWidth = paperScreenPx(paper.dimensionTickWidthMm, document, viewport).toFloat()
    val width = if (editable) appearance.activeWidthPx else paperLineWidth
    fun line(a: Vec2, b: Vec2, stroke: Float = width) = drawLine(color,
        Offset(a.x.toFloat(), a.y.toFloat()), Offset(b.x.toFloat(), b.y.toFloat()), stroke)
    val tickLength = paperScreenPx(paper.dimensionTerminatorSizeMm, document, viewport)
    val tick = (direction - normal) * (tickLength / (2.0 * sqrt(2.0)))
    val tickWidth = if (editable) appearance.activeTickWidthPx else paperTickWidth
    line(start - tick, start + tick, tickWidth)
    line(end - tick, end + tick, tickWidth)
    val extensionGap = paperScreenPx(paper.dimensionExtensionGapMm, document, viewport)
    val extensionOverrun = paperScreenPx(paper.dimensionWitnessOverrunMm, document, viewport)
    fun witness(world: Vec2, target: Vec2) {
        val source = viewport.worldToScreen(world)
        if (Geometry.distance(source, target) <= extensionGap) return
        val unit = Geometry.normalize(target - source)
        line(source + unit * extensionGap, target + unit * extensionOverrun)
    }
    witness(layout.firstWitness, start)
    witness(layout.secondWitness, end)
    if (layout.arcCenter != null) {
        val center = layout.arcCenter!!
        val firstRay = layout.line.start - center
        val startAngle = atan2(firstRay.y, firstRay.x)
        val radius = Geometry.length(Segment2(center, layout.line.start))
        var previous = start
        for (step in 1..64) {
            val angle = startAngle + layout.sweep * step / 64.0
            val next = viewport.worldToScreen(center + Vec2(cos(angle), sin(angle)) * radius)
            line(previous, next)
            previous = next
        }
    } else line(start, end)
    if (!annotationTextVisible(paper.dimensionTextHeightMm, document, viewport, selected || editable || !cullSmallText)) return
    val label = dimensionLabelTextStyle(document, viewport, style.label, this, editable).copy(color = color)
    val measured = measurer.measure(dimensionLabelText(dimension, layout, format), label, softWrap = false, maxLines = 1, density = this)
    val gap = paperScreenPx(paper.dimensionTextGapMm, document, viewport)
    val text = dimensionTextPlacement(dimensionTextLine(layout, viewport), Vec2(measured.size.width.toDouble(), measured.size.height.toDouble()),
        gap, Vec2(0.0, 0.0))
    val center = Offset(text.center.x.toFloat(), text.center.y.toFloat())
    withTransform({ rotate(text.rotationDegrees, center) }) {
        drawText(measured, topLeft = center - Offset(measured.size.width / 2f, measured.size.height / 2f))
    }
}

private fun dimensionTextLine(layout: WallDimensionLayout, viewport: Viewport): Segment2 {
    val center = layout.arcCenter ?: return Segment2(viewport.worldToScreen(layout.line.start), viewport.worldToScreen(layout.line.end))
    val ray = layout.line.start - center
    val angle = atan2(ray.y, ray.x) + layout.sweep / 2.0
    val radius = Geometry.distance(center, layout.line.start)
    val middle = center + Vec2(cos(angle), sin(angle)) * radius
    val shift = middle - (layout.line.start + layout.line.end) * .5
    return Segment2(viewport.worldToScreen(layout.line.start + shift), viewport.worldToScreen(layout.line.end + shift))
}
