@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.boschlaser.ui

import kotlinx.coroutines.ensureActive

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.example.boschlaser.shared.editor.*
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import org.jetbrains.skia.Image
import org.jetbrains.skia.EncodedImageFormat
import platform.UIKit.UIImage
import platform.Foundation.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal fun iosTimeLabel(epochMillis: Long): String {
    val formatter = platform.Foundation.NSDateFormatter().apply {
        locale = platform.Foundation.NSLocale.currentLocale
        dateFormat = "HH:mm:ss"
    }
    return formatter.stringFromDate(platform.Foundation.NSDate.dateWithTimeIntervalSince1970(epochMillis / 1000.0))
}

internal fun iosUpdatedLabel(epochMillis: Long): String {
    val formatter = platform.Foundation.NSDateFormatter().apply {
        locale = platform.Foundation.NSLocale.currentLocale
        dateFormat = "yyyy-MM-dd HH:mm"
    }
    return formatter.stringFromDate(platform.Foundation.NSDate.dateWithTimeIntervalSince1970(epochMillis / 1000.0))
}

internal data class IosLocalSettingsUpdate(val grid: Double? = null, val zoom: Double? = null,
    val automatic: Boolean? = null, val annotationsVisible: Boolean? = null)

/** Only explicitly changed local settings are written; untouched exact values stay lossless. */
internal fun iosLocalSettingsUpdate(initialGridText: String, initialZoomText: String,
    initialAutomatic: Boolean, initialVisible: Boolean, gridText: String, zoomText: String,
    automatic: Boolean, visible: Boolean): IosLocalSettingsUpdate {
    val grid = requireNotNull(gridText.toDoubleOrNull()?.takeIf { it.isFinite() && it in 10.0..2000.0 })
    val zoom = requireNotNull(zoomText.toDoubleOrNull()?.takeIf { it.isFinite() && it in 1.0..8.0 })
    return IosLocalSettingsUpdate(
        grid = grid.takeIf { gridText != initialGridText },
        zoom = zoom.takeIf { zoomText != initialZoomText },
        automatic = automatic.takeIf { it != initialAutomatic },
        annotationsVisible = visible.takeIf { it != initialVisible },
    )
}

internal fun millimeters(value: Double): String = label("length_mm").replace("%s", decimal(value))
internal fun decimal(value: Double): String = formatNumber(value, 1, 0)
internal fun fixedDecimal(value: Double, places: Int): String = formatNumber(value, places, places)
private fun formatNumber(value: Double, maximum: Int, minimum: Int): String {
    require(value.isFinite())
    val formatter = NSNumberFormatter().apply {
        locale = NSLocale("en_US_POSIX")
        numberStyle = NSNumberFormatterDecimalStyle
        usesGroupingSeparator = false
        maximumFractionDigits = maximum.toULong()
        minimumFractionDigits = minimum.toULong()
        roundingMode = NSNumberFormatterRoundHalfUp
    }
    return checkNotNull(formatter.stringFromNumber(NSNumber(double = value)))
}

internal fun iosWallControlStyles(colors: androidx.compose.material3.ColorScheme, density: Float):
    Pair<WallControlDrawingStyle, WallControlDrawingStyle> {
    val controls = ControlDrawingStyle(colors.primary, colors.primary.copy(alpha = .2f))
    val dashed = PathEffect.dashPathEffect(floatArrayOf(8f * density, 5f * density))
    return WallControlDrawingStyle(colors.outline, 1f, dashed, controls) to
        WallControlDrawingStyle(colors.primary, 2f, null, controls)
}

