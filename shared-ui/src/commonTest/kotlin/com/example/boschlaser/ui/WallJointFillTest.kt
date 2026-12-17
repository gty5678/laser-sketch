package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import kotlin.math.*
import kotlin.test.*

class WallJointFillTest {
    private val origin = Vec2(0.0, 0.0)
    private val east = Wall("east", origin, Vec2(1000.0, 0.0), 200.0, fill = WallFill.BLACK)
    private val west = east.copy(id = "west", end = Vec2(-1000.0, 0.0))
    private val branch = Wall("branch", origin, Vec2(0.0, 1000.0), 200.0, fill = WallFill.BLANK)

    private fun render(walls: List<Wall>, cached: Boolean): PixelMap {
        val bitmap = ImageBitmap(240, 240)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(240f, 240f)) {
            drawSketchWallNetwork(SketchDocument(walls = walls.associateBy { it.id }),
                Viewport(.5, Vec2(120.0, 120.0)), WallDrawingStyle(Color.Gray, Color.Black, 1f),
                if (cached) SketchWallGeometryCache() else null)
        }
        return bitmap.toPixelMap()
    }

    @Test fun twoWallSeamStaysOpaqueAcrossTheOuterMiterAndInnerOverlap() {
        for (cached in listOf(false, true)) {
            val pixels = render(listOf(east, branch), cached)
            for (i in 73..166) {
                assertEquals(Color.Black, pixels[i + 2, i])
                assertEquals(Color.White, pixels[i, i + 2])
                assertEquals(1f, pixels[i, i].alpha, "Background leaked at $i,$i")
            }
        }
    }

    @Test fun nearbyWallCannotClaimAnOffsetCornerByProximity() {
        val horizontal = east.copy(alignment = WallAlignment.LEFT)
        val vertical = branch.copy(alignment = WallAlignment.LEFT)
        val nearby = Wall("nearby", Vec2(-65.0, 30.0), Vec2(-65.0, 330.0), 20.0)
        for (cached in listOf(false, true)) {
            val pixels = render(listOf(nearby, vertical, horizontal), cached)
            // The physical centers put the bisector at y = x + 100 mm.
            assertEquals(Color.Black, pixels[110, 135])
            assertEquals(Color.White, pixels[110, 170])
            assertEquals(1f, pixels[110, 160].alpha)
        }
    }

    @Test fun splitThroughWallHasTheSameFillAsAnUnsplitTee() {
        for (cached in listOf(false, true)) for (dx in listOf(0.0, 600.0, -600.0)) {
            val stem = branch.copy(end = Vec2(dx, 1000.0))
            val expected = render(listOf(east.copy(start = west.end), stem), cached)
            val walls = listOf(west, east, stem)
            for (order in listOf(walls, walls.reversed().map { it.copy(start = it.end, end = it.start) })) {
                val pixels = render(order, cached)
                for (y in 73..167) for (x in 30..210) {
                    assertEquals(expected[x, y], pixels[x, y], "Split tee at $x,$y, dx=$dx")
                }
            }
        }
    }

    @Test fun obliqueBranchStopsAtTheTwoDifferentHostFaces() {
        val stem = branch.copy(end = Vec2(400.0, 1000.0), fill = WallFill.HATCH)
        val walls = listOf(west.copy(thickness = 120.0, fill = WallFill.BLANK), east, stem)
        for (cached in listOf(false, true)) {
            val pixels = render(walls, cached)
            for (y in 93..147) for (x in 90..117) assertEquals(Color.White, pixels[x, y], "West $x,$y")
            for (y in 73..167) for (x in 122..162) assertEquals(Color.Black, pixels[x, y], "East $x,$y")
            assertEquals(Color.White, pixels[135, 180])
            assertTrue(pixels[139, 180].red < .5f, "Hatching must resume beyond the east face")
        }
    }

    @Test fun offsetThroughWallKeepsItsColorAtAnObliqueBranch() {
        val walls = listOf(east.copy(alignment = WallAlignment.LEFT),
            west.copy(alignment = WallAlignment.RIGHT, thickness = 100.0),
            branch.copy(end = Vec2(1000.0, 1000.0), thickness = 80.0))
        for (cached in listOf(false, true)) {
            val pixels = render(walls, cached)
            for (y in 123..167) for (x in 95..155) assertEquals(Color.Black, pixels[x, y])
            for (y in 168..217) for (x in 123..217) assertEquals(Color.Black, pixels[x, y])
            assertEquals(0f, pixels[125, 115].alpha)
            assertEquals(Color.White, pixels[225, 225])
        }
    }

    @Test fun angledMitersAndYJunctionsUseTheNearestRayAcrossTheJoint() {
        fun ray(id: String, angle: Int, fill: WallFill): Wall {
            val radians = angle * PI / 180
            return Wall(id, origin, Vec2(cos(radians), sin(radians)) * 1000.0, 200.0, fill = fill)
        }
        for (angles in listOf(listOf(0, 45), listOf(20, 125), listOf(90, 225),
            listOf(0, 120, 240), listOf(0, 90, 225), listOf(30, 105, 160))) {
            for (black in angles) {
                val walls = angles.map { ray("wall$it", it, if (it == black) WallFill.BLACK else WallFill.BLANK) }
                val blackDirection = walls.single { it.fill == WallFill.BLACK }.end * .001
                val whiteDirections = walls.filter { it.fill == WallFill.BLANK }.map { it.end * .001 }
                for (cached in listOf(true, false)) {
                    val pixels = render(walls, cached)
                    for (y in 75..164) for (x in 75..164) {
                        val point = Vec2(x - 119.5, y - 119.5)
                        if (point.dot(point) > 45 * 45) continue
                        val margin = point.dot(blackDirection) - whiteDirections.maxOf { point.dot(it) }
                        if (abs(margin) < 3.0) continue // Exclude antialiasing along the bisectors.
                        val expected = if (margin > 0) Color.Black else Color.White
                        assertEquals(expected, pixels[x, y], "Angles $angles, black $black, pixel $x,$y, cache $cached")
                    }
                }
            }
        }
    }
}
