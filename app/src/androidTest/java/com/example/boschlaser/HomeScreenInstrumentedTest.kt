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
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.ui.*
import org.junit.After
import org.junit.Assert.assertEquals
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
}
