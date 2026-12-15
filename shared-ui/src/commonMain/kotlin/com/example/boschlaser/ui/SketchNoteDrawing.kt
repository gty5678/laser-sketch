package com.example.boschlaser.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.boschlaser.shared.editor.SketchPreview
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Rect2
import com.example.boschlaser.shared.geometry.Segment2
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Note
import com.example.boschlaser.shared.model.SketchDocument

/** Screen-space note appearance; text size follows the shared label typography. */
data class NoteDrawingStyle(
    val text: TextStyle = TextStyle(color = Color(0xFF191919), fontSize = 13.sp),
    val background: Color = Color(0xFFFFFFFF),
    val border: Color = Color(0xFF6E7476),
    val leader: Color = Color(0xFF333333),
    val selected: Color = Color(0xFF007A5C),
    val paddingPx: Float = 6f,
    val cornerRadiusPx: Float = 4f,
    val arrowSizePx: Float = 12f,
    val leaderWidthPx: Float = 1.5f,
    val selectedWidthPx: Float = 2.5f,
    val hitPaddingPx: Float = 6f,
    val leaderHitPx: Float = 14f,
    val tipHitPx: Float = 18f,
)

internal data class NoteTextLayout(val center: Vec2, val bounds: Rect2, val text: TextLayoutResult)

internal fun sketchNoteLayout(note: Note, viewport: Viewport, measurer: TextMeasurer,
    style: SketchSceneStyle, density: Density): NoteTextLayout {
    val noteStyle = style.note
    val center = viewport.worldToScreen(note.anchor)
    val measured = measurer.measure(note.text, noteStyle.text, softWrap = false, maxLines = 1, density = density)
    val halfWidth = measured.size.width / 2.0 + noteStyle.paddingPx
    val halfHeight = measured.size.height / 2.0 + noteStyle.paddingPx
    return NoteTextLayout(center, Rect2(center - Vec2(halfWidth, halfHeight), center + Vec2(halfWidth, halfHeight)), measured)
}

/** Text box, leader line and arrow tip all select the note. Later notes win overlaps. */
fun sketchNoteHit(document: SketchDocument, viewport: Viewport, screen: Vec2, measurer: TextMeasurer,
    style: SketchSceneStyle, density: Density): String? {
    val noteStyle = style.note
    return document.notes.values.toList().asReversed().firstOrNull { note ->
        val layout = sketchNoteLayout(note, viewport, measurer, style, density)
        val inside = screen.x >= layout.bounds.min.x - noteStyle.hitPaddingPx &&
            screen.x <= layout.bounds.max.x + noteStyle.hitPaddingPx &&
            screen.y >= layout.bounds.min.y - noteStyle.hitPaddingPx &&
            screen.y <= layout.bounds.max.y + noteStyle.hitPaddingPx
        if (inside) true else note.leader?.let { tip ->
            val tipScreen = viewport.worldToScreen(tip)
            Geometry.distance(screen, tipScreen) <= noteStyle.tipHitPx ||
                Geometry.distanceToSegment(screen, Segment2(layout.center, tipScreen)) <= noteStyle.leaderHitPx
        } == true
    }?.id
}

internal fun DrawScope.drawSketchNote(note: Note, viewport: Viewport, selected: Boolean,
    measurer: TextMeasurer, style: SketchSceneStyle) {
    val noteStyle = style.note
    val layout = sketchNoteLayout(note, viewport, measurer, style, this)
    val center = Offset(layout.center.x.toFloat(), layout.center.y.toFloat())
    val leaderTip = note.leader?.let { viewport.worldToScreen(it) }
    if (leaderTip != null) drawNoteLeader(center, Vec2(leaderTip.x, leaderTip.y), noteStyle.leader, noteStyle)
    val topLeft = Offset(layout.bounds.min.x.toFloat(), layout.bounds.min.y.toFloat())
    val boxSize = Size((layout.bounds.max.x - layout.bounds.min.x).toFloat(), (layout.bounds.max.y - layout.bounds.min.y).toFloat())
    val corner = CornerRadius(noteStyle.cornerRadiusPx, noteStyle.cornerRadiusPx)
    drawRoundRect(noteStyle.background, topLeft, boxSize, corner)
    drawRoundRect(if (selected) noteStyle.selected else noteStyle.border, topLeft, boxSize, corner,
        style = Stroke(if (selected) noteStyle.selectedWidthPx else 1f))
    drawText(layout.text, topLeft = Offset((layout.center.x - layout.text.size.width / 2.0).toFloat(),
        (layout.center.y - layout.text.size.height / 2.0).toFloat()))
    note.leader?.takeIf { selected }?.let { leader ->
        drawSketchControlPoint(leader, viewport, ControlDrawingStyle(noteStyle.selected, Color.White))
    }
}

internal fun DrawScope.drawSketchNotePreview(preview: SketchPreview.Note, viewport: Viewport, style: SketchSceneStyle) {
    val noteStyle = style.note
    val anchor = viewport.worldToScreen(preview.anchor)
    val anchorOffset = Offset(anchor.x.toFloat(), anchor.y.toFloat())
    val leader = preview.leader
    if (leader != null) {
        val tip = viewport.worldToScreen(leader)
        drawNoteLeader(anchorOffset, tip, noteStyle.selected, noteStyle)
        drawSketchControlPoint(preview.anchor, viewport, ControlDrawingStyle(noteStyle.selected, Color.White))
        drawSketchControlPoint(leader, viewport, ControlDrawingStyle(noteStyle.selected, Color.White))
    } else {
        val boxWidth = 56.dp.toPx()
        val boxHeight = 28.dp.toPx()
        val corner = CornerRadius(noteStyle.cornerRadiusPx, noteStyle.cornerRadiusPx)
        drawRoundRect(noteStyle.background, Offset(anchorOffset.x - boxWidth / 2f, anchorOffset.y - boxHeight / 2f),
            Size(boxWidth, boxHeight), corner)
        drawRoundRect(noteStyle.selected, Offset(anchorOffset.x - boxWidth / 2f, anchorOffset.y - boxHeight / 2f),
            Size(boxWidth, boxHeight), corner, style = Stroke(noteStyle.selectedWidthPx))
        drawSketchControlPoint(preview.anchor, viewport, ControlDrawingStyle(noteStyle.selected, Color.White))
    }
}

private fun DrawScope.drawNoteLeader(start: Offset, tipPoint: Vec2, color: Color, style: NoteDrawingStyle) {
    val tip = Offset(tipPoint.x.toFloat(), tipPoint.y.toFloat())
    val delta = Vec2((tip.x - start.x).toDouble(), (tip.y - start.y).toDouble())
    if (Geometry.distance(Vec2(0.0, 0.0), delta) <= 1.0) return
    drawLine(color, start, tip, strokeWidth = style.leaderWidthPx)
    val unit = Geometry.normalize(delta)
    val normal = Vec2(-unit.y, unit.x)
    val base = tipPoint - unit * style.arrowSizePx.toDouble()
    val half = style.arrowSizePx.toDouble() * 0.45
    val left = base + normal * half
    val right = base - normal * half
    drawLine(color, tip, Offset(left.x.toFloat(), left.y.toFloat()), strokeWidth = style.leaderWidthPx)
    drawLine(color, tip, Offset(right.x.toFloat(), right.y.toFloat()), strokeWidth = style.leaderWidthPx)
}
