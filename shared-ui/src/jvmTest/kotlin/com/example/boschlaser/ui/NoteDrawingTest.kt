package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.example.boschlaser.shared.editor.SketchPreview
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Note
import com.example.boschlaser.shared.model.SketchDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoteDrawingTest {
    private val density = Density(1f)
    private val measurer = TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr)
    private val noteStyle = NoteDrawingStyle(
        text = TextStyle(color = Color.Black),
        background = Color.Yellow,
        border = Color.Black,
        leader = Color.Red,
        selected = Color.Green,
        selectedWidthPx = 3f,
        hitPaddingPx = 4f,
        leaderHitPx = 6f,
        tipHitPx = 8f,
    )

    private fun style(note: NoteDrawingStyle = noteStyle) = SketchSceneStyle(
        grid = GridDrawingStyle(Color.LightGray, 1f, Color.Gray, 1f),
        wall = WallDrawingStyle(Color.White, Color.Black, 2f),
        selectedWall = WallDrawingStyle(Color.White, Color.Blue, 2f),
        opening = OpeningDrawingStyle(Color.Black, 2f, Color.Black, 2f),
        selectedOpening = OpeningDrawingStyle(Color.Blue, 2f, Color.Blue, 2f),
        column = ColumnDrawingStyle(Color.Gray, Color.Blue, 2f, Color.Blue, Color.White, 8f),
        controls = WallControlDrawingStyle(Color.Gray, 1f, null, ControlDrawingStyle(Color.Gray, Color.White)),
        selectedControls = WallControlDrawingStyle(Color.Blue, 2f, null, ControlDrawingStyle(Color.Blue, Color.White)),
        label = TextStyle(color = Color.Black, fontSize = 12.sp),
        previewCross = Color.Blue,
        previewCrossWidthPx = 2f,
        measurementLabelOffsetPx = 20.0,
        note = note,
    )

    private fun render(block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit): ImageBitmap {
        val bitmap = ImageBitmap(400, 300)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), Size(400f, 300f), block)
        return bitmap
    }

    // Default 1:50 style at 0.1 px/mm puts the note box at the same screen positions used below.
    private val viewport = Viewport(0.1, Vec2(0.0, 0.0))
    private val note = Note("note", "Check", Vec2(1800.0, 1700.0), Vec2(3400.0, 600.0))
    private val document = SketchDocument(notes = mapOf(note.id to note))

    @Test fun noteBoxLeaderArrowAndSelectionHandleRenderAtExpectedPixels() {
        val sceneStyle = style()
        val layout = sketchNoteLayout(note, document, viewport, measurer, sceneStyle, density)
        val center = Vec2(180.0, 170.0)
        val tip = Vec2(340.0, 60.0)
        val leaderProbe = center + (tip - center) * 0.75

        val normal = render { drawSketchNote(note, document, viewport, false, measurer, sceneStyle) }.toPixelMap()
        val boxCorner = normal[(layout.bounds.min.x + 2.0).toInt(), (layout.bounds.min.y + 2.0).toInt()]
        assertEquals(Color.Yellow, boxCorner)
        assertTrue(normal[(layout.bounds.min.x).toInt(), (layout.center.y).toInt()].let { it.red < .2f && it.green < .2f && it.blue < .2f })
        val leaderPixel = normal[leaderProbe.x.toInt(), leaderProbe.y.toInt()]
        assertTrue(leaderPixel.red > .7f && leaderPixel.green < .3f && leaderPixel.blue < .3f)
        assertTrue(normal[tip.x.toInt(), tip.y.toInt()].red > .7f)
        var arrowInk = 0
        for (x in (tip.x.toInt() - 12)..(tip.x.toInt() + 12)) for (y in (tip.y.toInt() - 12)..(tip.y.toInt() + 12)) {
            val pixel = normal[x, y]
            if (pixel.red > .7f && pixel.green < .3f) arrowInk++
        }
        assertTrue(arrowInk > 10)

        val selected = render { drawSketchNote(note, document, viewport, true, measurer, sceneStyle) }.toPixelMap()
        val handle = selected[tip.x.toInt(), tip.y.toInt()]
        assertTrue(handle.green > .4f && handle.red < .5f)
        val selectedBorder = selected[(layout.bounds.min.x + 1.0).toInt(), layout.center.y.toInt()]
        assertTrue(selectedBorder.green > .4f && selectedBorder.red < .5f)
    }

    @Test fun noteHitTestingCoversTextBoxLeaderAndTipButNotDistantPoints() {
        val sceneStyle = style()
        assertEquals(note.id, sketchNoteHit(document, viewport, Vec2(180.0, 170.0), measurer, sceneStyle, density))
        assertEquals(note.id, sketchNoteHit(document, viewport, Vec2(300.0, 88.0), measurer, sceneStyle, density))
        assertEquals(note.id, sketchNoteHit(document, viewport, Vec2(340.0, 60.0), measurer, sceneStyle, density))
        assertNull(sketchNoteHit(document, viewport, Vec2(60.0, 260.0), measurer, sceneStyle, density))
        val plain = document.copy(notes = mapOf(note.id to note.copy(leader = null)))
        assertNull(sketchNoteHit(plain, viewport, Vec2(300.0, 88.0), measurer, sceneStyle, density))
        assertEquals(note.id, sketchNoteHit(plain, viewport, Vec2(180.0, 170.0), measurer, sceneStyle, density))
    }

    @Test fun previewDrawsPlaceholderOrLeaderAndArrow() {
        val sceneStyle = style()
        val withLeader = render {
            drawSketchNotePreview(SketchPreview.Note(Vec2(1000.0, 2200.0), Vec2(2600.0, 900.0)), document, viewport, sceneStyle)
        }.toPixelMap()
        val midpoint = Vec2(100.0, 220.0) + (Vec2(260.0, 90.0) - Vec2(100.0, 220.0)) * 0.6
        val leader = withLeader[midpoint.x.toInt(), midpoint.y.toInt()]
        assertTrue(leader.green > .4f && leader.red < .5f && leader.blue < .5f)
        val anchor = withLeader[100, 220]
        assertTrue(anchor.alpha > .5f)

        val plain = render {
            drawSketchNotePreview(SketchPreview.Note(Vec2(2000.0, 1500.0)), document, viewport, sceneStyle)
        }.toPixelMap()
        var ink = 0
        for (x in 160..240) for (y in 125..175) if (plain[x, y].green > .4f && plain[x, y].red < .5f) ink++
        assertTrue(ink > 40)
    }
}
