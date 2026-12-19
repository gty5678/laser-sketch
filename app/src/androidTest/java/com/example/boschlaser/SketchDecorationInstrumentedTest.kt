package com.example.boschlaser

import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SketchDecorationInstrumentedTest {
    @get:org.junit.Rule val foregroundHost: org.junit.rules.TestRule = ForegroundTestHostRule()

    @Test fun placeMirrorRotateDeleteUndoAndReopenThroughAndroidHost() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val view = SketchView(context)
            view.placementDecoration = Decoration("placement",DecorationKind.SOFA)
            view.setMode(SketchMode.DECORATION)
            view.sendWorldPointer(MotionEvent.ACTION_DOWN,SketchPoint(0f,0f))
            assertTrue(view.snapshotDocument().decorations.isEmpty())
            view.sendWorldPointer(MotionEvent.ACTION_UP,SketchPoint(0f,0f))
            val placed = view.snapshotDocument().decorations.values.single()
            view.setMode(SketchMode.SELECT)
            view.selectEntity(Selection.Decoration(placed.id))
            val changed = placed.copy(rotation = 90.0,mirrorX = true,mirrorY = true)
            assertTrue(view.setDecoration(changed))
            val services = ProjectServices.get(context)
            val project = runBlocking { services.createSketch("Decoration fixture").await() }
            try {
                val document = view.snapshotDocument()
                runBlocking {
                    services.saveSketch(project.manifest.projectId, document).await()
                    services.flush().await()
                    val restored = services.loadSketch(project.manifest.projectId).await()!!
                    assertEquals(changed, restored.sketch.decorations.values.single())
                }
            } finally {
                runBlocking { services.delete(project.manifest.projectId).await() }
            }
            assertTrue(view.deleteSelected()); assertTrue(view.snapshotDocument().decorations.isEmpty())
            assertTrue(view.undo()); assertEquals(changed,view.snapshotDocument().decorations[placed.id])
            assertTrue(view.undo()); assertEquals(placed,view.snapshotDocument().decorations[placed.id])
            assertTrue(view.undo()); assertTrue(view.snapshotDocument().decorations.isEmpty())
        }
    }
}
