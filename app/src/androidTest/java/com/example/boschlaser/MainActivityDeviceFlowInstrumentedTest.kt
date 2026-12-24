package com.example.boschlaser

import android.Manifest

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.NoMatchingRootException
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.boschlaser.shared.ble.BleFailure
import com.example.boschlaser.shared.ble.BlePhase
import com.example.boschlaser.shared.measurement.LaserDevicePhase
import com.example.boschlaser.ui.HomeScanOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityDeviceFlowInstrumentedTest {
    private class FakeBle(private val listener: BoschBleManager.Listener) : BoschBleController {
        val state = MutableStateFlow(BleManagerState())
        override val connectionState = state
        override var savedAddress: String? = null
        override var savedName: String? = null
        override var isConnected: Boolean = false
        val scanIds = mutableListOf<Long>()
        val connectedAddresses = mutableListOf<String>()
        var connectSavedCalls = 0
        var disconnectCalls = 0
        var closeCalls = 0
        override fun scanAndConnect(scanId: Long) {
            scanIds += scanId
            // The real manager tears down an existing READY connection before scanning.
            if (isConnected) { isConnected = false; state.value = BleManagerState() }
        }
        override fun connectSaved(): Boolean { connectSavedCalls++; return false }
        override fun connectAddress(address: String) { connectedAddresses += address }
        override fun disconnect() {
            disconnectCalls++
            isConnected = false
            state.value = BleManagerState()
        }
        override fun send(payload: ByteArray): Boolean = false
        override fun close() { closeCalls++ }
        fun ready(name: String = "GLM fixture", address: String = "AA:BB:CC:DD:EE:FF", sessionId: Long = 1L) {
            savedAddress = address
            savedName = name
            isConnected = true
            state.value = BleManagerState(BlePhase.READY, null, LaserDevicePhase.READY, null)
            listener.onConnected(name, address, sessionId)
        }
        fun error(message: String, scanId: Long = 0L, sessionId: Long = 0L) = listener.onError(message, scanId, sessionId)
        fun disconnectEvent(sessionId: Long = 1L) = listener.onDisconnected(sessionId)
        fun deliver(scanId: Long, names: List<String> = listOf("Candidate fixture A", "Candidate fixture B")) {
            val list = names.mapIndexed { index, name ->
                BoschBleManager.ScanCandidate(name, "fixture-address-$index", -50 - index, emptyList())
            }
            listener.onScanCandidates(list, scanId)
        }
        fun empty(scanId: Long) = listener.onScanEmpty(scanId)
        fun matched(scanId: Long) = listener.onScanMatched(scanId)
        fun fail(reason: BleFailure, scanId: Long = 0L, sessionId: Long = 0L) = listener.onBleFailure(reason, scanId, sessionId)
    }

    private lateinit var fake: FakeBle
    private val setup = object : ExternalResource() {
        override fun before() {
            MainActivity.permissionStateOverride = true
            MainActivity.bleControllerFactory = { _, listener ->
                FakeBle(listener).also { fake = it }
            }
        }
        override fun after() {
            MainActivity.bleControllerFactory = null
            MainActivity.permissionStateOverride = null
            MainActivity.permissionRequestOverride = null
            MainActivity.projectExportLaunchOverride = null
            MainActivity.openSketchProjectOverride = null
        }
    }
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(setup).around(compose)
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    private fun deliverOnMain(block: () -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
        compose.waitForIdle()
    }

    private fun waitForTag(tag: String, expected: Boolean = true) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() == expected
        }
    }

    private fun assertNoDialogText(text: String) {
        try {
            onView(withText(text)).inRoot(isDialog()).check(doesNotExist())
        } catch (_: NoMatchingRootException) {
            // No native dialog root at all.
        }
    }

    private fun candidateLabel(name: String, index: Int) = "$name  ·  fixture-address-$index  ·  ${-50 - index} dBm"

    private fun openPanelAndScan(): Long {
        openPanelAndClickScan()
        return fake.scanIds.last()
    }

    private fun openPanelAndClickScan() {
        compose.onNodeWithTag("home-device-status").performClick()
        waitForTag("home-device-sheet")
        compose.waitForIdle()
        compose.onNodeWithTag("device-scan").performClick()
        compose.waitForIdle()
    }

    @Test fun cancellingNativePickerRestoresOneSheetAndClearsChoosePrompt() {
        val scanId = openPanelAndScan()
        assertEquals(listOf(scanId), fake.scanIds)
        deliverOnMain { fake.deliver(scanId) }
        onView(withText(candidateLabel("Candidate fixture A", 0))).inRoot(isDialog()).check(matches(isDisplayed()))
        compose.onNodeWithTag("home-device-sheet").assertDoesNotExist()

        onView(withText(compose.activity.getString(R.string.action_cancel))).inRoot(isDialog()).perform(click())
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitForIdle()
        waitForTag("home-device-sheet")
        compose.waitForIdle()
        assertNoDialogText(candidateLabel("Candidate fixture A", 0))
        compose.onNodeWithTag("device-status").assertTextEquals(compose.activity.getString(R.string.device_disconnected))
        compose.onNodeWithTag("device-candidate-0").assertDoesNotExist()
        assertEquals(1, fake.scanIds.size)
        assertTrue(fake.connectedAddresses.isEmpty())
        assertEquals(0, fake.disconnectCalls)
        assertEquals(0, fake.connectSavedCalls)
    }

    @Test fun selectingCandidateRestoresSheetOnceAndConnectsExactlyOnce() {
        val scanId = openPanelAndScan()
        deliverOnMain { fake.deliver(scanId) }
        onView(withText(candidateLabel("Candidate fixture B", 1))).inRoot(isDialog()).check(matches(isDisplayed()))
        onView(withText(candidateLabel("Candidate fixture B", 1))).inRoot(isDialog()).perform(click())
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitForIdle()
        waitForTag("home-device-sheet")
        compose.waitForIdle()
        assertNoDialogText(candidateLabel("Candidate fixture B", 1))
        compose.onNodeWithText(compose.activity.getString(R.string.ble_connecting)).assertIsDisplayed()
        assertEquals(listOf("fixture-address-1"), fake.connectedAddresses)
        assertEquals(1, fake.scanIds.size)
        assertEquals(0, fake.disconnectCalls)
        assertEquals(0, fake.connectSavedCalls)
    }

    @Test fun closedSheetThenHistoryStoresCandidatesWithoutPickerAndRestoresThemOnDemand() {
        val scanId = openPanelAndScan()
        compose.onNodeWithTag("home-device-sheet-close").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-sheet").assertDoesNotExist()

        compose.onNodeWithContentDescription(compose.activity.getString(R.string.home_measurement_history)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(compose.activity.getString(R.string.home_measurement_history)).assertIsDisplayed()

        deliverOnMain { fake.deliver(scanId) }
        assertNoDialogText("Candidate fixture A")
        compose.onNodeWithTag("home-device-sheet").assertDoesNotExist()

        compose.onNodeWithText(compose.activity.getString(R.string.annotation_back)).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-sheet").assertDoesNotExist()
        compose.onNodeWithText(compose.activity.getString(R.string.home_device_awaiting_choice)).assertIsDisplayed()

        compose.onNodeWithTag("home-device-status").performClick()
        waitForTag("home-device-sheet")
        compose.waitForIdle()
        waitForTag("device-candidate-0")
        waitForTag("device-candidate-1")
        compose.onNodeWithText(candidateLabel("Candidate fixture A", 0)).assertIsDisplayed()
        compose.onNodeWithTag("device-candidate-1").performClick()
        compose.waitForIdle()
        assertEquals(listOf("fixture-address-1"), fake.connectedAddresses)
        assertEquals(1, fake.scanIds.size)
        assertEquals(0, fake.disconnectCalls)
        assertEquals(0, fake.connectSavedCalls)
    }

    @Test fun backgroundAndDestroyDoNotPresentLateCandidates() {
        val scanId = openPanelAndScan()
        withPausedActivity(compose.activityRule.scenario) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { fake.deliver(scanId) }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.activityRule.scenario.state == Lifecycle.State.RESUMED
        }
        assertNoDialogText(candidateLabel("Candidate fixture A", 0))
        compose.onNodeWithTag("home-device-sheet").assertDoesNotExist()
        compose.onNodeWithText(compose.activity.getString(R.string.home_device_awaiting_choice)).assertIsDisplayed()
        compose.onNodeWithTag("home-device-status").performClick()
        waitForTag("home-device-sheet")
        compose.waitForIdle()
        compose.onNodeWithTag("device-candidate-0").assertExists()
        compose.onNodeWithTag("home-device-sheet-close").performClick()
        compose.waitForIdle()

        val secondScan = openPanelAndScan()
        compose.activityRule.scenario.onActivity { it.finish() }
        val deadline = android.os.SystemClock.uptimeMillis() + 5000
        while (compose.activityRule.scenario.state != Lifecycle.State.DESTROYED &&
            android.os.SystemClock.uptimeMillis() < deadline) {
            android.os.SystemClock.sleep(20)
        }
        assertEquals(Lifecycle.State.DESTROYED, compose.activityRule.scenario.state)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { fake.deliver(secondScan) }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        assertEquals(0, fake.connectedAddresses.size)
        assertEquals(2, fake.scanIds.size)
        assertEquals(0, fake.disconnectCalls)
    }

    @Test fun staleCandidateCallbackFromEarlierRoundCannotOverwriteNewScanAndSelection() {
        val first = openPanelAndScan()
        deliverOnMain { fake.fail(BleFailure.SCAN, first) }
        compose.waitForIdle()
        compose.onNodeWithTag("device-scan").assertIsEnabled().performClick()
        compose.waitForIdle()
        val second = fake.scanIds.last()
        assertTrue(second != first)
        assertEquals(2, fake.scanIds.size)
        deliverOnMain { fake.deliver(first, listOf("Old candidate fixture")) }
        assertNoDialogText(candidateLabel("Old candidate fixture", 0))
        waitForTag("home-device-sheet")
        compose.onNodeWithTag("device-candidate-0").assertDoesNotExist()
        compose.onNodeWithText(compose.activity.getString(R.string.home_device_scanning)).assertIsDisplayed()

        deliverOnMain { fake.deliver(second, listOf("New candidate fixture")) }
        onView(withText(candidateLabel("New candidate fixture", 0))).inRoot(isDialog()).check(matches(isDisplayed()))
        onView(withText(candidateLabel("New candidate fixture", 0))).inRoot(isDialog()).perform(click())
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitForIdle()
        waitForTag("home-device-sheet")
        compose.waitForIdle()
        assertEquals(listOf("fixture-address-0"), fake.connectedAddresses)
        assertEquals(2, fake.scanIds.size)
        assertEquals(0, fake.disconnectCalls)
    }

    @Test fun matchedSavedDeviceEndsScanRoundAndShowsConnectingWithoutPicker() {
        val scanId = openPanelAndScan()
        deliverOnMain {
            fake.state.value = BleManagerState(
                transportPhase = com.example.boschlaser.shared.ble.BlePhase.CONNECTING,
                devicePhase = com.example.boschlaser.shared.measurement.LaserDevicePhase.CONNECTING)
            fake.matched(scanId)
        }
        compose.waitForIdle()
        assertNoDialogText(candidateLabel("Candidate fixture A", 0))
        compose.onNodeWithTag("home-device-sheet").assertExists()
        compose.onNodeWithText(compose.activity.getString(R.string.home_device_connecting)).assertIsDisplayed()
        assertTrue(fake.connectedAddresses.isEmpty())
        assertEquals(1, fake.scanIds.size)
        assertEquals(0, fake.disconnectCalls)
    }

    @Test fun delayedDisconnectAndErrorsFromOldReadySessionDoNotCancelNewScan() {
        deliverOnMain { fake.ready(sessionId = 1L) }
        compose.waitForIdle()
        val scanId = openPanelAndScan()
        assertEquals(listOf(scanId), fake.scanIds)

        // Old connection teardown and stale failures arrive after the new scan round has started.
        deliverOnMain {
            fake.disconnectEvent(1L)
            fake.error("Old session failure", sessionId = 1L)
            fake.error("Old unlabelled failure")
            fake.fail(BleFailure.CONNECT, sessionId = 1L)
            fake.fail(BleFailure.CONNECT)
        }
        compose.waitForIdle()
        compose.onNodeWithText(compose.activity.getString(R.string.home_device_scanning)).assertIsDisplayed()
        assertEquals(1, fake.scanIds.size)

        // The new scan still accepts its own candidates and selection connects exactly once.
        deliverOnMain { fake.deliver(scanId, listOf("New candidate fixture")) }
        onView(withText(candidateLabel("New candidate fixture", 0))).inRoot(isDialog()).check(matches(isDisplayed()))
        onView(withText(candidateLabel("New candidate fixture", 0))).inRoot(isDialog()).perform(click())
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitForIdle()
        waitForTag("home-device-sheet")
        compose.waitForIdle()
        assertEquals(listOf("fixture-address-0"), fake.connectedAddresses)
        assertEquals(1, fake.scanIds.size)
        assertEquals(0, fake.disconnectCalls)
    }

    @Test fun writeFailureWhileReadyKeepsMeasureAvailableAndShowsTheRealError() {
        deliverOnMain { fake.ready() }
        compose.waitForIdle()
        compose.onNodeWithText(compose.activity.getString(R.string.measurement_measure)).assertIsEnabled()
        deliverOnMain {
            fake.fail(BleFailure.WRITE)
            fake.error("BLE write fixture")
        }
        compose.waitForIdle()
        // The host surfaces the real error text without turning READY into a disconnect.
        compose.onNodeWithTag("home-device-status").performClick()
        waitForTag("home-device-sheet")
        compose.waitForIdle()
        compose.onNodeWithTag("device-status").assertTextEquals("BLE write fixture")
        compose.onNodeWithTag("home-device-sheet-close").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(compose.activity.getString(R.string.measurement_measure)).assertIsEnabled()
        compose.onNodeWithText("GLM fixture").assertIsDisplayed()
        assertEquals(0, fake.disconnectCalls)
        assertEquals(0, fake.connectedAddresses.size)
    }

    @Test fun manualDisconnectStopsAutoReconnectAndPreservesSavedDevice() {
        deliverOnMain { fake.ready() }
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-status").performClick()
        waitForTag("home-device-sheet")
        compose.waitForIdle()
        compose.onNodeWithTag("device-disconnect").performClick()
        compose.waitForIdle()
        assertEquals(1, fake.disconnectCalls)
        assertEquals("AA:BB:CC:DD:EE:FF", fake.savedAddress)
        // Let the original reconnect interval elapse: manual disconnect must not schedule a retry.
        Thread.sleep(1_300)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitForIdle()
        assertEquals(0, fake.connectSavedCalls)
        assertEquals(0, fake.connectedAddresses.size)
        compose.onNodeWithTag("home-device-sheet-close").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(compose.activity.getString(R.string.home_device_disconnected)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, fake.disconnectCalls) }
    }

    @Test fun recreationClosesTransientSheetAndRestoresFilterWithoutIssuingCommands() {
        val photoLabel = compose.activity.getString(R.string.project_filter_photo)
        compose.onNodeWithText(photoLabel).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-status").performClick()
        waitForTag("home-device-sheet")
        compose.waitForIdle()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-sheet").assertDoesNotExist()
        compose.onNodeWithText(photoLabel).assertIsSelected()
        val recreated = fake
        assertEquals(0, recreated.scanIds.size)
        assertEquals(0, recreated.connectedAddresses.size)
        assertEquals(0, recreated.connectSavedCalls)
    }

    @Test fun repeatedScanTapWhileInFlightDoesNotReplaceTheActiveScan() {
        val first = openPanelAndScan()
        compose.waitForIdle()
        compose.onNodeWithTag("device-scan").assertIsNotEnabled()
        compose.onNodeWithTag("device-scan").performClick()
        compose.waitForIdle()
        assertEquals("Repeat tap must not start a second scan", listOf(first), fake.scanIds)

        deliverOnMain { fake.fail(BleFailure.SCAN, first) }
        compose.waitForIdle()
        compose.onNodeWithTag("device-scan").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(2, fake.scanIds.size)
        assertTrue(fake.scanIds[1] != first)
    }

    @Test fun repeatedConnectSavedTapDoesNotRestartInFlightConnection() {
        deliverOnMain {
            fake.savedAddress = "AA:BB:CC:DD:EE:FF"
            fake.savedName = "GLM fixture"
        }
        withPausedActivity(compose.activityRule.scenario) { }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-status").performClick()
        waitForTag("home-device-sheet")
        compose.waitForIdle()
        compose.onNodeWithTag("device-connect-saved").assertIsEnabled().performClick()
        compose.waitUntil(5_000) { fake.connectSavedCalls == 1 }
        compose.waitForIdle()
        compose.onNodeWithTag("device-connect-saved").assertIsNotEnabled()
        compose.onNodeWithTag("device-connect-saved").performClick()
        Thread.sleep(200)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitForIdle()
        assertEquals(1, fake.connectSavedCalls)

        deliverOnMain { fake.ready() }
        compose.waitForIdle()
        compose.onNodeWithTag("device-disconnect").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(1, fake.disconnectCalls)
        // An explicit retry after completion is accepted and starts exactly one operation.
        compose.onNodeWithTag("device-connect-saved").assertIsEnabled().performClick()
        compose.waitUntil(5_000) { fake.connectSavedCalls == 2 }
        compose.waitForIdle()
        assertEquals(2, fake.connectSavedCalls)
    }

    @Test fun manualDisconnectPauseSurvivesRecreationAndExplicitConnectResumesOnce() {
        deliverOnMain { fake.ready() }
        compose.waitForIdle()
        compose.onNodeWithTag("home-device-status").performClick()
        waitForTag("home-device-sheet")
        compose.waitForIdle()
        compose.onNodeWithTag("device-disconnect").performClick()
        compose.waitForIdle()
        assertEquals(1, fake.disconnectCalls)
        Thread.sleep(1_200)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitForIdle()
        assertEquals(0, fake.connectSavedCalls)
        compose.onNodeWithTag("home-device-sheet-close").performClick()
        compose.waitForIdle()

        val recreatedFakes = mutableListOf<FakeBle>()
        MainActivity.bleControllerFactory = { _, listener ->
            FakeBle(listener).apply {
                savedAddress = "AA:BB:CC:DD:EE:FF"
                savedName = "GLM fixture"
            }.also { recreatedFakes += it }
        }
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        assertEquals(1, recreatedFakes.size)
        val recreated = recreatedFakes.single()
        Thread.sleep(1_200)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitForIdle()
        assertEquals("Recreation after manual disconnect must not auto connect", 0, recreated.connectSavedCalls)
        assertEquals(0, recreated.connectedAddresses.size)
        assertEquals(0, recreated.scanIds.size)
        compose.onNodeWithText(compose.activity.getString(R.string.home_device_disconnected)).assertIsDisplayed()

        compose.onNodeWithTag("home-device-status").performClick()
        waitForTag("home-device-sheet")
        compose.waitForIdle()
        compose.onNodeWithTag("device-connect-saved").assertIsEnabled().performClick()
        compose.waitUntil(5_000) { recreated.connectSavedCalls == 1 }
        compose.waitForIdle()
        compose.onNodeWithTag("device-connect-saved").assertIsNotEnabled().performClick()
        Thread.sleep(200)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitForIdle()
        assertEquals(1, recreated.connectSavedCalls)
    }

    @Test fun cancelledOrPartialPermissionResultDoesNotActAndFullGrantRetryRunsOnce() {
        MainActivity.permissionStateOverride = false
        val requests = mutableListOf<List<String>>()
        MainActivity.permissionRequestOverride = { _, permissions -> requests += permissions.toList() }
        openPanelAndClickScan()
        compose.waitForIdle()
        assertEquals(1, requests.size)
        assertEquals(0, fake.scanIds.size)
        compose.onNodeWithTag("device-scan").assertIsNotEnabled()
        compose.onNodeWithTag("device-scan").performClick()
        compose.waitForIdle()
        assertEquals("Pending permission request must not be launched twice", 1, requests.size)
        assertEquals(0, fake.scanIds.size)

        deliverOnMain { compose.activity.onPermissionResult(emptyMap()) }
        compose.waitForIdle()
        assertEquals(0, fake.scanIds.size)
        // A duplicate callback for the same consumed result must not act.
        deliverOnMain { compose.activity.onPermissionResult(mapOf(Manifest.permission.BLUETOOTH_SCAN to true)) }
        compose.waitForIdle()
        assertEquals(0, fake.scanIds.size)

        waitForTag("home-device-sheet")
        compose.onNodeWithTag("device-scan").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(2, requests.size)
        deliverOnMain {
            compose.activity.onPermissionResult(mapOf(
                Manifest.permission.BLUETOOTH_SCAN to true,
                Manifest.permission.BLUETOOTH_CONNECT to false,
            ))
        }
        compose.waitForIdle()
        assertEquals("Partial grants must not start a scan", 0, fake.scanIds.size)

        waitForTag("home-device-sheet")
        MainActivity.permissionStateOverride = true
        compose.onNodeWithTag("device-scan").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals("Explicit retry once fully granted runs exactly one scan", 1, fake.scanIds.size)
        assertEquals(2, requests.size)
        deliverOnMain { compose.activity.onPermissionResult(emptyMap()) }
        compose.waitForIdle()
        assertEquals(1, fake.scanIds.size)
    }

    @Test fun emptyPermissionMapStillActsOnceWhenSystemPermissionsAreActuallyGranted() {
        MainActivity.permissionStateOverride = false
        MainActivity.permissionRequestOverride = { _, _ -> }
        openPanelAndClickScan()
        compose.waitForIdle()
        assertEquals(0, fake.scanIds.size)
        MainActivity.permissionStateOverride = true
        deliverOnMain { compose.activity.onPermissionResult(emptyMap()) }
        compose.waitForIdle()
        assertEquals("Actual grant state, not the returned map, decides the action", 1, fake.scanIds.size)
        deliverOnMain { compose.activity.onPermissionResult(emptyMap()) }
        compose.waitForIdle()
        assertEquals("The same result is consumed at most once", 1, fake.scanIds.size)
    }

    @Test fun pendingPermissionRequestSurvivesRecreationWithoutRelaunch() {
        MainActivity.permissionStateOverride = false
        val requests = mutableListOf<List<String>>()
        MainActivity.permissionRequestOverride = { _, permissions -> requests += permissions.toList() }
        openPanelAndClickScan()
        compose.waitForIdle()
        assertEquals(1, requests.size)
        assertEquals(0, fake.scanIds.size)

        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        assertEquals("Recreation must not relaunch the same pending permission request", 1, requests.size)
        assertEquals(0, fake.scanIds.size)
        deliverOnMain { compose.activity.onPermissionResult(emptyMap()) }
        compose.waitForIdle()
        assertEquals(0, fake.scanIds.size)

        MainActivity.permissionStateOverride = true
        waitForTag("home-device-sheet")
        compose.onNodeWithTag("device-scan").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(1, fake.scanIds.size)
        assertEquals(1, requests.size)
    }

    @Test fun exportCancelAfterRecreationPreservesPendingIdAndNeverExports() {
        val services = ProjectServices.get(compose.activity)
        val project = runBlocking { services.createSketch("Export cancel fixture").await() }
        val id = project.manifest.projectId
        val launched = mutableListOf<String>()
        MainActivity.projectExportLaunchOverride = { _, fileName -> launched += fileName }
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { compose.activity.exportProject(id) }
            compose.waitForIdle()
            assertEquals(1, launched.size)
            assertEquals(id, compose.activity.pendingExportProjectIdForTest())
            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            val recreated = compose.activity
            assertEquals("Pending export id must survive recreation", id, recreated.pendingExportProjectIdForTest())
            InstrumentationRegistry.getInstrumentation().runOnMainSync { recreated.onExportDocumentResult(null) }
            compose.waitForIdle()
            assertNull(recreated.pendingExportProjectIdForTest())
            assertTrue(services.projects.value.any { it.info.id == id })
        } finally {
            MainActivity.projectExportLaunchOverride = null
            runBlocking { runCatching { services.delete(id).await() } }
        }
    }

    @Test fun repeatedCreateSketchTapWhileSavingCreatesAndNavigatesOnce() {
        val services = ProjectServices.get(compose.activity)
        runBlocking { services.refresh().await() }
        compose.waitForIdle()
        val gate = CompletableDeferred<Unit>()
        services.createSketchGate = gate
        val opened = mutableListOf<String>()
        MainActivity.openSketchProjectOverride = { opened += it }
        val beforeIds = services.projects.value.map { it.info.id }.toSet()
        var createdId: String? = null
        try {
            compose.onNodeWithTag("home-create-sketch").assertIsEnabled().performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("home-create-sketch").assertIsNotEnabled()
            compose.onNodeWithTag("home-create-sketch").performClick()
            compose.onNodeWithTag("home-create-sketch").performClick()
            Thread.sleep(200)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            compose.waitForIdle()
            assertTrue("Repeat taps while saving must not navigate", opened.isEmpty())

            gate.complete(Unit)
            compose.waitUntil(5_000) { opened.size == 1 }
            compose.waitForIdle()
            createdId = opened.single()
            Thread.sleep(300)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            compose.waitForIdle()
            assertEquals("One accepted create produces one navigation", listOf(createdId), opened)
            val afterIds = services.projects.value.map { it.info.id }.toSet()
            assertEquals("One accepted create produces one stored project", setOf(createdId), afterIds - beforeIds)
            compose.onNodeWithTag("home-create-sketch").assertIsEnabled()
        } finally {
            services.createSketchGate = null
            MainActivity.openSketchProjectOverride = null
            if (!gate.isCompleted) gate.complete(Unit)
            if (createdId != null) runBlocking { runCatching { services.delete(createdId!!).await() } }
        }
    }
}
