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
import com.example.boschlaser.shared.geometry.Rect2
import com.example.boschlaser.shared.geometry.RoomQuantity
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.formatRoomNumber
import com.example.boschlaser.shared.model.SketchDocument
import kotlin.math.abs
import kotlin.math.max

internal fun roomLabelDetail(room: RoomQuantity, openLabel: String, duplicateLabel: String): String {
    val region = room.region
    val unit = room.label.unit
    return when {
        region != null -> "${formatRoomNumber(unit.area(region.areaSquareMeters))} ${unit.areaSymbol}"
        room.duplicate -> duplicateLabel
        else -> openLabel
    }
}

internal fun roomLabelText(room: RoomQuantity, openLabel: String, duplicateLabel: String): String {
    val detail = roomLabelDetail(room, openLabel, duplicateLabel)
    return if (detail.isEmpty()) room.label.name else "${room.label.name} · $detail"
}

internal data class RoomLabelLayout(
    val center: Vec2,
    val bounds: Rect2,
    val name: TextLayoutResult,
    val nameCenter: Vec2,
    val detail: TextLayoutResult?,
    val detailCenter: Vec2?,
    val nameVisible: Boolean,
    val detailVisible: Boolean,
) {
    val visible: Boolean get() = nameVisible || detailVisible
}

internal fun sketchRoomLabelLayout(room: RoomQuantity, document: SketchDocument, viewport: Viewport,
    measurer: TextMeasurer, style: SketchSceneStyle, density: Density, forceVisible: Boolean = false): RoomLabelLayout {
    val paper = document.annotationStyle
    val center = viewport.worldToScreen(room.label.anchor)
    val name = measurer.measure(room.label.name,
        paperTextStyle(style.label, paper.roomNameHeightMm, document, viewport, density),
        softWrap = false, maxLines = 1, density = density)
    val detailText = roomLabelDetail(room, style.openRoomLabel, style.duplicateRoomLabel)
    val detail = detailText.takeIf { it.isNotEmpty() }?.let {
        measurer.measure(it, paperTextStyle(style.label, paper.roomAreaHeightMm, document, viewport, density),
            softWrap = false, maxLines = 1, density = density)
    }
    val gap = paperScreenPx(paper.roomLineGapMm, document, viewport)
    val totalHeight = name.size.height + (detail?.let { gap + it.size.height } ?: 0.0)
    val width = max(name.size.width.toDouble(), detail?.size?.width?.toDouble() ?: 0.0)
    val top = center.y - totalHeight / 2.0
    val nameCenter = Vec2(center.x, top + name.size.height / 2.0)
    val detailCenter = detail?.let { Vec2(center.x, top + name.size.height + gap + it.size.height / 2.0) }
    val bounds = Rect2(Vec2(center.x - width / 2.0, top), Vec2(center.x + width / 2.0, top + totalHeight))
    return RoomLabelLayout(center, bounds, name, nameCenter, detail, detailCenter,
        nameVisible = annotationTextVisible(paper.roomNameHeightMm, document, viewport, forceVisible),
        detailVisible = detail != null && annotationTextVisible(paper.roomAreaHeightMm, document, viewport, forceVisible))
}

fun sketchRoomLabelHit(rooms: List<RoomQuantity>, document: SketchDocument, viewport: Viewport, screen: Vec2,
    measurer: TextMeasurer, style: SketchSceneStyle, density: Density, selectedId: String? = null): String? {
    val padding = with(density) { 6.dp.toPx() }
    return rooms.lastOrNull { room ->
        val layout = sketchRoomLabelLayout(room, document, viewport, measurer, style, density,
            forceVisible = room.label.id == selectedId)
        if (!layout.visible) return@lastOrNull false
        screen.x >= layout.bounds.min.x - padding && screen.x <= layout.bounds.max.x + padding &&
            screen.y >= layout.bounds.min.y - padding && screen.y <= layout.bounds.max.y + padding
    }?.label?.id
}

internal fun DrawScope.drawSketchRoom(room: RoomQuantity, document: SketchDocument, viewport: Viewport, selected: Boolean,
    measurer: TextMeasurer, style: SketchSceneStyle, cullSmallText: Boolean = true) {
    val region = room.region
    val layout = sketchRoomLabelLayout(room, document, viewport, measurer, style, this, forceVisible = selected || !cullSmallText)
    if (!layout.visible) return
    val center = layout.center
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
        val width = layout.bounds.max.x - layout.bounds.min.x
        val height = layout.bounds.max.y - layout.bounds.min.y
        val gap = minOf(width, height) / 2.0 + 3.dp.toPx()
        region.diagonalEnds(room.label.anchor).forEach { end ->
            val screen = viewport.worldToScreen(end)
            val delta = screen - center
            if (abs(delta.x) > gap) {
                val start = center + delta * (gap / abs(delta.x))
                drawLine(color, start.offset(), screen.offset(), style.selectedControls.widthPx)
            }
        }
    }
    if (layout.nameVisible) {
        val topLeft = layout.nameCenter.offset() - Offset(layout.name.size.width / 2f, layout.name.size.height / 2f)
        if (selected && region == null) drawText(layout.name, color = style.selectedControls.line, topLeft = topLeft)
        else drawText(layout.name, topLeft = topLeft)
    }
    val detail = layout.detail
    val detailCenter = layout.detailCenter
    if (detail != null && detailCenter != null && layout.detailVisible) {
        val topLeft = detailCenter.offset() - Offset(detail.size.width / 2f, detail.size.height / 2f)
        if (selected && region == null) drawText(detail, color = style.selectedControls.line, topLeft = topLeft)
        else drawText(detail, topLeft = topLeft)
    }
}
