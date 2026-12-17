package com.example.boschlaser.shared.model

/**
 * Paper-space annotation sizes in millimetres, independent of viewport zoom.
 * Model size = paper millimetres * SketchDocument.drawingScale.
 */
data class AnnotationStyle(
    val dimensionTextHeightMm: Double = 2.5,
    val noteTextHeightMm: Double = 3.0,
    val roomNameHeightMm: Double = 3.5,
    val roomAreaHeightMm: Double = 2.5,
    val dimensionTerminatorSizeMm: Double = 1.5,
    val dimensionTextGapMm: Double = 0.8,
    val dimensionWitnessOverrunMm: Double = 1.5,
    val dimensionLineWidthMm: Double = 0.25,
    val dimensionTickWidthMm: Double = 0.5,
    val dimensionExtensionGapMm: Double = 0.5,
    val notePaddingMm: Double = 1.0,
    val noteCornerRadiusMm: Double = 0.7,
    val noteBorderWidthMm: Double = 0.2,
    val noteLeaderWidthMm: Double = 0.25,
    val noteArrowSizeMm: Double = 2.0,
    val roomLineGapMm: Double = 1.0,
) {
    init {
        require(allSizes.all { validPaperSize(it) })
    }

    val allSizes: List<Double>
        get() = listOf(dimensionTextHeightMm, noteTextHeightMm, roomNameHeightMm, roomAreaHeightMm,
            dimensionTerminatorSizeMm, dimensionTextGapMm, dimensionWitnessOverrunMm,
            dimensionLineWidthMm, dimensionTickWidthMm, dimensionExtensionGapMm,
            notePaddingMm, noteCornerRadiusMm, noteBorderWidthMm, noteLeaderWidthMm,
            noteArrowSizeMm, roomLineGapMm)

    companion object {
        const val DEFAULT_DRAWING_SCALE = 50.0
        val DRAWING_SCALE_PRESETS = listOf(20.0, 25.0, 50.0, 100.0, 200.0)

        fun validDrawingScale(value: Double): Boolean = value.isFinite() && value > 0.0
        fun validPaperSize(value: Double): Boolean = value.isFinite() && value > 0.0
    }
}

/** Converts a paper millimetre size to model millimetres using the plan drawing scale 1:N. */
fun SketchDocument.paperToModelMm(paperMm: Double): Double = paperMm * drawingScale

/** Converts a paper millimetre size directly to screen pixels through the model. */
fun SketchDocument.paperToScreenPx(paperMm: Double, pixelsPerModelMm: Double): Double =
    paperMm * drawingScale * pixelsPerModelMm

/** Object-level note height overrides the document default; both are paper millimetres. */
fun Note.paperHeightMm(style: AnnotationStyle): Double = heightMm ?: style.noteTextHeightMm

fun SketchDocument.notePaperHeightMm(note: Note): Double = note.paperHeightMm(annotationStyle)
