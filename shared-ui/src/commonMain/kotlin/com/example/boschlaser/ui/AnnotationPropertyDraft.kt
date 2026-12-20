package com.example.boschlaser.ui

import com.example.boschlaser.shared.annotation.Annotation
import com.example.boschlaser.shared.annotation.AnnotationEditor
import com.example.boschlaser.shared.annotation.AngleAnnotation
import com.example.boschlaser.shared.annotation.AreaAnnotation
import com.example.boschlaser.shared.annotation.DimensionAnnotation
import com.example.boschlaser.shared.annotation.TextAnnotation
import com.example.boschlaser.shared.annotation.UpdateAnnotationCommand

/** Property drafts are bound to both the stable annotation ID and one page/editor session. */
data class AnnotationDraftBinding(val annotationId: String, val pageSession: Long)

data class AnnotationPropertyUnits(
    val distance: List<String>,
    val area: List<String>,
) {
    fun forArea(area: Boolean): List<String> = if (area) this.area else distance
}

/**
 * Immutable editor draft. Geometry stays in the original annotation and is never rebuilt from UI
 * text; old non-numeric or empty labels survive untouched unless the user edits them.
 */
data class AnnotationPropertyDraft(
    val binding: AnnotationDraftBinding,
    val original: Annotation,
    val text: String,
    val quantityText: String,
    val unitIndex: Int,
    val measurementValueMm: Double? = null,
    val measurementDisplayText: String = "",
    val labelDirty: Boolean = false,
    val colorArgb: Int,
    val textSizePreset: Int? = null,
    val whiteBackground: Boolean? = null,
    val thicknessPreset: Int? = null,
) {
    val annotationId get() = binding.annotationId

    fun withText(value: String): AnnotationPropertyDraft = when (original) {
        is TextAnnotation, is AngleAnnotation -> copy(text = value)
        else -> this
    }

    fun withQuantity(value: String): AnnotationPropertyDraft = when (original) {
        is DimensionAnnotation, is AreaAnnotation ->
            copy(quantityText = value, measurementValueMm = null, measurementDisplayText = "", labelDirty = true)
        else -> this
    }

    /** Rejects non-numeric old labels and empty/invalid conversions without changing the draft. */
    fun withUnit(next: Int, area: Boolean, units: AnnotationPropertyUnits): AnnotationPropertyDraft? {
        val names = units.forArea(area)
        if (next !in names.indices) return null
        if (next == unitIndex) return this
        val converted = measurementValueMm?.let { value ->
            AnnotationQuantityLabelBridge.convert(value.toString(), 0, next, names)
        } ?: AnnotationQuantityLabelBridge.convert(quantityText, unitIndex, next, names)
        ?: return null
        return copy(quantityText = converted, unitIndex = next, labelDirty = true)
    }

    /** New device reading fills only the draft; the formatted display may be rounded while the Double is kept. */
    fun withMeasurement(valueMm: Double, displayText: String): AnnotationPropertyDraft {
        require(valueMm.isFinite())
        return copy(quantityText = displayText, unitIndex = 0, measurementValueMm = valueMm,
            measurementDisplayText = displayText, labelDirty = true)
    }

    fun withColor(value: Int): AnnotationPropertyDraft = copy(colorArgb = value)
    fun withTextSize(value: Int): AnnotationPropertyDraft = if (original is TextAnnotation) copy(textSizePreset = value.coerceIn(0, 2)) else this
    fun withWhiteBackground(value: Boolean): AnnotationPropertyDraft = if (original is TextAnnotation) copy(whiteBackground = value) else this
    fun withThickness(value: Int): AnnotationPropertyDraft = if (original is DimensionAnnotation) copy(thicknessPreset = value.coerceIn(0, 2)) else this

    fun materialize(units: AnnotationPropertyUnits): Annotation = when (val source = original) {
        is DimensionAnnotation -> source.copy(
            label = if (labelDirty || measurementValueMm != null) quantityLabel(units.distance, source.label) else source.label,
            colorArgb = colorArgb, thicknessPreset = thicknessPreset ?: source.thicknessPreset)
        is AreaAnnotation -> source.copy(
            points = source.points.toList(),
            label = if (labelDirty || measurementValueMm != null) quantityLabel(units.area, source.label) else source.label,
            colorArgb = colorArgb)
        is TextAnnotation -> source.copy(text = text, colorArgb = colorArgb,
            sizePreset = textSizePreset ?: source.sizePreset,
            whiteBackground = whiteBackground ?: source.whiteBackground)
        is AngleAnnotation -> source.copy(label = text.trim(), colorArgb = colorArgb)
    }

    private fun quantityLabel(unitNames: List<String>, originalLabel: String): String {
        val measured = measurementValueMm
        if (measured != null) {
            if (unitIndex == 0) return AnnotationQuantityLabelBridge.format(measurementDisplayText, 0, unitNames)
            val converted = AnnotationQuantityLabelBridge.convert(measured.toString(), 0, unitIndex, unitNames)
            if (converted != null) return AnnotationQuantityLabelBridge.format(converted, unitIndex, unitNames)
        }
        if (!labelDirty) return originalLabel
        return AnnotationQuantityLabelBridge.format(quantityText, unitIndex, unitNames)
    }

    fun hasChanges(units: AnnotationPropertyUnits): Boolean = materialize(units) != original
}

