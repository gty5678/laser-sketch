package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.PlacementSettings
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Note
import com.example.boschlaser.shared.model.RoomLabel
import com.example.boschlaser.shared.model.RoomUnit
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.model.WallDimension
import com.example.boschlaser.shared.model.WallFaceReference
import com.example.boschlaser.shared.model.WallFaceSide
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Renders representative annotation scenes for layout regression and optional manual visual inspection. */
class AnnotationVisualRegressionTest {
    private val density = Density(1f)
    private val measurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr)
    private val style = SketchSceneStyle(
        grid = GridDrawingStyle(Color(0xFFE0E0E0), 1f, Color(0xFFBDBDBD), 1f),
        wall = WallDrawingStyle(Color(0xFF555555), Color(0xFF191919), 2f),
        selectedWall = WallDrawingStyle(Color(0xFF555555), Color(0xFF007A5C), 4f),
        opening = OpeningDrawingStyle(Color(0xFF191919), 2f, Color(0xFF191919), 2f),
        selectedOpening = OpeningDrawingStyle(Color(0xFF007A5C), 3f, Color(0xFF191919), 2f),
        column = ColumnDrawingStyle(Color(0xFFE0E0E0), Color(0xFF191919), 2f, Color(0xFF007A5C), Color.White, 8f),
        controls = WallControlDrawingStyle(Color(0xFF191919), 2f, null, ControlDrawingStyle(Color(0xFF191919), Color.White)),
        selectedControls = WallControlDrawingStyle(Color(0xFF007A5C), 2f, null, ControlDrawingStyle(Color(0xFF007A5C), Color.White)),
        label = TextStyle(color = Color(0xFF191919), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
        previewCross = Color(0xFF007A5C),
        previewCrossWidthPx = 2f,
        measurementLabelOffsetPx = 16.0,
        invalidDimensionLabel = "Invalid",
        openRoomLabel = "Open",
        duplicateRoomLabel = "Duplicate",
        note = NoteDrawingStyle(text = TextStyle(color = Color(0xFF191919)), background = Color.White,
            border = Color(0xFF6E7476), leader = Color(0xFF333333), selected = Color(0xFF007A5C)),
    )

    private fun render(document: SketchDocument, viewport: Viewport, name: String): androidx.compose.ui.graphics.PixelMap {
        val width = 600
        val height = 450
        val bitmap = ImageBitmap(width, height)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), Size(width.toFloat(), height.toFloat())) {
            drawRect(Color.White)
            drawSketchScene(document, EditorState(), PlacementSettings(), viewport, Vec2(width.toDouble(), height.toDouble()),
                style, SketchSceneOptions(500.0, showGrid = false, showAutomaticDimensions = false, rotationHandleOffsetPx = 0.0,
                    showScaleBar = true),
                measurer) { "${it.toInt()} mm" }
        }
        val directory = File(System.getProperty("java.io.tmpdir"), "laser-sketch-annotation-samples")
        directory.mkdirs()
        val encoded = Image.makeFromBitmap(bitmap.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)
        if (encoded != null) File(directory, "$name.png").writeBytes(encoded.bytes)
        return bitmap.toPixelMap()
    }

    private fun ink(pixels: androidx.compose.ui.graphics.PixelMap): Int {
        var count = 0
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
            val pixel = pixels[x, y]
            if (pixel.red < 0.8f || pixel.green < 0.8f || pixel.blue < 0.8f) count++
        }
        return count
    }

    private val roomWalls = listOf(
        Wall("top", Vec2(0.0, 0.0), Vec2(4000.0, 0.0), 200.0),
        Wall("right", Vec2(4000.0, 0.0), Vec2(4000.0, 3000.0), 200.0),
        Wall("bottom", Vec2(4000.0, 3000.0), Vec2(0.0, 3000.0), 200.0),
        Wall("left", Vec2(0.0, 3000.0), Vec2(0.0, 0.0), 200.0),
    ).associateBy { it.id }
    private val roomLabel = RoomLabel("room", "Living room", Vec2(2000.0, 1500.0), RoomUnit.METERS)
    private val roomDimension = WallDimension("width", WallFaceReference("left", WallFaceSide.RIGHT),
        WallFaceReference("right", WallFaceSide.LEFT), Vec2(2000.0, 700.0))
    private val roomNote = Note("note", "Painted wall", Vec2(2600.0, 2100.0), Vec2(3300.0, 2400.0))
    private val singleRoom = SketchDocument(walls = roomWalls, rooms = mapOf(roomLabel.id to roomLabel),
        dimensions = mapOf(roomDimension.id to roomDimension), notes = mapOf(roomNote.id to roomNote))

    @Test fun singleRoomSampleRendersPaperScaledLabelsAtBothScales() {
        val at50 = render(singleRoom, Viewport(0.1, Vec2(70.0, 60.0)), "single_room_1_50")
        val at100 = render(singleRoom.copy(drawingScale = 100.0), Viewport(0.1, Vec2(70.0, 60.0)), "single_room_1_100")
        assertTrue(ink(at50) > 500)
        assertTrue(ink(at100) > ink(at50), "doubling paper sizes must add annotation ink")
    }

    @Test fun denseShortDimensionsAndRotatedTextRender() {
        val verticalWalls = listOf(0.0, 300.0, 700.0, 1200.0, 1800.0, 2500.0).mapIndexed { index, x ->
            Wall("v$index", Vec2(x, 0.0), Vec2(x, 2000.0), 100.0)
        }.associateBy { it.id }
        val horizontalWalls = listOf(0.0, 1500.0).mapIndexed { index, y ->
            Wall("h$index", Vec2(0.0, y), Vec2(3000.0, y), 100.0)
        }.associateBy { it.id }
        val denseDimensions = verticalWalls.values.toList().zipWithNext().mapIndexed { index, (first, second) ->
            WallDimension("d$index", WallFaceReference(first.id, WallFaceSide.RIGHT),
                WallFaceReference(second.id, WallFaceSide.LEFT), Vec2((first.start.x + second.start.x) / 2.0, 1000.0))
        }.associateBy { it.id }
        val verticalDimension = WallDimension("vertical", WallFaceReference("h0", WallFaceSide.LEFT),
            WallFaceReference("h1", WallFaceSide.RIGHT), Vec2(1500.0, 750.0))
        val dense = SketchDocument(walls = verticalWalls + horizontalWalls, dimensions = denseDimensions + (verticalDimension.id to verticalDimension))
        val pixels = render(dense, Viewport(0.12, Vec2(60.0, 100.0)), "dense_rotated_1_50")
        assertTrue(ink(pixels) > 500)
    }

    @Test fun smallRoomAndCulledZoomRenderWithoutUnreadableLabels() {
        val tinyWalls = listOf(
            Wall("top", Vec2(0.0, 0.0), Vec2(1200.0, 0.0), 200.0),
            Wall("right", Vec2(1200.0, 0.0), Vec2(1200.0, 900.0), 200.0),
            Wall("bottom", Vec2(1200.0, 900.0), Vec2(0.0, 900.0), 200.0),
            Wall("left", Vec2(0.0, 900.0), Vec2(0.0, 0.0), 200.0),
        ).associateBy { it.id }
        val label = RoomLabel("small", "Bath", Vec2(600.0, 450.0), RoomUnit.METERS)
        val small = SketchDocument(walls = tinyWalls, rooms = mapOf(label.id to label))
        val normal = render(small, Viewport(0.2, Vec2(180.0, 140.0)), "small_room_1_50")
        val enlarged = render(small.copy(drawingScale = 100.0), Viewport(0.2, Vec2(180.0, 140.0)), "small_room_1_100")
        val culled = render(small, Viewport(0.002, Vec2(200.0, 200.0)), "small_room_culled")
        assertTrue(ink(normal) > 200)
        assertTrue(ink(enlarged) > ink(normal))
        // At this zoom paper text is below the 5 px display threshold and is not drawn.
        assertTrue(ink(culled) < ink(normal))
    }
}
