package com.example.boschlaser

import android.content.res.Configuration
import android.content.res.Resources
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.ui.HomeDeviceDetail
import com.example.boschlaser.ui.HomeDevicePhase
import com.example.boschlaser.ui.HomeDevicePresentation
import com.example.boschlaser.ui.HomeLabels
import com.example.boschlaser.ui.HomeProjects
import com.example.boschlaser.ui.HomeScreen
import com.example.boschlaser.ui.HomeStyle
import com.example.boschlaser.ui.ProjectCardState
import com.example.boschlaser.ui.ProjectFilter
import com.example.boschlaser.ui.ProjectLabels
import java.util.Locale
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeMeasurementLayoutInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    private val style = HomeStyle(Color.Green, Color.Blue, Color.Green, Color.Gray, Color.White, Color.White, Color.White, Color.Black, Color.Red)
    private val projectLabels = ProjectLabels(
        emptyTitle = "Empty fixture title", emptyAll = "Empty fixture message",
        emptySketchTitle = "No sketches fixture", emptySketch = "Sketch empty fixture",
        emptyPhotoTitle = "No photos fixture", emptyPhoto = "Photo empty fixture",
        showAll = "Show all fixture", importAction = "Import fixture",
        loading = "Loading fixture",
        loadFailedTitle = "Load failed fixture", loadFailed = "Load failed message fixture", retry = "Retry fixture",
        preview = "Preview fixture",
        rename = "Rename", delete = "Delete", export = "Export",
        more = "More", moreFor = "More actions for %1\$s",
        sketchBadge = "Sketch", photoBadge = "Photo",
    )
    private val width = mutableStateOf(360f)
    private val fontScale = mutableStateOf(1f)
    private val ready = mutableStateOf(false)
    private val value = mutableStateOf("— mm")
    private val labels = mutableStateOf<HomeLabels?>(null)
    private var historyClicks = 0
    private var measureClicks = 0
    private var sketchClicks = 0
    private var photoClicks = 0

    private fun resourcesFor(tag: String): Resources {
        val configuration = Configuration(compose.activity.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(tag))
        return compose.activity.createConfigurationContext(configuration).resources
    }

    private fun labelsFor(res: Resources) = HomeLabels(
        importProject = res.getString(R.string.project_import_copy),
        addPhoto = res.getString(R.string.home_add_photo), addSketch = res.getString(R.string.home_add_sketch),
        device = res.getString(R.string.device_title), settings = res.getString(R.string.app_settings),
        close = res.getString(R.string.annotation_status_close), brand = res.getString(R.string.home_brand),
        deviceDisconnected = res.getString(R.string.home_device_disconnected),
        deviceScanning = res.getString(R.string.home_device_scanning),
        deviceConnecting = res.getString(R.string.home_device_connecting),
        deviceReconnecting = res.getString(R.string.home_device_reconnecting),
        deviceReady = res.getString(R.string.home_device_ready),
        devicePermission = res.getString(R.string.home_device_permission),
        deviceBluetoothOff = res.getString(R.string.home_device_bluetooth_off),
        deviceError = res.getString(R.string.home_device_error),
        deviceScanEmpty = res.getString(R.string.home_device_scan_empty),
        deviceAwaitingChoice = res.getString(R.string.home_device_awaiting_choice),
        latestMeasurement = res.getString(R.string.home_latest_reading),
        lastMeasurement = res.getString(R.string.home_last_reading),
        measure = res.getString(R.string.measurement_measure),
        history = res.getString(R.string.home_measurement_history),
        projects = res.getString(R.string.home_projects),
        filterAll = res.getString(R.string.project_filter_all),
        filterSketch = res.getString(R.string.project_filter_sketch),
        filterPhoto = res.getString(R.string.project_filter_photo),
    )

    private fun setContent() {
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale.value)) {
                    Box(Modifier.requiredSize(width.value.dp, 640.dp)) {
                        HomeScreen(
                            labels = checkNotNull(labels.value), style = style,
                            devicePresentation = if (ready.value) {
                                HomeDevicePresentation(HomeDevicePhase.READY, "GLM fixture", HomeDeviceDetail.READY, ready = true)
                            } else HomeDevicePresentation(),
                            showDevice = false, latestValue = value.value, canMeasure = ready.value,
                            filter = ProjectFilter.ALL, onFilterChange = {}, onImport = {}, onSettings = {},
                            onMeasure = { measureClicks++ }, onOpenHistory = { historyClicks++ },
                            onAddPhoto = { photoClicks++ }, onAddSketch = { sketchClicks++ },
                            onOpenDevice = {}, onDismissDevice = {},
                            projects = HomeProjects(emptyList(), projectLabels), device = {}, deviceIcon = {})
                    }
                }
            }
        }
    }

    private fun assertReadingFits(expected: String) {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("home-latest-value").fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        assertEquals(1, results.size)
        val layout = results.single()
        assertEquals(expected, layout.layoutInput.text.text)
        val detail = "for '$expected' at ${width.value}dp/${fontScale.value}x: " +
            "size=${layout.size} constraints=${layout.layoutInput.constraints} lines=${layout.lineCount} " +
            "lineRight=${(0 until layout.lineCount).joinToString { layout.getLineRight(it).toString() }} " +
            "lineEnd=${(0 until layout.lineCount).joinToString { layout.getLineEnd(it).toString() }} " +
            "ellipsis=${(0 until layout.lineCount).map { layout.isLineEllipsized(it) }}"
        assertEquals("Reading must stay one line $detail", 1, layout.lineCount)
        assertFalse("Reading must not be ellipsized $detail", layout.isLineEllipsized(0))
        assertEquals("Reading must keep every character and unit $detail", expected.length, layout.getLineEnd(0))
        val maxWidth = layout.layoutInput.constraints.maxWidth
        assertFalse("Reading must not overflow its box $detail",
            layout.layoutInput.constraints.hasBoundedWidth && layout.getLineRight(0) > maxWidth + 0.5f)
        assertFalse("Reading must not overflow height $detail", layout.didOverflowHeight)
    }

    private fun assertHistoryAtLeast48() {
        val height = compose.onNodeWithTag("home-measurement-history").fetchSemanticsNode().boundsInRoot.height
        assertTrue("History touch target was $height px", height >= 47.5f)
    }

    @Test fun readingKeepsDigitsAndUnitAcrossWidthsScalesValuesAndReadiness() {
        val english = labelsFor(resourcesFor("en"))
        labels.value = english
        setContent()
        for (testWidth in listOf(320f, 332f, 360f, 430f)) {
            for (scale in listOf(1f, 1.5f)) {
                for (testValue in listOf("— mm", "1234.5 mm", "12345.6 mm")) {
                    for (isReady in listOf(false, true)) {
                        compose.runOnIdle {
                            labels.value = english
                            width.value = testWidth
                            fontScale.value = scale
                            value.value = testValue
                            ready.value = isReady
                        }
                        compose.waitForIdle()
                        assertReadingFits(testValue)
                        assertHistoryAtLeast48()
                        if (isReady) {
                            compose.onNodeWithText(english.measure).assertIsEnabled()
                        } else {
                            compose.onNodeWithText(english.measure).assertIsNotEnabled()
                        }
                    }
                }
            }
        }
    }

    @Test fun allFiveLocalesFitLongReadingAndKeepCriticalControls() {
        labels.value = labelsFor(resourcesFor("en"))
        setContent()
        for (tag in listOf("en", "zh-Hans", "zh-Hant", "ja", "ko")) {
            val localized = labelsFor(resourcesFor(tag))
            for (isReady in listOf(false, true)) {
                compose.runOnIdle {
                    labels.value = localized
                    width.value = 360f
                    fontScale.value = 1f
                    value.value = "12345.6 mm"
                    ready.value = isReady
                }
                compose.waitForIdle()
                assertReadingFits("12345.6 mm")
                assertHistoryAtLeast48()
                if (isReady) compose.onNodeWithText(localized.measure).assertIsEnabled()
                else compose.onNodeWithText(localized.measure).assertIsNotEnabled()
            }
        }
    }

    @Test fun historyMeasureHistoryGatingAndBothCreateEntriesStayIndependent() {
        historyClicks = 0; measureClicks = 0; sketchClicks = 0; photoClicks = 0
        val english = labelsFor(resourcesFor("en"))
        labels.value = english
        setContent()
        compose.runOnIdle {
            labels.value = english; width.value = 360f; fontScale.value = 1f
            value.value = "1234.5 mm"; ready.value = false
        }
        compose.waitForIdle()
        compose.onNodeWithText(english.measure).assertIsNotEnabled()
        compose.onNodeWithTag("home-measurement-history").performClick()
        compose.onNodeWithTag("home-create-sketch").performClick()
        compose.onNodeWithTag("home-create-photo").performClick()
        compose.runOnIdle {
            assertEquals(1, historyClicks)
            assertEquals(0, measureClicks)
            assertEquals(1, sketchClicks)
            assertEquals(1, photoClicks)
            ready.value = true
        }
        compose.waitForIdle()
        compose.onNodeWithText(english.measure).assertIsEnabled().performClick()
        compose.onNodeWithTag("home-measurement-history").performClick()
        compose.runOnIdle {
            assertEquals(2, historyClicks)
            assertEquals(1, measureClicks)
        }
        assertHistoryAtLeast48()
    }

    @Test fun fullHomeLayoutMetricsAt360dpAndOpenSheetLeavesGridAnchored() {
        val shown = mutableStateOf(false)
        val english = labelsFor(resourcesFor("en"))
        labels.value = english
        val cards = (1..14).map { index ->
            ProjectCardState("p$index", "Project $index fixture", "Time fixture",
                hasSketch = index % 3 != 0, photoAssetIds = if (index % 2 == 0) listOf("photo-$index") else emptyList())
        }
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                    Box(Modifier.requiredSize(360.dp, 640.dp)) {
                        HomeScreen(
                            labels = english, style = style,
                            devicePresentation = HomeDevicePresentation(), showDevice = shown.value,
                            latestValue = "1234.5 mm", canMeasure = false, filter = ProjectFilter.ALL,
                            onFilterChange = {}, onImport = {}, onSettings = {}, onMeasure = {},
                            onOpenHistory = {}, onAddPhoto = {}, onAddSketch = {},
                            onOpenDevice = { shown.value = true }, onDismissDevice = { shown.value = false },
                            projects = HomeProjects(cards, projectLabels), device = {}, deviceIcon = {})
                    }
                }
            }
        }
        compose.waitForIdle()
        // The test composes with Density(1f, 1f), so semantics pixels equal dp inside the 360x640dp box.
        val density = 1f
        fun heightDp(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.height / density
        fun topDp(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top / density
        val topBar = heightDp("home-top-bar")
        val measurementCard = heightDp("home-measurement-card")
        val firstProjectTop = topDp("project-card-p1")
        val bottomActions = heightDp("home-bottom-actions")
        val before = compose.onNodeWithTag("project-card-p1").fetchSemanticsNode().boundsInRoot
        // Opening the device sheet is layered above the same grid; underlying card bounds stay fixed.
        compose.runOnIdle { shown.value = true }
        compose.waitForIdle()
        val after = compose.onNodeWithTag("project-card-p1").fetchSemanticsNode().boundsInRoot
        assertEquals("Opening the device sheet must not move project cards", before, after)
        compose.runOnIdle { shown.value = false }
        compose.waitForIdle()
        val visible = (1..14).count { index ->
            val node = compose.onAllNodesWithTag("project-card-p$index").fetchSemanticsNodes().firstOrNull() ?: return@count false
            node.boundsInRoot.top < 640f * density - bottomActions * density && node.boundsInRoot.bottom > topBar * density
        }
        println("P2_METRICS topBar=${"%.1f".format(Locale.US, topBar)}dp " +
            "measurementCard=${"%.1f".format(Locale.US, measurementCard)}dp " +
            "firstProjectTop=${"%.1f".format(Locale.US, firstProjectTop)}dp " +
            "bottomActions=${"%.1f".format(Locale.US, bottomActions)}dp " +
            "visibleProjects=$visible/14")
        val labelLayouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(english.measure, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action?.invoke(labelLayouts)
        val buttonLabel = labelLayouts.single()
        assertTrue("Measure label should wrap at most two lines", buttonLabel.lineCount in 1..2)
        assertEquals("Measure label must stay complete without truncation",
            english.measure.length, buttonLabel.getLineEnd(buttonLabel.lineCount - 1))
        (0 until buttonLabel.lineCount).forEach { line ->
            assertFalse("Measure label line $line must not be ellipsized", buttonLabel.isLineEllipsized(line))
        }
        assertTrue("Top bar budget was $topBar dp", topBar in 48.0..64.0)
        assertTrue("Measurement row should stay within its 64-80dp budget, was $measurementCard dp",
            measurementCard in 60.0..84.0)
        assertTrue("First project row should start in the upper part of the screen, was $firstProjectTop dp",
            firstProjectTop <= 340.0)
        assertTrue("Bottom actions occupied $bottomActions dp", bottomActions <= 96.0)
        assertTrue("At least two projects should be visible at 360x640dp, was $visible", visible >= 2)
    }
}
