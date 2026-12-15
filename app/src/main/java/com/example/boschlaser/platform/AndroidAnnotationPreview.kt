package com.example.boschlaser.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import com.example.boschlaser.R
import com.example.boschlaser.shared.annotation.AnnotationDocument
import com.example.boschlaser.ui.AnnotationControlStyle
import com.example.boschlaser.ui.AnnotationSceneLabels
import com.example.boschlaser.ui.AnnotationSceneState
import com.example.boschlaser.ui.AnnotationSceneStyle
import com.example.boschlaser.ui.PhotoDrawingViewport
import com.example.boschlaser.ui.drawAnnotationScene

internal fun renderAnnotationPreview(
    context: Context,
    source: Bitmap,
    document: AnnotationDocument,
    maxDimension: Int,
): Bitmap {
    require(maxDimension > 0)
    val factor = minOf(1f, maxDimension.toFloat() / maxOf(source.width, source.height))
    val width = maxOf(1, (source.width * factor).toInt())
    val height = maxOf(1, (source.height * factor).toInt())
    val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(result)
        val rect = RectF(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawBitmap(source, null, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        val density = Density(context.resources.displayMetrics.density, context.resources.configuration.fontScale)
        val style = AnnotationSceneStyle(
            AnnotationControlStyle(Color.Transparent, Color.Transparent, Color.Transparent),
            Color(context.getColor(R.color.annotation_label_background)),
            Color(context.getColor(R.color.annotation_color_red)),
        )
        val labels = AnnotationSceneLabels(context.getString(R.string.annotation_text_placeholder)) {
            context.getString(R.string.annotation_angle_label, it)
        }
        AndroidCanvasDrawing().draw(canvas, density) {
            drawAnnotationScene(document, PhotoDrawingViewport(0.0, 0.0, width.toDouble(), height.toDouble()),
                width / 500.0, AnnotationSceneState(), style, AndroidAnnotationTextPainter(), labels,
                showControls = false, showPreviews = false)
        }
        return result
    } catch (failure: Throwable) {
        result.recycle()
        throw failure
    }
}
