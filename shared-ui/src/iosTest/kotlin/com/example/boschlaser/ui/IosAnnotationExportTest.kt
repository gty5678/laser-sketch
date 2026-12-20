package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.example.boschlaser.shared.annotation.AnnotationDocument
import com.example.boschlaser.shared.annotation.DimensionAnnotation
import com.example.boschlaser.shared.annotation.PhotoPoint
import com.example.boschlaser.shared.geometry.Vec2
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class IosAnnotationExportTest {
    private val style = AnnotationSceneStyle(
        AnnotationControlStyle(Color.Blue, Color.White, Color.Red),
        Color(0xE1FFFFFF), Color.Green)
    private val labels = AnnotationSceneLabels("text", { it })
    private val painter = object : AnnotationTextPainter {
        override fun measure(text: String, fontSizePx: Double) = AnnotationTextMetrics(fontSizePx * text.length / 2, fontSizePx, fontSizePx / 4)
        override fun draw(scope: DrawScope, text: String, fontSizePx: Double, colorArgb: Int, baselineCenter: Vec2) = Unit
    }

    private fun source(): ImageBitmap {
        val width = 100
        val height = 60
        val bytes = ByteArray(width * height * 4)
        fun set(x: Int, y: Int, r: Int, g: Int, b: Int) {
            val i = (y * width + x) * 4
            bytes[i] = r.toByte(); bytes[i + 1] = g.toByte(); bytes[i + 2] = b.toByte(); bytes[i + 3] = 255.toByte()
        }
        for (y in 0 until height) for (x in 0 until width) {
            when {
                x < width / 2 && y < height / 2 -> set(x, y, 255, 0, 0)
                x >= width / 2 && y < height / 2 -> set(x, y, 0, 255, 0)
                x < width / 2 -> set(x, y, 0, 0, 255)
                else -> set(x, y, 255, 255, 0)
            }
        }
        return Image.makeRaster(ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE), bytes, width * 4)
            .toComposeImageBitmap()
    }

    private fun argb(pixels: IntArray, width: Int, x: Int, y: Int): Int = pixels[y * width + x]

    @Test fun formalExportKeepsDecodedSourcePixelsAndResolutionWhileDrawingConfirmedAnnotation() {
        val input = source()
        val document = AnnotationDocument(
            annotations = mapOf("dimension" to DimensionAnnotation("dimension",
                PhotoPoint(0.25, 0.5), PhotoPoint(0.75, 0.5), "", 0xFFFF0000.toInt())),
            photoAssetId = "asset")
        val bytes = renderAnnotatedPhotoExport(input, document, style, painter, labels)
        val decoded = Image.makeFromEncoded(bytes).toComposeImageBitmap()
        assertEquals(input.width, decoded.width)
        assertEquals(input.height, decoded.height)
        val sourcePixels = IntArray(input.width * input.height)
        val outputPixels = IntArray(decoded.width * decoded.height)
        input.readPixels(sourcePixels)
        decoded.readPixels(outputPixels)
        // Far corners away from the center dimension line must be opaque and identical to the source.
        for ((x, y) in listOf(2 to 2, input.width - 3 to 2, 2 to input.height - 3, input.width - 3 to input.height - 3)) {
            val pixel = argb(outputPixels, input.width, x, y)
            assertEquals(255, (pixel ushr 24) and 255, "corner ($x,$y) must stay opaque")
            assertEquals(argb(sourcePixels, input.width, x, y), pixel, "corner ($x,$y) must preserve source pixels")
        }
        // The central confirmed dimension line changes pixels over the otherwise opaque source.
        var changed = 0
        for (x in 4 until input.width - 4) {
            if (argb(outputPixels, input.width, x, input.height / 2) != argb(sourcePixels, input.width, x, input.height / 2)) changed++
        }
        assertTrue(changed > 4, "confirmed annotation must be visible over the source image")
        assertNotEquals(0, changed)
    }
}
