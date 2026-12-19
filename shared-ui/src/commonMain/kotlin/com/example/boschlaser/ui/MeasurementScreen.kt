package com.example.boschlaser.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class MeasurementRowState(val id: String, val text: String, val secondary: String = "")
data class MeasurementLabels(val current: String, val history: String, val measure: String,
    val clear: String, val export: String, val empty: String, val delete: String, val undo: String = delete, val pendingDelete: String = delete)

/** Newest first. Delayed deletion is keyed by durable ID above the lazy items so reordering or scrolling keeps its timer. */
@Composable
fun MeasurementScreen(
    rows: List<MeasurementRowState>,
    distance: String,
    canMeasure: Boolean,
    labels: MeasurementLabels,
    moreLabel: (Int) -> String,
    onMeasure: () -> Unit,
    onClear: () -> Unit,
    onExport: () -> Unit,
    onDelete: (String) -> Unit,
) {
    var visibleCount by rememberSaveable { mutableStateOf(3) }
    LaunchedEffect(rows.isEmpty()) { if (rows.isEmpty()) visibleCount = 3 }
    var pendingIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val scope = rememberCoroutineScope()
    val jobs = remember { mutableMapOf<String, Job>() }
    DisposableEffect(Unit) {
        onDispose {
            jobs.values.forEach { it.cancel() }
            jobs.clear()
            pendingIds = emptySet()
        }
    }
    fun toggleDelete(id: String) {
        val active = jobs.remove(id)
        if (active != null) {
            active.cancel()
            pendingIds = pendingIds - id
        } else {
            pendingIds = pendingIds + id
            jobs[id] = scope.launch {
                delay(5000)
                jobs.remove(id)
                pendingIds = pendingIds - id
                onDelete(id)
            }
        }
    }
    Column(Modifier.fillMaxSize().testTag("measurement-screen")
        .padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(labels.current, style = MaterialTheme.typography.titleLarge)
        Text(distance, style = MaterialTheme.typography.headlineLarge)
        Button(onClick = onMeasure, enabled = canMeasure) { Text(labels.measure) }
        Text(labels.history, style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClear, enabled = rows.isNotEmpty()) { Text(labels.clear) }
            OutlinedButton(onClick = onExport, enabled = rows.isNotEmpty()) { Text(labels.export) }
        }
        if (rows.isEmpty()) Text(labels.empty, style = MaterialTheme.typography.bodySmall)
        val visible = rows.take(visibleCount)
        LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("measurement-list")) {
            items(visible, key = { it.id }) { row ->
                val pending = row.id in pendingIds
                Column {
                    if (pending) Text(labels.pendingDelete, style = MaterialTheme.typography.bodySmall)
                    Row {
                        Column(Modifier.weight(1f)) {
                            SelectionContainer { Text(row.text, style = MaterialTheme.typography.titleMedium) }
                            if (row.secondary.isNotBlank()) Text(row.secondary, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { toggleDelete(row.id) }) { Text(if (pending) labels.undo else labels.delete) }
                    }
                }
            }
            val hidden = rows.size - visibleCount
            if (hidden > 0) item(key = "more") {
                TextButton(onClick = { visibleCount += 100 }) { Text(moreLabel(hidden)) }
            }
        }
    }
}
