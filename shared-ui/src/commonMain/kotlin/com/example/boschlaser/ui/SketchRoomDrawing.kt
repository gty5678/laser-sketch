package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.RoomQuantity
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.formatRoomNumber
import kotlin.math.abs

internal fun roomLabelText(room: RoomQuantity, openLabel: String, duplicateLabel: String): String {
    val region = room.region
    val unit = room.label.unit
    val detail = when {
        region != null -> "${formatRoomNumber(unit.area(region.areaSquareMeters))} ${unit.areaSymbol}"
        room.duplicate -> duplicateLabel
        else -> openLabel
    }
    return if (detail.isEmpty()) room.label.name else "${room.label.name} · $detail"
}

private fun measureRoomLabel(room: RoomQuantity, measurer: TextMeasurer, style: SketchSceneStyle,
    density: Density): TextLayoutResult {
    val text = roomLabelText(room, style.openRoomLabel, style.duplicateRoomLabel)
    return measurer.measure(text, style.label, softWrap = false, maxLines = 1, density = density)
}

fun sketchRoomLabelHit(rooms: List<RoomQuantity>, viewport: Viewport, screen: Vec2,
    measurer: TextMeasurer, style: SketchSceneStyle, density: Density): String? {
    val padding = with(density) { 6.dp.toPx() }
    return rooms.lastOrNull { room ->
        val center = viewport.worldToScreen(room.label.anchor)
        val delta = screen - center
        val measured = measureRoomLabel(room, measurer, style, density)
        abs(delta.x) <= measured.size.width / 2.0 + padding &&
            abs(delta.y) <= measured.size.height / 2.0 + padding
    }?.label?.id
}

internal fun DrawScope.drawSketchRoom(room: RoomQuantity, viewport: Viewport, selected: Boolean,
    measurer: TextMeasurer, style: SketchSceneStyle) {
    val region = room.region
    val center = viewport.worldToScreen(room.label.anchor)
    val measured = measureRoomLabel(room, measurer, style, this)
    fun Vec2.offset() = Offset(x.toFloat(), y.toFloat())
    if (selected && region != null) {
        val color = style.selectedControls.line
        val outline = Path()
        region.boundaries.forEach { ring ->
            val first = viewport.worldToScreen(ring.first())
            outline.moveTo(first.x.toFloat(), first.y.toFloat())
            ring.drop(1).forEach {
                val point = viewport.worldToScreen(it)
                outline.lineTo(point.x.toFloat(), point.y.toFloat())
            }
            outline.close()
        }
        drawPath(outline, color, style = Stroke(width = style.selectedControls.widthPx,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
        // A diagonal exits the label at its nearer edge. Leave a small gap around the text.
        val gap = minOf(measured.size.width, measured.size.height) / 2.0 + 3.dp.toPx()
        region.diagonalEnds(room.label.anchor).forEach { end ->
            val screen = viewport.worldToScreen(end)
            val delta = screen - center
            if (abs(delta.x) > gap) {
                val start = center + delta * (gap / abs(delta.x))
                drawLine(color, start.offset(), screen.offset(), style.selectedControls.widthPx)
            }
        }
    }
    val topLeft = center.offset() - Offset(measured.size.width / 2f, measured.size.height / 2f)
    if (selected && region == null) drawText(measured, color = style.selectedControls.line, topLeft = topLeft)
    else drawText(measured, topLeft = topLeft)
}
