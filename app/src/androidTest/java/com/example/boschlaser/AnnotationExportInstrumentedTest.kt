package com.example.boschlaser

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.boschlaser.shared.annotation.AnnotationDocument
import com.example.boschlaser.shared.annotation.AnnotationMode
import com.example.boschlaser.shared.annotation.DimensionAnnotation
import com.example.boschlaser.shared.annotation.PhotoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnnotationExportInstrumentedTest {
    @Test fun exportKeepsFullSourceAndConfirmedDocumentButNeverAnActiveDragPreview() {
        if (Looper.myLooper() == null) Looper.prepare()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        for (y in 0 until 400) for (x in 0 until 400) {
            source.setPixel(x, y, when {
                x < 200 && y < 200 -> Color.RED
                x >= 200 && y < 200 -> Color.GREEN
                x < 200 -> Color.BLUE
                else -> Color.YELLOW
            })
        }
        val view = ImageAnnotationView(context)
        val dimension = DimensionAnnotation("dim", PhotoPoint(.2, .25), PhotoPoint(.8, .25), "", Color.BLACK)
        try {
            view.setBitmap(source)
            view.restoreDocument(AnnotationDocument(mapOf(dimension.id to dimension)))
            view.layout(0, 0, 400, 400)
            view.setMode(AnnotationMode.MOVE)
            fun touch(action: Int, x: Float, y: Float) {
                val event = MotionEvent.obtain(0, 0, action, x, y, 0)
                try { view.onTouchEvent(event) } finally { event.recycle() }
            }
            // Select the confirmed dimension, then drag it into an unconfirmed preview lower on the photo.
            val start = view.photoToScreen(PhotoPoint(.5, .25))
            touch(MotionEvent.ACTION_DOWN, start.x, start.y)
            touch(MotionEvent.ACTION_UP, start.x, start.y)
            touch(MotionEvent.ACTION_DOWN, start.x, start.y)
            touch(MotionEvent.ACTION_MOVE, start.x, start.y + 160f)
            val exported = view.exportBitmap()!!
            try {
                assertEquals(400, exported.width)
                assertEquals(400, exported.height)
                for ((x, y, expected) in listOf(
                    Triple(20, 20, Color.RED), Triple(380, 20, Color.GREEN),
                    Triple(20, 380, Color.BLUE), Triple(380, 380, Color.YELLOW))) {
                    assertEquals("source corner $x,$y", expected, exported.getPixel(x, y))
                }
                // Confirmed dimension stays at its original row; dragged preview is excluded.
                assertEquals(Color.BLACK, exported.getPixel(200, 100))
                assertEquals(Color.YELLOW, exported.getPixel(200, 260))
            } finally { exported.recycle() }
            touch(MotionEvent.ACTION_CANCEL, start.x, start.y + 160f)
        } finally {
            source.recycle()
        }
    }
}
