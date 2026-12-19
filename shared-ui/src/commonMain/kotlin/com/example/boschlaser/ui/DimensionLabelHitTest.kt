package com.example.boschlaser.ui

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Rect2
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.WallDimensionGeometry
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.WallFaceReference
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/** Screen-space rotated text rectangle; rotation is clockwise in canvas coordinates. */
data class RotatedLabelRegion(val center: Vec2, val rotationDegrees: Float, val size: Vec2) {
    init {
        require(size.x.isFinite() && size.y.isFinite() && size.x >= 0.0 && size.y >= 0.0)
        require(rotationDegrees.isFinite())
    }

    private fun localPoint(point: Vec2): Vec2 {
        val radians = rotationDegrees * kotlin.math.PI.toDouble() / 180.0
        val c = cos(radians)
        val s = sin(radians)
        val dx = point.x - center.x
        val dy = point.y - center.y
        return Vec2(dx * c + dy * s, -dx * s + dy * c)
    }

    fun contains(point: Vec2, epsilon: Double = 1e-6): Boolean {
        val local = localPoint(point)
        return abs(local.x) <= size.x / 2.0 + epsilon && abs(local.y) <= size.y / 2.0 + epsilon
    }

    /** Nearest Euclidean distance to this rotated rectangle, never to its axis-aligned bounds. */
    fun distanceTo(point: Vec2): Double {
        val local = localPoint(point)
        val dx = max(abs(local.x) - size.x / 2.0, 0.0)
        val dy = max(abs(local.y) - size.y / 2.0, 0.0)
        return hypot(dx, dy)
    }

    /** Expand each local side by [margin]. */
    fun expandedBy(margin: Double): RotatedLabelRegion {
        require(margin >= 0.0)
        return copy(size = Vec2(size.x + margin * 2.0, size.y + margin * 2.0))
    }

    /** Ensure the short side reaches [minimum]; any long side already above it keeps its paper size. */
    fun withShortSideAtLeast(minimum: Double): RotatedLabelRegion {
        require(minimum >= 0.0)
        return copy(size = Vec2(max(size.x, minimum), max(size.y, minimum)))
    }

    /** Axis-aligned bounds of this rotated rectangle, including the rotated corners. */
    fun axisAlignedBounds(): Rect2 {
        val radians = rotationDegrees * kotlin.math.PI.toDouble() / 180.0
        val c = abs(cos(radians))
        val s = abs(sin(radians))
        val half = size * 0.5
        val extent = Vec2(c * half.x + s * half.y, s * half.x + c * half.y)
        return Rect2(center - extent, center + extent)
    }
}

data class DimensionLabelHitGeometry(
    /** The true rotated text rectangle. */
    val text: RotatedLabelRegion,
    /** Existing 4 dp touch margin around the rotated text; never its axis-aligned bounds. */
    val exact: RotatedLabelRegion,
    /** Additional editable area that brings the short side up to 40 dp; null for non-editable labels. */
    val expanded: RotatedLabelRegion?,
) {
    fun hit(point: Vec2): DimensionLabelHit = when {
        exact.contains(point) -> DimensionLabelHit(expanded = false)
        expanded?.contains(point) == true -> DimensionLabelHit(expanded = true)
        else -> DimensionLabelHit(expanded = null)
    }
}

data class DimensionLabelHit(val expanded: Boolean?)

enum class DimensionLabelKind { PERMANENT, TEMPORARY }

data class DimensionLabelCandidate(
    val id: String,
    val kind: DimensionLabelKind,
    val geometry: DimensionLabelHitGeometry,
    /** Stable drawing order; larger values are drawn later (on top). */
    val drawOrder: Int,
)

data class DimensionLabelPick(val id: String, val kind: DimensionLabelKind, val expanded: Boolean)

/**
 * Exact hits and existing handle priorities win. The enlarged region is only a fallback;
 * overlapping enlarged regions choose the nearest rotated text rectangle, ties by stable draw order.
 */
fun pickDimensionLabel(candidates: List<DimensionLabelCandidate>, point: Vec2): DimensionLabelPick? {
    val exact = candidates.filter { it.geometry.exact.contains(point) }
        .minWithOrNull(compareBy<DimensionLabelCandidate> { it.kind.ordinal }.thenByDescending { it.drawOrder })
    if (exact != null) return DimensionLabelPick(exact.id, exact.kind, expanded = false)
    val expanded = candidates.filter { it.geometry.expanded?.contains(point) == true }
        .minWithOrNull(compareBy<DimensionLabelCandidate> { it.geometry.text.distanceTo(point) }
            .thenByDescending { it.drawOrder })
    return expanded?.let { DimensionLabelPick(it.id, it.kind, expanded = true) }
}

/** Shared candidate construction for Android and iOS; hidden labels never produce a hit region. */
fun dimensionLabelCandidates(document: SketchDocument, selection: Selection?, tool: ToolType,
    wallEditSessionActive: Boolean, viewport: Viewport, measurer: TextMeasurer, labelStyle: TextStyle,
    density: Density, format: (Double) -> String, annotationsVisible: Boolean,
    showAutomaticDimensions: Boolean): List<DimensionLabelCandidate> {
    if (!annotationsVisible || tool != ToolType.SELECT) return emptyList()
    val result = mutableListOf<DimensionLabelCandidate>()
    document.dimensions.values.forEachIndexed { index, dimension ->
        val editable = !wallEditSessionActive && WallDimensionGeometry.forMovingSelection(dimension, selection) != null
        sketchDimensionLabelGeometry(document, dimension, viewport, measurer, labelStyle, density, editable, format)
            ?.let { result += DimensionLabelCandidate(dimension.id, DimensionLabelKind.PERMANENT, it, index) }
    }
    if (showAutomaticDimensions && selection is Selection.Wall) {
        val base = document.dimensions.size
        WallDimensionGeometry.forSelectedWall(document, selection.id).forEachIndexed { index, dimension ->
            sketchDimensionLabelGeometry(document, dimension, viewport, measurer, labelStyle, density, editable = true, format)
                ?.let { result += DimensionLabelCandidate(dimension.id, DimensionLabelKind.TEMPORARY, it, base + index) }
        }
    }
    return result
}

/** True when a temporary net-distance dimension is a derived selected-wall annotation, not stored. */
fun isTemporaryWallDimension(document: SketchDocument, dimensionId: String): Boolean = dimensionId !in document.dimensions

internal const val DIMENSION_LABEL_TOUCH_MARGIN_DP = 4.0
internal const val DIMENSION_LABEL_MIN_SHORT_SIDE_DP = 40.0

internal fun dimensionLabelHitGeometry(text: RotatedLabelRegion, density: Float, editable: Boolean): DimensionLabelHitGeometry {
    val margin = DIMENSION_LABEL_TOUCH_MARGIN_DP * density
    val exact = text.expandedBy(margin)
    return DimensionLabelHitGeometry(text, exact,
        if (editable) text.withShortSideAtLeast(DIMENSION_LABEL_MIN_SHORT_SIDE_DP * density) else null)
}
