package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.LineStyle
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.SketchLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LineworkRenderingTest {
    private val density = Density(1f)
    private val measurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr)
    private val viewport = Viewport(0.1, Vec2(0.0, 0.0))
    private val noteStyle = NoteDrawingStyle(
        text = TextStyle(color = Color.Black),
        background = Color.Yellow,
        border = Color.Black,
        leader = Color.Black,
        selected = Color.Green,
        selectedWidthPx = 3f,
        hitPaddingPx = 4f,
        leaderHitPx = 6f,
        tipHitPx = 8f,
    )
    private val lineStyle = LineworkDrawingStyle(
        planColor = Color.Blue,
        ceilingColor = Color.Red,
        planWidthPx = 2f,
        ceilingWidthPx = 1.5f,
        selectedWidthPx = 4f,
        dashOnPx = 9f,
        dashOffPx = 6f,
        dashDotOnPx = 10f,
        dashDotGapPx = 4f,
        dashDotLengthPx = 2f,
    )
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
        note = noteStyle,
        linework = lineStyle,
    )

    private val ceiling = SketchLine("ceiling", listOf(Vec2(0.0, 2000.0), Vec2(3000.0, 2000.0)),
        purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.DASHED)
    private val plan = SketchLine("plan", listOf(Vec2(0.0, 3000.0), Vec2(3000.0, 3000.0)),
        lineStyle = LineStyle.SOLID)
    private val document = SketchDocument(lines = linkedMapOf(ceiling.id to ceiling, plan.id to plan))

    private fun render(options: SketchSceneOptions, doc: SketchDocument = document): ImageBitmap {
        val bitmap = ImageBitmap(400, 400)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), Size(400f, 400f)) {
            drawRect(Color.White)
            drawSketchScene(doc, EditorState(), PlacementSettings(), viewport, Vec2(400.0, 400.0), style, options,
                measurer, { "${it.toInt()} mm" })
        }
        return bitmap
    }

    private fun options(showCeilingShadow: Boolean = true) = SketchSceneOptions(
        gridStepMm = 100.0, showGrid = false, showSelection = false, rotationHandleOffsetPx = 0.0,
        showAutomaticDimensions = false, showRoomLabels = false, showNotes = false,
        cullSmallText = false, showScaleBar = false, showCeilingShadow = showCeilingShadow,
    )

    @Test fun ceilingDashedAndPlanSolidRenderWithDistinctPatternsAndPixels() {
        val pixels = render(options()).toPixelMap()
        fun isRed(x: Int, y: Int) = pixels[x, y].let { it.red > .7f && it.green < .3f && it.blue < .3f }
        fun isBlue(x: Int, y: Int) = pixels[x, y].let { it.blue > .7f && it.red < .3f && it.green < .3f }
        val ceilingRun = (5..95).map { isRed(it, 200) }
        assertTrue(ceilingRun.any { it }, "dashed ceiling line should have visible dashes")
        assertTrue(ceilingRun.any { !it }, "dashed ceiling line should keep visible gaps")
        val planRun = (5..95).map { isBlue(it, 300) }
        assertTrue(planRun.all { it }, "solid plan line should stay continuous")
    }

    @Test fun ceilingGeometryAlwaysRendersRegardlessOfCeilingShadowToggle() {
        val shadowOn = render(options(showCeilingShadow = true)).toPixelMap()
        val shadowOff = render(options(showCeilingShadow = false)).toPixelMap()
        fun hasRed(pixels: androidx.compose.ui.graphics.PixelMap, x: Int, y: Int) =
            pixels[x, y].let { it.red > .7f && it.green < .3f && it.blue < .3f }
        assertTrue((5..95).any { hasRed(shadowOn, it, 200) })
        assertTrue((5..95).any { hasRed(shadowOff, it, 200) })
        // The plan line is untouched by the ceiling shadow toggle.
        fun blueCount(pixels: androidx.compose.ui.graphics.PixelMap, y: Int) = (5..95).count { x ->
            pixels[x, y].let { it.blue > .7f && it.red < .3f && it.green < .3f }
        }
        assertEquals(91, blueCount(shadowOn, 300))
        assertEquals(91, blueCount(shadowOff, 300))
    }

    @Test fun ceilingHeightPropertyNeverRendersTextAnnotations() {
        val pixels = render(options(showCeilingShadow = true)).toPixelMap()
        // A height property only drives the pale shadow; it never paints a label box or text.
        val labelInk = (0 until 400).sumOf { y ->
            (0 until 400).count { x -> pixels[x, y].let { it.red > .8f && it.green > .8f && it.blue < .3f } }
        }
        assertEquals(0, labelInk)
        val withHeight = document.copy(lines = mapOf(
            ceiling.id to ceiling.copy(heightMm = 2450.0), plan.id to plan))
        val raised = render(options(showCeilingShadow = true), withHeight).toPixelMap()
        fun isRed(pixels: androidx.compose.ui.graphics.PixelMap, x: Int, y: Int) =
            pixels[x, y].let { it.red > .7f && it.green < .3f && it.blue < .3f }
        assertTrue((5..95).any { isRed(raised, it, 200) })
    }

    @Test fun circleOutlineRendersTrueCircularGeometryInsteadOfBoundingCorners() {
        val circle = SketchLine("circle", SketchLine.circle(Vec2(1000.0, 1000.0), 300.0), closed = true,
            purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.SOLID, shape = LineShape.CIRCLE)
        val pixels = render(options(), SketchDocument(lines = mapOf(circle.id to circle))).toPixelMap()
        fun isRed(x: Int, y: Int) = pixels[x, y].let { it.red > .7f && it.green < .3f && it.blue < .3f }
        // Viewport 0.1 maps the centre to (100, 100) and the 300 mm radius to 30 px.
        assertFalse(isRed(100, 100), "circle interior must stay clear")
        assertFalse(isRed(130, 130), "bounding-box corner is outside a circle")
        for (step in 0 until 16) {
            val angle = step * kotlin.math.PI / 8.0
            val x = (100.0 + kotlin.math.cos(angle) * 30.0).toInt()
            val y = (100.0 + kotlin.math.sin(angle) * 30.0).toInt()
            val hit = (-1..1).any { dx -> (-1..1).any { dy -> isRed(x + dx, y + dy) } }
            assertTrue(hit, "circle circumference should render at angle step $step")
        }
    }

    @Test fun selectedPolygonDrawsVertexAndEdgePlusControlsOnlyWhenRequested() {
        val polygon = SketchLine("poly", listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0),
            Vec2(1000.0, 1000.0), Vec2(0.0, 1000.0)), closed = true,
            purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.DASHED, shape = LineShape.POLYGON)
        val controlsViewport = Viewport(0.1, Vec2(100.0, 100.0))
        fun controls(line: SketchLine, showEdgeControls: Boolean, selectedVertex: Int? = null): PixelMap {
            val bitmap = ImageBitmap(300, 300)
            CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), Size(300f, 300f)) {
                drawRect(Color.Black)
                drawSketchLineControls(line, controlsViewport, selectedVertex, style,
                    showEdgeControls = showEdgeControls)
            }
            return bitmap.toPixelMap()
        }
        fun isWhite(pixel: Color) = pixel.red > .9f && pixel.green > .9f && pixel.blue > .9f
        fun isBlue(pixel: Color) = pixel.blue > .7f && pixel.red < .3f && pixel.green < .3f

        // Vertices at (100,100)..(200,200); edge midpoints at (150,100), (200,150), (150,200), (100,150).
        val selectedOnly = controls(polygon, showEdgeControls = false)
        assertTrue(isWhite(selectedOnly[100, 100]))
        assertTrue(isWhite(selectedOnly[200, 100]))
        assertFalse(isWhite(selectedOnly[150, 100]), "edge plus controls are select-mode only")
        val withEdges = controls(polygon, showEdgeControls = true, selectedVertex = 0)
        assertTrue(isBlue(withEdges[150, 100]), "edge midpoint plus cross should appear")
        assertTrue(isWhite(withEdges[151, 104]), "edge midpoint plus sits on a white disc")
        assertTrue(isBlue(withEdges[200, 150]))
        assertTrue(isBlue(withEdges[100, 100]), "selected vertex uses the highlight fill")
        assertTrue(isWhite(withEdges[200, 100]), "unselected vertex stays white")

        // Circle controls are its four tangent handles, never the 64 sampled vertices.
        // With this viewport the world (200, 200) centre maps to (120, 120) with a 30 px radius.
        val circle = SketchLine("circle", SketchLine.circle(Vec2(200.0, 200.0), 300.0), closed = true,
            purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.DASHED, shape = LineShape.CIRCLE)
        val circleControls = controls(circle, showEdgeControls = true)
        assertFalse(isWhite(circleControls[120, 120]), "circle centre is not a handle")
        assertTrue(isWhite(circleControls[150, 120]), "east tangent handle")
        assertTrue(isWhite(circleControls[120, 150]), "south tangent handle")
        assertFalse(isWhite(circleControls[141, 141]), "diagonal circumference is not a handle")
    }
}
