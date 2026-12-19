package com.example.boschlaser.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * One window-derived height for the combined placement/status area. Content, active tool and
 * selection never change this height, so switching tools keeps the photo rectangle identical.
 */
fun annotationContextBarHeight(width: Dp, fontScale: Float): Dp {
    val scale = if (fontScale.isFinite() && fontScale > 0f) fontScale else 1f
    val widthValue = if (width.value.isFinite() && width.value > 0f) width.value else 360f
    return when {
        scale >= 1.8f -> 80.dp
        scale >= 1.4f -> 64.dp
        widthValue < 280f -> 64.dp
        scale >= 1.15f || widthValue < 320f -> 56.dp
        else -> 48.dp
    }
}

/**
 * Replaces the old fixed placement row plus status placeholder. The default height is 48 dp;
 * long status text keeps a full-view dialog instead of truncating the only accessible state.
 */
@Composable
fun AnnotationContextBar(
    status: String,
    detailTitle: String,
    closeLabel: String,
    modifier: Modifier = Modifier,
    placement: @Composable RowScope.() -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxWidth().testTag("annotation-context-bar")) {
        val height = annotationContextBarHeight(maxWidth, LocalDensity.current.fontScale)
        Surface {
            if (height >= 64.dp) {
                Column(Modifier.fillMaxWidth().height(height).padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.Center) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = placement)
                    Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        if (status.isNotBlank()) {
                            Text(status, modifier = Modifier.weight(1f).testTag("annotation-status")
                                .semantics { contentDescription = status },
                                style = MaterialTheme.typography.bodySmall, maxLines = if (height >= 80.dp) 2 else 1,
                                overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { expanded = true }, modifier = Modifier.size(32.dp)
                                .semantics { contentDescription = detailTitle }) {
                                DrawingIcon("info", Modifier.size(18.dp))
                            }
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().height(height).padding(start = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, content = placement)
                    if (status.isNotBlank()) {
                        Text(status, modifier = Modifier.weight(1f).testTag("annotation-status")
                            .semantics { contentDescription = status },
                            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { expanded = true }, modifier = Modifier.size(32.dp)
                            .semantics { contentDescription = detailTitle }) {
                            DrawingIcon("info", Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
    if (expanded) {
        AlertDialog(onDismissRequest = { expanded = false }, title = { Text(detailTitle) },
            text = { Text(status, modifier = Modifier.testTag("annotation-status-detail")) },
            confirmButton = { TextButton(onClick = { expanded = false }) { Text(closeLabel) } })
    }
}
