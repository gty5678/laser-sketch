package com.example.boschlaser.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalFocusManager
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.annotation.FourPointCorrection
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*
import com.example.boschlaser.shared.annotation.PhotoCorrection
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate

data class PhotoCorrectionLabels(val title: String, val hint: String, val lens: String, val reset: String, val original: String, val apply: String, val error: String, val horizontal: String, val vertical: String, val rotation: String,
    val quad: String, val manual: String, val edit: String, val preview: String, val width: String, val height: String, val drag: String, val invalid: String, val dimensions: String)

private fun correctionValueText(value: Double): String {
    val rounded = kotlin.math.round(value * 100.0) / 100.0
    return if (rounded == 0.0) "0" else if (rounded == kotlin.math.floor(rounded)) rounded.toLong().toString() else rounded.toString()
}

@Composable
fun PhotoCorrectionScreen(image: ImageBitmap, labels: PhotoCorrectionLabels,
    render: suspend (PhotoCorrection, Int) -> ImageBitmap, onDone: suspend (PhotoCorrection?) -> Unit) {
    var settings by remember { mutableStateOf(PhotoCorrection()) }
    val initial = remember { listOf(Vec2(.15, .15), Vec2(.85, .15), Vec2(.85, .85), Vec2(.15, .85)) }
    var activeCorner by remember { mutableStateOf<Int?>(null) }
    var points by remember { mutableStateOf(initial) }
    var actualWidth by remember { mutableStateOf("") }
    var actualHeight by remember { mutableStateOf("") }
    var four by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    fun dimension(text: String) = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
    val w = dimension(actualWidth)
    val h = dimension(actualHeight)
    val ratio = if (w != null && h != null) w / h else null
    val candidate = FourPointCorrection(points, ratio)
    val problem = when {
        !four -> null
        (actualWidth.isNotBlank() || actualHeight.isNotBlank()) && ratio == null -> labels.dimensions
        !candidate.valid() -> labels.invalid
        else -> null
    }
    var rendered by remember { mutableStateOf(image) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var activeManualTab by remember { mutableIntStateOf(0) }
    fun update(next: PhotoCorrection) {
        if (next != settings) { ready = false; settings = next }
    }
    LaunchedEffect(image) {
        snapshotFlow { settings to dragging }.conflate().collect { (next, moving) ->
            try {
                val result = render(next, if (moving) 400 else 700)
                // A stale asynchronous result must never overwrite a newer settings request.
                if (settings != next || dragging != moving) return@collect
                rendered = result
                failed = false
                ready = next == settings
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (settings == next && dragging == moving) failed = true
            }
        }
    }
    val scope = rememberCoroutineScope()
    fun finish(value: PhotoCorrection?) { scope.launch {
        busy = true
        try { onDone(value) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true }
        finally { busy = false }
    } }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(labels.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(enabled = !busy, onClick = {
                focus.clearFocus()
                four = !four
                editing = four
                activeManualTab = 0
                update(PhotoCorrection())
            }) { Text(if (four) labels.manual else labels.quad) }
            if (four) Button(enabled = !busy && problem == null, onClick = {
                focus.clearFocus()
                if (editing) update(PhotoCorrection(quad = candidate))
                editing = !editing
            }) { Text(if (editing) labels.preview else labels.edit) }
        }
        val preview = if (editing || (four && !ready)) image else rendered
        val accent = if (problem == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        val colors = MaterialTheme.colorScheme
        Text(if (four) labels.drag else labels.hint, style = MaterialTheme.typography.bodySmall)
        Image(preview, contentDescription = labels.title, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().weight(1f).testTag("photo-correction-preview")
                .pointerInput(editing, busy, image.width, image.height) {
                    if (!editing || busy) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val scale = minOf(size.width.toFloat() / image.width, size.height.toFloat() / image.height)
                        val dx = image.width * scale
                        val dy = image.height * scale
                        if (dx <= 0 || dy <= 0) return@awaitEachGesture
                        fun distance(i: Int): Float {
                            val point = points[i]
                            return (down.position - Offset(size.width / 2f + (point.x.toFloat() - .5f) * dx,
                                size.height / 2f + (point.y.toFloat() - .5f) * dy)).getDistance()
                        }
                        val index = points.indices.minBy { distance(it) }
                        if (distance(index) > 40.dp.toPx()) return@awaitEachGesture
                        down.consume()
                        focus.clearFocus()
                        val origin = points[index]
                        activeCorner = index
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed) break
                                val delta = change.position - down.position
                                points = points.toMutableList().apply {
                                    this[index] = Vec2((origin.x + delta.x / dx).coerceIn(0.0, 1.0),
                                        (origin.y + delta.y / dy).coerceIn(0.0, 1.0))
                                }
                                change.consume()
                                if (change.changedToUpIgnoreConsumed()) break
                            }
                        } finally {
                            activeCorner = null
                        }
                    }
                }
                .drawWithCache {
                    // Match the centered, fitted image; keep guides level while the photo transforms.
                    val scale = minOf(size.width / preview.width, size.height / preview.height)
                    val width = preview.width * scale
                    val height = preview.height * scale
                    val left = (size.width - width) / 2f
                    val top = (size.height - height) / 2f
                    val outline = 3.dp.toPx()
                    val stroke = 1.dp.toPx()
                    onDrawWithContent {
                        drawContent()
                        if (editing) {
                            val handles = points.map { Offset(left + width * it.x.toFloat(), top + height * it.y.toFloat()) }
                            handles.forEachIndexed { i, point ->
                                val end = handles[(i + 1) % 4]
                                drawLine(Color.White, point, end, outline)
                                drawLine(accent, point, end, stroke)
                            }
                            for (point in handles) {
                                drawCircle(Color.White, 10.dp.toPx(), point)
                                drawCircle(accent, 8.dp.toPx(), point)
                                drawCircle(Color.White, 2.dp.toPx(), point)
                            }
                            activeCorner?.let { index ->
                                val point = handles[index]
                                val lens = cornerMagnifierLayout(
                                    Vec2(size.width.toDouble(), size.height.toDouble()), density.toDouble(),
                                    Vec2(point.x.toDouble(), point.y.toDouble())
                                ) ?: return@let
                                val style = PhotoMagnifierStyle(colors.surface, colors.outline, colors.primary,
                                    2.dp.toPx(), 1.dp.toPx(), 12.dp.toPx())
                                // Redraw only the photo, without the handles or connecting lines.
                                val content = this
                                drawPhotoMagnifier(lens, style) { content.drawContent() }
                            }
                            return@onDrawWithContent
                        }
                        for (fraction in listOf(0.25f, 0.5f, 0.75f)) {
                            val x = left + width * fraction
                            val y = top + height * fraction
                            val horizontalStart = Offset(left, y)
                            val horizontalEnd = Offset(left + width, y)
                            val verticalStart = Offset(x, top)
                            val verticalEnd = Offset(x, top + height)
                            drawLine(Color.Black.copy(alpha = 0.65f), horizontalStart, horizontalEnd, outline)
                            drawLine(Color.Black.copy(alpha = 0.65f), verticalStart, verticalEnd, outline)
                            drawLine(Color.White.copy(alpha = 0.85f), horizontalStart, horizontalEnd, stroke)
                            drawLine(Color.White.copy(alpha = 0.85f), verticalStart, verticalEnd, stroke)
                        }
                    }
                })
        if (editing) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                OutlinedTextField(actualWidth, { actualWidth = it }, Modifier.weight(1f).testTag("quad-width"),
                    label = { Text(labels.width) }, keyboardOptions = keyboard, singleLine = true)
                OutlinedTextField(actualHeight, { actualHeight = it }, Modifier.weight(1f).testTag("quad-height"),
                    label = { Text(labels.height) }, keyboardOptions = keyboard, singleLine = true)
            }
            if (problem != null) Text(problem, color = MaterialTheme.colorScheme.error)
        } else if (!four) {
            val tabs = listOf(labels.rotation, labels.horizontal, labels.vertical, labels.lens)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tabs.forEachIndexed { index, name ->
                    FilterChip(selected = activeManualTab == index, onClick = { activeManualTab = index },
                        label = { Text(name, maxLines = 1) },
                        modifier = Modifier.testTag("photo-correction-tab-$index"))
                }
            }
            val valueText = when (activeManualTab) {
                0 -> "${correctionValueText(settings.rotation)}°"
                1 -> correctionValueText(settings.horizontal)
                2 -> correctionValueText(settings.vertical)
                else -> correctionValueText(settings.lens)
            }
            Text("${tabs[activeManualTab]} · $valueText")
            when (activeManualTab) {
                0 -> Slider(settings.rotation.toFloat(), { dragging = true; update(settings.copy(rotation = it.toDouble())) },
                    onValueChangeFinished = { dragging = false }, valueRange = -45f..45f, enabled = !busy,
                    modifier = Modifier.testTag("photo-correction-rotation"))
                1 -> Slider(settings.horizontal.toFloat(), { dragging = true; update(settings.copy(horizontal = it.toDouble())) },
                    onValueChangeFinished = { dragging = false }, valueRange = -0.3f..0.3f, enabled = !busy,
                    modifier = Modifier.testTag("photo-correction-horizontal"))
                2 -> Slider(settings.vertical.toFloat(), { dragging = true; update(settings.copy(vertical = it.toDouble())) },
                    onValueChangeFinished = { dragging = false }, valueRange = -0.3f..0.3f, enabled = !busy,
                    modifier = Modifier.testTag("photo-correction-vertical"))
                else -> Slider(settings.lens.toFloat(), { dragging = true; update(settings.copy(lens = it.toDouble())) },
                    onValueChangeFinished = { dragging = false }, valueRange = -0.3f..0.3f, enabled = !busy,
                    modifier = Modifier.testTag("photo-correction-lens"))
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (failed) Text(labels.error, color = MaterialTheme.colorScheme.error)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(enabled = !busy, onClick = {
                points = initial
                actualWidth = ""
                actualHeight = ""
                editing = four
                update(PhotoCorrection())
            }) { Text(labels.reset) }
            TextButton(enabled = !busy, onClick = { finish(null) }) { Text(labels.original) }
            Button(enabled = !busy && !editing && ready && !failed, onClick = { finish(settings) }) { Text(labels.apply) }
        }
    }
}
