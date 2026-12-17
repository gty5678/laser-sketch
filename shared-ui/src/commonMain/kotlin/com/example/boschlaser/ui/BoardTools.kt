package com.example.boschlaser.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.model.*

/** Type choices of the board tool: the three board shapes plus the floor fill mode. */
enum class BoardToolType { RECTANGLE, POLYGON, CIRCLE, FLOOR }

fun BoardShape.toBoardToolType(): BoardToolType = when (this) {
    BoardShape.RECTANGLE -> BoardToolType.RECTANGLE
    BoardShape.POLYGON -> BoardToolType.POLYGON
    BoardShape.CIRCLE -> BoardToolType.CIRCLE
}

fun BoardToolType.toBoardShape(): BoardShape? = when (this) {
    BoardToolType.RECTANGLE -> BoardShape.RECTANGLE
    BoardToolType.POLYGON -> BoardShape.POLYGON
    BoardToolType.CIRCLE -> BoardShape.CIRCLE
    BoardToolType.FLOOR -> null
}

@Composable
fun BoardTools(type: BoardToolType?, fill: BoardFill, typeLabels: List<String>, fillLabels: List<String>,
    onType: (BoardToolType) -> Unit, onFill: (BoardFill) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (type != null) {
            val choices = BoardToolType.entries.take(typeLabels.size)
            require(choices.isNotEmpty() && choices.size == typeLabels.size) { "typeLabels must list the shown board types" }
            BoardSwitch(choices, type, typeLabels, "board-shape-switch", onType) { value, color ->
                val inset = 9.dp.toPx()
                val width = size.width - 2 * inset
                val height = size.height - 12.dp.toPx()
                val top = 6.dp.toPx()
                val stroke = 1.5.dp.toPx()
                when (value) {
                    BoardToolType.RECTANGLE -> drawRect(color, Offset(inset, top), Size(width, height), style = Stroke(stroke))
                    BoardToolType.CIRCLE -> drawCircle(color, height / 2, Offset(size.width / 2, size.height / 2), style = Stroke(stroke))
                    BoardToolType.POLYGON -> drawPath(Path().apply {
                        moveTo(inset, top + height); lineTo(inset, top + height * .25f)
                        lineTo(inset + width * .6f, top); lineTo(inset + width, top + height * .5f)
                        lineTo(inset + width * .75f, top + height); close()
                    }, color, style = Stroke(stroke))
                    BoardToolType.FLOOR -> {
                        drawRect(color, Offset(inset, top), Size(width, height), style = Stroke(stroke))
                        val plank = height / 3f
                        val thin = 1.dp.toPx()
                        for (row in 1..2) drawLine(color, Offset(inset, top + plank * row), Offset(inset + width, top + plank * row), thin)
                        drawLine(color, Offset(inset + width * .42f, top), Offset(inset + width * .42f, top + plank), thin)
                        drawLine(color, Offset(inset + width * .68f, top + plank), Offset(inset + width * .68f, top + plank * 2), thin)
                        drawLine(color, Offset(inset + width * .34f, top + plank * 2), Offset(inset + width * .34f, top + height), thin)
                    }
                }
            }
        }
        BoardSwitch(BoardFill.entries, fill, fillLabels, "board-fill-switch", onFill) { value, color ->
            val inset = 5.dp.toPx()
            clipRect(inset, inset, size.width - inset, size.height - inset) {
                drawRect(Color.White)
                if (value != BoardFill.WHITE) drawBoardPattern(value, 6.dp.toPx().toDouble(), Offset.Zero, color)
            }
            drawRect(color, Offset(inset,inset), Size(size.width-2*inset,size.height-2*inset), style = Stroke(1.dp.toPx()))
        }
    }
}

@Composable
private fun <T> BoardSwitch(choices: List<T>, selected: T, labels: List<String>, tag: String,
    onSelect: (T) -> Unit, draw: androidx.compose.ui.graphics.drawscope.DrawScope.(T, Color) -> Unit) {
    require(labels.size == choices.size)
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    Surface(shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, outline)) {
        Row(Modifier.selectableGroup().testTag(tag)) {
            choices.forEachIndexed { i, value ->
                Canvas(Modifier.size(40.dp, 30.dp)
                    .selectable(selected == value, role = Role.RadioButton, onClick = { onSelect(value) })
                    .semantics { contentDescription = labels[i] }) {
                    draw(value, outline)
                    if (i > 0) drawLine(outline, Offset.Zero, Offset(0f,size.height),1.dp.toPx())
                    if (selected == value) {
                        val inset = 2.dp.toPx()
                        drawRect(primary, Offset(inset,inset),Size(size.width-2*inset,size.height-2*inset),style = Stroke(2.dp.toPx()))
                    }
                }
            }
        }
    }
}
