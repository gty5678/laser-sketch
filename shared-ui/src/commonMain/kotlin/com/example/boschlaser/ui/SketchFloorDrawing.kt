package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.RoomRegion
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.BoardFill

/** Fills the room's inner wall faces, including interior wall islands as holes. */
internal fun DrawScope.drawSketchFloor(region: RoomRegion, fill: BoardFill, viewport: Viewport,
    outline: Color, selected: Boolean) {
    val path = Path().apply {
        fillType = PathFillType.EvenOdd
        region.boundaries.forEach { ring ->
            if (ring.isEmpty()) return@forEach
            val first = viewport.worldToScreen(ring.first())
            moveTo(first.x.toFloat(), first.y.toFloat())
            ring.drop(1).forEach { point ->
                val screen = viewport.worldToScreen(point)
                lineTo(screen.x.toFloat(), screen.y.toFloat())
            }
            close()
        }
    }
    drawPath(path, Color.White)
    if (fill != BoardFill.WHITE) clipPath(path) {
        val spacing = (if (fill == BoardFill.GRID) 200.0 else 150.0) * viewport.scale
        // Bound pattern density at distant zoom levels.
        val step = spacing.coerceAtLeast(8.0)
        val origin = viewport.worldToScreen(Vec2(0.0, 0.0))
        drawBoardPattern(fill, step, Offset(origin.x.toFloat(), origin.y.toFloat()), Color.Gray)
    }
    drawPath(path, outline, style = Stroke(if (selected) 3f else 1f))
}
