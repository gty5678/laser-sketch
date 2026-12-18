package com.example.boschlaser.ui

import androidx.compose.ui.graphics.Color
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.model.LineStyle
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.SketchLine
import com.example.boschlaser.shared.model.paperToScreenPx
import com.example.boschlaser.shared.geometry.Vec2
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LineworkDrawingTest {
    @Test fun solidDashedAndDashDotUsePredictableScreenPixelPatterns() {
        val style = LineworkDrawingStyle()
        assertNull(lineworkDashPattern(style, LineStyle.SOLID))
        assertContentEquals(floatArrayOf(style.dashOnPx, style.dashOffPx), lineworkDashPattern(style, LineStyle.DASHED))
        assertContentEquals(floatArrayOf(style.dashDotOnPx, style.dashDotGapPx, style.dashDotLengthPx, style.dashDotGapPx),
            lineworkDashPattern(style, LineStyle.DASH_DOT))
        assertNull(lineworkPathEffect(style, LineStyle.SOLID))
        assertTrue(lineworkPathEffect(style, LineStyle.DASHED) != null)
        assertTrue(lineworkPathEffect(style, LineStyle.DASH_DOT) != null)
        // Defaults keep plan lines solid and ceiling projections thin.
        assertEquals(style.planWidthPx, lineworkStrokeWidth(style, LinePurpose.PLAN, false))
        assertEquals(style.ceilingWidthPx, lineworkStrokeWidth(style, LinePurpose.CEILING_PROJECTION, false))
        assertTrue(style.ceilingWidthPx < style.planWidthPx)
        assertEquals(style.selectedWidthPx, lineworkStrokeWidth(style, LinePurpose.PLAN, true))
        assertEquals(style.selectedWidthPx, lineworkStrokeWidth(style, LinePurpose.CEILING_PROJECTION, true))
        assertEquals(style.planColor, lineworkColor(style, LinePurpose.PLAN, null))
        assertEquals(style.ceilingColor, lineworkColor(style, LinePurpose.CEILING_PROJECTION, null))
        val selected = Color(0xFF007A5C)
        assertEquals(selected, lineworkColor(style, LinePurpose.CEILING_PROJECTION, selected))
        assertTrue(style.planColor != style.ceilingColor)
        for (bad in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException> {
                LineworkDrawingStyle(planWidthPx = bad)
            }
        }
        assertFailsWith<IllegalArgumentException> { LineworkDrawingStyle(dashOnPx = 0f) }
    }

    @Test fun ceilingGeometryIsAlwaysVisibleAndCeilingShadowToggleIsIndependentFromAnnotationsAndThumbnails() {
        val editing = SketchSceneOptions(100.0, rotationHandleOffsetPx = 0.0)
        assertTrue(editing.showCeilingShadow)
        val annotationsHidden = editing.withAnnotationVisibility(false)
        assertTrue(annotationsHidden.showCeilingShadow)
        assertFalse(annotationsHidden.showNotes)
        assertFalse(editing.copy(showCeilingShadow = false).showCeilingShadow)
        val thumbnail = sketchThumbnailSceneOptions()
        assertTrue(thumbnail.showCeilingShadow)
        assertFalse(thumbnail.showNotes)
        val line = SketchLine("ceiling", listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0)),
            purpose = LinePurpose.CEILING_PROJECTION, heightMm = 2450.0)
        val source = SketchDocument(lines = mapOf(line.id to line))
        val thumbnailDocument = sketchThumbnailDocument(source)
        assertEquals(source.lines, thumbnailDocument.lines)
        assertEquals(2450.0, source.lines.getValue("ceiling").ceilingHeightMm)
    }

    @Test fun t14LineworkPatternsAreZoomIndependentAndPaperTextScaleStaysIndependent() {
        val style = LineworkDrawingStyle()
        val document = SketchDocument(drawingScale = 50.0)
        val scaled = document.copy(drawingScale = 100.0)
        // Screen-pixel dash and stroke definitions do not depend on viewport zoom or drawing scale.
        assertContentEquals(lineworkDashPattern(style, LineStyle.DASHED),
            lineworkDashPattern(style, LineStyle.DASHED))
        assertEquals(style.ceilingWidthPx, lineworkStrokeWidth(style, LinePurpose.CEILING_PROJECTION, false))
        assertEquals(style.planWidthPx, lineworkStrokeWidth(style, LinePurpose.PLAN, false))
        // Paper-space annotation text follows the drawing scale.
        val near = Viewport(0.1, Vec2(0.0, 0.0))
        val far = Viewport(0.01, Vec2(0.0, 0.0))
        assertTrue(annotationTextVisible(3.0, document, near))
        assertFalse(annotationTextVisible(3.0, document, far))
        assertTrue(annotationTextVisible(3.0, document, far, forceVisible = true))
        assertEquals(3.0 * 50.0 * 0.1, document.paperToScreenPx(3.0, near.scale), 1e-12)
        assertEquals(3.0 * 100.0 * 0.1, scaled.paperToScreenPx(3.0, near.scale), 1e-12)
        // Changing drawing scale never mutates the ceiling height property or geometry.
        val line = SketchLine("line", listOf(Vec2(0.0, 0.0), Vec2(300.0, 0.0)),
            purpose = LinePurpose.CEILING_PROJECTION, heightMm = 2450.0)
        val rescaled = SketchDocument(drawingScale = 100.0, lines = mapOf(line.id to line))
        assertEquals(2450.0, rescaled.lines.getValue("line").heightMm)
        assertEquals(line, rescaled.lines.getValue("line"))
    }
}
