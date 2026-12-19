package com.example.boschlaser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.SketchLine

data class LinePropertyLabels(
    val height: String,
    val heightInvalid: String,
    val apply: String,
    val cancel: String,
)

private fun heightInputText(value: Double): String = when {
    value == value.toLong().toDouble() -> value.toLong().toString()
    else -> value.toString()
}

private fun LineShape.toShapeGlyph(): BoardToolType = when (this) {
    LineShape.RECTANGLE -> BoardToolType.RECTANGLE
    LineShape.POLYGON -> BoardToolType.POLYGON
    LineShape.CIRCLE -> BoardToolType.CIRCLE
}

/** Rectangle / polygon / circle switch shared by ceiling placement and properties. */
@Composable
fun CeilingShapeTools(shape: LineShape, labels: List<String>, onShape: (LineShape) -> Unit) {
    require(labels.size == LineShape.entries.size) { "labels must list the three ceiling shapes" }
    Row(Modifier.testTag("ceiling-shape-tools")) {
        BoardSwitch(LineShape.entries, shape, labels, "ceiling-shape-switch", onShape) { value, color ->
            drawBoardShapeGlyph(value.toShapeGlyph(), color)
        }
    }
}

/** Selected ceiling projection properties: outline shape and its pale-shadow height. */
@Composable
fun LinePropertiesPanel(
    line: SketchLine,
    labels: LinePropertyLabels,
    formatHeight: (Double) -> String = { it.toString() },
    onUpdateHeight: ((Double) -> Boolean)? = null,
    shapeLabels: List<String> = emptyList(),
    onUpdateShape: ((LineShape) -> Boolean)? = null,
) {
    var editing by remember(line.id) { mutableStateOf(false) }
    val editable = line.purpose == LinePurpose.CEILING_PROJECTION && onUpdateHeight != null
    CompactPropertyPanel {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(propertyPanelRowSpacing)) {
            if (editable && line.closed && shapeLabels.size == LineShape.entries.size && onUpdateShape != null) {
                CeilingShapeTools(line.shape, shapeLabels) { shape ->
                    if (shape != line.shape) onUpdateShape(shape)
                }
            }
            if (editable) {
                TextButton(onClick = { editing = true }) {
                    Text("${labels.height} ${formatHeight(line.ceilingHeightMm)}")
                }
            }
        }
    }
    if (editing && editable) {
        var height by remember(line.id) { mutableStateOf(heightInputText(line.ceilingHeightMm)) }
        var failed by remember(line.id) { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { editing = false }, title = { Text(labels.height) }, text = {
            OutlinedTextField(height, { height = it; failed = false }, label = { Text(labels.height) },
                singleLine = true, isError = failed,
                supportingText = if (failed) ({ Text(labels.heightInvalid) }) else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }, confirmButton = {
            TextButton(onClick = {
                val parsed = height.trim().toDoubleOrNull()
                val saved = if (parsed == null || !SketchLine.validHeight(parsed)) false
                    else if (parsed == line.heightMm) true else onUpdateHeight?.invoke(parsed) == true
                if (saved) editing = false else failed = true
            }) { Text(labels.apply) }
        }, dismissButton = {
            TextButton(onClick = { editing = false }) { Text(labels.cancel) }
        })
    }
}
