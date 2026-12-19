package com.example.boschlaser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Android/iOS supply localized strings and callbacks; the shared page owns top-down layout. */
data class HomeLabels(
    val importProject: String,
    val addPhoto: String,
    val addSketch: String,
    val device: String,
    val language: String,
    val latestMeasurement: String,
    val lastMeasurement: String,
    val measure: String,
    val history: String,
    val projects: String,
    val filterAll: String,
    val filterSketch: String,
    val filterPhoto: String,
)

data class HomeStyle(val photoAction: Color, val sketchAction: Color,
    val connectedDevice: Color, val disconnectedDevice: Color, val actionContent: Color)

@Composable
fun HomeScreen(
    labels: HomeLabels,
    style: HomeStyle,
    connected: Boolean,
    deviceStatus: String,
    deviceName: String,
    showDevice: Boolean,
    latestValue: String,
    canMeasure: Boolean,
    filter: ProjectFilter,
    onFilterChange: (ProjectFilter) -> Unit,
    onImport: () -> Unit,
    onLanguage: () -> Unit,
    onMeasure: () -> Unit,
    onOpenHistory: () -> Unit,
    onAddPhoto: () -> Unit,
    onAddSketch: () -> Unit,
    onToggleDevice: () -> Unit,
    projects: @Composable () -> Unit,
    device: @Composable () -> Unit,
    deviceIcon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize().systemBarsPadding()) {
        Column(Modifier.fillMaxSize().padding(bottom = 96.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onLanguage) { Text(labels.language) }
                    TextButton(onClick = onImport) { Text(labels.importProject) }
                }
                Surface(Modifier.fillMaxWidth().clickable(onClick = onToggleDevice)
                    .testTag("home-device-status").semantics { contentDescription = labels.device },
                    shape = MaterialTheme.shapes.medium, tonalElevation = 1.dp) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        deviceIcon()
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(8.dp).background(
                                    if (connected) style.connectedDevice else style.disconnectedDevice, CircleShape))
                                Text(labels.device, style = MaterialTheme.typography.labelMedium)
                            }
                            if (deviceStatus.isNotBlank()) Text(deviceStatus, style = MaterialTheme.typography.bodySmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (deviceName.isNotBlank()) Text(deviceName, style = MaterialTheme.typography.bodySmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (showDevice) Box(Modifier.fillMaxWidth().padding(top = 6.dp)) { device() }
                Text(if (connected) labels.latestMeasurement else labels.lastMeasurement,
                    modifier = Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(latestValue, style = MaterialTheme.typography.headlineLarge, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("home-latest-value"))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onMeasure, enabled = canMeasure) { Text(labels.measure) }
                    TextButton(onClick = onOpenHistory) { Text(labels.history) }
                }
                Text(labels.projects, Modifier.padding(top = 10.dp, bottom = 4.dp), style = MaterialTheme.typography.titleLarge)
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = filter == ProjectFilter.ALL, onClick = { onFilterChange(ProjectFilter.ALL) },
                        label = { Text(labels.filterAll) })
                    FilterChip(selected = filter == ProjectFilter.SKETCH, onClick = { onFilterChange(ProjectFilter.SKETCH) },
                        label = { Text(labels.filterSketch) })
                    FilterChip(selected = filter == ProjectFilter.PHOTO, onClick = { onFilterChange(ProjectFilter.PHOTO) },
                        label = { Text(labels.filterPhoto) })
                }
                projects()
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp, vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExtendedFloatingActionButton(onClick = onAddSketch, modifier = Modifier.weight(1f)
                .semantics { contentDescription = labels.addSketch }, shape = CircleShape,
                containerColor = style.sketchAction, contentColor = style.actionContent) {
                Text(labels.addSketch, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            ExtendedFloatingActionButton(onClick = onAddPhoto, modifier = Modifier.weight(1f)
                .semantics { contentDescription = labels.addPhoto }, shape = CircleShape,
                containerColor = style.photoAction, contentColor = style.actionContent) {
                Text(labels.addPhoto, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
