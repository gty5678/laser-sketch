package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.geometry.WallDimensionGeometry
import com.example.boschlaser.shared.model.ColumnLineReference
import com.example.boschlaser.shared.model.ColumnReferenceLine
import com.example.boschlaser.shared.model.DimensionReference
import com.example.boschlaser.shared.model.OpeningFrameReference
import com.example.boschlaser.shared.model.OpeningFrameSide
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.WallDimension
import com.example.boschlaser.shared.model.WallFaceReference
import com.example.boschlaser.shared.model.WallFaceSide

enum class DimensionReferenceEntity { WALL, OPENING, COLUMN }
enum class DimensionReferenceDirection { LEFT, RIGHT, CENTER, CONTROL, START, END, TOP, BOTTOM, CENTER_X, CENTER_Y }

/** Actual referenced object and line/side, never a generic "selected object". */
data class DimensionReferenceSummary(
    val entity: DimensionReferenceEntity,
    val ordinal: Int,
    val direction: DimensionReferenceDirection,
    val entityId: String,
    val selected: Boolean,
)

data class DimensionEditSummary(
    val fixed: DimensionReferenceSummary,
    val moving: DimensionReferenceSummary,
    val angular: Boolean,
    val temporary: Boolean,
    val currentValueMm: Double,
    val minValue: Double,
    val maxValue: Double,
    /** Oriented so the moving reference is the second one driven by the command. */
    val oriented: WallDimension,
) {
    val rangeTextKey: String get() = if (angular) "angle" else "length"
}

private fun directionOf(reference: DimensionReference): DimensionReferenceDirection = when (reference) {
    is WallFaceReference -> when (reference.side) {
        WallFaceSide.LEFT -> DimensionReferenceDirection.LEFT
        WallFaceSide.RIGHT -> DimensionReferenceDirection.RIGHT
        WallFaceSide.CENTER -> DimensionReferenceDirection.CENTER
        WallFaceSide.CONTROL -> DimensionReferenceDirection.CONTROL
        WallFaceSide.START -> DimensionReferenceDirection.START
        WallFaceSide.END -> DimensionReferenceDirection.END
    }
    is OpeningFrameReference -> when (reference.side) {
        OpeningFrameSide.LEFT -> DimensionReferenceDirection.LEFT
        OpeningFrameSide.RIGHT -> DimensionReferenceDirection.RIGHT
        OpeningFrameSide.START -> DimensionReferenceDirection.START
        OpeningFrameSide.END -> DimensionReferenceDirection.END
    }
    is ColumnLineReference -> when (reference.line) {
        ColumnReferenceLine.LEFT -> DimensionReferenceDirection.LEFT
        ColumnReferenceLine.RIGHT -> DimensionReferenceDirection.RIGHT
        ColumnReferenceLine.TOP -> DimensionReferenceDirection.TOP
        ColumnReferenceLine.BOTTOM -> DimensionReferenceDirection.BOTTOM
        ColumnReferenceLine.CENTER_X -> DimensionReferenceDirection.CENTER_X
        ColumnReferenceLine.CENTER_Y -> DimensionReferenceDirection.CENTER_Y
    }
}

private fun summarize(document: SketchDocument, reference: DimensionReference, selection: Selection?): DimensionReferenceSummary {
    val (entity, ordinal) = when (reference) {
        is WallFaceReference -> DimensionReferenceEntity.WALL to (document.walls.keys.indexOf(reference.wallId) + 1)
        is OpeningFrameReference -> DimensionReferenceEntity.OPENING to (document.openings.keys.indexOf(reference.openingId) + 1)
        is ColumnLineReference -> DimensionReferenceEntity.COLUMN to (document.columns.keys.indexOf(reference.columnId) + 1)
    }
    val direction = directionOf(reference)
    return DimensionReferenceSummary(entity, ordinal, direction, reference.entityId,
        WallDimensionGeometry.matches(reference, selection))
}

/**
 * Resolve the actual fixed and moving references from the live selection. Same-wall dimensions keep
 * their stored order (first selected end fixed, second moving); parallel-wall gaps move the wall
 * selected as the driven object; angle dimensions move the oriented second wall.
 */
fun dimensionEditSummary(document: SketchDocument, dimension: WallDimension, selection: Selection?): DimensionEditSummary? {
    val oriented = WallDimensionGeometry.forMovingSelection(dimension, selection) ?: return null
    if (!oriented.first.exists(document.walls, document.openings, document.columns) ||
        !oriented.second.exists(document.walls, document.openings, document.columns)) return null
    val layout = WallDimensionGeometry.layout(document, oriented) ?: return null
    val value = layout.valueMm
    if (!value.isFinite()) return null
    if (oriented.angular) {
        if (value <= 0.0 || value >= 180.0) return null
    } else if (value <= 0.0) return null
    return DimensionEditSummary(
        fixed = summarize(document, oriented.first, selection),
        moving = summarize(document, oriented.second, selection),
        angular = oriented.angular,
        temporary = oriented.id !in document.dimensions,
        currentValueMm = value,
        minValue = if (oriented.angular) 0.0 else 1.0,
        maxValue = if (oriented.angular) 180.0 else 1_000_000.0,
        oriented = oriented,
    )
}

/** True only when the live target still exists and the selection still drives the moving side. */
fun isDimensionEditTargetValid(document: SketchDocument, dimension: WallDimension, selection: Selection?): Boolean {
    if (dimension.id !in document.dimensions && !dimension.id.startsWith("temporary:")) return false
    if (!WallDimensionGeometry.matches(dimension.second, selection)) return false
    val oriented = WallDimensionGeometry.forMovingSelection(dimension, selection) ?: return false
    if (oriented.second != dimension.second || oriented.first != dimension.first) return false
    return WallDimensionGeometry.layout(document, oriented)?.valueMm?.isFinite() == true
}

fun isDimensionInputInRange(angular: Boolean, value: Double): Boolean {
    if (!value.isFinite()) return false
    return if (angular) value > 0.0 && value < 180.0 else value in 1.0..1_000_000.0
}

/** Exact editable-number text for settings fields so untouched values are never rounded on display. */
fun editableNumberText(value: Double): String {
    require(value.isFinite())
    return if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
}
