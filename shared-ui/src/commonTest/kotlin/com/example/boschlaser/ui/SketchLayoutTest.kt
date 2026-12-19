package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Rect
import com.example.boschlaser.shared.editor.ToolType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SketchLayoutTest {
    @Test fun emptySecondaryToolbarConditionsMatchBothHosts() {
        assertTrue(sketchEditToolbarVisible(ToolType.SELECT, hasSelectedRoom = false, hasDimensionControls = true))
        assertFalse(sketchEditToolbarVisible(ToolType.SELECT, hasSelectedRoom = true, hasDimensionControls = true))
        assertFalse(sketchEditToolbarVisible(ToolType.PAN, false))
        assertFalse(sketchEditToolbarVisible(ToolType.ROOM, false))
        assertFalse(sketchEditToolbarVisible(ToolType.NOTE, false))
        assertTrue(sketchEditToolbarVisible(ToolType.DIMENSION, false, hasDimensionControls = true))
        assertFalse(sketchEditToolbarVisible(ToolType.DIMENSION, false, hasDimensionControls = false))
        for (tool in listOf(ToolType.WALL, ToolType.RECT_COLUMN, ToolType.CIRCLE_COLUMN,
            ToolType.DOOR, ToolType.WINDOW, ToolType.BOARD, ToolType.STAIR, ToolType.LINE)) {
            assertTrue(sketchEditToolbarVisible(tool, false))
        }
    }

    @Test fun rootCoordinateUsableAreaAndOffsetsUseActualEdges() {
        val layout = sketchScreenLayout(1080, 2000, toolbarBottom = 360, bottomOverlayTop = 1600,
            actions = Rect.Zero, selectionActions = Rect.Zero)
        assertEquals(Rect(0f, 360f, 1080f, 1600f), sketchUsableRect(layout))
        val (actionX, actionY) = sketchActionsOffset(1080, toolbarBottom = 360, actionsWidth = 256,
            actionsEnd = 24, topGap = 16)
        assertEquals(800, actionX)
        assertEquals(376, actionY)
        val (selectionX, selectionY) = sketchSelectionActionsOffset(1080, 2000, toolbarBottom = 360,
            bottomOverlayTop = 1600, contentWidth = 96, contentHeight = 120, end = 36)
        assertEquals(948, selectionX)
        assertEquals(360 + (1240 - 120) / 2, selectionY)
    }

    @Test fun propertyHeightLimitHandlesStressWindowWithoutBecomingNegative() {
        // 300 x 500 dp stress case in pixels at density 2: insets + top overlay + multi-line guidance.
        val limit = sketchPropertyMaxHeightPx(rootHeight = 1000, bottomPadding = 128, gap = 24,
            gridHeight = 64, toolbarBottom = 460, topGap = 16)
        assertEquals(308, limit)
        assertEquals(0, sketchPropertyMaxHeightPx(1000, 128, 24, 64, 900, 16))
    }

    @Test fun placementAreaIncludesActionButtonsAndFallsBackToFullHeightWithoutBottomOverlay() {
        val bounds = ScaleBarBounds()
        bounds.updateRoot(400, 800)
        bounds.updateTopBottom(120)
        bounds.updateGrid(Rect(150f, 700f, 250f, 740f))
        bounds.updateActions(Rect(310f, 130f, 390f, 190f))
        val placement = magnifierPlacementFor(bounds)!!
        assertEquals(Rect(0f, 120f, 400f, 700f), placement.available)
        assertEquals(listOf(Rect(310f, 130f, 390f, 190f)), placement.obstacles)
        bounds.updateGrid(Rect(0f, 0f, 0f, 0f))
        // A zero-grid report still uses the real root size when no bottom overlay has been measured.
        assertEquals(Rect(0f, 120f, 400f, 800f), sketchUsableRect(bounds))
    }
}
