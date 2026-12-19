package com.example.boschlaser.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

data class ProjectCardState(
    val id: String,
    val name: String,
    val updatedLabel: String,
    val hasSketch: Boolean = false,
    val photoAssetIds: List<String> = emptyList(),
)
data class ProjectLabels(
    val empty: String,
    val actions: String,
    val rename: String,
    val delete: String,
    val export: String,
    val more: String,
    val sketchBadge: String,
    val photoBadge: String,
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
) {
    if (projects.isEmpty()) {
        Text(labels.empty, style = MaterialTheme.typography.bodySmall)
        return
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cardWidth = ((maxWidth - 10.dp) / 2).coerceAtMost(220.dp)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(projects, key = { it.id }) { project ->
                ProjectCard(project, labels, Modifier.width(cardWidth), onOpen, onRename, onDelete, onExport, thumbnail)
            }
        }
    }
}

@Composable
private fun ProjectCard(
    project: ProjectCardState,
    labels: ProjectLabels,
    modifier: Modifier,
    onOpen: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: (String) -> Unit,
    onExport: (String) -> Unit,
    thumbnail: @Composable (ProjectCardState) -> Unit,
) {
    var menuOpen by remember(project.id) { mutableStateOf(false) }
    Card(modifier.clickable { onOpen(project.id) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).testTag("project-thumbnail-${project.id}")) { thumbnail(project) }
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(project.updatedLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            Box {
                IconButton(onClick = { menuOpen = true },
                    modifier = Modifier.semantics { contentDescription = labels.more }) { DrawingIcon("more_vert") }
                DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(labels.rename) }, onClick = { menuOpen = false; onRename(project.id) })
                    DropdownMenuItem(text = { Text(labels.delete) }, onClick = { menuOpen = false; onDelete(project.id) })
                    DropdownMenuItem(text = { Text(labels.export) }, onClick = { menuOpen = false; onExport(project.id) })
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 8.dp, top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (project.hasSketch) AssistChip(onClick = { onOpen(project.id) }, label = { Text(labels.sketchBadge, maxLines = 1) })
            if (project.photoAssetIds.isNotEmpty()) AssistChip(onClick = { onOpen(project.id) }, label = { Text(labels.photoBadge, maxLines = 1) })
        }
    }
}
