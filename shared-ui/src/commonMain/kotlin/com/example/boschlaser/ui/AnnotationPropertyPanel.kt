package com.example.boschlaser.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.annotation.AngleAnnotation
import com.example.boschlaser.shared.annotation.AreaAnnotation
import com.example.boschlaser.shared.annotation.DimensionAnnotation
import com.example.boschlaser.shared.annotation.TextAnnotation

data class AnnotationRecentMeasurement(val id: String, val label: String, val valueMm: Double)

data class AnnotationMeasurementPanelState(
    val waiting: Boolean = false,
    val waitingLabel: String = "",
    val errorText: String? = null,
)

data class AnnotationPropertyPanelLabels(
    val title: String,
    val apply: String,
    val cancel: String,
    val textHint: String,
    val angleHint: String,
    val degree: String,
    val distanceHint: String,
    val areaHint: String,
    val distanceUnit: String,
    val areaUnit: String,
    val style: AnnotationStyleLabels,
    val color: String,
    val customColor: CustomColorLabels?,
    val receiveNextMeasurement: String,
    val cancelWaiting: String,
    val useLast: String,
    val recentMeasurements: String,
    val deletePoint: String,
    val insertPoint: String,
)

/**
 * Bottom property editor replacing the main tool bar while open. Every change lives in [draft]
 * until Apply; Cancel/outside/tool switch discards it without touching the document or history.
 */
