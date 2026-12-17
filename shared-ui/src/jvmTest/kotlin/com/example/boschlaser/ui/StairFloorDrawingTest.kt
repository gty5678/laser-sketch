package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.PlacementSettings
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.BoardFill
import com.example.boschlaser.shared.model.Floor
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Stair
import com.example.boschlaser.shared.model.StairDirection
import com.example.boschlaser.shared.model.StairShape
import com.example.boschlaser.shared.model.Wall
import kotlin.test.Test
import kotlin.test.assertTrue

/** Stairs paint their own white footprint above floors so the floor pattern never shows through. */
class StairFloorDrawingTest {
    private val density = Density(1f)
    private val measurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr)
    private val style = SketchSceneStyle(
        grid = GridDrawingStyle(Color.LightGray, 1f, Color.Gray, 1f),
        wall = WallDrawingStyle(Color.White, Color.Black, 1f),
        selectedWall = WallDrawingStyle(Color.White, Color.Blue, 1f),
        opening = OpeningDrawingStyle(Color.Black, 1f, Color.Black, 1f),
        selectedOpening = OpeningDrawingStyle(Color.Blue, 1f, Color.Blue, 1f),
        column = ColumnDrawingStyle(Color.Gray, Color.Blue, 1f, Color.Blue, Color.White, 8f),
        controls = WallControlDrawingStyle(Color.Gray, 1f, null, ControlDrawingStyle(Color.Gray, Color.White)),
        selectedControls = WallControlDrawingStyle(Color.Blue, 1f, null, ControlDrawingStyle(Color.Blue, Color.White)),
        label = TextStyle(color = Color.Black, fontSize = 12.sp),
        previewCross = Color.Blue,
        previewCrossWidthPx = 1f,
        measurementLabelOffsetPx = 20.0,
    )
    private val walls = listOf(
        Wall("top", Vec2(-1000.0, -1000.0), Vec2(5000.0, -1000.0), thickness = 100.0),
        Wall("right", Vec2(5000.0, -1000.0), Vec2(5000.0, 2500.0), thickness = 100.0),
        Wall("bottom", Vec2(5000.0, 2500.0), Vec2(-1000.0, 2500.0), thickness = 100.0),
        Wall("left", Vec2(-1000.0, 2500.0), Vec2(-1000.0, -1000.0), thickness = 100.0),
    ).associateBy { it.id }
    private val floor = Floor("floor", Vec2(1000.0, 1000.0), BoardFill.GRID)
    private val base = SketchDocument(walls = walls, floors = mapOf(floor.id to floor))

    private fun render(document: SketchDocument): PixelMap {
        val bitmap = ImageBitmap(400, 300)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), Size(400f, 300f)) {
            drawRect(Color.White)
            drawSketchScene(document, EditorState(), PlacementSettings(), Viewport(.1, Vec2(50.0, 100.0)),
                Vec2(400.0, 300.0), style, SketchSceneOptions(100.0, showGrid = false,
                    rotationHandleOffsetPx = 0.0, showAutomaticDimensions = false, showRoomLabels = false),
                measurer) { "" }
        }
        return bitmap.toPixelMap()
    }

    private fun assertFloorPattern(pixels: PixelMap, x: Int, y: Int) {
        assertTrue(pixels[x, y].red < .95f, "Expected floor pattern at $x,$y but was white")
    }

    private fun assertCoveredByWhite(pixels: PixelMap, x: Int, y: Int) {
        val pixel = pixels[x, y]
        assertTrue(pixel.red > .99f && pixel.green > .99f && pixel.blue > .99f,
            "Expected white stair background at $x,$y but was $pixel")
    }

    private fun assertHasInk(pixels: PixelMap, x: Int, y: Int) {
        var ink = false
        for (dx in -2..2) for (dy in -2..2) {
            val pixel = pixels[x + dx, y + dy]
            if (pixel.red < .5f && pixel.green < .5f && pixel.blue < .5f) ink = true
        }
        assertTrue(ink, "Expected stair linework near $x,$y")
    }

    @Test fun floorWarningStaysReadableAtCanvasEdgesAndSkipsOffscreenAnchors() {
        fun inkAt(point: Vec2): Int {
            val bitmap = ImageBitmap(160, 100)
            CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), Size(160f, 100f)) {
                drawRect(Color.White)
                drawFloorWarning(point, style.copy(openRoomLabel = "Room not enclosed"), measurer)
            }
            val pixels = bitmap.toPixelMap()
            return (0 until 160).sumOf { x -> (0 until 100).count { y -> pixels[x, y].red < .5f } }
        }
        val center = inkAt(Vec2(80.0, 80.0))
        assertTrue(center > 0)
        assertTrue(inkAt(Vec2(1.0, 1.0)) == center)
        assertTrue(inkAt(Vec2(159.0, 99.0)) == center)
        assertTrue(inkAt(Vec2(-1.0, 50.0)) == 0)
    }

    @Test fun straightStairCoversFloorPatternForUpAndDown() {
        val floorOnly = render(base)
        assertFloorPattern(floorOnly, 70, 140)
        for (direction in StairDirection.entries) {
            val stair = Stair("stair", origin = Vec2(0.0, 50.0), direction = direction)
            val pixels = render(base.copy(stairs = mapOf(stair.id to stair)))
            assertCoveredByWhite(pixels, 70, 140)
            assertHasInk(pixels, 80, 140)
            // The floor outside the stair footprint stays untouched.
            assertFloorPattern(pixels, 30, 140)
        }
    }

    @Test fun returnStairCoversFlightsAndLandingButKeepsWellFloorVisible() {
        val stair = Stair("stair", origin = Vec2(0.0, 50.0), shape = StairShape.RETURN, direction = StairDirection.DOWN)
        val floorOnly = render(base)
        assertFloorPattern(floorOnly, 70, 140)
        assertFloorPattern(floorOnly, 150, 180)
        assertFloorPattern(floorOnly, 150, 160)
        assertFloorPattern(floorOnly, 370, 160)
        val pixels = render(base.copy(stairs = mapOf(stair.id to stair)))
        assertCoveredByWhite(pixels, 70, 140)
        assertCoveredByWhite(pixels, 150, 180)
        assertCoveredByWhite(pixels, 370, 160)
        assertFloorPattern(pixels, 150, 160)
        assertHasInk(pixels, 80, 140)
    }
}
