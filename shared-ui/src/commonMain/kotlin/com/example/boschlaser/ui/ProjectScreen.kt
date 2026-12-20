@file:OptIn(ExperimentalLayoutApi::class)

package com.example.boschlaser.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.floor
import kotlin.math.max

enum class ProjectLoadState { LOADING, LOADED, FAILED }

data class ProjectCardState(
    val id: String,
    val name: String,
    val updatedLabel: String,
    val hasSketch: Boolean = false,
    val photoAssetIds: List<String> = emptyList(),
)

data class ProjectLabels(
    val emptyTitle: String,
    val emptyAll: String,
    val emptySketchTitle: String,
    val emptySketch: String,
    val emptyPhotoTitle: String,
    val emptyPhoto: String,
    val showAll: String,
    val importAction: String,
    val loading: String,
    val loadFailedTitle: String,
    val loadFailed: String,
    val retry: String,
    val preview: String,
    val rename: String,
    val delete: String,
    val export: String,
    val more: String,
    val moreFor: String = more,
    val sketchBadge: String,
    val photoBadge: String,
)

/** Pure grid policy shared by tests and the lazy grid; card width never depends on item count. */
object ProjectGridPolicy {
    const val PagePaddingDp = 16f
    const val GapDp = 10f
    const val MinCardWidthDp = 156f
    const val MaxColumns = 5

    fun columns(availableWidthDp: Float, fontScale: Float): Int {
        val width = sanitize(availableWidthDp)
        val scale = if (fontScale.isFinite() && fontScale > 1f) fontScale else 1f
        val content = (width - PagePaddingDp * 2f).coerceAtLeast(1f)
        val minCard = MinCardWidthDp * scale
        return floor((content + GapDp) / (minCard + GapDp)).toInt().coerceIn(1, MaxColumns)
    }

    fun cardWidthDp(availableWidthDp: Float, fontScale: Float): Float {
        val width = sanitize(availableWidthDp)
        val content = (width - PagePaddingDp * 2f).coerceAtLeast(1f)
        val count = columns(width, fontScale)
        return ((content - GapDp * (count - 1)) / count).coerceAtLeast(1f)
    }

    fun rowCount(itemCount: Int, columns: Int): Int {
        if (itemCount <= 0) return 0
        val count = columns.coerceAtLeast(1)
        return (itemCount + count - 1) / count
    }

    private fun sanitize(value: Float): Float =
        if (!value.isFinite() || value <= 0f) 0f else max(0f, value)
}

data class ThumbnailCrop(val left: Float, val top: Float, val width: Float, val height: Float)

/** Aspect-fill center crop in source pixels; equal scale on both axes keeps circles round. */
fun thumbnailCoverCrop(imageWidth: Float, imageHeight: Float, viewWidth: Float, viewHeight: Float): ThumbnailCrop? {
    if (!imageWidth.isFinite() || !imageHeight.isFinite() || !viewWidth.isFinite() || !viewHeight.isFinite()) return null
    if (imageWidth < 1f || imageHeight < 1f || viewWidth <= 0f || viewHeight <= 0f) return null
    val imageRatio = imageWidth / imageHeight
    val viewRatio = viewWidth / viewHeight
    val cropWidth: Float
    val cropHeight: Float
    if (imageRatio > viewRatio) {
        cropHeight = imageHeight
        cropWidth = (imageHeight * viewRatio).coerceIn(1f, imageWidth)
    } else {
        cropWidth = imageWidth
        cropHeight = (imageWidth / viewRatio).coerceIn(1f, imageHeight)
    }
    return ThumbnailCrop((imageWidth - cropWidth) / 2f, (imageHeight - cropHeight) / 2f, cropWidth, cropHeight)
}

/** Project summary handed to HomeScreen so the lazy grid owns the only vertical scroll surface. */
data class HomeProjects(
    val cards: List<ProjectCardState>,
    val labels: ProjectLabels,
    val loadState: ProjectLoadState = ProjectLoadState.LOADED,
    val hasAnyProjects: Boolean = cards.isNotEmpty(),
    val onOpen: (String) -> Unit = {},
    val onRename: (String) -> Unit = {},
    val onDelete: (String) -> Unit = {},
    val onExport: (String) -> Unit = {},
    val onRetry: (() -> Unit)? = null,
    val thumbnail: @Composable (ProjectCardState) -> Unit = {},
)

