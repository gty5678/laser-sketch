package com.example.boschlaser

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.boschlaser.shared.ble.BleFailure
import com.example.boschlaser.shared.ble.BlePhase
import com.example.boschlaser.shared.measurement.LaserDevicePhase
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityPermissionSyncInstrumentedTest {
    private class FakeBle(private val listener: BoschBleManager.Listener, saved: Boolean) : BoschBleController {
        val state = MutableStateFlow(BleManagerState())
        override val connectionState = state
        override var savedAddress: String? = if (saved) "AA:BB:CC:DD:EE:FF" else null
        override var savedName: String? = if (saved) "Saved fixture" else null
        override var isConnected: Boolean = false
        val scanIds = mutableListOf<Long>()
        val connectedAddresses = mutableListOf<String>()
        var connectSavedCalls = 0
        var disconnectCalls = 0
        override fun scanAndConnect(scanId: Long) { scanIds += scanId }
        override fun connectSaved(): Boolean { connectSavedCalls++; return false }
        override fun connectAddress(address: String) { connectedAddresses += address }
        override fun disconnect() { disconnectCalls++ }
        override fun send(payload: ByteArray): Boolean = false
        override fun close() {}
        fun failPermission() = listener.onBleFailure(BleFailure.PERMISSION, 0L)
        fun connected(name: String = "GLM fixture", address: String = "AA:BB:CC:DD:EE:FF") =
            listener.onConnected(name, address)
    }

    private lateinit var fake: FakeBle
    private val setup = object : ExternalResource() {
        override fun before() {
            MainActivity.permissionStateOverride = true
            MainActivity.bleControllerFactory = { _, listener ->
                FakeBle(listener, saved = true).also { fake = it }
            }
        }
        override fun after() {
            MainActivity.bleControllerFactory = null
            MainActivity.permissionStateOverride = null
        }
    }
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(setup).around(compose)
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    private fun onMain(block: () -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
        compose.waitForIdle()
    }

    private fun pauseResume() {
        withPausedActivity(compose.activityRule.scenario) { }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitForIdle()
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(timeoutMillis = 3_000) {
            compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun returningFromSettingsSyncsPermissionWithoutScanningOrConnectingAndKeepsDenialWhenStillDenied() {
        compose.waitForIdle()
        val scanBaseline = fake.scanIds.size
        val addressBaseline = fake.connectedAddresses.size
        val disconnectBaseline = fake.disconnectCalls
        val connectSavedBaseline = fake.connectSavedCalls

        MainActivity.permissionStateOverride = false
        onMain { fake.failPermission() }
        compose.onNodeWithText(compose.activity.getString(R.string.home_device_permission)).assertIsDisplayed()
        compose.onNodeWithTag("home-device-status").performClick()
        waitForTag("home-device-sheet")
        compose.onNodeWithTag("device-connect-saved").assertIsNotEnabled()
        compose.onNodeWithTag("home-device-sheet-close").performClick()
        compose.waitForIdle()

        pauseResume()
        compose.onNodeWithText(compose.activity.getString(R.string.home_device_permission)).assertIsDisplayed()
        compose.onNodeWithTag("home-device-status").performClick()
        waitForTag("home-device-sheet")
        compose.onNodeWithTag("device-connect-saved").assertIsNotEnabled()
        compose.onNodeWithTag("home-device-sheet-close").performClick()
        compose.waitForIdle()

        MainActivity.permissionStateOverride = true
        pauseResume()
        compose.onNodeWithTag("home-device-status").performClick()
        waitForTag("home-device-sheet")
        compose.onNodeWithTag("device-connect-saved").assertIsEnabled()
        compose.onNodeWithTag("home-device-sheet-close").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(compose.activity.getString(R.string.home_device_permission)).assertDoesNotExist()

        assertEquals(scanBaseline, fake.scanIds.size)
        assertEquals(addressBaseline, fake.connectedAddresses.size)
        assertEquals(disconnectBaseline, fake.disconnectCalls)
        assertEquals(connectSavedBaseline, fake.connectSavedCalls)
    }

    @Test fun readyDeviceStaysReadyAcrossForegroundPermissionSync() {
        onMain {
            fake.isConnected = true
            fake.state.value = BleManagerState(BlePhase.READY, null, LaserDevicePhase.READY, null)
            fake.connected()
        }
        compose.waitForIdle()
        compose.onNodeWithText("GLM fixture").assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.measurement_measure)).assertIsEnabled()

        val scanBaseline = fake.scanIds.size
        val addressBaseline = fake.connectedAddresses.size
        val disconnectBaseline = fake.disconnectCalls
        MainActivity.permissionStateOverride = false
        pauseResume()

        compose.onNodeWithText("GLM fixture").assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.measurement_measure)).assertIsEnabled()
        compose.onNodeWithTag("home-device-status").performClick()
        waitForTag("home-device-sheet")
        compose.onNodeWithTag("device-disconnect").assertIsEnabled()
        compose.onNodeWithTag("device-connect-saved").assertIsNotEnabled()
        compose.onNodeWithTag("home-device-sheet-close").performClick()
        compose.waitForIdle()
        assertEquals(scanBaseline, fake.scanIds.size)
        assertEquals(addressBaseline, fake.connectedAddresses.size)
        assertEquals(disconnectBaseline, fake.disconnectCalls)
    }
}
