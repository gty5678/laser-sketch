package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.model.AnnotationStyle
import com.example.boschlaser.shared.model.SketchDocument

/** Changes only paper annotation sizing semantics; geometry, anchors and measurements stay untouched. */
data class UpdateDrawingSettingsCommand(
    val drawingScale: Double,
    val annotationStyle: AnnotationStyle,
) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? {
        if (!AnnotationStyle.validDrawingScale(drawingScale)) return null
        return document.copy(drawingScale = drawingScale, annotationStyle = annotationStyle)
    }
}
