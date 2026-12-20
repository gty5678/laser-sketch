package com.example.boschlaser.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Android/iOS supply localized strings and callbacks; the shared page owns top-down layout. */
data class HomeLabels(
    val importProject: String,
    val addPhoto: String,
    val addSketch: String,
    val device: String,
    val settings: String,
    val close: String,
    val brand: String,
    val deviceDisconnected: String,
    val deviceScanning: String,
    val deviceConnecting: String,
    val deviceReconnecting: String,
    val deviceReady: String,
    val devicePermission: String,
    val deviceBluetoothOff: String,
    val deviceError: String,
    val deviceScanEmpty: String,
    val deviceAwaitingChoice: String,
    val latestMeasurement: String,
    val lastMeasurement: String,
    val measure: String,
    val history: String,
    val projects: String,
    val filterAll: String,
    val filterSketch: String,
    val filterPhoto: String,
)

data class HomeStyle(
    val photoAction: Color,
    val sketchAction: Color,
    val connectedDevice: Color,
    val disconnectedDevice: Color,
    val actionContent: Color,
    val pageBackground: Color = UiTokens.Neutral,
    val surface: Color = UiTokens.Surface,
    val border: Color = UiTokens.Divider,
    val error: Color = UiTokens.Danger,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    labels: HomeLabels,
    style: HomeStyle,
    devicePresentation: HomeDevicePresentation,
    showDevice: Boolean,
    latestValue: String,
    canMeasure: Boolean,
    filter: ProjectFilter,
    onFilterChange: (ProjectFilter) -> Unit,
    onImport: () -> Unit,
    onSettings: () -> Unit,
    onMeasure: () -> Unit,
    onOpenHistory: () -> Unit,
    onAddPhoto: () -> Unit,
    onAddSketch: () -> Unit,
    onOpenDevice: () -> Unit,
    onDismissDevice: () -> Unit,
    projects: @Composable () -> Unit,
    device: @Composable () -> Unit,
    deviceIcon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize().background(style.pageBackground)) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            HomeTopBar(labels, style, devicePresentation, onOpenDevice, onSettings, deviceIcon)
            HorizontalDivider(color = style.border)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MeasurementCard(labels, style, connected = devicePresentation.ready,
                    latestValue = latestValue, canMeasure = canMeasure,
                    onMeasure = onMeasure, onOpenHistory = onOpenHistory)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(labels.projects, Modifier.weight(1f).testTag("home-projects-title"),
                            style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = onImport, modifier = Modifier.testTag("home-import-project")
                            .heightIn(min = 48.dp)) {
                            DrawingIcon("open", Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(labels.importProject, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val chipColors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UiTokens.SelectedContainer,
                            selectedLabelColor = UiTokens.OnSelectedContainer)
                        FilterChip(selected = filter == ProjectFilter.ALL, onClick = { onFilterChange(ProjectFilter.ALL) },
                            label = { Text(labels.filterAll) }, colors = chipColors)
                        FilterChip(selected = filter == ProjectFilter.SKETCH, onClick = { onFilterChange(ProjectFilter.SKETCH) },
                            label = { Text(labels.filterSketch) }, colors = chipColors)
                        FilterChip(selected = filter == ProjectFilter.PHOTO, onClick = { onFilterChange(ProjectFilter.PHOTO) },
                            label = { Text(labels.filterPhoto) }, colors = chipColors)
                    }
                    projects()
                }
            }
            HomeBottomActions(labels, style, onAddSketch, onAddPhoto)
        }
        if (showDevice) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(onDismissRequest = onDismissDevice, sheetState = sheetState,
                modifier = Modifier.testTag("home-device-sheet"), containerColor = style.surface) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(labels.device, Modifier.weight(1f).testTag("home-device-sheet-title"),
                            style = MaterialTheme.typography.titleLarge)
                        IconButton(onClick = onDismissDevice,
                            modifier = Modifier.size(48.dp).testTag("home-device-sheet-close")
                                .semantics { contentDescription = labels.close }) {
                            DrawingIcon("close", Modifier.size(24.dp))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    device()
                }
            }
        }
    }
}

