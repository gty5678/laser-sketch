package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Rect
import com.example.boschlaser.shared.editor.ToolType
import kotlin.test.*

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

    @Test fun stressFixtureRecomputesTopRightAndPropertyRectsWithoutOverlap() {
        // 300 x 500 dp fixture, values in dp: top actions 120x56, right actions 56x120,
        // property requested 276 high, top overlay ends at 128, bottom margin 44.
        val rootWidth = 300
        val rootHeight = 500
        val bottomPadding = 44
        val propertyGap = 12
        val gridHeight = 32
        val toolbarBottom = 128
        val topGap = 8
        val actionsWidth = 120
        val actionsHeight = 56
        val actionsEnd = 10
        val selectionWidth = 56
        val selectionHeight = 120
        val selectionEnd = 14
        val maxProperty = sketchPropertyMaxHeightPx(rootHeight, bottomPadding, propertyGap, gridHeight,
            toolbarBottom, topGap, actionsHeight, selectionHeight)
        val propertyHeight = minOf(276, maxProperty)
        val contentHeight = rootHeight - bottomPadding
        val propertyTop = contentHeight - propertyHeight
        val gridTop = propertyTop - propertyGap - gridHeight
        val (ax, ay) = sketchActionsOffset(rootWidth, toolbarBottom, actionsWidth, actionsEnd, topGap)
        val actions = Rect(ax.toFloat(), ay.toFloat(), (ax + actionsWidth).toFloat(), (ay + actionsHeight).toFloat())
        val (sx, sy) = sketchSelectionActionsOffset(rootWidth, rootHeight, toolbarBottom, gridTop,
            selectionWidth, selectionHeight, selectionEnd, actions, topGap)
        val selection = Rect(sx.toFloat(), sy.toFloat(), (sx + selectionWidth).toFloat(), (sy + selectionHeight).toFloat())
        val properties = Rect(12f, propertyTop.toFloat(), (rootWidth - 12).toFloat(), contentHeight.toFloat())

        assertEquals(Rect(170f, 136f, 290f, 192f), actions)
        assertTrue(maxProperty in 0..276)
        assertTrue(sketchActionRectsDisjoint(actions, selection, properties),
            "actions=$actions selection=$selection properties=$properties")
        assertTrue(actions.bottom + topGap <= selection.top)
        assertTrue(selection.bottom <= gridTop)
        assertTrue(properties.top > gridTop)
        // The fixture's old fixed-position rectangles (right y=128, property top=180) overlapped.
        assertTrue(Rect(230f, 128f, 286f, 248f).overlaps(actions))
        assertTrue(Rect(12f, 180f, 288f, 456f).overlaps(Rect(230f, 204f, 286f, 324f)))
    }

    @Test fun placementAreaIncludesActionsAndMeasuredNoSpaceIsNotUnmeasured() {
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
}
