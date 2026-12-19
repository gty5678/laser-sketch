package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Rect
import kotlin.test.*

class SketchLayoutTest {
    @Test fun usableAreaUsesMeasuredTopAndBottomOverlayEdges() {
        val layout = sketchScreenLayout(1080, 2000, toolbarBottom = 360, bottomOverlayTop = 1600)
        assertEquals(Rect(0f, 360f, 1080f, 1600f), sketchUsableRect(layout))
        assertEquals(Rect(0f, 0f, 0f, 0f), sketchUsableRect(sketchScreenLayout(0, 0, 0, 0)))
    }

    @Test fun magnifierPlacementUsesMeasuredOverlayEdgesWithoutLegacyFloatingActions() {
        val bounds = ScaleBarBounds()
        bounds.updateRoot(400, 800)
        bounds.updateTopBottom(120)
        bounds.updateGrid(Rect(150f, 700f, 250f, 740f))
        val placement = magnifierPlacementFor(bounds)!!
        assertEquals(Rect(0f, 120f, 400f, 700f), placement.available)
        assertTrue(placement.obstacles.isEmpty())
        bounds.updateGrid(Rect(0f, 0f, 0f, 0f))
        // A zero-grid report still uses the real root size when no bottom overlay has been measured.
        assertEquals(Rect(0f, 120f, 400f, 800f), sketchUsableRect(bounds))

        // Measured layout with no usable height must remain a placement area (so lens drawing hides).
        bounds.updateTopBottom(900)
        val empty = magnifierPlacementFor(bounds)
        assertNotNull(empty)
        assertEquals(0f, empty.available.height)
        assertNull(magnifierDrawingLayout(com.example.boschlaser.shared.editor.Viewport(.1,
            com.example.boschlaser.shared.geometry.Vec2(0.0, 0.0)),
            SketchMagnifier(com.example.boschlaser.shared.geometry.Vec2(0.0, 0.0), 2.6), 1.0, empty))
        assertNull(magnifierPlacementFor(null))
        assertNull(magnifierPlacementFor(ScaleBarBounds()))
    }

    @Test fun bottomOverlayMeasurementFeedsUsableAreaAndScaleBar() {
        val bounds = ScaleBarBounds()
        bounds.updateRoot(360, 760)
        bounds.updateOrigin(0, 0)
        bounds.updateTopBottom(160)
        bounds.updateBottomOverlay(Rect(0f, 624f, 360f, 760f))
        val layout = bounds.snapshot()
        assertEquals(160, layout.toolbarBottom)
        assertEquals(624, layout.bottomOverlayTop)
        assertEquals(Rect(0f, 160f, 360f, 624f), sketchUsableRect(bounds))
    }
}
