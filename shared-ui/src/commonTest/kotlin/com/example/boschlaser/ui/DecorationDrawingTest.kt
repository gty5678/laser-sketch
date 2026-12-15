package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.*
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import kotlin.test.*

class DecorationDrawingTest {
    private fun render(item: Decoration): PixelMap {
        val bitmap = ImageBitmap(300,300)
        CanvasDrawScope().draw(Density(1f),LayoutDirection.Ltr,Canvas(bitmap),Size(300f,300f)) {
            drawSketchDecoration(item,Viewport(1.0,Vec2(150.0,150.0)),Color.Black,2f)
        }
        return bitmap.toPixelMap()
    }
    @Test fun allPickerSymbolsRenderVisibleLineworkWithinBounds() {
        for (kind in DecorationKind.entries) {
            val image = render(Decoration("fixture",kind,width = 200.0,depth = 200.0))
            var ink = 0
            for (x in 0 until 300) for (y in 0 until 300) {
                if (image[x,y].alpha > .1f) {
                    ink++
                    assertTrue(x in 48..252 && y in 48..252)
                }
            }
            assertTrue(ink > 100,kind.name)
        }
    }
    @Test fun upholsteryDetailIsLighterThanTheOuterSilhouette() {
        val image = render(Decoration("fixture",DecorationKind.SOFA,width = 200.0,depth = 120.0))
        assertTrue(image[50,150].alpha > .9f)
        assertTrue(image[100,193].alpha in .1f.. .7f)
    }
    @Test fun sofaMirrorMovesBackrestAndRotationMovesItsFootprint() {
        val item = Decoration("fixture",DecorationKind.SOFA,width = 200.0,depth = 120.0)
        val original = render(item)
        val mirror = render(item.copy(mirrorY = true))
        assertTrue(original[150,114].alpha > .5f)
        assertTrue(mirror[150,114].alpha < .1f)
        assertTrue(mirror[150,186].alpha > .5f)
        val rotated = render(item.copy(rotation = 90.0))
        assertTrue(original[50,150].alpha > .5f)
        assertTrue(rotated[50,150].alpha < .1f)
    }
}
