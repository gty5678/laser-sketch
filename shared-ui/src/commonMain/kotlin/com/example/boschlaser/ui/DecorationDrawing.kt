package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.Decoration

internal fun DrawScope.drawSketchDecoration(item: Decoration, viewport: Viewport, color: Color, widthPx: Float) {
    fun screen(point: Vec2) = viewport.worldToScreen(point).let { Offset(it.x.toFloat(),it.y.toFloat()) }
    DecorationGeometry.strokes(item).forEach { stroke ->
        drawLine(if (stroke.detail) color.copy(alpha = color.alpha * .60f) else color,
            screen(stroke.segment.start), screen(stroke.segment.end),
            if (stroke.detail) widthPx * .65f else widthPx)
    }
}

internal fun DrawScope.drawDecorationControls(item: Decoration, viewport: Viewport, style: WallControlDrawingStyle) {
    fun screen(point: Vec2) = viewport.worldToScreen(point).let { Offset(it.x.toFloat(),it.y.toFloat()) }
    val corners = item.corners
    corners.indices.forEach { drawLine(style.line,screen(corners[it]),screen(corners[(it+1)%4]),style.widthPx,pathEffect = style.pathEffect) }
    val edge = item.world(0.0,-.5)
    val handle = DecorationGeometry.rotationHandle(item, viewport.scale)
    drawLine(style.line,screen(edge),screen(handle),style.widthPx)
    drawSketchControlPoint(handle,viewport,style.point)
}
