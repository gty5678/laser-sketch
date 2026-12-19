package com.example.boschlaser.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.rememberTextMeasurer
import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.PlacementSettings
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.SketchDocument
import kotlin.math.round

/** Immutable rendering inputs, never a second editable document or gesture owner. */
data class SketchCanvasSnapshot(
    val document: SketchDocument,
    val state: EditorState,
    val placement: PlacementSettings,
    val viewport: Viewport,
    val style: SketchSceneStyle,
    val options: SketchSceneOptions,
    val background: Color,
    val magnifierStyle: MagnifierDrawingStyle,
    val magnifier: SketchMagnifier? = null,
    val magnifierPlacement: MagnifierPlacementArea? = null,
)

/** The host attaches pointer adapters through Modifier and provides localized dimension text. */
@Composable
fun SketchCanvas(snapshot: () -> SketchCanvasSnapshot, formatWallLength: (Double) -> String, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 128)
    val geometryCache = remember { SketchWallGeometryCache() }
    Canvas(modifier) {
        val current = snapshot()
        val sizePx = Vec2(size.width.toDouble(), size.height.toDouble())
        drawRect(current.background)
        fun scene(viewport: Viewport) = drawSketchScene(current.document, current.state, current.placement,
            viewport, sizePx, current.style, current.options, measurer, formatWallLength, geometryCache)
        scene(current.viewport)
        current.state.openFloorAnchors.forEach { anchor ->
            drawFloorWarning(current.viewport.worldToScreen(anchor), current.style, measurer)
        }
        current.magnifier?.let { magnifier ->
            val placement = current.magnifierPlacement ?: MagnifierPlacementArea(
                androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
            magnifierDrawingLayout(current.viewport, magnifier, density.toDouble(), placement)?.let { layout ->
                drawSketchMagnifier(layout, current.magnifierStyle) {
                    scene(it)
                }
            }
        }
    }
}

internal fun DrawScope.drawFloorWarning(point: Vec2, style: SketchSceneStyle, measurer: TextMeasurer) {
    if (point.x !in 0.0..size.width.toDouble() || point.y !in 0.0..size.height.toDouble()) return
    val padding = 6.dp.toPx()
    val gap = 18.dp.toPx()
    val text = measurer.measure(style.openRoomLabel, style.label,
        constraints = Constraints(maxWidth = (size.width - 2 * padding).toInt().coerceAtLeast(1)))
    val box = Size(text.size.width + 2 * padding, text.size.height + 2 * padding)
    val x = (point.x.toFloat() - box.width / 2).coerceIn(0f, (size.width - box.width).coerceAtLeast(0f))
    val above = point.y.toFloat() - gap - box.height
    val y = if (above >= 0f) above else (point.y.toFloat() + gap).coerceAtMost(size.height - box.height)
    drawRoundRect(style.note.background, Offset(x, y), box, CornerRadius(padding))
    drawText(text, topLeft = Offset(round(x + padding), round(y + padding)))
}
