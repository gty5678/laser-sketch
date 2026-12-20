package com.example.boschlaser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.annotation.AnnotationKind
import com.example.boschlaser.shared.annotation.AnnotationMode

fun annotationToolIconName(mode: AnnotationMode): String = when (mode) {
    AnnotationMode.MOVE -> "select"
    AnnotationMode.DIMENSION -> "dimension"
    AnnotationMode.TEXT -> "text"
    AnnotationMode.ANGLE -> "angle"
    AnnotationMode.AREA -> "area"
}

/** All visible and accessible strings arrive from platform resources; no prose is hard-coded. */
data class AnnotationEditorLabels(
    val toolLabels: Map<AnnotationMode, String>,
    val toolDescriptions: Map<AnnotationMode, String>,
    val toolHints: Map<AnnotationMode, String>,
    val selectionLabels: Map<AnnotationKind, String>,
    val waitingMeasurement: String,
    val anglePoints: (Int) -> String,
    val areaPoints: (Int) -> String,
    val back: String,
    val undo: String,
    val redo: String,
    val more: String,
    val share: String,
    val saveAlbum: String,
    val help: String,
    val helpMessage: String,
    val statusDetail: String,
    val close: String,
    val properties: String,
    val deleteSelected: String,
    val finish: String,
    val cancel: String,
    val placement: String,
    val single: String,
    val continuous: String,
)

fun AnnotationEditorLabels.chromeStrings() = AnnotationChromeStrings(
    toolLabels = toolLabels,
    toolHints = toolHints,
    selectionLabels = selectionLabels,
    waitingMeasurement = waitingMeasurement,
    anglePoints = anglePoints,
    areaPoints = areaPoints,
    fallbackHint = toolHints[AnnotationMode.MOVE] ?: "",
)

@Composable
fun AnnotationTopBar(
    mode: AnnotationMode,
    projection: AnnotationChromeProjection,
    labels: AnnotationEditorLabels,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onShare: () -> Unit,
    onSaveAlbum: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var statusOpen by remember { mutableStateOf(false) }
    var helpOpen by remember { mutableStateOf(false) }
    EditorTopCommandBar(
        title = projection.toolLabel,
        status = projection.status,
        backLabel = labels.back,
        undoLabel = labels.undo,
        redoLabel = labels.redo,
        moreLabel = labels.more,
        canUndo = projection.canUndo,
        canRedo = projection.canRedo,
        onBack = onBack,
        onUndo = onUndo,
        onRedo = onRedo,
        moreActions = listOf(
            EditorMoreAction("share", labels.share, "share", onClick = onShare),
            EditorMoreAction("save", labels.saveAlbum, "save", onClick = onSaveAlbum),
            EditorMoreAction("help", labels.help, "info", onClick = { helpOpen = true }),
        ),
        modifier = modifier,
        onStatusClick = { statusOpen = true },
        statusDialogTitle = labels.statusDetail,
        closeLabel = labels.close,
        iconName = annotationToolIconName(mode),
    )
    if (statusOpen) {
        AlertDialog(onDismissRequest = { statusOpen = false }, title = { Text(labels.statusDetail) },
            text = { Text(projection.status, modifier = Modifier.testTag("annotation-status-detail")) },
            confirmButton = { TextButton(onClick = { statusOpen = false }) { Text(labels.close) } })
    }
    if (helpOpen) {
        AlertDialog(onDismissRequest = { helpOpen = false }, title = { Text(labels.help) },
            text = { Text(labels.helpMessage, modifier = Modifier.testTag("annotation-help-detail")) },
            confirmButton = { TextButton(onClick = { helpOpen = false }) { Text(labels.close) } })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnnotationBottomContext(
    projection: AnnotationChromeProjection,
    labels: AnnotationEditorLabels,
    continuousPlacement: Boolean,
    onContinuousPlacementChange: (Boolean) -> Unit,
    onProperties: () -> Unit,
    onDeleteSelected: () -> Unit,
    onFinish: () -> Unit,
    onCancelPlacement: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!projection.showContext) return
    Surface(modifier.fillMaxWidth().testTag("annotation-bottom-context"),
        color = MaterialTheme.colorScheme.surfaceVariant) {
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (projection.showPlacement) {
                PlacementOptions(true, continuousPlacement, labels.placement, labels.single,
                    labels.continuous, onContinuousPlacementChange)
            }
            if (projection.showFinish) {
                TextButton(onClick = onFinish, modifier = Modifier.semantics { contentDescription = labels.finish }) {
                    Text(labels.finish)
                }
            }
            if (projection.showCancelPlacement) {
                TextButton(onClick = onCancelPlacement, modifier = Modifier.semantics { contentDescription = labels.cancel }) {
                    Text(labels.cancel)
                }
            }
            if (projection.showPropertiesEntry) {
                TextButton(onClick = onProperties,
                    modifier = Modifier.semantics { contentDescription = labels.properties }) {
                    Text(labels.properties)
                }
            }
            if (projection.showDeleteSelected) {
                TextButton(onClick = onDeleteSelected,
                    modifier = Modifier.semantics { contentDescription = labels.deleteSelected }) {
                    Text(labels.deleteSelected, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
fun AnnotationBottomTools(
    mode: AnnotationMode,
    labels: AnnotationEditorLabels,
    onTool: (AnnotationMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    EditorBottomToolbar(
        tools = AnnotationMode.entries.map { item ->
            EditorBottomTool(
                id = item.name,
                label = labels.toolLabels[item] ?: item.name,
                description = labels.toolDescriptions[item] ?: (labels.toolLabels[item] ?: item.name),
                iconName = annotationToolIconName(item),
                selected = mode == item,
            )
        },
        onSelect = { id -> AnnotationMode.entries.firstOrNull { it.name == id }?.let(onTool) },
        modifier = modifier,
    )
}