/** Text is localized by the host; this screen never owns storage, platform images or an editor. */
@Composable
fun ProjectScreen(
    projects: List<ProjectCardState>,
    labels: ProjectLabels,
    onOpen: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: (String) -> Unit,
    onExport: (String) -> Unit,
    thumbnail: @Composable (ProjectCardState) -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
    filter: ProjectFilter = ProjectFilter.ALL,
    loadState: ProjectLoadState = ProjectLoadState.LOADED,
    hasAnyProjects: Boolean = projects.isNotEmpty(),
    onFilterChange: ((ProjectFilter) -> Unit)? = null,
    onImport: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    gridState: LazyGridState = rememberLazyGridState(),
) {
    ProjectGrid(modifier, filter, gridState) {
        projectGridItems(
            projects = projects,
            labels = labels,
            loadState = loadState,
            hasAnyProjects = hasAnyProjects,
            filter = filter,
            onOpen = onOpen,
            onRename = onRename,
            onDelete = onDelete,
            onExport = onExport,
            thumbnail = thumbnail,
            onFilterChange = onFilterChange,
            onImport = onImport,
            onRetry = onRetry,
        )
    }
}

/** The single vertical lazy grid; headers may be inserted as full-span items by the host. */
@Composable
internal fun ProjectGrid(
    modifier: Modifier,
    filter: ProjectFilter,
    gridState: LazyGridState = rememberLazyGridState(),
    gridContent: LazyGridScope.() -> Unit,
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val columns = ProjectGridPolicy.columns(maxWidth.value, density.fontScale)
        var scrollFilter by rememberSaveable { mutableStateOf(filter.name) }
        LaunchedEffect(filter) {
            if (scrollFilter != filter.name) {
                scrollFilter = filter.name
                gridState.scrollToItem(0)
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = Modifier.fillMaxSize().testTag("project-grid"),
            contentPadding = PaddingValues(
                start = UiTokens.Sizes.pagePadding,
                end = UiTokens.Sizes.pagePadding,
                top = UiTokens.Spacing.medium,
                bottom = UiTokens.Spacing.large,
            ),
            horizontalArrangement = Arrangement.spacedBy(UiTokens.Sizes.gridGap),
            verticalArrangement = Arrangement.spacedBy(UiTokens.Spacing.medium),
            content = gridContent,
        )
    }
}

