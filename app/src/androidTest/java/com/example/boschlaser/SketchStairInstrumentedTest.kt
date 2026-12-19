package com.example.boschlaser

import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SketchStairInstrumentedTest {
    @get:org.junit.Rule val foregroundHost: org.junit.rules.TestRule = ForegroundTestHostRule()

    @Test fun straightEndpointsCanBeDraggedAndCancelledThroughHost() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view = SketchView(instrumentation.targetContext)
            val stair = Stair("straight")
            view.restoreDocument(SketchDocument(stairs = mapOf(stair.id to stair)))
            view.setMode(SketchMode.SELECT)
            view.selectEntity(Selection.Stair(stair.id))
            view.sendWorldPointer(MotionEvent.ACTION_DOWN, SketchPoint(3000f, 0f))
            view.sendWorldPointer(MotionEvent.ACTION_MOVE, SketchPoint(4000f, 1000f))
            view.sendWorldPointer(MotionEvent.ACTION_UP, SketchPoint(4000f, 1000f))
            val changed = view.snapshotDocument().stairs.getValue(stair.id)
            assertEquals(stair.origin, changed.origin)
            assertEquals(4000.0, changed.end.x, .001)
            assertEquals(1000.0, changed.end.y, .001)
            view.sendWorldPointer(MotionEvent.ACTION_DOWN, SketchPoint(0f, 0f))
            view.sendWorldPointer(MotionEvent.ACTION_MOVE, SketchPoint(-500f, 0f))
            view.sendWorldPointer(MotionEvent.ACTION_CANCEL, SketchPoint(-500f, 0f))
            assertEquals(changed, view.snapshotDocument().stairs[stair.id])
            assertTrue(view.undo())
            assertEquals(stair, view.snapshotDocument().stairs[stair.id])
        }
    }

    @Test fun straightenSelectedStairSnapsRotationAndUndoes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view = SketchView(instrumentation.targetContext)
            val stair = Stair("angled", origin = Vec2(200.0, 300.0), rotation = 37.0, shape = StairShape.RETURN)
            view.restoreDocument(SketchDocument(stairs = mapOf(stair.id to stair)))
            view.setMode(SketchMode.SELECT)
            assertFalse(view.straightenSelectedStair())
            view.selectEntity(Selection.Stair(stair.id))
            assertTrue(view.straightenSelectedStair())
            val straight = view.snapshotDocument().stairs.getValue(stair.id)
            assertEquals(stair.origin, straight.origin)
            assertEquals(0.0, straight.rotation, 1e-9)
            assertEquals(stair.copy(rotation = 0.0), straight)
            assertFalse(view.straightenSelectedStair())
            assertTrue(view.undo())
            assertEquals(stair, view.snapshotDocument().stairs.getValue(stair.id))
        }
    }

    @Test fun placeEditMoveCancelDeleteUndoAndReopenStair() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val view = SketchView(context)
            fun tap(point: SketchPoint) {
                view.sendWorldPointer(MotionEvent.ACTION_DOWN,point)
                view.sendWorldPointer(MotionEvent.ACTION_UP,point)
            }
            view.setMode(SketchMode.STAIR)
            view.placementStair = Stair("placement",shape = StairShape.RETURN)
            view.sendWorldPointer(MotionEvent.ACTION_DOWN, SketchPoint(0f, 0f))
            view.sendWorldPointer(MotionEvent.ACTION_MOVE, SketchPoint(3000f, 0f))
            assertTrue(view.snapshotDocument().stairs.isEmpty())
            view.sendWorldPointer(MotionEvent.ACTION_UP, SketchPoint(3000f, 0f))
            val original = view.snapshotDocument().stairs.values.single()
            view.setMode(SketchMode.SELECT)
            tap(SketchPoint(1500f,0f))
            assertEquals(Selection.Stair(original.id),view.editorState().selection)
            val updated = original.copy(direction = StairDirection.DOWN,mirrored = true,rotation = 15.0)
            assertTrue(view.setStair(updated))
            view.sendWorldPointer(MotionEvent.ACTION_DOWN,SketchPoint(1500f,0f))
            view.sendWorldPointer(MotionEvent.ACTION_MOVE,SketchPoint(2000f,300f))
            view.sendWorldPointer(MotionEvent.ACTION_CANCEL,SketchPoint(2000f,300f))
            assertEquals(updated,view.snapshotDocument().stairs[original.id])
            assertTrue(view.deleteSelected()); assertTrue(view.snapshotDocument().stairs.isEmpty())
            assertTrue(view.undo()); assertEquals(updated,view.snapshotDocument().stairs[original.id])
            val services = ProjectServices.get(context)
            val project = runBlocking { services.createSketch("Stair fixture").await() }
            try {
                val document = view.snapshotDocument()
                runBlocking {
                    services.saveSketch(project.manifest.projectId, document).await()
                    services.flush().await()
                    val restored = services.loadSketch(project.manifest.projectId).await()!!
                    assertEquals(updated, restored.sketch.stairs.values.single())
                }
            } finally {
                runBlocking { services.delete(project.manifest.projectId).await() }
            }
            assertTrue(view.undo()); assertEquals(original,view.snapshotDocument().stairs[original.id])
            assertTrue(view.undo()); assertTrue(view.snapshotDocument().stairs.isEmpty())
        }
    }
}
