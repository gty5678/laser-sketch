package com.example.boschlaser.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.rememberTextMeasurer
import com.example.boschlaser.platform.androidSketchDrawingStyle
import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.PlacementSettings
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.formatSketchMillimeters
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.boschlaser.ProjectServices
import com.example.boschlaser.platform.AndroidPhotoCodec
import com.example.boschlaser.platform.renderAnnotationPreview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lifecycle, bitmap ownership and Android thumbnail decoding stay in the Android host. */
@Composable
internal fun AndroidProjectList(
    services: ProjectServices,
    filter: ProjectFilter,
    labels: ProjectLabels,
    updatedLabel: (Long) -> String,
    onOpen: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: (String) -> Unit,
    onExport: (String) -> Unit,
) {
    val catalog by services.projects.collectAsStateWithLifecycle()
    val projects = projectCatalogProjection(catalog, filter)
    val cards = projects.map { entry -> ProjectCardState(entry.info.id, entry.info.name,
        updatedLabel(entry.info.updatedAt), entry.hasSketch, entry.photoAssetIds) }
    ProjectScreen(cards, labels, onOpen, onRename, onDelete, onExport) { card ->
        val project = projects.first { it.info.id == card.id }
        val assetId = if (project.hasSketch) null else project.photoAssetIds.firstOrNull()
        val contentKey = if (assetId == null) "sketch:${card.id}:${project.info.updatedAt}"
        else "photo:${card.id}:${project.info.updatedAt}:$assetId"
        ProjectThumbnail(services, card.id, project.info.updatedAt, assetId, card.name, contentKey)
    }
}

@Composable
private fun ProjectThumbnail(services: ProjectServices, id: String, updatedAt: Long, assetId: String?,
    description: String, contentKey: String) {
    if (assetId == null) {
        SketchProjectThumbnail(services, id, updatedAt, description, contentKey)
        return
    }
    val context = LocalContext.current
    val targetSize = with(LocalDensity.current) { 180.dp.roundToPx() }
    var bitmap by remember(context, id, updatedAt, assetId, targetSize, contentKey) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(context, id, updatedAt, assetId, targetSize, contentKey) {
        var rendered: Bitmap? = null
        try {
            val (document, bytes) = services.loadPhotoPreview(id, assetId) ?: return@LaunchedEffect
            withContext(Dispatchers.Default) {
                val source = AndroidPhotoCodec.decode(bytes, targetSize * 2) ?: return@withContext
                try { rendered = renderAnnotationPreview(context, source, document, targetSize) }
                finally { source.recycle() }
            }
            bitmap = rendered
            rendered = null
        }
        catch (failure: CancellationException) { throw failure }
        catch (_: Exception) { /* A preview can be unavailable while the project remains listed. */ }
        finally { rendered?.recycle() }
    }
    DisposableEffect(context, id, updatedAt, assetId, targetSize, contentKey) {
        onDispose { bitmap?.recycle() }
    }
    bitmap?.let { Image(it.asImageBitmap(), contentDescription = description, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

/** Render directly from the saved sketch at the actual display resolution. */
@Composable
private fun SketchProjectThumbnail(services: ProjectServices, id: String, updatedAt: Long, description: String, contentKey: String) {
    var document by remember(services, id, updatedAt, contentKey) { mutableStateOf<SketchDocument?>(null) }
    LaunchedEffect(services, id, updatedAt, contentKey) {
        try { document = services.loadSketchPreview(id)?.let(::sketchThumbnailDocument) }
        catch (failure: CancellationException) { throw failure }
        catch (_: Exception) { /* A preview can be unavailable while the project remains listed. */ }
    }
    val context = LocalContext.current
    val density = LocalDensity.current
    val style = remember(context, density) { androidSketchDrawingStyle(context, density, 0f) }
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = description }) {
        drawRect(Color.White)
        document?.let { sketch ->
            val dimensions = Vec2(size.width.toDouble(), size.height.toDouble())
            drawSketchScene(sketch, EditorState(), PlacementSettings(), sketchThumbnailViewport(sketch, dimensions),
                dimensions, style, sketchThumbnailSceneOptions(), measurer, ::formatSketchMillimeters)
        }
    }
}
