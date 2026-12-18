package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.*
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.*
import kotlin.test.*

class PlanShadowDrawingTest {
    private val wall = Wall("w", Vec2(100.0, 200.0), Vec2(400.0, 200.0), thickness = 20.0, height = 100.0)
    private fun render(document: SketchDocument, enabled: Boolean = true): PixelMap {
        val bitmap = ImageBitmap(500, 300)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(500f, 300f)) {
            drawPlanShadow(document, Viewport(1.0, Vec2(0.0, 0.0)), PlanLighting(enabled, 90.0, 45.0), PlanShadowCache())
        }
        return bitmap.toPixelMap()
    }
    @Test fun changingCutHeightInvalidatesShadowCache() {
        val document = SketchDocument(walls = mapOf("w" to wall))
        val bitmap = ImageBitmap(500, 300)
        val cache = PlanShadowCache()
        fun draw(cut: Double) {
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(500f, 300f)) {
                drawRect(Color.Transparent, blendMode = BlendMode.Clear)
                drawPlanShadow(document, Viewport(1.0, Vec2(0.0, 0.0)), PlanLighting(true, 90.0, 45.0, cut), cache)
            }
        }
        draw(100.0)
        assertEquals(.1f, bitmap.toPixelMap()[200, 150].alpha, .01f)
        draw(20.0)
        assertEquals(0f, bitmap.toPixelMap()[200, 150].alpha, .001f)
    }
    @Test fun overlapIsPaintedOnceAndDisabledLeavesCanvasEmpty() {
        val document = SketchDocument(walls = mapOf("w" to wall, "second" to wall.copy(id = "second")))
        assertEquals(.1f, render(document)[200, 150].alpha, .01f)
        assertEquals(0f, render(document, false)[200, 150].alpha, .001f)
    }
    @Test fun doorTransmitsLightButWindowSillStillCastsShadow() {
        val door = Opening("o", "w", 150.0, 100.0, OpeningType.DOOR)
        val document = SketchDocument(walls = mapOf("w" to wall), openings = mapOf("o" to door))
        assertEquals(0f, render(document)[250, 150].alpha, .001f)
        val window = door.copy(type = OpeningType.WINDOW, height = 800.0, sillHeight = 80.0)
        assertEquals(.1f, render(document.copy(openings = mapOf("o" to window)))[250, 150].alpha, .01f)
    }

    private val contour = SketchLine("c", listOf(Vec2(100.0, 100.0), Vec2(200.0, 100.0), Vec2(200.0, 200.0), Vec2(100.0, 200.0)),
        closed = true, purpose = LinePurpose.CEILING_PROJECTION, heightMm = 100.0)

    private fun renderCeiling(document: SketchDocument, lighting: PlanLighting = PlanLighting(true, 90.0, 45.0),
        cache: PlanShadowCache? = PlanShadowCache(), showCeilingShadow: Boolean = true): PixelMap {
        val bitmap = ImageBitmap(500, 300)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(500f, 300f)) {
            drawPlanShadow(document, Viewport(1.0, Vec2(0.0, 0.0)), lighting, cache, showCeilingShadow)
        }
        return bitmap.toPixelMap()
    }

    @Test fun closedCeilingContourCastsPaleShadowAtConfiguredHeight() {
        val document = SketchDocument(lines = mapOf(contour.id to contour))
        val pixels = renderCeiling(document)
        // Azimuth 90° casts the 100 mm high contour 100 mm upwards; the contour interior stays clear.
        assertEquals(.1f, pixels[150, 50].alpha, .01f)
        assertEquals(0f, pixels[150, 150].alpha, .001f)
        assertEquals(0f, renderCeiling(document, showCeilingShadow = false)[150, 50].alpha, .001f)
        val open = contour.copy(closed = false, shape = LineShape.POLYGON)
        assertEquals(0f, renderCeiling(document.copy(lines = mapOf("c" to open)))[150, 50].alpha, .001f)
        // Ceiling shadows use their own switch and do not depend on the wall pale-shadow switch.
        assertEquals(.1f, renderCeiling(document, lighting = PlanLighting(false, 90.0, 45.0))[150, 50].alpha, .01f)
    }

    @Test fun ceilingShadowSwitchLeavesWallShadowUntouched() {
        val bottom = wall.copy(start = Vec2(100.0, 200.0), end = Vec2(200.0, 200.0), thickness = 20.0, height = 100.0)
        val document = SketchDocument(walls = mapOf("w" to bottom), lines = mapOf(contour.id to contour))
        val pixels = renderCeiling(document, showCeilingShadow = false)
        assertEquals(.1f, pixels[150, 150].alpha, .01f)
        assertEquals(0f, pixels[150, 50].alpha, .001f)
    }

    @Test fun ceilingContourWithoutHeightCastsDefaultThreeMeterShadow() {
        val document = SketchDocument(lines = mapOf(contour.id to contour.copy(heightMm = null)))
        // Vertical light projects the default 3000 mm ceiling directly beneath the contour.
        val pixels = renderCeiling(document, lighting = PlanLighting(false, 90.0, 90.0))
        assertEquals(.1f, pixels[150, 150].alpha, .01f)
        // The property override changes the projected offset without altering the contour.
        val raised = document.copy(lines = mapOf(contour.id to contour.copy(heightMm = 100.0)))
        assertEquals(.1f, renderCeiling(raised)[150, 50].alpha, .01f)
        assertEquals(0f, renderCeiling(raised)[150, 150].alpha, .001f)
    }

    @Test fun ceilingShadowUnionsWithWallShadowWithoutDarkening() {
        val bottom = wall.copy(start = Vec2(100.0, 200.0), end = Vec2(200.0, 200.0), thickness = 20.0, height = 100.0)
        val document = SketchDocument(walls = mapOf("w" to bottom), lines = mapOf(contour.id to contour))
        val pixels = renderCeiling(document)
        assertEquals(.1f, pixels[150, 50].alpha, .01f)
        assertEquals(.1f, pixels[150, 95].alpha, .01f)
        assertEquals(.1f, pixels[150, 150].alpha, .01f)
    }

    @Test fun changingCeilingShadowToggleInvalidatesShadowCache() {
        val document = SketchDocument(lines = mapOf(contour.id to contour))
        val cache = PlanShadowCache()
        val bitmap = ImageBitmap(500, 300)
        val lighting = PlanLighting(true, 90.0, 45.0)
        fun draw(showCeilingShadow: Boolean) {
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(500f, 300f)) {
                drawRect(Color.Transparent, blendMode = BlendMode.Clear)
                drawPlanShadow(document, Viewport(1.0, Vec2(0.0, 0.0)), lighting, cache, showCeilingShadow)
            }
        }
        draw(true)
        assertEquals(.1f, bitmap.toPixelMap()[150, 50].alpha, .01f)
        draw(false)
        assertEquals(0f, bitmap.toPixelMap()[150, 50].alpha, .001f)
    }
}
