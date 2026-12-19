package com.example.boschlaser

import com.example.boschlaser.shared.editor.Selection

import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SketchViewWallControlLineSelectionInstrumentedTest {
    @Test
    fun switchingControlLineKeepsLocatorFixedAndMovesWallBody() {
        if (Looper.myLooper() == null) Looper.prepare()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val wall = SketchWall(
            id = "wall",
            start = SketchPoint(100f, 200f),
            end = SketchPoint(1100f, 200f),
            thickness = 240f,
        )
        val view = SketchView(context).apply {
            setGridSnapEnabled(false)
            restoreState(SketchState(walls = listOf(wall)))
        }
        privateField("scale").setFloat(view, 1f)
        view.selectEntity(Selection.Wall(wall.id))

        assertEquals(true, view.updateSelectedWallControlLine(SketchWallControlLine.INNER))
        val innerWall = view.snapshotState().walls.single()
        assertEquals(SketchPoint(100f, 320f), innerWall.start)
        assertEquals(SketchPoint(1100f, 320f), innerWall.end)
        assertEquals(SketchWallControlLine.INNER, innerWall.controlLine)
        assertNotNull(findEndpoint(view, 100f, 200f))
        assertNull(findEndpoint(view, 100f, 320f))

        assertEquals(true, view.updateSelectedWallControlLine(SketchWallControlLine.OUTER))
        val outerWall = view.snapshotState().walls.single()
        assertEquals(SketchPoint(100f, 80f), outerWall.start)
        assertEquals(SketchPoint(1100f, 80f), outerWall.end)
        assertNotNull(findEndpoint(view, 100f, 200f))
        assertNull(findEndpoint(view, 100f, 80f))

        view.previewWorldDrag(SketchPoint(100f, 200f), SketchPoint(200f, 200f))
        assertEquals(SketchPoint(200f, 80f), view.snapshotState().walls.single().start)
    }

    @Test
    fun selectedControlLineSurvivesProjectRoundTrip() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val services = ProjectServices.get(context)
        val project = runBlocking { services.createSketch("Wall control line fixture").await() }
        try {
            val wall = SketchWall(
                id = "outer-wall",
                start = SketchPoint(100f, 200f),
                end = SketchPoint(1100f, 200f),
                controlLine = SketchWallControlLine.OUTER,
            )
            val document = SketchState(walls = listOf(wall)).toDocument()
            val restored = runBlocking {
                services.saveSketch(project.manifest.projectId, document).await()
                services.flush().await()
                services.loadSketch(project.manifest.projectId).await()!!.sketch
            }
            val restoredWall = restored.walls.getValue(wall.id)
            assertEquals(com.example.boschlaser.shared.model.WallAlignment.RIGHT, restoredWall.alignment)
            assertEquals(SketchWallControlLine.OUTER, restored.toSketchState().walls.single().controlLine)
        } finally {
            runBlocking { services.delete(project.manifest.projectId).await() }
        }
    }

    @Test
    fun changingThicknessKeepsSelectedSideControlLineFixed() {
        if (Looper.myLooper() == null) Looper.prepare()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val wall = SketchWall(
            id = "wall",
            start = SketchPoint(100f, 200f),
            end = SketchPoint(1100f, 200f),
            thickness = 200f,
            controlLine = SketchWallControlLine.OUTER,
        )
        val view = SketchView(context).apply { restoreState(SketchState(walls = listOf(wall))) }
        view.selectEntity(Selection.Wall(wall.id))
        val originalControls = wallControlLinePoints(wall)

        assertTrue(view.updateSelectedWallThickness(400f))

        val updated = view.snapshotState().walls.single()
        assertEquals(originalControls, wallControlLinePoints(updated))
        assertEquals(100f, updated.start.y, .001f)
        assertEquals(100f, updated.end.y, .001f)
    }

    private fun privateField(name: String) = SketchView::class.java.getDeclaredField(name).apply {
        isAccessible = true
    }

    private fun findEndpoint(view: SketchView, x: Float, y: Float):
        com.example.boschlaser.shared.editor.SelectionGestureTarget.WallEndpoint? {
        view.sendWorldPointer(android.view.MotionEvent.ACTION_DOWN, SketchPoint(x, y))
        val endpoint = view.editorState().selectionGesture?.target as?
            com.example.boschlaser.shared.editor.SelectionGestureTarget.WallEndpoint
        view.cancelGesture()
        return endpoint
    }


}
