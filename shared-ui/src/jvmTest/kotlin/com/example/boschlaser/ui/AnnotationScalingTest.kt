package com.example.boschlaser.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.RoomPlan
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.WallDimensionGeometry
import com.example.boschlaser.shared.model.AnnotationStyle
import com.example.boschlaser.shared.model.Note
import com.example.boschlaser.shared.model.RoomLabel
import com.example.boschlaser.shared.model.RoomUnit
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.model.WallDimension
import com.example.boschlaser.shared.model.WallFaceReference
import com.example.boschlaser.shared.model.WallFaceSide
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnnotationScalingTest {
    private val density = Density(1f)
    private val measurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr)
    private val style = SketchSceneStyle(
        grid = GridDrawingStyle(Color.LightGray, 1f, Color.Gray, 1f),
        wall = WallDrawingStyle(Color.White, Color.Black, 2f),
        selectedWall = WallDrawingStyle(Color.White, Color.Blue, 2f),
        opening = OpeningDrawingStyle(Color.Black, 2f, Color.Black, 2f),
        selectedOpening = OpeningDrawingStyle(Color.Blue, 2f, Color.Blue, 2f),
        column = ColumnDrawingStyle(Color.Gray, Color.Blue, 2f, Color.Blue, Color.White, 8f),
        controls = WallControlDrawingStyle(Color.Gray, 1f, null, ControlDrawingStyle(Color.Gray, Color.White)),
        selectedControls = WallControlDrawingStyle(Color.Blue, 2f, null, ControlDrawingStyle(Color.Blue, Color.White)),
        label = TextStyle(color = Color.Black),
        previewCross = Color.Blue,
        previewCrossWidthPx = 2f,
        measurementLabelOffsetPx = 20.0,
        openRoomLabel = "Open",
        duplicateRoomLabel = "Duplicate",
        note = NoteDrawingStyle(text = TextStyle(color = Color.Black)),
    )

    private val firstWall = Wall("first", Vec2(0.0, 0.0), Vec2(0.0, 2000.0), 200.0)
    private val secondWall = Wall("second", Vec2(3000.0, 0.0), Vec2(3000.0, 2000.0), 200.0)
    private val dimension = WallDimension("dimension", WallFaceReference(firstWall.id, WallFaceSide.RIGHT),
        WallFaceReference(secondWall.id, WallFaceSide.LEFT), Vec2(1500.0, 1000.0))
    private val dimensionDocument = SketchDocument(
        walls = mapOf(firstWall.id to firstWall, secondWall.id to secondWall),
        dimensions = mapOf(dimension.id to dimension))

    private fun dimensionBounds(document: SketchDocument, viewport: Viewport, editable: Boolean = false, values: MutableList<Double>? = null) =
        sketchDimensionLabelBounds(document, dimension, viewport, measurer, style.label, density, editable) {
            values?.add(it)
            "${it.toInt()} mm"
        }

    private fun assertRatio(expected: Double, before: Double, after: Double, tolerance: Double = 0.12) {
        val actual = after / before
        assertTrue(abs(actual - expected) < tolerance, "expected ratio $expected but was $actual ($before -> $after)")
    }

    @Test fun paperTextStyleMapsPaperHeightThroughScaleAndViewportToEmSize() {
        val document = SketchDocument()
        val normal = paperTextStyle(style.label, 2.5, document, Viewport(0.2, Vec2(0.0, 0.0)), density)
        val doubledViewport = paperTextStyle(style.label, 2.5, document, Viewport(0.4, Vec2(0.0, 0.0)), density)
        val doubledScale = paperTextStyle(style.label, 2.5, document.copy(drawingScale = 100.0),
            Viewport(0.2, Vec2(0.0, 0.0)), density)
        assertEquals(25.0, normal.fontSize.value.toDouble(), 0.001)
        assertEquals(50.0, doubledViewport.fontSize.value.toDouble(), 0.001)
        assertEquals(50.0, doubledScale.fontSize.value.toDouble(), 0.001)
        // Density changes sp conversion only; screen pixel size stays paper-driven.
        val highDensity = paperTextStyle(style.label, 2.5, document, Viewport(0.2, Vec2(0.0, 0.0)), Density(3f))
        assertEquals(25.0 / 3.0, highDensity.fontSize.value.toDouble(), 0.001)
    }

    @Test fun dimensionTextBoundsScaleWithViewportAndDrawingScaleWhileValueStaysFixed() {
        val values = mutableListOf<Double>()
        val at200 = assertNotNull(dimensionBounds(dimensionDocument, Viewport(0.2, Vec2(20.0, 50.0)), values = values))
        val at100 = assertNotNull(dimensionBounds(dimensionDocument, Viewport(0.1, Vec2(20.0, 50.0)), values = values))
        // 8 px total is the constant transparent touch margin around the rotated text rectangle.
        assertRatio(2.0, at100.max.x - at100.min.x - 8.0, at200.max.x - at200.min.x - 8.0)
        assertRatio(2.0, at100.max.y - at100.min.y - 8.0, at200.max.y - at200.min.y - 8.0)
        assertEquals(listOf(2800.0, 2800.0), values)

        val atScale100 = dimensionDocument.copy(drawingScale = 100.0)
        val scaled = assertNotNull(dimensionBounds(atScale100, Viewport(0.2, Vec2(20.0, 50.0)), values = values))
        assertRatio(2.0, at200.max.x - at200.min.x - 8.0, scaled.max.x - scaled.min.x - 8.0)
        assertRatio(2.0, at200.max.y - at200.min.y - 8.0, scaled.max.y - scaled.min.y - 8.0)
        assertEquals(listOf(2800.0, 2800.0, 2800.0), values)
        assertEquals(dimensionDocument.walls, atScale100.walls)
        assertEquals(dimension.position, atScale100.dimensions.getValue(dimension.id).position)
        assertEquals(2800.0, WallDimensionGeometry.layout(atScale100, dimension)!!.valueMm, 0.001)
    }

    @Test fun noteLayoutBoundsAndCustomHeightOverrideScaleAsPaperMillimetres() {
        val note = Note("note", "Check", Vec2(1800.0, 1700.0), Vec2(3400.0, 600.0))
        val document = SketchDocument(notes = mapOf(note.id to note))
        val at200 = sketchNoteLayout(note, document, Viewport(0.2, Vec2(10.0, 20.0)), measurer, style, density)
        val at100 = sketchNoteLayout(note, document, Viewport(0.1, Vec2(10.0, 20.0)), measurer, style, density)
        assertRatio(2.0, at100.bounds.max.x - at100.bounds.min.x, at200.bounds.max.x - at200.bounds.min.x, 0.12)
        assertRatio(2.0, at100.bounds.max.y - at100.bounds.min.y, at200.bounds.max.y - at200.bounds.min.y, 0.12)
        assertRatio(2.0, at100.text.size.height.toDouble(), at200.text.size.height.toDouble(), 0.12)

        val atScale100 = document.copy(drawingScale = 100.0)
        val scaled = sketchNoteLayout(note, atScale100, Viewport(0.2, Vec2(10.0, 20.0)), measurer, style, density)
        assertRatio(2.0, at200.bounds.max.x - at200.bounds.min.x, scaled.bounds.max.x - scaled.bounds.min.x, 0.12)
        assertRatio(2.0, at200.bounds.max.y - at200.bounds.min.y, scaled.bounds.max.y - scaled.bounds.min.y, 0.12)
        assertEquals(at200.center, scaled.center)

        val custom = note.copy(heightMm = 4.5)
        val customDocument = document.copy(notes = mapOf(custom.id to custom))
        val customLayout = sketchNoteLayout(custom, customDocument, Viewport(0.2, Vec2(10.0, 20.0)), measurer, style, density)
        assertRatio(1.5, at200.text.size.height.toDouble(), customLayout.text.size.height.toDouble(), 0.12)
        assertTrue(customLayout.bounds.max.y - customLayout.bounds.min.y > at200.bounds.max.y - at200.bounds.min.y)
        assertTrue(customLayout.bounds.max.x - customLayout.bounds.min.x > at200.bounds.max.x - at200.bounds.min.x)
        // Changing the document default must not alter an object-level override.
        val styledDefault = customDocument.copy(annotationStyle = AnnotationStyle(noteTextHeightMm = 9.0))
        val overrideLayout = sketchNoteLayout(custom, styledDefault, Viewport(0.2, Vec2(10.0, 20.0)), measurer, style, density)
        assertEquals(customLayout.bounds, overrideLayout.bounds)
        assertEquals(customLayout.center, overrideLayout.center)
    }

    private val roomWalls = listOf(
        Wall("top", Vec2(0.0, 0.0), Vec2(4000.0, 0.0), 200.0),
        Wall("right", Vec2(4000.0, 0.0), Vec2(4000.0, 3000.0), 200.0),
        Wall("bottom", Vec2(4000.0, 3000.0), Vec2(0.0, 3000.0), 200.0),
        Wall("left", Vec2(0.0, 3000.0), Vec2(0.0, 0.0), 200.0),
    ).associateBy { it.id }
    private val roomLabel = RoomLabel("room", "Study", Vec2(2000.0, 1500.0), RoomUnit.METERS)
    private val roomDocument = SketchDocument(walls = roomWalls, rooms = mapOf(roomLabel.id to roomLabel))
    private val roomQuantity = RoomPlan.from(roomWalls.values).quantities(listOf(roomLabel)).single()

    @Test fun roomNameAndAreaScaleWithViewportAndDrawingScaleWithoutChangingAnchorOrArea() {
        val at200 = sketchRoomLabelLayout(roomQuantity, roomDocument, Viewport(0.2, Vec2(30.0, 40.0)), measurer, style, density)
        val at100 = sketchRoomLabelLayout(roomQuantity, roomDocument, Viewport(0.1, Vec2(30.0, 40.0)), measurer, style, density)
        assertNotNull(at200.detail)
        assertNotNull(at100.detail)
        assertRatio(2.0, at100.bounds.max.x - at100.bounds.min.x, at200.bounds.max.x - at200.bounds.min.x, 0.12)
        assertRatio(2.0, at100.bounds.max.y - at100.bounds.min.y, at200.bounds.max.y - at200.bounds.min.y, 0.12)
        assertRatio(2.0, at100.name.size.height.toDouble(), at200.name.size.height.toDouble(), 0.12)
        assertRatio(2.0, at100.detail!!.size.height.toDouble(), at200.detail!!.size.height.toDouble(), 0.12)
        assertEquals(Viewport(0.2, Vec2(30.0, 40.0)).worldToScreen(roomLabel.anchor), at200.center)

        val atScale100 = roomDocument.copy(drawingScale = 100.0)
        val scaled = sketchRoomLabelLayout(roomQuantity, atScale100, Viewport(0.2, Vec2(30.0, 40.0)), measurer, style, density)
        assertRatio(2.0, at200.bounds.max.x - at200.bounds.min.x, scaled.bounds.max.x - scaled.bounds.min.x, 0.12)
        assertRatio(2.0, at200.bounds.max.y - at200.bounds.min.y, scaled.bounds.max.y - scaled.bounds.min.y, 0.12)
        assertEquals(10.64, roomQuantity.region!!.areaSquareMeters, 0.0001)
        assertEquals("Study", scaled.name.layoutInput.text.text)
        assertEquals(at200.name.layoutInput.text.text, scaled.name.layoutInput.text.text)
        assertEquals(at200.detail!!.layoutInput.text.text, scaled.detail!!.layoutInput.text.text)
    }

    @Test fun tinyPaperTextIsCulledForDisplayOnlyAndSelectionStillHits() {
        val note = Note("note", "Tiny", Vec2(1800.0, 1700.0))
        val noteDocument = SketchDocument(notes = mapOf(note.id to note))
        val tiny = Viewport(0.001, Vec2(0.0, 0.0))
        val layout = sketchNoteLayout(note, noteDocument, tiny, measurer, style, density)
        assertFalse(layout.visible)
        assertNull(sketchNoteHit(noteDocument, tiny, layout.center, measurer, style, density))
        assertEquals(note.id, sketchNoteHit(noteDocument, tiny, layout.center, measurer, style, density, selectedId = note.id))
        val selectedLayout = sketchNoteLayout(note, noteDocument, tiny, measurer, style, density, forceVisible = true)
        assertTrue(selectedLayout.visible)
        assertEquals(layout.bounds, selectedLayout.bounds)

        assertNull(dimensionBounds(dimensionDocument, tiny))
        assertNotNull(dimensionBounds(dimensionDocument, tiny, editable = true))

        val roomTiny = sketchRoomLabelLayout(roomQuantity, roomDocument, tiny, measurer, style, density)
        assertFalse(roomTiny.visible)
        assertFalse(roomTiny.nameVisible)
        assertFalse(roomTiny.detailVisible)
        assertNull(sketchRoomLabelHit(listOf(roomQuantity), roomDocument, tiny, roomTiny.center, measurer, style, density))
        assertEquals(roomQuantity.label.id, sketchRoomLabelHit(listOf(roomQuantity), roomDocument, tiny, roomTiny.center,
            measurer, style, density, selectedId = roomQuantity.label.id))
    }

    @Test fun scaleBarChoosesNiceOneTwoFiveLengthsFromViewportScaleOnly() {
        val target = 96.0
        listOf(0.012, 0.05, 0.12, 0.3, 1.0, 2.5).forEach { scale ->
            val length = scaleBarModelLengthMm(scale, target)
            val mantissa = length / 10.0.pow(floor(log10(length)))
            assertTrue(abs(mantissa - 1.0) < 1e-6 || abs(mantissa - 2.0) < 1e-6 || abs(mantissa - 5.0) < 1e-6,
                "unexpected mantissa $mantissa for length $length")
            val pixels = length * scale
            assertTrue(pixels <= target + 1e-6, "bar exceeds target: $pixels")
            assertTrue(pixels > target / 2.5, "bar too short: $pixels")
        }
        // Doubling the viewport scale halves the chosen real-world length (or picks the next 1/2/5 step).
        val at100 = scaleBarModelLengthMm(0.1, target)
        val at200 = scaleBarModelLengthMm(0.2, target)
        assertTrue(at200 < at100)
        assertEquals(at100, scaleBarModelLengthMm(0.1, target))
        assertEquals("1:50", formatDrawingScale(50.0))
        assertEquals("1:100", formatDrawingScale(100.0))
        assertEquals("1:25.5", formatDrawingScale(25.5))
    }
}
