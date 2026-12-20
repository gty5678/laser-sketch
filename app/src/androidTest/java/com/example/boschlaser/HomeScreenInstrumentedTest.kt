package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.ui.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeScreenInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    private val labels = HomeLabels(
        importProject = "Import fixture", addPhoto = "Add photo fixture", addSketch = "Add sketch fixture",
        device = "Device fixture", settings = "Settings fixture", close = "Close fixture",
        brand = "Laser-Sketch", deviceDisconnected = "Disconnected fixture",
        deviceScanning = "Scanning fixture", deviceConnecting = "Connecting fixture",
        deviceReconnecting = "Reconnecting fixture", deviceReady = "Ready fixture",
        devicePermission = "Permission fixture", deviceBluetoothOff = "Bluetooth off fixture",
        deviceError = "Connection error fixture", deviceScanEmpty = "No devices found fixture",
        deviceAwaitingChoice = "Select device fixture", latestMeasurement = "Latest fixture",
        lastMeasurement = "Last fixture", measure = "Measure fixture", history = "History fixture",
        projects = "Projects fixture", filterAll = "All fixture", filterSketch = "Sketch filter fixture",
        filterPhoto = "Photo filter fixture")
    private val style = HomeStyle(Color.Green, Color.Blue, Color.Green, Color.Gray, Color.White)
    private val deviceLabels = DeviceLabels("Device fixture", "Scan fixture", "Connect saved fixture", "Disconnect fixture")
    private val projectLabels = ProjectLabels(
        emptyTitle = "Empty fixture title", emptyAll = "Empty fixture message",
        emptySketchTitle = "No sketches fixture", emptySketch = "Sketch empty fixture",
        emptyPhotoTitle = "No photos fixture", emptyPhoto = "Photo empty fixture",
        showAll = "Show all fixture", importAction = "Import project fixture",
        loading = "Loading projects fixture",
        loadFailedTitle = "Load failed fixture", loadFailed = "Load failed message fixture", retry = "Retry fixture",
        preview = "Project preview fixture",
        rename = "Rename", delete = "Delete", export = "Export",
        more = "More actions fixture", moreFor = "More actions for %1\$s",
        sketchBadge = "Sketch badge fixture", photoBadge = "Photo badge fixture",
    )
    private val emptyProjects = HomeProjects(emptyList(), projectLabels)

    @Test fun topDownHomeShowsLastReadingFiltersProjectsAndDeviceManagement() {
        val shown = mutableStateOf(false)
        val ready = mutableStateOf(false)
        val filter = mutableStateOf(ProjectFilter.ALL)
        val actions = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                HomeScreen(labels, style,
                    devicePresentation = if (ready.value) HomeDevicePresentation(
                        HomeDevicePhase.READY, "GLM fixture", HomeDeviceDetail.READY, ready = true)
                    else HomeDevicePresentation(),
                    showDevice = shown.value, latestValue = "1234.5 mm", canMeasure = ready.value,
                    filter = filter.value, onFilterChange = { filter.value = it; actions += "filter:${it.name}" },
                    onImport = { actions += "import" }, onSettings = { actions += "settings" },
                    onMeasure = { actions += "measure" }, onOpenHistory = { actions += "history" },
                    onAddPhoto = { actions += "photo" }, onAddSketch = { actions += "sketch" },
                    onOpenDevice = { shown.value = true }, onDismissDevice = { shown.value = false },
                    projects = HomeProjects(
                        cards = listOf(ProjectCardState("fixture", "Project list fixture", "Time", hasSketch = true)),
                        labels = projectLabels,
                    ),
                    device = { Text("Device panel fixture") }, deviceIcon = { Text("D") })
            }
        }
        compose.onNodeWithTag("home-top-bar").assertExists()
        compose.onNodeWithTag("home-brand").assertIsDisplayed()
        compose.onNodeWithTag("home-settings").assertIsDisplayed()
        compose.onNodeWithTag("home-projects-title").assertIsDisplayed()
        compose.onNodeWithText(labels.deviceDisconnected).assertIsDisplayed()
        compose.onNodeWithText(labels.lastMeasurement).assertIsDisplayed()
        compose.onNodeWithText(labels.latestMeasurement).assertDoesNotExist()
        compose.onNodeWithText("1234.5 mm").assertIsDisplayed()
        compose.onNodeWithText(labels.measure).assertIsNotEnabled()
        compose.onNodeWithText("Project list fixture").assertExists()
        compose.onNodeWithTag("home-import-project").performClick()
        compose.onNodeWithTag("home-settings").performClick()
        compose.onNodeWithContentDescription(labels.history).performClick()
        compose.onNodeWithText(labels.filterSketch).performClick()
        compose.onNodeWithText(labels.filterPhoto).performScrollTo().performClick()
        compose.onNodeWithContentDescription(labels.addPhoto).performClick()
        compose.onNodeWithContentDescription(labels.addSketch).performClick()
        compose.onNodeWithText("Device panel fixture").assertDoesNotExist()
        compose.onNodeWithContentDescription(labels.device).performClick()
        compose.onNodeWithText("Device panel fixture").assertIsDisplayed()
        compose.onNodeWithContentDescription(labels.close).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Device panel fixture").assertDoesNotExist()
        compose.onNodeWithText(labels.lastMeasurement).assertIsDisplayed()
        compose.runOnIdle {
            ready.value = true
            assertEquals(listOf("import", "settings", "history", "filter:SKETCH", "filter:PHOTO", "photo", "sketch"), actions)
        }
        compose.onNodeWithText("GLM fixture").assertIsDisplayed()
        compose.onNodeWithText(labels.latestMeasurement).assertIsDisplayed()
        compose.onNodeWithText(labels.lastMeasurement).assertDoesNotExist()
        compose.onNodeWithText(labels.measure).assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals("measure", actions.last()) }
    }

    @Test fun devicePillShowsProgressAndNonColorErrorLabels() {
        val presentation = mutableStateOf(HomeDevicePresentation())
        compose.setContent {
            MaterialTheme {
                HomeScreen(labels, style, devicePresentation = presentation.value, showDevice = false,
                    latestValue = "— mm", canMeasure = false, filter = ProjectFilter.ALL, onFilterChange = {},
                    onImport = {}, onSettings = {}, onMeasure = {}, onOpenHistory = {}, onAddPhoto = {},
                    onAddSketch = {}, onOpenDevice = {}, onDismissDevice = {},
                    projects = emptyProjects, device = {}, deviceIcon = { Text("D") })
            }
        }
        compose.onNodeWithText(labels.deviceDisconnected).assertIsDisplayed()
        compose.onNodeWithTag("home-device-progress").assertDoesNotExist()
        compose.runOnIdle {
            presentation.value = HomeDevicePresentation(HomeDevicePhase.SCANNING,
                detailStatus = HomeDeviceDetail.SCANNING, inProgress = true)
        }
        compose.onNodeWithText(labels.deviceScanning).assertIsDisplayed()
        compose.onNodeWithTag("home-device-progress").assertExists()
        compose.runOnIdle {
            presentation.value = HomeDevicePresentation(HomeDevicePhase.PERMISSION_DENIED,
                detailStatus = HomeDeviceDetail.PERMISSION_NEEDED)
        }
        compose.onNodeWithText(labels.devicePermission).assertIsDisplayed()
        compose.runOnIdle {
            presentation.value = HomeDevicePresentation(HomeDevicePhase.BLUETOOTH_OFF,
                detailStatus = HomeDeviceDetail.BLUETOOTH_OFF)
        }
        compose.onNodeWithText(labels.deviceBluetoothOff).assertIsDisplayed()
        compose.runOnIdle {
            presentation.value = HomeDevicePresentation(HomeDevicePhase.SCAN_EMPTY,
                detailStatus = HomeDeviceDetail.SCAN_EMPTY)
        }
        compose.onNodeWithText(labels.deviceScanEmpty).assertIsDisplayed()
        compose.runOnIdle {
            presentation.value = HomeDevicePresentation(HomeDevicePhase.AWAITING_CHOICE,
                detailStatus = HomeDeviceDetail.CHOOSING_DEVICE)
        }
        compose.onNodeWithText(labels.deviceAwaitingChoice).assertIsDisplayed()
        compose.runOnIdle {
            presentation.value = HomeDevicePresentation(HomeDevicePhase.ERROR,
                detailStatus = HomeDeviceDetail.SCAN_FAILED)
        }
        compose.onNodeWithText(labels.deviceError).assertIsDisplayed()
        compose.runOnIdle {
            presentation.value = HomeDevicePresentation(HomeDevicePhase.RECONNECTING,
                detailStatus = HomeDeviceDetail.RECONNECT_TIMEOUT, inProgress = true)
        }
        compose.onNodeWithText(labels.deviceReconnecting).assertIsDisplayed()
        compose.runOnIdle {
            presentation.value = HomeDevicePresentation(HomeDevicePhase.READY, "GLM fixture",
                HomeDeviceDetail.READY, ready = true)
        }
        compose.onNodeWithText("GLM fixture").assertIsDisplayed()
        compose.onNodeWithTag("home-device-progress").assertDoesNotExist()
    }

    @Test fun largeFontShortViewportKeepsBottomActionsFixedAndGridEntriesReachable() {
        val cards = (1..6).map {
            ProjectCardState("p$it", "Long project name $it", "Time fixture", hasSketch = true,
                photoAssetIds = listOf("photo-$it"))
        }
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                    Box(Modifier.requiredSize(320.dp, 420.dp)) {
                        HomeScreen(
                            labels, style,
                            devicePresentation = HomeDevicePresentation(), showDevice = false,
                            latestValue = "123456.7 mm", canMeasure = false, filter = ProjectFilter.ALL,
                            onFilterChange = {}, onImport = {}, onSettings = {}, onMeasure = {},
                            onOpenHistory = {}, onAddPhoto = {}, onAddSketch = {}, onOpenDevice = {},
                            onDismissDevice = {}, projects = HomeProjects(cards, projectLabels),
                            device = {}, deviceIcon = {},
                        )
                    }
                }
            }
        }
        compose.onNodeWithTag("home-create-sketch").assertIsDisplayed()
        compose.onNodeWithTag("home-create-photo").assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        compose.onNodeWithTag("home-import-project").performScrollTo().assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(7)
        compose.onNodeWithText("Long project name 6").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("home-create-sketch").assertIsDisplayed()
    }

    @Test fun deviceSheetCancelDoesNotDisconnectOrRestartScanAndUpdatesLive() {
        val shown = mutableStateOf(false)
        val state = mutableStateOf(DeviceScreenState("Device status disconnected", "No saved fixture"))
        val actions = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                HomeScreen(labels, style, devicePresentation = HomeDevicePresentation(), showDevice = shown.value,
                    latestValue = "— mm", canMeasure = false, filter = ProjectFilter.ALL, onFilterChange = {},
                    onImport = {}, onSettings = {}, onMeasure = {}, onOpenHistory = {}, onAddPhoto = {},
                    onAddSketch = {}, onOpenDevice = { shown.value = true }, onDismissDevice = { shown.value = false },
                    projects = emptyProjects,
                    device = {
                        DeviceScreen(state.value, deviceLabels,
                            onScan = { actions += "scan" }, onConnectSaved = { actions += "saved" },
                            onDisconnect = { actions += "disconnect" })
                    }, deviceIcon = { Text("D") })
            }
        }
        compose.onNodeWithContentDescription(labels.device).performClick()
        compose.onNodeWithTag("home-device-sheet").assertExists()
        compose.onNodeWithText("Device status disconnected").assertIsDisplayed()
        compose.onNodeWithTag("device-scan").performClick()
        compose.runOnIdle { assertEquals(listOf("scan"), actions) }
        compose.onNodeWithTag("home-device-sheet-close").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-sheet").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("scan"), actions) }
        compose.onNodeWithContentDescription(labels.device).performClick()
        compose.onNodeWithTag("home-device-sheet").assertExists()
        compose.onNodeWithText("Device status disconnected").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals("Reopening the sheet must not issue another scan", listOf("scan"), actions)
            state.value = DeviceScreenState("Device status ready", "Saved fixture", connected = true)
        }
        compose.onNodeWithText("Device status ready").assertIsDisplayed()
        compose.onNodeWithTag("device-disconnect").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("scan", "disconnect"), actions) }
    }

    @Test fun measureNeedsProtocolReadyEvenWhenHostAllowsAndExplainsDisabledState() {
        val presentation = mutableStateOf(HomeDevicePresentation(HomeDevicePhase.SCANNING,
            detailStatus = HomeDeviceDetail.SCANNING, inProgress = true))
        val hostAllows = mutableStateOf(true)
        var measures = 0
        compose.setContent {
            MaterialTheme {
                HomeScreen(labels, style, devicePresentation = presentation.value, showDevice = false,
                    latestValue = "— mm", canMeasure = hostAllows.value, filter = ProjectFilter.ALL,
                    onFilterChange = {}, onImport = {}, onSettings = {}, onMeasure = { measures++ },
                    onOpenHistory = {}, onAddPhoto = {}, onAddSketch = {}, onOpenDevice = {},
                    onDismissDevice = {}, projects = emptyProjects, device = {}, deviceIcon = { Text("D") })
            }
        }
        compose.onNodeWithTag("home-measure").assertIsNotEnabled()
        compose.onNodeWithText(labels.lastMeasurement).assertIsDisplayed()
        compose.onNodeWithText(labels.latestMeasurement).assertDoesNotExist()
        compose.onNodeWithText("— mm").assertIsDisplayed()
        compose.onNodeWithTag("home-measure").performClick()
        compose.runOnIdle { assertEquals("Disabled measure tap must not call the host", 0, measures) }

        val blockedPhases = listOf(
            HomeDevicePhase.DISCONNECTED, HomeDevicePhase.SCANNING, HomeDevicePhase.CONNECTING,
            HomeDevicePhase.RECONNECTING, HomeDevicePhase.PERMISSION_DENIED, HomeDevicePhase.BLUETOOTH_OFF,
            HomeDevicePhase.ERROR, HomeDevicePhase.SCAN_EMPTY, HomeDevicePhase.AWAITING_CHOICE,
        )
        for (phase in blockedPhases) {
            compose.runOnIdle { presentation.value = HomeDevicePresentation(phase) }
            compose.waitForIdle()
            compose.onNodeWithTag("home-measure").assertIsNotEnabled()
            val disabledState = compose.onNodeWithTag("home-measure").fetchSemanticsNode()
                .config[SemanticsProperties.StateDescription]
            compose.runOnIdle {
                assertEquals("${phase.name} must explain the disabled action",
                    homeDevicePhaseLabel(labels, phase), disabledState)
            }
        }
        compose.runOnIdle {
            presentation.value = HomeDevicePresentation(HomeDevicePhase.READY, "GLM fixture",
                HomeDeviceDetail.READY, ready = true)
            hostAllows.value = false
        }
        compose.waitForIdle()
        compose.onNodeWithTag("home-measure").assertIsNotEnabled()
        compose.runOnIdle { hostAllows.value = true }
        compose.waitForIdle()
        compose.onNodeWithText(labels.latestMeasurement).assertIsDisplayed()
        compose.onNodeWithTag("home-measure").assertIsEnabled()
        assertNull("READY must not keep a stale disabled reason",
            compose.onNodeWithTag("home-measure").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        compose.onNodeWithTag("home-measure").performClick()
        compose.runOnIdle { assertEquals(1, measures) }
    }

    @Test fun measureButtonDisabledReasonCoversDisconnectedInitializingDeniedAndStaysQuietWhenReady() {
        val presentation = mutableStateOf(HomeDevicePresentation(HomeDevicePhase.DISCONNECTED,
            detailStatus = HomeDeviceDetail.DISCONNECTED))
        val hostAllows = mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                HomeScreen(labels, style, devicePresentation = presentation.value, showDevice = false,
                    latestValue = "— mm", canMeasure = hostAllows.value, filter = ProjectFilter.ALL,
                    onFilterChange = {}, onImport = {}, onSettings = {}, onMeasure = {},
                    onOpenHistory = {}, onAddPhoto = {}, onAddSketch = {}, onOpenDevice = {},
                    onDismissDevice = {}, projects = emptyProjects, device = {}, deviceIcon = { Text("D") })
            }
        }
        data class Case(val phase: HomeDevicePhase, val detail: HomeDeviceDetail, val reason: String)
        val cases = listOf(
            Case(HomeDevicePhase.DISCONNECTED, HomeDeviceDetail.DISCONNECTED, labels.deviceDisconnected),
            Case(HomeDevicePhase.CONNECTING, HomeDeviceDetail.CONNECTED_INITIALIZING, labels.deviceConnecting),
            Case(HomeDevicePhase.PERMISSION_DENIED, HomeDeviceDetail.PERMISSION_NEEDED, labels.devicePermission),
        )
        for (case in cases) {
            compose.runOnIdle {
                presentation.value = HomeDevicePresentation(case.phase, detailStatus = case.detail,
                    inProgress = case.phase == HomeDevicePhase.CONNECTING)
            }
            compose.waitForIdle()
            val node = compose.onNodeWithTag("home-measure").fetchSemanticsNode()
            assertEquals("${case.phase} keeps the localized disabled reason", case.reason,
                node.config.getOrNull(SemanticsProperties.StateDescription))
            compose.onNodeWithTag("home-measure").assertIsNotEnabled()
            compose.onNodeWithTag("home-measure").performClick()
        }
        compose.runOnIdle {
            presentation.value = HomeDevicePresentation(HomeDevicePhase.READY, "GLM fixture",
                HomeDeviceDetail.READY, ready = true)
        }
        compose.waitForIdle()
        assertNull("READY clears the old disabled reason",
            compose.onNodeWithTag("home-measure").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        compose.onNodeWithTag("home-measure").assertIsEnabled()
    }

    @Test fun createSketchActionDisablesWhileHostReportsPendingNavigation() {
        val canCreate = mutableStateOf(false)
        val actions = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                HomeScreen(labels, style, devicePresentation = HomeDevicePresentation(), showDevice = false,
                    latestValue = "— mm", canMeasure = false, filter = ProjectFilter.ALL,
                    onFilterChange = {}, onImport = {}, onSettings = {}, onMeasure = {},
                    onOpenHistory = {}, onAddPhoto = { actions += "photo" }, onAddSketch = { actions += "sketch" },
                    onOpenDevice = {}, onDismissDevice = {}, projects = emptyProjects, device = {},
                    deviceIcon = { Text("D") }, canCreateSketch = canCreate.value)
            }
        }
        compose.onNodeWithTag("home-create-sketch").assertIsNotEnabled().performClick()
        compose.onNodeWithTag("home-create-photo").performClick()
        compose.runOnIdle { assertEquals(listOf("photo"), actions) }
        compose.runOnIdle { canCreate.value = true }
        compose.waitForIdle()
        compose.onNodeWithTag("home-create-sketch").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("photo", "sketch"), actions) }
    }

    @Test fun devicePhaseChangesKeepScrolledGridAndProjectIdentityStable() {
        val presentation = mutableStateOf(HomeDevicePresentation())
        val actions = mutableListOf<String>()
        val cards = (1..14).map { index ->
            ProjectCardState(
                id = "p$index",
                name = if (index % 2 == 0) "Same project fixture" else "Project $index fixture",
                updatedLabel = "Time fixture",
                hasSketch = index % 3 != 0,
                photoAssetIds = if (index % 2 == 0) listOf("photo-$index") else emptyList(),
            )
        }
        val projects = HomeProjects(
            cards = cards, labels = projectLabels,
            onOpen = { actions += "open:$it" }, onRename = { actions += "rename:$it" },
            onDelete = { actions += "delete:$it" }, onExport = { actions += "export:$it" },
        )
        compose.setContent {
            MaterialTheme {
                HomeScreen(labels, style, devicePresentation = presentation.value, showDevice = false,
                    latestValue = "1234.5 mm", canMeasure = false, filter = ProjectFilter.ALL,
                    onFilterChange = {}, onImport = {}, onSettings = {}, onMeasure = {},
                    onOpenHistory = {}, onAddPhoto = {}, onAddSketch = {}, onOpenDevice = {},
                    onDismissDevice = {}, projects = projects, device = {}, deviceIcon = { Text("D") })
            }
        }
        // Grid item 0 is the measurement card, item 1 the header, items 2..15 are project cards p1..p14.
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(15)
        compose.waitForIdle()
        compose.onNodeWithTag("project-card-p14").assertExists()
        val before = compose.onNodeWithTag("project-card-p14").fetchSemanticsNode().boundsInRoot
        for (phase in listOf(
            HomeDevicePhase.SCANNING, HomeDevicePhase.CONNECTING, HomeDevicePhase.READY,
            HomeDevicePhase.RECONNECTING, HomeDevicePhase.AWAITING_CHOICE, HomeDevicePhase.ERROR,
            HomeDevicePhase.PERMISSION_DENIED, HomeDevicePhase.DISCONNECTED,
        )) {
            compose.runOnIdle {
                presentation.value = HomeDevicePresentation(phase, "GLM fixture",
                    HomeDeviceDetail.SCANNING, ready = phase == HomeDevicePhase.READY,
                    inProgress = phase == HomeDevicePhase.SCANNING || phase == HomeDevicePhase.RECONNECTING)
            }
            compose.waitForIdle()
            val after = compose.onNodeWithTag("project-card-p14").fetchSemanticsNode().boundsInRoot
            assertEquals("$phase must not move project cards", before, after)
            compose.onNodeWithTag("project-card-p14").assertExists()
        }
        // The menu still belongs to the same project ID after the device updates.
        compose.onNodeWithTag("project-menu-p14").performClick()
        compose.onNodeWithText("Rename").performClick()
        compose.runOnIdle { assertEquals(listOf("rename:p14"), actions) }
        assertTrue("Device changes must not open a project", actions.none { it.startsWith("open:") })
    }

    @Test fun backAndCloseDismissSheetWithoutTriggeringOtherActions() {
        val shown = mutableStateOf(false)
        val actions = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                HomeScreen(labels, style, devicePresentation = HomeDevicePresentation(), showDevice = shown.value,
                    latestValue = "— mm", canMeasure = false, filter = ProjectFilter.ALL, onFilterChange = {},
                    onImport = { actions += "import" }, onSettings = { actions += "settings" },
                    onMeasure = { actions += "measure" }, onOpenHistory = { actions += "history" },
                    onAddPhoto = { actions += "photo" }, onAddSketch = { actions += "sketch" },
                    onOpenDevice = { shown.value = true },
                    onDismissDevice = { actions += "dismiss"; shown.value = false },
                    projects = emptyProjects,
                    device = {
                        DeviceScreen(DeviceScreenState("Device fixture", "Saved fixture", connected = true), deviceLabels,
                            onScan = { actions += "scan" }, onConnectSaved = { actions += "saved" },
                            onDisconnect = { actions += "disconnect" })
                    }, deviceIcon = { Text("D") })
            }
        }
        compose.onNodeWithContentDescription(labels.device).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-sheet").assertExists()
        // Send back to the focused bottom-sheet window, which routes through ModalBottomSheet onDismissRequest.
        androidx.test.espresso.Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-sheet").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("dismiss"), actions) }

        compose.onNodeWithContentDescription(labels.device).performClick()
        compose.onNodeWithTag("home-device-sheet").assertExists()
        compose.onNodeWithTag("home-device-sheet-close").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-sheet").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals("Only dismiss callbacks may run", listOf("dismiss", "dismiss"), actions)
            assertEquals(true, !shown.value)
        }
    }

    @Test fun homeCriticalControlsKeep48dpTouchTargetsAndSelectedFilterState() {
        compose.setContent {
            MaterialTheme {
                HomeScreen(labels, style, devicePresentation = HomeDevicePresentation(), showDevice = false,
                    latestValue = "1234.5 mm", canMeasure = false, filter = ProjectFilter.SKETCH,
                    onFilterChange = {}, onImport = {}, onSettings = {}, onMeasure = {}, onOpenHistory = {},
                    onAddPhoto = {}, onAddSketch = {}, onOpenDevice = {}, onDismissDevice = {},
                    projects = emptyProjects, device = {}, deviceIcon = { Text("D") })
            }
        }
        compose.onNodeWithTag("home-settings").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithContentDescription(labels.device).assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("home-create-sketch").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("home-create-photo").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("home-measure").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("home-measurement-history").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText(labels.filterSketch).assertIsSelected()
        compose.onNodeWithText(labels.filterAll).assertIsNotSelected()
        compose.onNodeWithText(labels.filterPhoto).assertIsNotSelected()
    }

    @Test fun verticalSwipeReachesFourteenthProjectAndBleChangesKeepFilterAndMenuIdentity() {
        val presentation = mutableStateOf(HomeDevicePresentation())
        val filter = mutableStateOf(ProjectFilter.SKETCH)
        val actions = mutableListOf<String>()
        val cards = (1..14).map { index ->
            ProjectCardState(
                id = "p$index",
                name = if (index == 14) "Same project fixture" else "Project $index fixture",
                updatedLabel = "Time fixture",
                hasSketch = true,
            )
        }
        val projects = HomeProjects(
            cards = cards, labels = projectLabels,
            onOpen = { actions += "open:$it" }, onRename = { actions += "rename:$it" },
            onDelete = { actions += "delete:$it" }, onExport = { actions += "export:$it" },
        )
        compose.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(360.dp, 480.dp)) {
                    HomeScreen(labels, style, devicePresentation = presentation.value, showDevice = false,
                        latestValue = "1234.5 mm", canMeasure = false, filter = filter.value,
                        onFilterChange = { filter.value = it }, onImport = {}, onSettings = {},
                        onMeasure = {}, onOpenHistory = {}, onAddPhoto = {}, onAddSketch = {},
                        onOpenDevice = {}, onDismissDevice = {}, projects = projects, device = {},
                        deviceIcon = { Text("D") })
                }
            }
        }
        compose.waitForIdle()
        assertEquals(ProjectFilter.SKETCH, filter.value)
        compose.onNodeWithTag("project-card-p14").assertDoesNotExist()
        fun gridBounds() = compose.onNodeWithTag("home-project-grid").fetchSemanticsNode().boundsInRoot
        fun visibleProjects(): List<Pair<String, Float>> {
            val grid = gridBounds()
            val nodes = compose.onAllNodes(SemanticsMatcher("projectCard") { node ->
                node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("project-card-") == true
            }).fetchSemanticsNodes()
            return nodes.mapNotNull { node ->
                val tag = node.config.getOrNull(SemanticsProperties.TestTag) ?: return@mapNotNull null
                val bounds = node.boundsInRoot
                if (bounds.height <= 0f || bounds.bottom <= grid.top || bounds.top >= grid.bottom) null
                else tag.removePrefix("project-card-") to bounds.top
            }.sortedBy { it.second }
        }
        var swipes = 0
        while (swipes < 30) {
            val node = compose.onAllNodesWithTag("project-card-p14").fetchSemanticsNodes().firstOrNull()
            val grid = gridBounds()
            if (node != null && node.boundsInRoot.top >= grid.top && node.boundsInRoot.bottom <= grid.bottom + 0.5f) break
            compose.onNodeWithTag("home-project-grid").performTouchInput { swipeUp(durationMillis = 250) }
            compose.waitForIdle()
            swipes++
        }
        assertTrue("Actual vertical swipes should reach project 14 (swipes=$swipes)", swipes < 30)
        compose.onNodeWithTag("project-card-p14").assertIsDisplayed()
        val beforeVisible = visibleProjects()
        assertTrue("A project must be visible after scrolling", beforeVisible.isNotEmpty())
        val firstId = beforeVisible.first().first
        val firstOffset = beforeVisible.first().second
        val p14Before = compose.onNodeWithTag("project-card-p14").fetchSemanticsNode().boundsInRoot

        for (phase in listOf(
            HomeDevicePhase.SCANNING, HomeDevicePhase.CONNECTING, HomeDevicePhase.READY,
            HomeDevicePhase.RECONNECTING, HomeDevicePhase.AWAITING_CHOICE, HomeDevicePhase.ERROR,
            HomeDevicePhase.PERMISSION_DENIED, HomeDevicePhase.DISCONNECTED,
        )) {
            compose.runOnIdle {
                presentation.value = HomeDevicePresentation(phase, "GLM fixture",
                    HomeDeviceDetail.SCANNING, ready = phase == HomeDevicePhase.READY,
                    inProgress = phase == HomeDevicePhase.SCANNING || phase == HomeDevicePhase.RECONNECTING)
            }
            compose.waitForIdle()
            assertEquals("BLE phase $phase must keep the selected filter", ProjectFilter.SKETCH, filter.value)
            val afterVisible = visibleProjects()
            assertTrue("A project must stay visible after $phase", afterVisible.isNotEmpty())
            assertEquals("First visible project key after $phase", firstId, afterVisible.first().first)
            assertEquals("First visible project offset after $phase", firstOffset, afterVisible.first().second, 0.5f)
            assertEquals("Project 14 bounds after $phase", p14Before,
                compose.onNodeWithTag("project-card-p14").fetchSemanticsNode().boundsInRoot)
        }
        compose.onNodeWithTag("project-menu-p14").performClick()
        compose.onNodeWithText("Rename").performClick()
        compose.runOnIdle { assertEquals(listOf("rename:p14"), actions) }
        assertTrue(actions.none { it.startsWith("open:") })
    }

    @Test fun sheetSwipeDownAndOutsideTapDismissOnlyOnce() {
        val shown = mutableStateOf(false)
        val actions = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                HomeScreen(labels, style, devicePresentation = HomeDevicePresentation(), showDevice = shown.value,
                    latestValue = "— mm", canMeasure = false, filter = ProjectFilter.ALL, onFilterChange = {},
                    onImport = { actions += "import" }, onSettings = { actions += "settings" },
                    onMeasure = { actions += "measure" }, onOpenHistory = { actions += "history" },
                    onAddPhoto = { actions += "photo" }, onAddSketch = { actions += "sketch" },
                    onOpenDevice = { shown.value = true },
                    onDismissDevice = { actions += "dismiss"; shown.value = false },
                    projects = emptyProjects,
                    device = {
                        DeviceScreen(DeviceScreenState("Device fixture", "Saved fixture", connected = true), deviceLabels,
                            onScan = { actions += "scan" }, onConnectSaved = { actions += "saved" },
                            onDisconnect = { actions += "disconnect" })
                    }, deviceIcon = { Text("D") })
            }
        }
        compose.onNodeWithContentDescription(labels.device).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-sheet").assertExists()
        compose.onNodeWithTag("home-device-sheet").performTouchInput { swipeDown(startY = top + 30f, endY = bottom, durationMillis = 400) }
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-sheet").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("dismiss"), actions) }

        compose.onNodeWithContentDescription(labels.device).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-sheet").assertExists()
        val metrics = compose.activity.resources.displayMetrics
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val downTime = android.os.SystemClock.uptimeMillis()
        val outsideX = metrics.widthPixels / 2f
        val outsideY = 120f * metrics.density
        instrumentation.sendPointerSync(android.view.MotionEvent.obtain(
            downTime, downTime, android.view.MotionEvent.ACTION_DOWN, outsideX, outsideY, 0))
        instrumentation.sendPointerSync(android.view.MotionEvent.obtain(
            downTime, downTime + 60, android.view.MotionEvent.ACTION_UP, outsideX, outsideY, 0))
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-sheet").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("dismiss", "dismiss"), actions) }
    }
}
