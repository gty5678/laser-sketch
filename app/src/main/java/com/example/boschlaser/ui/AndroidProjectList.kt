package com.example.boschlaser.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.boschlaser.ProjectServices
import com.example.boschlaser.formatSketchMillimeters
import com.example.boschlaser.platform.AndroidPhotoCodec
import com.example.boschlaser.platform.androidSketchDrawingStyle
import com.example.boschlaser.platform.renderAnnotationPreview
import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.PlacementSettings
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.storage.ProjectCatalogEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class AndroidProjectListState(
    val cards: List<ProjectCardState>,
    val entries: Map<String, ProjectCatalogEntry>,
    val loadState: ProjectLoadState,
    val hasAnyProjects: Boolean,
)

/** Lifecycle, bitmap ownership and Android thumbnail decoding stay in the Android host. */
@Composable
internal fun rememberAndroidProjectListState(
    services: ProjectServices,
    filter: ProjectFilter,
    updatedLabel: (Long) -> String,
): AndroidProjectListState {
    val catalog by services.projects.collectAsStateWithLifecycle()
    val loadState by services.projectsLoadState.collectAsStateWithLifecycle()
    val projects = remember(catalog, filter) { projectCatalogProjection(catalog, filter) }
    val cards = projects.map { entry ->
        ProjectCardState(entry.info.id, entry.info.name, updatedLabel(entry.info.updatedAt),
            entry.hasSketch, entry.photoAssetIds)
    }
    return AndroidProjectListState(
        cards = cards,
        entries = projects.associateBy { it.info.id },
        loadState = loadState,
        hasAnyProjects = catalog.isNotEmpty(),
    )
}

@Composable
internal fun AndroidProjectThumbnail(services: ProjectServices, entry: ProjectCatalogEntry) {
    val id = entry.info.id
    val updatedAt = entry.info.updatedAt
    val assetId = if (entry.hasSketch) null else entry.photoAssetIds.firstOrNull()
    val contentKey = if (assetId == null) "sketch:$id:$updatedAt" else "photo:$id:$updatedAt:$assetId"
    if (assetId == null) {
        SketchProjectThumbnail(services, id, updatedAt, contentKey)
    } else {
        PhotoProjectThumbnail(services, id, updatedAt, assetId, contentKey)
    }
}

/** Standalone host wrapper; HomeScreen embeds the same grid items in its single lazy grid. */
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
    modifier: Modifier = Modifier,
) {
    val state = rememberAndroidProjectListState(services, filter, updatedLabel)
    ProjectScreen(
        projects = state.cards,
        labels = labels,
        onOpen = onOpen,
        onRename = onRename,
        onDelete = onDelete,
        onExport = onExport,
        thumbnail = { card ->
            state.entries[card.id]?.let { entry -> AndroidProjectThumbnail(services, entry) }
        },
        modifier = modifier,
        filter = filter,
        loadState = state.loadState,
        hasAnyProjects = state.hasAnyProjects,
    )
}

@Composable
private fun PhotoProjectThumbnail(services: ProjectServices, id: String, updatedAt: Long, assetId: String,
    contentKey: String) {
    val context = LocalContext.current
    val targetSize = with(LocalDensity.current) { 180.dp.roundToPx() }
    val slot = remember(context, id, updatedAt, assetId, targetSize, contentKey) { ThumbnailSlot<Bitmap>() }
    var bitmap by remember(context, id, updatedAt, assetId, targetSize, contentKey) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(context, id, updatedAt, assetId, targetSize, contentKey) {
        val token = slot.start()
        var rendered: Bitmap? = null
        try {
            val (document, bytes) = services.loadPhotoPreview(id, assetId) ?: return@LaunchedEffect
            withContext(Dispatchers.Default) {
                val source = AndroidPhotoCodec.decode(bytes, targetSize * 2) ?: return@withContext
                try { rendered = renderAnnotationPreview(context, source, document, targetSize) }
                finally { source.recycle() }
            }
            // A slow request that finishes after a newer one must not replace the newer preview.
            if (slot.complete(token, rendered)) {
                bitmap = rendered
                rendered = null
            }
        }
        catch (failure: CancellationException) { throw failure }
        catch (_: Exception) { /* A preview can be unavailable while the project remains listed. */ }
        finally { rendered?.recycle() }
    }
    DisposableEffect(context, id, updatedAt, assetId, targetSize, contentKey) {
        onDispose {
            slot.clear()
            bitmap?.recycle()
        }
    }
    val current = bitmap
    if (current != null) {
        Image(current.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop)
    } else {
        ProjectThumbnailPlaceholder(Modifier.fillMaxSize())
    }
}

/** Render directly from the saved sketch at the actual display resolution. */
@Composable
private fun SketchProjectThumbnail(services: ProjectServices, id: String, updatedAt: Long, contentKey: String) {
    var document by remember(services, id, updatedAt, contentKey) { mutableStateOf<SketchDocument?>(null) }
    LaunchedEffect(services, id, updatedAt, contentKey) {
        try { document = services.loadSketchPreview(id)?.let(::sketchThumbnailDocument) }
        catch (failure: CancellationException) { throw failure }
        catch (_: Exception) { /* A preview can be unavailable while the project remains listed. */ }
    }
    val sketch = document?.takeIf { it.hasGeometry }
    if (sketch == null) {
        ProjectThumbnailPlaceholder(Modifier.fillMaxSize())
        return
    }
    val context = LocalContext.current
    val density = LocalDensity.current
    val style = remember(context, density) { androidSketchDrawingStyle(context, density, 0f) }
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color.White)
        val dimensions = Vec2(size.width.toDouble(), size.height.toDouble())
        drawSketchScene(sketch, EditorState(), PlacementSettings(), sketchThumbnailViewport(sketch, dimensions),
            dimensions, style, sketchThumbnailSceneOptions(), measurer, ::formatSketchMillimeters)
    }
}
