package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Rect
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Vec2
import kotlin.test.*

class MagnifierDrawingLayoutTest {
    @Test fun targetAlwaysMapsToLensCenterAcrossZoomAndDensity() {
        val target = Vec2(1234.123456789, -987.987654321)
        val placement = MagnifierPlacementArea(Rect(0f, 120f, 800f, 1600f))
        for (density in listOf(1.0, 2.0, 3.5)) for (scale in listOf(.025, .12, 1.2)) for (zoom in listOf(1.0, 2.6, 8.0)) {
            val layout = magnifierDrawingLayout(Viewport(scale, Vec2(150.0, -300.0)), SketchMagnifier(target, zoom), density, placement)!!
            val mapped = layout.viewport.worldToScreen(target)
            assertEquals(layout.center.x, mapped.x, 1e-9)
            assertEquals(layout.center.y, mapped.y, 1e-9)
            assertEquals(minOf(1.8, scale * zoom), layout.viewport.scale, 1e-9)
            assertEquals(72.0 * density, layout.radius, 1e-9)
            assertEquals(layout.radius + 4 * density, layout.shadowRadius, 1e-9)
            assertEquals(layout.center.x + 2 * density, layout.shadowCenter.x, 1e-9)
            assertEquals(layout.center.y + 3 * density, layout.shadowCenter.y, 1e-9)
            val outer = layout.outerBounds()
            assertEquals(152.0 * density, outer.width.toDouble(), .01)
            assertEquals(152.0 * density, outer.height.toDouble(), .01)
            assertTrue(outer.left >= placement.available.left - .01f && outer.top >= placement.available.top - .01f)
            assertTrue(outer.right <= placement.available.right + .01f && outer.bottom <= placement.available.bottom + .01f)
        }
    }

    @Test fun lensAndShadowAvoidActionButtonsAndStayInsideAvailableArea() {
        val density = 2.0
        val available = Rect(0f, 200f, 600f, 900f)
        val actions = Rect(450f, 208f, 590f, 320f)
        val selection = Rect(520f, 440f, 580f, 520f)
        val layout = magnifierDrawingLayout(Viewport(.12, Vec2(0.0, 0.0)), SketchMagnifier(Vec2(100.0, 200.0), 2.6), density,
            MagnifierPlacementArea(available, listOf(actions, selection)))!!
        val outer = layout.outerBounds()
        assertFalse(outer.overlaps(actions))
        assertFalse(outer.overlaps(selection))
        assertTrue(outer.left >= available.left - .01f && outer.top >= available.top - .01f)
        assertTrue(outer.right <= available.right + .01f && outer.bottom <= available.bottom + .01f)
    }

    @Test fun preferredLensUsesActualTopAreaInsteadOfAFixedOffset() {
        val density = 1.0
        val layout = magnifierDrawingLayout(Viewport(.12, Vec2(0.0, 0.0)), SketchMagnifier(Vec2(0.0, 0.0), 2.6), density,
            MagnifierPlacementArea(Rect(0f, 140f, 400f, 700f)))!!
        val outer = layout.outerBounds()
        assertEquals(16.0, outer.left.toDouble(), .01)
        assertEquals(152.0, outer.top.toDouble(), .01)
    }

    @Test fun tinyWindowHidesLensWhenItCannotContainTheOuterCircleAndShadow() {
        val density = 1.0
        assertNull(magnifierDrawingLayout(Viewport(.12, Vec2(0.0, 0.0)), SketchMagnifier(Vec2(0.0, 0.0), 2.6), density,
            MagnifierPlacementArea(Rect(0f, 100f, 300f, 220f))))
        assertNull(magnifierDrawingLayout(Viewport(.12, Vec2(0.0, 0.0)), SketchMagnifier(Vec2(0.0, 0.0), 2.6), 2.0,
            MagnifierPlacementArea(Rect(0f, 0f, 290f, 800f))))
        assertNull(magnifierDrawingLayout(Viewport(.12, Vec2(0.0, 0.0)), SketchMagnifier(Vec2(0.0, 0.0), 2.6), 1.0,
            MagnifierPlacementArea(Rect(0f, 0f, 0f, 0f))))
    }

    @Test fun lensMovesAwayWhenTheRealTargetScreenPointIsInThePreferredLensBounds() {
        for (density in listOf(1.0, 2.2, 3.0)) {
            val viewport = Viewport(.12, Vec2(0.0, 0.0))
            // Target maps to the center of the preferred top-left lens position.
            val targetScreen = Vec2(90.0 * density, 85.0 * density)
            val target = (targetScreen - viewport.offset) * (1.0 / viewport.scale)
            val area = MagnifierPlacementArea(Rect(0f, 0f, 420f * density.toFloat(), 520f * density.toFloat()))
            val layout = magnifierDrawingLayout(viewport, SketchMagnifier(target, 2.6), density, area)!!
            val outer = layout.outerBounds()
            assertFalse(outer.contains(androidx.compose.ui.geometry.Offset(targetScreen.x.toFloat(), targetScreen.y.toFloat())),
                "The lens and shadow must not cover the real target screen point")
            assertEquals(layout.center.x, layout.viewport.worldToScreen(target).x, 1e-9)
            assertEquals(layout.center.y, layout.viewport.worldToScreen(target).y, 1e-9)
        }
    }

    @Test fun lensHidesWhenEveryCandidateWouldCoverTheTargetOrBeBlocked() {
        val density = 1.0
        val viewport = Viewport(.12, Vec2(0.0, 0.0))
        // Available area exactly one lens wide/high; target at its center leaves no valid candidate.
        val targetScreen = Vec2(92.0, 88.0)
        val target = (targetScreen - viewport.offset) * (1.0 / viewport.scale)
        assertNull(magnifierDrawingLayout(viewport, SketchMagnifier(target, 2.6), density,
            MagnifierPlacementArea(Rect(16f, 15f, 168f, 167f))))
        // Blocked by an obstacle even when the target is elsewhere.
        val clearTarget = (Vec2(0.0, 0.0) - viewport.offset) * (1.0 / viewport.scale)
        assertNull(magnifierDrawingLayout(viewport, SketchMagnifier(clearTarget, 2.6), density,
            MagnifierPlacementArea(Rect(0f, 0f, 160f, 160f), listOf(Rect(0f, 0f, 160f, 160f)))))
    }

    @Test fun screenPanDoesNotMoveTheLensOrItsTarget() {
        val placement = MagnifierPlacementArea(Rect(0f, 120f, 800f, 1600f))
        val magnifier = SketchMagnifier(Vec2(1200.0, 900.0), 2.6)
        assertEquals(magnifierDrawingLayout(Viewport(.12, Vec2(0.0, 0.0)), magnifier, 2.0, placement),
            magnifierDrawingLayout(Viewport(.12, Vec2(-1234.0, 9999.0)), magnifier, 2.0, placement))
    }

    @Test fun invalidDisplayParametersAreRejected() {
        val viewport = Viewport(.12, Vec2(0.0, 0.0))
        val magnifier = SketchMagnifier(Vec2(0.0, 0.0), 2.6)
        val placement = MagnifierPlacementArea(Rect(0f, 0f, 800f, 800f))
        for (invalid in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException> { magnifierDrawingLayout(viewport, magnifier, invalid, placement) }
            assertFailsWith<IllegalArgumentException> { magnifierDrawingLayout(viewport, magnifier.copy(zoom = invalid), 1.0, placement) }
        }
    }
}
