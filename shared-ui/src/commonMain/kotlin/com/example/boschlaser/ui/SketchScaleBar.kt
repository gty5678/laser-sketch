package com.example.boschlaser.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.model.SketchDocument
import kotlin.math.floor
import kotlin.math.max

/**
 * Picks the largest 1/2/5 x 10^k model length whose on-screen width fits within [targetPx].
 * The result depends only on the viewport scale, so panning never changes the bar.
 */
fun scaleBarModelLengthMm(pixelsPerModelMm: Double, targetPx: Double): Double {
    require(pixelsPerModelMm.isFinite() && pixelsPerModelMm > 0.0)
    require(targetPx.isFinite() && targetPx > 0.0)
    val maximum = targetPx / pixelsPerModelMm
    var magnitude = 1.0
    while (magnitude * 10.0 <= maximum) magnitude *= 10.0
    while (magnitude > maximum) magnitude /= 10.0
    return when {
        magnitude * 5.0 <= maximum -> magnitude * 5.0
        magnitude * 2.0 <= maximum -> magnitude * 2.0
        else -> magnitude
    }
}

/** Drawing scale shown as a ratio; independent of the viewport's physical on-screen scale. */
fun formatDrawingScale(drawingScale: Double): String =
    "1:" + if (drawingScale == floor(drawingScale)) drawingScale.toLong().toString() else drawingScale.toString()

internal fun scaleBarTop(toolbarBottom: Float, controlsTop: Float, height: Float, margin: Float): Float? =
    (controlsTop - margin - height).takeIf { it >= toolbarBottom }

/** Fixed screen-space corner scale bar; paper-styled annotations use model lengths instead. */
internal fun DrawScope.drawSketchScaleBar(document: SketchDocument, viewport: Viewport,
    style: SketchSceneStyle, measurer: TextMeasurer, formatLength: (Double) -> String, bounds: ScaleBarBounds?) {
    if (!viewport.scale.isFinite() || viewport.scale <= 0.0) return
    val margin = 12.dp.toPx()
    val padding = 8.dp.toPx()
    val targetPx = 96.dp.toPx()
    val lengthMm = scaleBarModelLengthMm(viewport.scale, targetPx.toDouble())
    val barPx = (lengthMm * viewport.scale).toFloat()
    val textStyle = style.label.copy(fontWeight = FontWeight.Normal)
    val scaleText = style.drawingScaleLabel.takeIf { it.isNotBlank() }?.let { "$it ${formatDrawingScale(document.drawingScale)}" }
        ?: formatDrawingScale(document.drawingScale)
    val lengthText = formatLength(lengthMm)
    val scaleLayout = measurer.measure(scaleText, textStyle, softWrap = false, maxLines = 1, density = this)
    val lengthLayout = measurer.measure(lengthText, textStyle, softWrap = false, maxLines = 1, density = this)
    val gap = 2.dp.toPx()
    val barStroke = 1.5.dp.toPx()
    val tickHalf = 4.dp.toPx()
    val contentWidth = max(barPx, max(scaleLayout.size.width.toFloat(), lengthLayout.size.width.toFloat()))
    val contentHeight = scaleLayout.size.height + gap + lengthLayout.size.height + gap + tickHalf * 2
    val boxWidth = contentWidth + padding * 2
    val boxHeight = contentHeight + padding * 2
    val left = margin
    val top = scaleBarTop(bounds?.toolbarBottom?.intValue?.toFloat() ?: 0f,
        bounds?.controlsTop?.intValue?.toFloat() ?: size.height, boxHeight, margin) ?: return
    val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
    drawRoundRect(style.note.background.copy(alpha = 0.9f), Offset(left, top), Size(boxWidth, boxHeight), corner)
    drawRoundRect(style.note.border, Offset(left, top), Size(boxWidth, boxHeight), corner,
        style = Stroke(1.dp.toPx()))
    val x = left + padding
    var y = top + padding
    drawText(scaleLayout, topLeft = Offset(x, y))
    y += scaleLayout.size.height + gap
    drawText(lengthLayout, topLeft = Offset(x, y))
    y += lengthLayout.size.height + gap
    val barY = y + tickHalf
    val color = style.label.color
    drawLine(color, Offset(x, barY), Offset(x + barPx, barY), barStroke)
    drawLine(color, Offset(x, barY - tickHalf), Offset(x, barY + tickHalf), barStroke)
    drawLine(color, Offset(x + barPx, barY - tickHalf), Offset(x + barPx, barY + tickHalf), barStroke)
}