@Composable
private fun HomeTopBar(
    labels: HomeLabels,
    style: HomeStyle,
    presentation: HomeDevicePresentation,
    onOpenDevice: () -> Unit,
    onSettings: () -> Unit,
    deviceIcon: @Composable () -> Unit,
) {
    Surface(modifier = Modifier.testTag("home-top-bar"), color = style.surface) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 320.dp
            val phaseLabel = when (presentation.phase) {
                HomeDevicePhase.DISCONNECTED -> labels.deviceDisconnected
                HomeDevicePhase.SCANNING -> labels.deviceScanning
                HomeDevicePhase.CONNECTING -> labels.deviceConnecting
                HomeDevicePhase.RECONNECTING -> labels.deviceReconnecting
                HomeDevicePhase.READY -> labels.deviceReady
                HomeDevicePhase.PERMISSION_DENIED -> labels.devicePermission
                HomeDevicePhase.BLUETOOTH_OFF -> labels.deviceBluetoothOff
                HomeDevicePhase.ERROR -> labels.deviceError
                HomeDevicePhase.SCAN_EMPTY -> labels.deviceScanEmpty
                HomeDevicePhase.AWAITING_CHOICE -> labels.deviceAwaitingChoice
            }
            val ready = presentation.phase == HomeDevicePhase.READY
            val pillText = if (ready && !compact) presentation.displayName.ifBlank { labels.deviceReady } else phaseLabel
            val description = if (ready && presentation.displayName.isNotBlank()) {
                "${labels.deviceReady}: ${presentation.displayName}"
            } else phaseLabel
            val errorPhase = presentation.phase == HomeDevicePhase.PERMISSION_DENIED ||
                presentation.phase == HomeDevicePhase.BLUETOOTH_OFF || presentation.phase == HomeDevicePhase.ERROR ||
                presentation.phase == HomeDevicePhase.SCAN_EMPTY
            val tint = when {
                ready -> style.connectedDevice
                errorPhase -> style.error
                else -> style.disconnectedDevice
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(labels.brand, Modifier.weight(1f).testTag("home-brand"), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Surface(onClick = onOpenDevice,
                    modifier = Modifier.heightIn(min = 48.dp)
                        .widthIn(max = if (compact) 104.dp else 168.dp)
                        .testTag("home-device-status")
                        .semantics { contentDescription = labels.device; stateDescription = description },
                    shape = CircleShape, color = UiTokens.Neutral) {
                    Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CompositionLocalProvider(LocalContentColor provides tint) {
                            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { deviceIcon() }
                        }
                        if (presentation.inProgress) {
                            CircularProgressIndicator(Modifier.size(14.dp).testTag("home-device-progress"),
                                strokeWidth = 2.dp, color = style.connectedDevice)
                        }
                        Text(pillText, style = MaterialTheme.typography.labelLarge, color = tint,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = onSettings,
                    modifier = Modifier.size(48.dp).testTag("home-settings")
                        .semantics { contentDescription = labels.settings }) {
                    DrawingIcon("settings", Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
private fun MeasurementCard(
    labels: HomeLabels,
    style: HomeStyle,
    connected: Boolean,
    latestValue: String,
    canMeasure: Boolean,
    onMeasure: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val measurer = rememberTextMeasurer()
        val valueStyle = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
        val labelStyle = MaterialTheme.typography.labelMedium
        val measureStyle = MaterialTheme.typography.labelLarge
        fun measuredWidth(text: String, style: TextStyle): Dp = with(density) {
            measurer.measure(text, style, constraints = Constraints(), layoutDirection = layoutDirection,
                maxLines = 1, softWrap = false).size.width.toDp()
        }
        // Measure real localized text so the reading keeps every digit and its unit at any font scale.
        val readingWidth = maxOf(
            measuredWidth(latestValue, valueStyle),
            measuredWidth(if (connected) labels.latestMeasurement else labels.lastMeasurement, labelStyle),
        )
        val measureTextWidth = measuredWidth(labels.measure, measureStyle)
        val measureButtonWidth = maxOf(58.dp, measureTextWidth + 20.dp)
        val singleRowAvailable = maxWidth - 24.dp - 48.dp - 12.dp
        val stacked = maxWidth < 300.dp || singleRowAvailable < readingWidth + measureButtonWidth + 2.dp
        Surface(Modifier.fillMaxWidth().testTag("home-measurement-card"), shape = RoundedCornerShape(12.dp),
            color = style.surface, tonalElevation = 1.dp) {
            val reading: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier) {
                    Text(if (connected) labels.latestMeasurement else labels.lastMeasurement,
                        style = labelStyle, color = UiTokens.SecondaryText)
                    Text(latestValue, modifier = Modifier.testTag("home-latest-value"),
                        style = valueStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val measureButton: @Composable (Modifier) -> Unit = { modifier ->
                Button(onClick = onMeasure, enabled = canMeasure, modifier = modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(labels.measure, maxLines = 2, textAlign = TextAlign.Center)
                }
            }
            val historyButton: @Composable () -> Unit = {
                IconButton(onClick = onOpenHistory,
                    modifier = Modifier.size(48.dp).testTag("home-measurement-history")
                        .semantics { contentDescription = labels.history }) {
                    DrawingIcon("history", Modifier.size(24.dp))
                }
            }
            if (stacked) {
                Column(Modifier.fillMaxWidth().testTag("home-measurement-stacked").padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    reading(Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        measureButton(Modifier.weight(1f))
                        historyButton()
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().testTag("home-measurement-row").padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    reading(Modifier.weight(1f))
                    measureButton(Modifier)
                    historyButton()
                }
            }
        }
    }
}

@Composable
private fun HomeBottomActions(
    labels: HomeLabels,
    style: HomeStyle,
    onAddSketch: () -> Unit,
    onAddPhoto: () -> Unit,
) {
    Surface(color = style.surface, tonalElevation = 2.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            val stacked = maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f
            val sketchButton: @Composable (Modifier) -> Unit = { modifier ->
                Button(onClick = onAddSketch,
                    modifier = modifier.heightIn(min = 48.dp).testTag("home-create-sketch")
                        .semantics { contentDescription = labels.addSketch },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = style.sketchAction,
                        contentColor = style.actionContent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(labels.addSketch, maxLines = 2, textAlign = TextAlign.Center)
                }
            }
            val photoButton: @Composable (Modifier) -> Unit = { modifier ->
                OutlinedButton(onClick = onAddPhoto,
                    modifier = modifier.heightIn(min = 48.dp).testTag("home-create-photo")
                        .semantics { contentDescription = labels.addPhoto },
                    shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, style.photoAction),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = style.surface,
                        contentColor = style.photoAction),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(labels.addPhoto, maxLines = 2, textAlign = TextAlign.Center)
                }
            }
            if (stacked) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sketchButton(Modifier.fillMaxWidth())
                    photoButton(Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    sketchButton(Modifier.weight(1f))
                    photoButton(Modifier.weight(1f))
                }
            }
        }
    }
}