internal fun LazyGridScope.fullSpanItem(key: Any, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

/** One projection of the host-owned catalog, rendered as lazy cards or a real state message. */
internal fun LazyGridScope.projectGridItems(
    projects: List<ProjectCardState>,
    labels: ProjectLabels,
    loadState: ProjectLoadState,
    hasAnyProjects: Boolean,
    filter: ProjectFilter,
    onOpen: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: (String) -> Unit,
    onExport: (String) -> Unit,
    thumbnail: @Composable (ProjectCardState) -> Unit,
    onFilterChange: ((ProjectFilter) -> Unit)?,
    onImport: (() -> Unit)?,
    onRetry: (() -> Unit)? = null,
) {
    when {
        loadState == ProjectLoadState.LOADING -> fullSpanItem("projects-loading") { ProjectLoadingState(labels.loading) }
        projects.isEmpty() && loadState == ProjectLoadState.FAILED -> fullSpanItem("projects-failed") {
            val retry = labels.retry.takeIf { onRetry != null && it.isNotBlank() }
            ProjectEmptyState(
                icon = "placeholder",
                title = labels.loadFailedTitle,
                message = labels.loadFailed,
                actionLabel = retry,
                onAction = retry?.let { onRetry },
            )
        }
        projects.isEmpty() -> fullSpanItem("projects-empty") {
            val allEmpty = !hasAnyProjects || filter == ProjectFilter.ALL
            val icon = when {
                allEmpty -> "projects"
                filter == ProjectFilter.SKETCH -> "room"
                else -> "photo"
            }
            val title = when {
                allEmpty -> labels.emptyTitle
                filter == ProjectFilter.SKETCH -> labels.emptySketchTitle
                else -> labels.emptyPhotoTitle
            }
            val message = when {
                allEmpty -> labels.emptyAll
                filter == ProjectFilter.SKETCH -> labels.emptySketch
                else -> labels.emptyPhoto
            }
            val actionLabel = if (allEmpty) labels.importAction.takeIf { onImport != null && it.isNotBlank() }
            else labels.showAll.takeIf { onFilterChange != null && it.isNotBlank() }
            val actionIcon = if (allEmpty && actionLabel != null) "open" else null
            val action = if (allEmpty) onImport else onFilterChange?.let { change -> { change(ProjectFilter.ALL) } }
            ProjectEmptyState(icon, title, message, actionLabel = actionLabel, actionIcon = actionIcon, onAction = action)
        }
        else -> items(projects, key = { it.id }) { project ->
            ProjectCard(project, labels, onOpen, onRename, onDelete, onExport, thumbnail)
        }
    }
}

@Composable
private fun ProjectCard(
    project: ProjectCardState,
    labels: ProjectLabels,
    onOpen: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: (String) -> Unit,
    onExport: (String) -> Unit,
    thumbnail: @Composable (ProjectCardState) -> Unit,
) {
    var menuOpen by remember(project.id) { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("project-card-${project.id}"),
        shape = RoundedCornerShape(UiTokens.Sizes.corner),
        color = UiTokens.Surface,
        border = BorderStroke(1.dp, UiTokens.CardBorder),
        shadowElevation = 0.dp,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val thumbnailHeight = maxWidth * 3f / 4f
            // The whole card body is one accessible open action; the image is decorative (no duplicate name reading).
            Column(
                Modifier.fillMaxWidth()
                    .clickable { onOpen(project.id) }
                    .semantics(mergeDescendants = true) { }
                    .testTag("project-card-open-${project.id}"),
            ) {
                Box(
                    Modifier.fillMaxWidth()
                        .aspectRatio(4f / 3f)
                        .background(UiTokens.CardPlaceholder)
                        .testTag("project-thumbnail-${project.id}"),
                ) { thumbnail(project) }
                Column(
                    Modifier.fillMaxWidth().padding(start = UiTokens.Spacing.medium, end = 48.dp, top = 10.dp),
                ) {
                    Text(
                        project.name,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = UiTokens.Type.cardTitle,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 20.sp,
                        ),
                        color = UiTokens.OnSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        project.updatedLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = UiTokens.Type.cardMeta),
                        color = UiTokens.SecondaryText,
                    )
                }
                val hasSketch = project.hasSketch
                val hasPhoto = project.photoAssetIds.isNotEmpty()
                if (hasSketch || hasPhoto) {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(
                            start = UiTokens.Spacing.medium,
                            end = UiTokens.Spacing.medium,
                            top = 6.dp,
                            bottom = 10.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (hasSketch) ProjectTypeBadge("room", labels.sketchBadge)
                        if (hasPhoto) ProjectTypeBadge("photo", labels.photoBadge)
                    }
                } else {
                    Spacer(Modifier.height(10.dp))
                }
            }
            // The menu is a separate per-project control and never triggers open.
            Box(Modifier.align(Alignment.TopEnd).padding(top = thumbnailHeight)) {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.size(UiTokens.Sizes.touchTarget)
                        .testTag("project-menu-${project.id}")
                        .semantics { contentDescription = labels.moreDescription(project.name) },
                ) {
                    DrawingIcon("more_vert", Modifier.size(UiTokens.Sizes.iconMedium), tint = UiTokens.SecondaryText)
                }
                DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(labels.rename) }, onClick = {
                        menuOpen = false
                        onRename(project.id)
                    })
                    DropdownMenuItem(text = { Text(labels.delete) }, onClick = {
                        menuOpen = false
                        onDelete(project.id)
                    })
                    DropdownMenuItem(text = { Text(labels.export) }, onClick = {
                        menuOpen = false
                        onExport(project.id)
                    })
                }
            }
        }
    }
}

@Composable
private fun ProjectTypeBadge(icon: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        DrawingIcon(icon, Modifier.size(UiTokens.Sizes.badgeIcon), tint = UiTokens.SecondaryText)
        Text(
            label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = UiTokens.Type.badge),
            color = UiTokens.SecondaryText,
        )
    }
}

private fun ProjectLabels.moreDescription(projectName: String): String =
    if (moreFor.contains("%1\$s")) moreFor.replace("%1\$s", projectName) else moreFor.ifBlank { more }
