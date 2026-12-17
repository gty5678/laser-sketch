package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.*

internal fun DrawScope.drawSketchStair(stair: Stair, viewport: Viewport, color: Color, widthPx: Float,
    measurer: TextMeasurer, textStyle: TextStyle, directionLabel: String, cutHeight: Double = StairGeometry.CUT_HEIGHT,
    showArrow: Boolean = true) {
    fun screen(p: Vec2): Offset = viewport.worldToScreen(p).let { Offset(it.x.toFloat(),it.y.toFloat()) }
    val footprint = StairGeometry.footprint(stair)
    if (footprint.size >= 3) {
        val background = Path().apply {
            val first = screen(footprint.first())
            moveTo(first.x, first.y)
            footprint.drop(1).forEach { val point = screen(it); lineTo(point.x, point.y) }
            close()
        }
        // Stairs sit above the floor: hide any grid, floor or board pattern underneath.
        drawPath(background, Color.White)
    }
    StairGeometry.displayLines(stair, cutHeight).forEach { line ->
        drawLine(color, screen(line.start), screen(line.end), widthPx,
            pathEffect = if (line.dashed) PathEffect.dashPathEffect(floatArrayOf(7f,5f)) else null)
    }
    if (!showArrow) return
    val arrow = StairGeometry.arrow(stair)
    StairGeometry.arrowShaft(stair, cutHeight).forEach { drawLine(color, screen(it.start), screen(it.end), widthPx) }
    val tip = arrow.last()
    val unit = Geometry.normalize(tip-arrow[arrow.lastIndex-1])
    val back = tip-unit*(12/viewport.scale)
    val normal = Vec2(-unit.y,unit.x)*(5/viewport.scale)
    drawLine(color,screen(tip),screen(back+normal),widthPx)
    drawLine(color,screen(tip),screen(back-normal),widthPx)
    if (directionLabel.isNotEmpty()) {
        val text = measurer.measure(directionLabel, textStyle.copy(color = color))
        val location = screen(arrow.first())
        drawText(text, topLeft = location + Offset(4f,-text.size.height.toFloat()-4f))
    }
}
