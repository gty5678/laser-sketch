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
}
