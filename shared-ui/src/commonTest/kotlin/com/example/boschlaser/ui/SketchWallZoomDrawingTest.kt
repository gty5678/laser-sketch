package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.*
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import kotlin.test.*

class SketchWallZoomDrawingTest {
    @Test fun enclosedSpaceKeepsCanvasVisibleWhenWallsAreCached() {
        val corners = listOf(Vec2(0.0, 0.0), Vec2(1600.0, 0.0), Vec2(1600.0, 1000.0), Vec2(0.0, 1000.0))
        val walls = corners.mapIndexed { index, start ->
            Wall("wall$index", start, corners[(index + 1) % corners.size], thickness = 100.0)
        }
        val document = SketchDocument(walls = walls.associateBy { it.id })
        val cache = SketchWallGeometryCache()
        for (scale in listOf(.1, .2)) {
            val bitmap = ImageBitmap(360, 240)
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(360f, 240f)) {
                drawSketchWallNetwork(document, Viewport(scale, Vec2(20.0, 20.0)),
                    WallDrawingStyle(Color.White, Color.Black, 1f), cache)
            }
            val pixels = bitmap.toPixelMap()
            assertEquals(Color.White, pixels[100, 20])
            assertEquals(0f, pixels[100, 70].alpha, "Wall fill must leave the room interior transparent")
        }
    }

    @Test fun openingsLeaveAdjacentWallsCrossingsAndJointsIntact() {
        val host = Wall("host", Vec2(100.0, 500.0), Vec2(1800.0, 500.0), thickness = 200.0)
        val adjacent = Wall("adjacent", Vec2(100.0, 710.0), Vec2(1800.0, 710.0), thickness = 200.0)
        val crossing = Wall("crossing", Vec2(800.0, 100.0), Vec2(800.0, 1100.0), thickness = 200.0)
        val corner = Wall("corner", host.end, Vec2(1800.0, 1100.0), thickness = 200.0)
        val walls = listOf(host, adjacent, crossing, corner).associateBy { it.id }
        val closed = SketchDocument(walls = walls)
        val cache = SketchWallGeometryCache()
        val viewport = Viewport(.1, Vec2(17.0, 23.0))
        fun render(document: SketchDocument, cache: SketchWallGeometryCache?): PixelMap {
            val bitmap = ImageBitmap(220, 150)
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(220f, 150f)) {
                drawSketchWallNetwork(document, viewport, WallDrawingStyle(Color.White, Color.Black, 1f), cache)
            }
            return bitmap.toPixelMap()
        }
        for (geometryCache in listOf(null, cache)) {
            val before = render(closed, geometryCache)
            for (type in OpeningType.entries) {
                val opening = Opening("opening", host.id, 700.0, 600.0, type)
                val after = render(closed.copy(openings = mapOf(opening.id to opening)), geometryCache)
                // The narrow gap and adjacent wall face keep their original pixels.
                for (y in 84..95) for (x in 69..79) assertEquals(before[x, y], after[x, y])
                assertEquals(before[97, 73], after[97, 73], "Crossing wall must remain solid")
                assertEquals(0f, after[72, 73].alpha, "Host wall must still be cut")
                assertEquals(before[37, 73], after[37, 73], "Outside the opening the host stays solid")

                val atEnd = opening.copy(offset = 1400.0)
                val endCut = render(closed.copy(openings = mapOf(atEnd.id to atEnd)), geometryCache)
                assertEquals(before[192, 74], endCut[192, 74], "Opening at host end must preserve the corner")
                assertEquals(0f, endCut[157, 73].alpha, "Host wall must be cut next to the corner")
            }
        }
    }

    @Test fun cachedZoomMatchesFreshScreenGeometry() {
        val first = Wall("a", Vec2(100.0, 500.0), Vec2(1800.0, 500.0), thickness = 240.0, fill = WallFill.HATCH)
        val second = Wall("b", first.end, Vec2(1800.0, 1800.0), thickness = 240.0, fill = WallFill.BLACK)
        val document = SketchDocument(walls = mapOf(first.id to first, second.id to second),
            openings = mapOf("door" to Opening("door", first.id, 600.0, 600.0, OpeningType.DOOR)))
        val cache = SketchWallGeometryCache()
        fun render(scale: Double, cached: Boolean): PixelMap {
            val bitmap = ImageBitmap(320, 320)
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(320f, 320f)) {
                drawSketchWallNetwork(document, Viewport(scale, Vec2(17.0, 23.0)),
                    WallDrawingStyle(Color.White, Color.Black, 1f), if (cached) cache else null)
            }
            return bitmap.toPixelMap()
        }
        for (scale in listOf(.12, .15, .08, .025, .2)) {
            val actual = render(scale, true)
            val expected = render(scale, false)
            var difference = 0.0
            for (y in 0 until 320) for (x in 0 until 320) {
                difference += kotlin.math.abs(actual[x, y].alpha - expected[x, y].alpha)
                difference += kotlin.math.abs(actual[x, y].red - expected[x, y].red)
            }
            // Float path transforms may change edge antialiasing slightly.
            assertTrue(difference / (320 * 320) < .001, "Zoom $scale changed rendering: $difference")
        }
    }
}
