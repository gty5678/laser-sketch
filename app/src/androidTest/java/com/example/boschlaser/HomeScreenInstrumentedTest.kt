package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
        device = "Device fixture", language = "Language fixture", latestMeasurement = "Latest fixture",
        lastMeasurement = "Last fixture", measure = "Measure fixture", history = "History fixture",
        projects = "Projects fixture", filterAll = "All fixture", filterSketch = "Sketch filter fixture",
        filterPhoto = "Photo filter fixture")
    private val style = HomeStyle(Color.Green, Color.Blue, Color.Green, Color.Gray, Color.White)

    @Test fun topDownHomeShowsLastReadingFiltersProjectsAndDeviceManagement() {
        val shown = mutableStateOf(false)
        val connected = mutableStateOf(false)
        val filter = mutableStateOf(ProjectFilter.ALL)
        val actions = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                HomeScreen(labels, style, connected = connected.value,
                    deviceStatus = "Disconnected fixture", deviceName = "Device name fixture",
                    showDevice = shown.value, latestValue = "1234.5 mm", canMeasure = connected.value,
                    filter = filter.value, onFilterChange = { filter.value = it; actions += "filter:${it.name}" },
                    onImport = { actions += "import" }, onLanguage = { actions += "language" },
                    onMeasure = { actions += "measure" }, onOpenHistory = { actions += "history" },
                    onAddPhoto = { actions += "photo" }, onAddSketch = { actions += "sketch" },
                    onToggleDevice = { shown.value = !shown.value },
                    projects = { Text("Project list fixture") },
                    device = { Text("Device panel fixture") }, deviceIcon = { Text("D") })
            }
        }
        compose.onNodeWithText(labels.lastMeasurement).assertIsDisplayed()
        compose.onNodeWithText(labels.latestMeasurement).assertDoesNotExist()
        compose.onNodeWithText("1234.5 mm").assertIsDisplayed()
        compose.onNodeWithText(labels.measure).assertIsNotEnabled()
        compose.onNodeWithText("Project list fixture").assertIsDisplayed()
        compose.onNodeWithText(labels.importProject).performClick()
        compose.onNodeWithText(labels.language).performClick()
        compose.onNodeWithText(labels.history).performClick()
        compose.onNodeWithText(labels.filterSketch).performClick()
        compose.onNodeWithText(labels.filterPhoto).performClick()
        compose.onNodeWithContentDescription(labels.addPhoto).performClick()
        compose.onNodeWithContentDescription(labels.addSketch).performClick()
        compose.onNodeWithText("Device panel fixture").assertDoesNotExist()
        compose.onNodeWithContentDescription(labels.device).performClick()
        compose.onNodeWithText("Device panel fixture").assertIsDisplayed()
        compose.onNodeWithContentDescription(labels.device).performClick()
        compose.onNodeWithText("Device panel fixture").assertDoesNotExist()
        compose.onNodeWithText(labels.lastMeasurement).assertIsDisplayed()
        compose.runOnIdle {
            connected.value = true
            assertEquals(listOf("import", "language", "history", "filter:SKETCH", "filter:PHOTO", "photo", "sketch"), actions)
        }
        compose.onNodeWithText(labels.latestMeasurement).assertIsDisplayed()
        compose.onNodeWithText(labels.lastMeasurement).assertDoesNotExist()
        compose.onNodeWithText(labels.measure).assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals("measure", actions.last()) }
    }
}
