package com.example.boschlaser

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
class MainActivityColdStartReconnectInstrumentedTest {
    private class SavedBle(private val listener: BoschBleManager.Listener) : BoschBleController {
        val state = MutableStateFlow(BleManagerState())
        override val connectionState = state
        override var savedAddress: String? = "AA:BB:CC:DD:EE:FF"
        override var savedName: String? = "Saved fixture"
        override var isConnected: Boolean = false
        var connectSavedCalls = 0
        val connectedAddresses = mutableListOf<String>()
        override fun scanAndConnect(scanId: Long) = Unit
        override fun connectSaved(): Boolean {
            connectSavedCalls++
            return false
        }
        override fun connectAddress(address: String) { connectedAddresses += address }
        override fun disconnect() = Unit
        override fun send(payload: ByteArray): Boolean = false
        override fun close() = Unit
        fun ready(name: String = "GLM fixture", address: String = "AA:BB:CC:DD:EE:FF") {
            isConnected = true
            state.value = BleManagerState(BlePhase.READY, null, LaserDevicePhase.READY, null)
            listener.onConnected(name, address)
        }
    }

    private lateinit var fake: SavedBle
    private val setup = object : ExternalResource() {
        override fun before() {
            MainActivity.permissionStateOverride = true
            MainActivity.bleControllerFactory = { _, listener ->
                SavedBle(listener).also { fake = it }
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

    @Test fun coldStartWithoutManualPauseStillAutoConnectsSavedDeviceOnce() {
        compose.waitUntil(5_000) { fake.connectSavedCalls == 1 }
        compose.waitForIdle()
        assertEquals(1, fake.connectSavedCalls)
        Thread.sleep(1_200)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitForIdle()
        assertEquals("Cold start keeps the saved-device reconnect policy without duplicating attempts",
            1, fake.connectSavedCalls)
    }
}