@Composable
fun AnnotationPropertyPanel(
    draft: AnnotationPropertyDraft,
    units: AnnotationPropertyUnits,
    labels: AnnotationPropertyPanelLabels,
    colorOptions: List<ColorOption>,
    onDraftChange: (AnnotationPropertyDraft) -> Unit,
    onApply: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    measurementState: AnnotationMeasurementPanelState? = null,
    recentMeasurements: List<AnnotationRecentMeasurement> = emptyList(),
    onStartMeasurementWait: (() -> Unit)? = null,
    onCancelMeasurementWait: (() -> Unit)? = null,
    onUseMeasurement: ((AnnotationRecentMeasurement) -> Unit)? = null,
    areaPointIndex: Int? = null,
    onDeleteAreaPoint: (() -> Unit)? = null,
    onInsertAreaPoint: (() -> Unit)? = null,
    onUnitRejected: () -> Unit = {},
) {
    val original = draft.original
    val isText = original is TextAnnotation
    val isAngle = original is AngleAnnotation
    val isQuantity = original is DimensionAnnotation || original is AreaAnnotation
    val isArea = original is AreaAnnotation
    val bindingKey = draft.binding
    var textValue by remember(bindingKey) { mutableStateOf(TextFieldValue(draft.text, TextRange(draft.text.length))) }
    var quantityValue by remember(bindingKey) { mutableStateOf(TextFieldValue(draft.quantityText, TextRange(draft.quantityText.length))) }
    LaunchedEffect(bindingKey, draft.text) {
        if (textValue.text != draft.text) textValue = TextFieldValue(draft.text, TextRange(draft.text.length))
    }
    LaunchedEffect(bindingKey, draft.quantityText, draft.unitIndex) {
        if (quantityValue.text != draft.quantityText) {
            quantityValue = TextFieldValue(draft.quantityText, TextRange(draft.quantityText.length))
        }
    }
    val unitNames = units.forArea(isArea)
    Surface(modifier.fillMaxWidth().testTag("annotation-property-panel"),
        color = MaterialTheme.colorScheme.surfaceVariant, shadowElevation = 4.dp) {
        Column(Modifier.fillMaxWidth().testTag("annotation-editing-panel")) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(labels.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = onCancel,
                    modifier = Modifier.semantics { contentDescription = labels.cancel }) { Text(labels.cancel) }
                FilledTonalButton(onClick = onApply,
                    modifier = Modifier.semantics { contentDescription = labels.apply }) { Text(labels.apply) }
            }
            Column(Modifier.fillMaxWidth().heightIn(max = 340.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp).padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(propertyPanelRowSpacing)) {
                if (isText || isAngle) {
                    AnnotationLabelProperties(
                        text = textValue.takeIf { isText },
                        angle = textValue.takeIf { isAngle },
                        textHint = labels.textHint,
                        angleHint = labels.angleHint,
                        degree = labels.degree,
                        dismissFocusSignal = 0,
                        onText = { value ->
                            textValue = value
                            onDraftChange(draft.withText(value.text))
                        },
                        onAngle = { value ->
                            textValue = value
                            onDraftChange(draft.withText(value.text))
                        },
                    )
                }
                if (isQuantity) {
                    AnnotationQuantityProperty(
                        value = quantityValue,
                        unit = draft.unitIndex.coerceIn(0, unitNames.lastIndex.coerceAtLeast(0)),
                        units = unitNames,
                        hint = if (isArea) labels.areaHint else labels.distanceHint,
                        unitLabel = if (isArea) labels.areaUnit else labels.distanceUnit,
                        dismissFocusSignal = 0,
                        onValue = { value ->
                            quantityValue = value
                            onDraftChange(draft.withQuantity(value.text))
                        },
                        onUnit = { next ->
                            val updated = draft.withUnit(next, isArea, units)
                            if (updated != null) onDraftChange(updated) else onUnitRejected()
                        },
                    )
                }
                if (original is TextAnnotation || original is DimensionAnnotation) {
                    AnnotationStyleProperties(
                        textSize = (original as? TextAnnotation)?.let { draft.textSizePreset ?: it.sizePreset },
                        whiteBackground = (original as? TextAnnotation)?.let { draft.whiteBackground ?: it.whiteBackground } ?: false,
                        thickness = (original as? DimensionAnnotation)?.let { draft.thicknessPreset ?: it.thicknessPreset },
                        labels = labels.style,
                        onTextSize = { onDraftChange(draft.withTextSize(it)) },
                        onBackground = { onDraftChange(draft.withWhiteBackground(it)) },
                        onThickness = { onDraftChange(draft.withThickness(it)) },
                    )
                }
                if (original is DimensionAnnotation && measurementState != null) {
                    if (measurementState.waiting) {
                        Text(measurementState.waitingLabel, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("annotation-measurement-waiting"))
                    }
                    measurementState.errorText?.takeIf { it.isNotBlank() }?.let { error ->
                        Text(error, color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("annotation-measurement-error"))
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            if (measurementState.waiting) onCancelMeasurementWait?.invoke() else onStartMeasurementWait?.invoke()
                        }, modifier = Modifier.semantics {
                            contentDescription = if (measurementState.waiting) labels.cancelWaiting else labels.receiveNextMeasurement
                        }) {
                            Text(if (measurementState.waiting) labels.cancelWaiting else labels.receiveNextMeasurement)
                        }
                        val newest = recentMeasurements.firstOrNull()
                        if (newest != null && onUseMeasurement != null) {
                            TextButton(onClick = { onUseMeasurement(newest) },
                                modifier = Modifier.semantics { contentDescription = labels.useLast }) {
                                Text(labels.useLast)
                            }
                        }
                    }
                    if (recentMeasurements.isNotEmpty() && onUseMeasurement != null) {
                        Text(labels.recentMeasurements, style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            recentMeasurements.take(3).forEach { item ->
                                TextButton(onClick = { onUseMeasurement(item) },
                                    modifier = Modifier.testTag("annotation-recent-${item.id}")) {
                                    Text(item.label)
                                }
                            }
                        }
                    }
                }
                ColorPalette(draft.colorArgb, labels.color, colorOptions, labels.customColor) { color ->
                    onDraftChange(draft.withColor(color))
                }
                if (isArea && areaPointIndex != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (onInsertAreaPoint != null) {
                            TextButton(onClick = onInsertAreaPoint,
                                modifier = Modifier.semantics { contentDescription = labels.insertPoint }) {
                                Text(labels.insertPoint)
                            }
                        }
                        if (onDeleteAreaPoint != null) {
                            TextButton(onClick = onDeleteAreaPoint,
                                modifier = Modifier.semantics { contentDescription = labels.deletePoint }) {
                                Text(labels.deletePoint, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}
