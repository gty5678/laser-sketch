package com.example.boschlaser

import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.boschlaser.shared.geometry.RoomEdit
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.RoomUnit
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SketchRoomInstrumentedTest {
    @get:Rule val foregroundHost: TestRule = ForegroundTestHostRule()

    @Test fun roomTapCalculatesQuantitiesAndLabelSurvivesRestore() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val view = SketchView(context)
            val corners = listOf(Vec2(0.0, 0.0), Vec2(4000.0, 0.0), Vec2(4000.0, 3000.0), Vec2(0.0, 3000.0))
            val walls = corners.indices.associate { index ->
                val id = index.toString()
                id to Wall(id, corners[index], corners[(index + 1) % corners.size], 200.0)
            }
            view.restoreDocument(SketchDocument(walls = walls))
            view.setMode(SketchMode.ROOM)
            var target: RoomEdit? = null
            view.onRoomRequested = { target = it }
            val center = SketchPoint(2000f, 1500f)
            view.sendWorldPointer(MotionEvent.ACTION_DOWN, center)
            view.sendWorldPointer(MotionEvent.ACTION_UP, center)
            assertNull(target)
            val room = view.roomQuantities().single()
            val defaultName = view.resources.getString(R.string.room_default_name, 1)
            assertEquals(defaultName, room.label.name)
            assertEquals(10.64, checkNotNull(room.region).areaSquareMeters, .000001)
            view.setMode(SketchMode.SELECT)
            view.sendWorldPointer(MotionEvent.ACTION_DOWN, center)
            view.sendWorldPointer(MotionEvent.ACTION_UP, center)
            assertEquals(defaultName, view.selectedRoom()?.label?.name)
            assertTrue(view.saveRoom(checkNotNull(view.selectedRoom()), "Study", RoomUnit.CENTIMETERS))
            val moved = SketchPoint(2400f, 1800f)
            view.sendWorldPointer(MotionEvent.ACTION_DOWN, center)
            view.sendWorldPointer(MotionEvent.ACTION_MOVE, moved)
            view.sendWorldPointer(MotionEvent.ACTION_UP, moved)
            val anchor = checkNotNull(view.selectedRoom()).anchor
            assertEquals(2400.0, anchor.x, .001)
            assertEquals(1800.0, anchor.y, .001)
            val document = view.snapshotDocument()
            assertTrue(view.undo())
            assertTrue(view.undo())
            assertTrue(view.undo())
            assertTrue(view.snapshotDocument().rooms.isEmpty())

            val services = ProjectServices.get(context)
            val project = runBlocking { services.createSketch("Room fixture").await() }
            try {
                val restoredDocument = runBlocking {
                    services.saveSketch(project.manifest.projectId, document).await()
                    services.flush().await()
                    services.loadSketch(project.manifest.projectId).await()!!.sketch
                }
                view.restoreDocument(restoredDocument)
                val restored = view.roomQuantities().single()
                assertEquals("Study", restored.label.name)
                assertEquals(RoomUnit.CENTIMETERS, restored.label.unit)
                assertEquals(anchor, restored.label.anchor)
                assertEquals(13.2, checkNotNull(restored.region).perimeterMeters, .000001)
            } finally {
                runBlocking { services.delete(project.manifest.projectId).await() }
            }
        }
    }
}