@Composable
internal fun iosSketchStyle(): SketchSceneStyle {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current.density
    return remember(colors, density) {
        val (normalControls, selectedControls) = iosWallControlStyles(colors, density)
        SketchSceneStyle(GridDrawingStyle(colors.outlineVariant, 1f, colors.outline, 1f),
            WallDrawingStyle(androidx.compose.ui.graphics.Color(0xFF555555), colors.onSurface, 2f),
            WallDrawingStyle(colors.primaryContainer, colors.primary, 2f),
            OpeningDrawingStyle(colors.onSurface, 2f, colors.onSurface, 2f),
            OpeningDrawingStyle(colors.primary, 3f, colors.primary, 2f),
            ColumnDrawingStyle(colors.secondaryContainer, colors.primary, 2f, colors.primary, colors.primaryContainer, 8f),
            normalControls, selectedControls,
            TextStyle(color = colors.onSurface, fontSize = 12.sp), colors.primary, 2f, 20.0,
            invalidDimensionLabel = label("invalid_dimension"), stairUpLabel = label("stair_up"), stairDownLabel = label("stair_down"),
            fixedReferenceLabel = label("fixed_reference"), movingReferenceLabel = label("moving_reference"),
            openRoomLabel = label("room_open_label"), duplicateRoomLabel = label("room_duplicate_label"),
            drawingScaleLabel = label("scale_bar_scale"),
            note = NoteDrawingStyle(
                text = TextStyle(color = colors.onSurface),
                background = colors.surface, border = colors.outline, leader = colors.onSurface, selected = colors.primary,
                selectedWidthPx = 2.5f * density,
                hitPaddingPx = 6f * density, leaderHitPx = 14f * density, tipHitPx = 18f * density,
            ),
            linework = LineworkDrawingStyle(
                planColor = colors.onSurface,
                ceilingColor = colors.primary.copy(alpha = 0.85f),
                planWidthPx = 2f,
                ceilingWidthPx = 1.5f,
                selectedWidthPx = 4f,
                dashOnPx = 9f,
                dashOffPx = 6f,
                dashDotOnPx = 10f,
                dashDotGapPx = 4f,
                dashDotLengthPx = 2f,
            ),
        )
    }
}

internal fun decodePhoto(bytes: ByteArray, maximumDimension: Int = 4096): ImageBitmap {
    val photo = checkNotNull(UIImage.imageWithData(bytes.nsData()))
    return Image.makeFromEncoded(normalizedPhoto(photo, maximumDimension.toDouble())).toComposeImageBitmap()
}
internal fun png(bitmap: ImageBitmap): ByteArray = checkNotNull(Image.makeFromBitmap(bitmap.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)).bytes

@Composable
internal fun IosProjectThumbnail(project: Project, store: IosProjectStore) {
    val style = iosSketchStyle()
    val sketch = remember(project.sketch) { sketchThumbnailDocument(project.sketch) }
    val measurer = rememberTextMeasurer()
    val contentSketch = sketch.hasGeometry
    val assetId = if (contentSketch) null else project.annotations.keys.firstOrNull()
    if (assetId != null) {
        // Identity key resets decoded state on content change; a layout change alone never re-decodes.
        key(project.manifest.projectId, project.manifest.updatedAt, "photo", assetId) {
            val slot = remember { ThumbnailSlot<ImageBitmap>() }
            val photo by produceState<ImageBitmap?>(null) {
                val token = slot.start()
                val loaded = withContext(Dispatchers.Default) {
                    try { decodePhoto(store.asset(project, assetId), 512) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { null }
                }
                if (slot.complete(token, loaded)) value = loaded
            }
            val image = photo
            if (image == null) {
                ProjectThumbnailPlaceholder(Modifier.fillMaxSize())
            } else {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(Color.White)
                    drawCroppedPhoto(image)
                }
            }
        }
        return
    }
    if (!contentSketch) {
        ProjectThumbnailPlaceholder(Modifier.fillMaxSize())
        return
    }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color.White)
        val dimensions = Vec2(size.width.toDouble(), size.height.toDouble())
        drawSketchScene(sketch, EditorState(), PlacementSettings(), sketchThumbnailViewport(sketch, dimensions),
            dimensions, style, sketchThumbnailSceneOptions(), measurer, ::millimeters)
    }
}