/** Small bridge keeps the draft independent of any UI formatting policy. */
private object AnnotationQuantityLabelBridge {
    fun parse(label: String, units: List<String>) =
        com.example.boschlaser.shared.annotation.AnnotationQuantityLabel.parse(label, units)
    fun convert(text: String, from: Int, to: Int, units: List<String>) =
        com.example.boschlaser.shared.annotation.AnnotationQuantityLabel.convert(text, from, to, units)
    fun format(text: String, unit: Int, units: List<String>) =
        com.example.boschlaser.shared.annotation.AnnotationQuantityLabel.format(text, unit, units)
}

fun newAnnotationDraft(annotation: Annotation, binding: AnnotationDraftBinding,
    units: AnnotationPropertyUnits): AnnotationPropertyDraft {
    val base = AnnotationPropertyDraft(
        binding = binding,
        original = annotation,
        text = when (annotation) {
            is TextAnnotation -> annotation.text
            is AngleAnnotation -> annotation.label
            else -> ""
        },
        quantityText = "",
        unitIndex = 0,
        colorArgb = annotation.colorArgb,
        textSizePreset = (annotation as? TextAnnotation)?.sizePreset,
        whiteBackground = (annotation as? TextAnnotation)?.whiteBackground,
        thicknessPreset = (annotation as? DimensionAnnotation)?.thicknessPreset,
    )
    return when (annotation) {
        is DimensionAnnotation -> {
            val parsed = AnnotationQuantityLabelBridge.parse(annotation.label, units.distance)
            base.copy(quantityText = parsed.text, unitIndex = parsed.unit)
        }
        is AreaAnnotation -> {
            val parsed = AnnotationQuantityLabelBridge.parse(annotation.label, units.area)
            base.copy(quantityText = parsed.text, unitIndex = parsed.unit)
        }
        else -> base
    }
}

enum class AnnotationDraftApplyResult { APPLIED, UNCHANGED, REJECTED }

/** Applies the whole draft once to the original entity; equal values never write history. */
fun applyAnnotationPropertyDraft(editor: AnnotationEditor, draft: AnnotationPropertyDraft,
    selectedAnnotationId: String?, pageSession: Long, units: AnnotationPropertyUnits): AnnotationDraftApplyResult {
    if (selectedAnnotationId != draft.annotationId) return AnnotationDraftApplyResult.REJECTED
    if (draft.binding.pageSession != pageSession) return AnnotationDraftApplyResult.REJECTED
    val current = editor.document.annotations[draft.annotationId] ?: return AnnotationDraftApplyResult.REJECTED
    if (current != draft.original) return AnnotationDraftApplyResult.REJECTED
    val updated = draft.materialize(units)
    if (updated == current) return AnnotationDraftApplyResult.UNCHANGED
    return if (editor.execute(UpdateAnnotationCommand(updated))) AnnotationDraftApplyResult.APPLIED
    else AnnotationDraftApplyResult.REJECTED
}
