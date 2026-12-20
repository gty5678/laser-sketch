package com.example.boschlaser.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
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
    val photoAction: Color = UiTokens.Primary,
    val sketchAction: Color = UiTokens.Primary,
    val connectedDevice: Color = UiTokens.Primary,
    val disconnectedDevice: Color = UiTokens.SecondaryText,
    val actionContent: Color = UiTokens.OnPrimary,
    val pageBackground: Color = UiTokens.HomeBackground,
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
    projects: HomeProjects,
    device: @Composable () -> Unit,
    deviceIcon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    canCreateSketch: Boolean = true,
) {
    val phaseLabel = homeDevicePhaseLabel(labels, devicePresentation.phase)
    // Protocol READY is the only measurable state, even if a host accidentally passes canMeasure early.
    val measureEnabled = canMeasure && devicePresentation.ready
    Box(modifier.fillMaxSize().background(style.pageBackground)) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            HomeTopBar(labels, style, devicePresentation, phaseLabel, onOpenDevice, onSettings, deviceIcon)
            HorizontalDivider(color = style.border)
            // One lazy grid owns the entire vertical scroll: measurement, header, filters and cards.
            ProjectGrid(
                modifier = Modifier.fillMaxWidth().weight(1f).testTag("home-project-grid"),
                filter = filter,
                gridState = gridState,
            ) {
                fullSpanItem("home-measurement") {
                    MeasurementCard(
                        labels, style, connected = devicePresentation.ready,
                        latestValue = latestValue, canMeasure = measureEnabled,
                        disabledReason = if (!measureEnabled && !devicePresentation.ready) phaseLabel else null,
                        onMeasure = onMeasure, onOpenHistory = onOpenHistory,
                    )
                }
                fullSpanItem("home-projects-header") {
                    ProjectsHeader(
                        labels, style, filter, onFilterChange, onImport,
                        showImport = projects.hasAnyProjects || projects.loadState == ProjectLoadState.FAILED,
                    )
                }
                projectGridItems(
                    projects = projects.cards,
                    labels = projects.labels,
                    loadState = projects.loadState,
                    hasAnyProjects = projects.hasAnyProjects,
                    filter = filter,
                    onOpen = projects.onOpen,
                    onRename = projects.onRename,
                    onDelete = projects.onDelete,
                    onExport = projects.onExport,
                    thumbnail = projects.thumbnail,
                    onFilterChange = onFilterChange,
                    onImport = onImport,
                    onRetry = projects.onRetry,
                )
            }
            HorizontalDivider(color = style.border)
            HomeBottomActions(labels, style, onAddSketch, onAddPhoto, canCreateSketch)
        }
        if (showDevice) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = onDismissDevice,
                sheetState = sheetState,
                modifier = Modifier.testTag("home-device-sheet"),
                containerColor = style.surface,
                shape = RoundedCornerShape(topStart = UiTokens.Sizes.sheetCorner, topEnd = UiTokens.Sizes.sheetCorner),
            ) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(start = UiTokens.Sizes.pagePadding, end = UiTokens.Sizes.pagePadding, bottom = 24.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            labels.device,
                            Modifier.weight(1f).testTag("home-device-sheet-title"),
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = UiTokens.Type.sectionTitle),
                            fontWeight = FontWeight.SemiBold,
                        )
                        IconButton(
                            onClick = onDismissDevice,
                            modifier = Modifier.size(UiTokens.Sizes.touchTarget).testTag("home-device-sheet-close")
                                .semantics { contentDescription = labels.close },
                        ) {
                            DrawingIcon("close", Modifier.size(UiTokens.Sizes.icon))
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
private fun ProjectsHeader(
    labels: HomeLabels,
    style: HomeStyle,
    filter: ProjectFilter,
    onFilterChange: (ProjectFilter) -> Unit,
    onImport: () -> Unit,
    showImport: Boolean,
) {
    val largeText = LocalDensity.current.fontScale > 1.3f
    Column(verticalArrangement = Arrangement.spacedBy(UiTokens.Spacing.small)) {
        val importButton: @Composable () -> Unit = {
            if (showImport) {
                TextButton(
                    onClick = onImport,
                    modifier = Modifier.testTag("home-import-project").heightIn(min = UiTokens.Sizes.touchTarget),
                    shape = RoundedCornerShape(UiTokens.Sizes.controlCorner),
                ) {
                    DrawingIcon("open", Modifier.size(UiTokens.Sizes.iconSmall))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        labels.importProject,
                        maxLines = if (largeText) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (largeText) {
            Column {
                Text(
                    labels.projects,
                    Modifier.testTag("home-projects-title"),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = UiTokens.Type.sectionTitle),
                    fontWeight = FontWeight.SemiBold,
                    color = UiTokens.OnSurface,
                )
                importButton()
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    labels.projects,
                    Modifier.weight(1f).testTag("home-projects-title"),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = UiTokens.Type.sectionTitle),
                    fontWeight = FontWeight.SemiBold,
                    color = UiTokens.OnSurface,
                )
                importButton()
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val chipColors = FilterChipDefaults.filterChipColors(
                containerColor = style.surface,
                labelColor = UiTokens.OnSurface,
                selectedContainerColor = UiTokens.SelectedContainer,
                selectedLabelColor = UiTokens.OnSelectedContainer,
            )
            val chipShape = RoundedCornerShape(UiTokens.Sizes.controlCorner)
            FilterChip(
                selected = filter == ProjectFilter.ALL, onClick = { onFilterChange(ProjectFilter.ALL) },
                label = { Text(labels.filterAll) }, colors = chipColors, shape = chipShape,
                leadingIcon = if (filter == ProjectFilter.ALL) {
                    { DrawingIcon("confirm", Modifier.size(16.dp)) }
                } else null,
            )
            FilterChip(
                selected = filter == ProjectFilter.SKETCH, onClick = { onFilterChange(ProjectFilter.SKETCH) },
                label = { Text(labels.filterSketch) }, colors = chipColors, shape = chipShape,
                leadingIcon = if (filter == ProjectFilter.SKETCH) {
                    { DrawingIcon("confirm", Modifier.size(16.dp)) }
                } else null,
            )
            FilterChip(
                selected = filter == ProjectFilter.PHOTO, onClick = { onFilterChange(ProjectFilter.PHOTO) },
                label = { Text(labels.filterPhoto) }, colors = chipColors, shape = chipShape,
                leadingIcon = if (filter == ProjectFilter.PHOTO) {
                    { DrawingIcon("confirm", Modifier.size(16.dp)) }
                } else null,
            )
        }
    }
}

fun homeDevicePhaseLabel(labels: HomeLabels, phase: HomeDevicePhase): String = when (phase) {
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

@Composable
private fun HomeTopBar(
    labels: HomeLabels,
    style: HomeStyle,
    presentation: HomeDevicePresentation,
    phaseLabel: String,
    onOpenDevice: () -> Unit,
    onSettings: () -> Unit,
    deviceIcon: @Composable () -> Unit,
) {
    Surface(modifier = Modifier.testTag("home-top-bar"), color = style.surface) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 320.dp
            val largeLayout = maxWidth >= 600.dp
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
            val stackedLayout = compact || LocalDensity.current.fontScale > 1.3f
            val brand: @Composable (Modifier) -> Unit = { modifier ->
                Text(
                    labels.brand,
                    modifier.testTag("home-brand"),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = if (largeLayout) UiTokens.Type.topBar else UiTokens.Type.topBarCompact,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = UiTokens.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val settingsButton: @Composable () -> Unit = {
                IconButton(
                    onClick = onSettings,
                    modifier = Modifier.size(UiTokens.Sizes.touchTarget).testTag("home-settings")
                        .semantics { contentDescription = labels.settings },
                ) {
                    DrawingIcon("settings", Modifier.size(UiTokens.Sizes.icon))
                }
            }
            val statusPill: @Composable (Modifier) -> Unit = { modifier ->
                Surface(
                    onClick = onOpenDevice,
                    modifier = modifier.heightIn(min = UiTokens.Sizes.touchTarget)
                        .testTag("home-device-status")
                        .semantics { contentDescription = labels.device; stateDescription = description },
                    shape = RoundedCornerShape(UiTokens.Sizes.corner),
                    color = UiTokens.Neutral,
                ) {
                    Row(
                        Modifier.heightIn(min = UiTokens.Sizes.touchTarget).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CompositionLocalProvider(LocalContentColor provides tint) {
                            Box(Modifier.size(UiTokens.Sizes.icon), contentAlignment = Alignment.Center) { deviceIcon() }
                        }
                        if (presentation.inProgress) {
                            CircularProgressIndicator(
                                Modifier.size(14.dp).testTag("home-device-progress"),
                                strokeWidth = 2.dp, color = style.connectedDevice,
                            )
                        }
                        Text(pillText, style = MaterialTheme.typography.labelLarge, color = tint,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (stackedLayout) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = UiTokens.Sizes.pagePadding, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        brand(Modifier.weight(1f))
                        settingsButton()
                    }
                    statusPill(Modifier.fillMaxWidth())
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = UiTokens.Sizes.pagePadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    brand(Modifier.weight(1f))
                    statusPill(Modifier.widthIn(max = 168.dp))
                    settingsButton()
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
    disabledReason: String?,
    onMeasure: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val measurer = rememberTextMeasurer()
        val valueStyle = MaterialTheme.typography.headlineSmall.copy(
            fontSize = UiTokens.Type.measurementValue,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum",
        )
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
        val singleRowAvailable = maxWidth - 16.dp - 48.dp - 8.dp
        val compactButtonCap = 104.dp
        val compactContentWidth = compactButtonCap - 16.dp
        val twoLineLayout = with(density) {
            measurer.measure(labels.measure, measureStyle,
                constraints = Constraints(maxWidth = compactContentWidth.roundToPx()), maxLines = 2)
        }
        val twoLineFits = twoLineLayout.lineCount <= 2 &&
            twoLineLayout.getLineEnd(twoLineLayout.lineCount - 1) == labels.measure.length
        val fullButtonWidth = maxOf(64.dp, measureTextWidth + 16.dp)
        // Keep the one-line button on roomy widths; wrap the label to two lines only when that keeps a narrow row compact.
        val buttonWidth = if (singleRowAvailable >= readingWidth + fullButtonWidth) fullButtonWidth
            else if (twoLineFits) minOf(fullButtonWidth, compactButtonCap) else fullButtonWidth
        val stacked = maxWidth < 300.dp || singleRowAvailable < readingWidth + buttonWidth
        Surface(
            Modifier.fillMaxWidth().testTag("home-measurement-card"),
            shape = RoundedCornerShape(UiTokens.Sizes.corner),
            color = style.surface,
            border = BorderStroke(1.dp, style.border),
            shadowElevation = 1.dp,
        ) {
            val reading: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier) {
                    Text(
                        if (connected) labels.latestMeasurement else labels.lastMeasurement,
                        style = labelStyle,
                        color = UiTokens.SecondaryText,
                    )
                    Text(
                        latestValue,
                        modifier = Modifier.testTag("home-latest-value"),
                        style = valueStyle,
                        color = UiTokens.OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val measureButton: @Composable (Modifier) -> Unit = { modifier ->
                Button(
                    onClick = onMeasure,
                    enabled = canMeasure,
                    modifier = modifier.heightIn(min = UiTokens.Sizes.touchTarget).testTag("home-measure")
                        .semantics {
                            if (!canMeasure && !disabledReason.isNullOrBlank()) stateDescription = disabledReason
                        },
                    shape = RoundedCornerShape(UiTokens.Sizes.controlCorner),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(labels.measure, maxLines = 2, textAlign = TextAlign.Center)
                }
            }
            val historyButton: @Composable () -> Unit = {
                IconButton(
                    onClick = onOpenHistory,
                    modifier = Modifier.size(UiTokens.Sizes.touchTarget).testTag("home-measurement-history")
                        .semantics { contentDescription = labels.history },
                ) {
                    DrawingIcon("history", Modifier.size(UiTokens.Sizes.icon))
                }
            }
            if (stacked) {
                Column(
                    Modifier.fillMaxWidth().testTag("home-measurement-stacked").padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    reading(Modifier.fillMaxWidth())
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        measureButton(Modifier.weight(1f))
                        historyButton()
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().testTag("home-measurement-row")
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    reading(Modifier.weight(1f))
                    measureButton(Modifier.width(buttonWidth))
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
    canCreateSketch: Boolean = true,
) {
    Surface(color = style.surface, tonalElevation = 0.dp, modifier = Modifier.testTag("home-bottom-actions")) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().padding(horizontal = UiTokens.Sizes.pagePadding, vertical = 12.dp),
        ) {
            val stacked = maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f
            val shape = RoundedCornerShape(UiTokens.Sizes.corner)
            val sketchButton: @Composable (Modifier) -> Unit = { modifier ->
                Button(
                    onClick = onAddSketch,
                    enabled = canCreateSketch,
                    modifier = modifier.heightIn(min = UiTokens.Sizes.touchTarget).testTag("home-create-sketch")
                        .semantics { contentDescription = labels.addSketch },
                    shape = shape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = style.sketchAction,
                        contentColor = style.actionContent,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(labels.addSketch, maxLines = 2, textAlign = TextAlign.Center)
                }
            }
            val photoButton: @Composable (Modifier) -> Unit = { modifier ->
                OutlinedButton(
                    onClick = onAddPhoto,
                    modifier = modifier.heightIn(min = UiTokens.Sizes.touchTarget).testTag("home-create-photo")
                        .semantics { contentDescription = labels.addPhoto },
                    shape = shape,
                    border = BorderStroke(1.dp, style.photoAction),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = style.surface,
                        contentColor = style.photoAction,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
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