/** Aspect-fill center crop keeps project photos proportional inside every card size. */
private fun DrawScope.drawCroppedPhoto(image: ImageBitmap) {
    if (image.width <= 0 || image.height <= 0 || size.width <= 0f || size.height <= 0f) return
    val crop = thumbnailCoverCrop(image.width.toFloat(), image.height.toFloat(), size.width, size.height) ?: return
    drawImage(
        image,
        srcOffset = IntOffset(crop.left.roundToInt(), crop.top.roundToInt()),
        srcSize = IntSize(crop.width.roundToInt().coerceAtLeast(1), crop.height.roundToInt().coerceAtLeast(1)),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
        filterQuality = FilterQuality.Medium,
    )
}

internal fun sketchPng(document: SketchDocument, style: SketchSceneStyle, measurer: TextMeasurer,
    lighting: com.example.boschlaser.shared.geometry.PlanLighting = com.example.boschlaser.shared.geometry.PlanLighting(),
    showCeilingShadow: Boolean = true): ByteArray {
    val bitmap = ImageBitmap(2000, 2000)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(2000f, 2000f)) {
        val sizePx = Vec2(2000.0, 2000.0)
        drawSketchScene(document, EditorState(), PlacementSettings(), sketchExportViewport(document, sizePx, lighting, showCeilingShadow), sizePx, style,
            SketchSceneOptions(100.0, showGrid = false, showSelection = false, rotationHandleOffsetPx = 0.0, lighting = lighting,
                cullSmallText = false, showScaleBar = false, showCeilingShadow = showCeilingShadow), measurer, ::millimeters)
    }
    return png(bitmap)
}

@Composable
internal fun rememberIosTextPainter(): AnnotationTextPainter {
    val measurer = rememberTextMeasurer(cacheSize = 128)
    val density = LocalDensity.current
    return remember(measurer, density) { object : AnnotationTextPainter {
        private fun layout(text: String, size: Double) = measurer.measure(text.replace('\n', ' ').replace('\r', ' '),
            TextStyle(fontSize = (size / density.density / density.fontScale).sp, fontWeight = FontWeight.Bold), softWrap = false, maxLines = 1)
        override fun measure(text: String, fontSizePx: Double): AnnotationTextMetrics {
            val result = layout(text, fontSizePx)
            return AnnotationTextMetrics(result.size.width.toDouble(), -result.firstBaseline.toDouble(), result.size.height - result.firstBaseline.toDouble())
        }
        override fun draw(scope: DrawScope, text: String, fontSizePx: Double, colorArgb: Int, baselineCenter: Vec2) {
            val result = layout(text, fontSizePx)
            with(scope) { drawText(result, Color(colorArgb), topLeft = Offset((baselineCenter.x - result.size.width / 2).toFloat(),
                (baselineCenter.y - result.firstBaseline).toFloat())) }
        }
    } }
}

internal suspend fun correctedIosPhoto(image: androidx.compose.ui.graphics.ImageBitmap, settings: com.example.boschlaser.shared.annotation.PhotoCorrection, maximum: Int): androidx.compose.ui.graphics.ImageBitmap {
    val context = kotlinx.coroutines.currentCoroutineContext()
    val pixels = IntArray(image.width * image.height)
    image.readPixels(pixels)
    val result = com.example.boschlaser.shared.annotation.correctPhoto(pixels, image.width, image.height, settings, maximum, checkCancelled = { context.ensureActive() })
    val bytes = ByteArray(result.pixels.size * 4)
    result.pixels.forEachIndexed { index, color ->
        bytes[index * 4] = (color ushr 16).toByte()
        bytes[index * 4 + 1] = (color ushr 8).toByte()
        bytes[index * 4 + 2] = color.toByte()
        bytes[index * 4 + 3] = 255.toByte()
    }
    return org.jetbrains.skia.Image.makeRaster(org.jetbrains.skia.ImageInfo(result.width, result.height,
        org.jetbrains.skia.ColorType.RGBA_8888, org.jetbrains.skia.ColorAlphaType.OPAQUE), bytes, result.width * 4).toComposeImageBitmap()
}
