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
import com.example.boschlaser.shared.editor.SketchPreview
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Rect2
import com.example.boschlaser.shared.geometry.Segment2
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Note
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.notePaperHeightMm

/** Screen-space note appearance; paper sizes and geometry follow SketchDocument annotation style. */
data class NoteDrawingStyle(
    val text: TextStyle = TextStyle(color = Color(0xFF191919)),
    val background: Color = Color(0xFFFFFFFF),
    val border: Color = Color(0xFF6E7476),
    val leader: Color = Color(0xFF333333),
    val selected: Color = Color(0xFF007A5C),
    val selectedWidthPx: Float = 2.5f,
    val hitPaddingPx: Float = 6f,
    val leaderHitPx: Float = 14f,
    val tipHitPx: Float = 18f,
)

internal data class NoteTextLayout(val center: Vec2, val bounds: Rect2, val text: TextLayoutResult, val visible: Boolean)

internal fun sketchNoteLayout(note: Note, document: SketchDocument, viewport: Viewport, measurer: TextMeasurer,
    style: SketchSceneStyle, density: Density, forceVisible: Boolean = false): NoteTextLayout {
    val noteStyle = style.note
    val paperHeight = document.notePaperHeightMm(note)
    val center = viewport.worldToScreen(note.anchor)
    val textStyle = paperTextStyle(noteStyle.text, paperHeight, document, viewport, density)
    val measured = measurer.measure(note.text, textStyle, softWrap = false, maxLines = 1, density = density)
    val padding = paperScreenPx(document.annotationStyle.notePaddingMm, document, viewport)
    val halfWidth = measured.size.width / 2.0 + padding
    val halfHeight = measured.size.height / 2.0 + padding
    val visible = annotationTextVisible(paperHeight, document, viewport, forceVisible)
    return NoteTextLayout(center, Rect2(center - Vec2(halfWidth, halfHeight), center + Vec2(halfWidth, halfHeight)),
        measured, visible)
}

/** Text box, leader line and arrow tip all select the note. Later notes win overlaps. */
fun sketchNoteHit(document: SketchDocument, viewport: Viewport, screen: Vec2, measurer: TextMeasurer,
    style: SketchSceneStyle, density: Density, selectedId: String? = null): String? {
    val noteStyle = style.note
    return document.notes.values.toList().asReversed().firstOrNull { note ->
        val layout = sketchNoteLayout(note, document, viewport, measurer, style, density, forceVisible = note.id == selectedId)
        if (!layout.visible) return@firstOrNull false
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

internal fun DrawScope.drawSketchNote(note: Note, document: SketchDocument, viewport: Viewport, selected: Boolean,
    measurer: TextMeasurer, style: SketchSceneStyle, cullSmallText: Boolean = true) {
    val noteStyle = style.note
    val layout = sketchNoteLayout(note, document, viewport, measurer, style, this, forceVisible = selected || !cullSmallText)
    if (!layout.visible) return
    val paper = document.annotationStyle
    val center = Offset(layout.center.x.toFloat(), layout.center.y.toFloat())
    val leaderTip = note.leader?.let { viewport.worldToScreen(it) }
    if (leaderTip != null) drawNoteLeader(center, Vec2(leaderTip.x, leaderTip.y), noteStyle.leader, noteStyle,
        paperScreenPx(paper.noteArrowSizeMm, document, viewport), paperScreenPx(paper.noteLeaderWidthMm, document, viewport).toFloat())
    val topLeft = Offset(layout.bounds.min.x.toFloat(), layout.bounds.min.y.toFloat())
    val boxSize = Size((layout.bounds.max.x - layout.bounds.min.x).toFloat(), (layout.bounds.max.y - layout.bounds.min.y).toFloat())
    val cornerRadius = paperScreenPx(paper.noteCornerRadiusMm, document, viewport).toFloat()
    val corner = CornerRadius(cornerRadius, cornerRadius)
    drawRoundRect(noteStyle.background, topLeft, boxSize, corner)
    val borderWidth = if (selected) noteStyle.selectedWidthPx else paperScreenPx(paper.noteBorderWidthMm, document, viewport).toFloat()
    drawRoundRect(if (selected) noteStyle.selected else noteStyle.border, topLeft, boxSize, corner,
        style = Stroke(borderWidth))
    drawText(layout.text, topLeft = Offset((layout.center.x - layout.text.size.width / 2.0).toFloat(),
        (layout.center.y - layout.text.size.height / 2.0).toFloat()))
    note.leader?.takeIf { selected }?.let { leader ->
        drawSketchControlPoint(leader, viewport, ControlDrawingStyle(noteStyle.selected, Color.White))
    }
}

internal fun DrawScope.drawSketchNotePreview(preview: SketchPreview.Note, document: SketchDocument,
    viewport: Viewport, style: SketchSceneStyle) {
    val noteStyle = style.note
    val paper = document.annotationStyle
    val anchor = viewport.worldToScreen(preview.anchor)
    val anchorOffset = Offset(anchor.x.toFloat(), anchor.y.toFloat())
    val leader = preview.leader
    if (leader != null) {
        val tip = viewport.worldToScreen(leader)
        drawNoteLeader(anchorOffset, tip, noteStyle.selected, noteStyle,
            paperScreenPx(paper.noteArrowSizeMm, document, viewport), paperScreenPx(paper.noteLeaderWidthMm, document, viewport).toFloat())
        drawSketchControlPoint(preview.anchor, viewport, ControlDrawingStyle(noteStyle.selected, Color.White))
        drawSketchControlPoint(leader, viewport, ControlDrawingStyle(noteStyle.selected, Color.White))
    } else {
        // The empty placement placeholder is transient interaction UI and keeps its screen size.
        val boxWidth = 56.dp.toPx()
        val boxHeight = 28.dp.toPx()
        val cornerRadius = paperScreenPx(paper.noteCornerRadiusMm, document, viewport).toFloat()
        val corner = CornerRadius(cornerRadius, cornerRadius)
        drawRoundRect(noteStyle.background, Offset(anchorOffset.x - boxWidth / 2f, anchorOffset.y - boxHeight / 2f),
            Size(boxWidth, boxHeight), corner)
        drawRoundRect(noteStyle.selected, Offset(anchorOffset.x - boxWidth / 2f, anchorOffset.y - boxHeight / 2f),
            Size(boxWidth, boxHeight), corner, style = Stroke(noteStyle.selectedWidthPx))
        drawSketchControlPoint(preview.anchor, viewport, ControlDrawingStyle(noteStyle.selected, Color.White))
    }
}

private fun DrawScope.drawNoteLeader(start: Offset, tipPoint: Vec2, color: Color, style: NoteDrawingStyle,
    arrowSizePx: Double, leaderWidthPx: Float) {
    val tip = Offset(tipPoint.x.toFloat(), tipPoint.y.toFloat())
    val delta = Vec2((tip.x - start.x).toDouble(), (tip.y - start.y).toDouble())
    if (Geometry.distance(Vec2(0.0, 0.0), delta) <= 1.0) return
    drawLine(color, start, tip, strokeWidth = leaderWidthPx)
    val unit = Geometry.normalize(delta)
    val normal = Vec2(-unit.y, unit.x)
    val base = tipPoint - unit * arrowSizePx
    val half = arrowSizePx * 0.45
    val left = base + normal * half
    val right = base - normal * half
    drawLine(color, tip, Offset(left.x.toFloat(), left.y.toFloat()), strokeWidth = leaderWidthPx)
    drawLine(color, tip, Offset(right.x.toFloat(), right.y.toFloat()), strokeWidth = leaderWidthPx)
}
