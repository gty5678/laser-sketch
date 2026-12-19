package com.example.boschlaser.ui

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import com.example.boschlaser.shared.geometry.*
import kotlin.test.*

class DimensionTextPlacementTest {
    private val size = Vec2(60.0, 16.0)
    @Test fun horizontalTextIsAboveContinuousDimensionRegardlessOfReferenceOrder() {
        val line = Segment2(Vec2(0.0, 100.0), Vec2(200.0, 100.0))
        val text = dimensionTextPlacement(line, size, 2.0, Vec2(0.0, 0.0))
        assertEquals(Vec2(100.0, 90.0), text.center)
        assertEquals(0f, text.rotationDegrees)
        assertTrue(text.bounds.max.y < 100.0)
        assertEquals(text, dimensionTextPlacement(Segment2(line.end, line.start), size, 2.0, Vec2(0.0, 0.0)))
    }
    @Test fun verticalTextIsOnLeftFacingLeftAndRotatedHitBoundsFollowIt() {
        for (reverse in listOf(false, true)) {
            val a = Vec2(100.0, 0.0)
            val b = Vec2(100.0, 200.0)
            val text = dimensionTextPlacement(if (reverse) Segment2(b, a) else Segment2(a, b), size, 2.0, Vec2(0.0, 0.0))
            assertEquals(90.0, text.center.x, 1e-8)
            assertEquals(100.0, text.center.y, 1e-8)
            assertEquals(-90f, text.rotationDegrees)
            assertEquals(16.0, text.bounds.max.x - text.bounds.min.x, 1e-8)
            assertEquals(60.0, text.bounds.max.y - text.bounds.min.y, 1e-8)
            assertTrue(text.bounds.max.x < 100.0)
        }
    }
    @Test fun obliqueTextRemainsUprightAndReversalDoesNotChangePlacement() {
        val line = Segment2(Vec2(0.0, 0.0), Vec2(200.0, 100.0))
        val text = dimensionTextPlacement(line, size, 2.0, Vec2(4.0, 4.0))
        val reversed = dimensionTextPlacement(Segment2(line.end, line.start), size, 2.0, Vec2(4.0, 4.0))
        assertTrue(text.rotationDegrees in -90f..90f)
        assertEquals(text.center.x, reversed.center.x, 1e-8)
        assertEquals(text.center.y, reversed.center.y, 1e-8)
        assertEquals(text.rotationDegrees, reversed.rotationDegrees, .001f)
    }
    @Test fun crampedTextMovesBeyondEndRatherThanOverlappingTicks() {
        val text = dimensionTextPlacement(Segment2(Vec2(0.0, 0.0), Vec2(20.0, 0.0)), size, 2.0, Vec2(0.0, 0.0))
        assertTrue(text.bounds.min.x > 20.0)
        assertTrue(text.bounds.max.y < 0.0)
    }
    @Test fun onlyEditableDimensionsUseBoldTypography() {
        val base = TextStyle(fontWeight = FontWeight.Bold)
        assertEquals(FontWeight.Normal, dimensionLabelStyle(base, false).fontWeight)
        assertEquals(FontWeight.Bold, dimensionLabelStyle(base, true).fontWeight)
    }

    @Test fun onlyEditableLabelsExpandTouchShortSideTo40DpAndKeepLongTextSize() {
        val text = RotatedLabelRegion(Vec2(100.0, 50.0), 0f, Vec2(120.0, 10.0))
        val normal = dimensionLabelHitGeometry(text, 1f, editable = false)
        assertNull(normal.expanded)
        assertEquals(Vec2(128.0, 18.0), normal.exact.size)
        val editable = dimensionLabelHitGeometry(text, 1f, editable = true)
        assertEquals(Vec2(128.0, 18.0), editable.exact.size)
        assertEquals(Vec2(120.0, 40.0), editable.expanded!!.size)
        // A tiny number grows to a 40 dp square touch target without enlarging the long side of long labels.
        val tiny = dimensionLabelHitGeometry(RotatedLabelRegion(Vec2(0.0, 0.0), 0f, Vec2(8.0, 12.0)), 2f, editable = true)
        assertEquals(Vec2(80.0, 80.0), tiny.expanded!!.size)
        // Density is in screen pixels, so the paper text stays 120 px wide while the touch side follows density.
        assertEquals(Vec2(120.0, 80.0), dimensionLabelHitGeometry(text, 2f, editable = true).expanded!!.size)
    }

    @Test fun rotatedHitTestAvoidsAxisAlignedBoundingBoxOfLongDiagonalLabel() {
        val text = RotatedLabelRegion(Vec2(200.0, 200.0), 45f, Vec2(280.0, 20.0))
        val geometry = dimensionLabelHitGeometry(text, 1f, editable = true)
        // An AABB of the rotated label would cover points hundreds of px away in the corners.
        val corner = Vec2(200.0 + 90.0, 200.0 - 90.0)
        assertTrue(corner.x in geometry.exact.axisAlignedBounds().min.x..geometry.exact.axisAlignedBounds().max.x)
        assertTrue(corner.y in geometry.exact.axisAlignedBounds().min.y..geometry.exact.axisAlignedBounds().max.y)
        assertFalse(geometry.exact.contains(corner))
        assertFalse(geometry.expanded!!.contains(corner))
        assertTrue(geometry.exact.contains(Vec2(200.0 + 40.0, 200.0 + 40.0)))
        assertTrue(geometry.text.distanceTo(Vec2(200.34, 200.34)) < 1e-6)
        assertEquals(0.0, geometry.text.distanceTo(Vec2(200.34, 200.34)), 1e-6)
    }

    @Test fun exactHitsWinThenExpandedUsesNearestTextAndDrawingOrderTieBreak() {
        val first = RotatedLabelRegion(Vec2(100.0, 100.0), 0f, Vec2(60.0, 10.0))
        val second = RotatedLabelRegion(Vec2(100.0, 112.0), 0f, Vec2(60.0, 10.0))
        val candidates = listOf(
            DimensionLabelCandidate("first", DimensionLabelKind.PERMANENT, dimensionLabelHitGeometry(first, 1f, true), 0),
            DimensionLabelCandidate("second", DimensionLabelKind.PERMANENT, dimensionLabelHitGeometry(second, 1f, true), 1),
        )
        // Both exact regions cover the text; the later drawn candidate is selected.
        assertEquals("second", pickDimensionLabel(candidates, Vec2(100.0, 104.0))?.id)
        // Expanded band around second (100 +- 20) contains point 119, which is nearer second's text.
        assertEquals("second", pickDimensionLabel(candidates, Vec2(100.0, 119.0))?.id)
        val overlapping = listOf(
            DimensionLabelCandidate("low", DimensionLabelKind.PERMANENT, dimensionLabelHitGeometry(first, 1f, true), 0),
            DimensionLabelCandidate("high", DimensionLabelKind.PERMANENT, dimensionLabelHitGeometry(first, 1f, true), 1),
        )
        assertEquals("high", pickDimensionLabel(overlapping, Vec2(100.0, 119.0))?.id)
        // A non-editable candidate contributes no enlarged region.
        val frozen = listOf(DimensionLabelCandidate("fixed", DimensionLabelKind.PERMANENT,
            dimensionLabelHitGeometry(first, 1f, false), 0))
        assertNull(pickDimensionLabel(frozen, Vec2(100.0, 119.0)))
    }
}
