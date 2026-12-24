package com.example.boschlaser

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import com.example.boschlaser.ui.HomeScreen
import com.example.boschlaser.ui.HomeLabels
import com.example.boschlaser.ui.HomeProjects
import com.example.boschlaser.ui.HomeStyle
import com.example.boschlaser.ui.ProjectFilter
import com.example.boschlaser.ui.ProjectOpenDestination
import com.example.boschlaser.ui.appLightColorScheme
import com.example.boschlaser.ui.projectOpenDestinations
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.example.boschlaser.ui.AndroidMeasurements
import com.example.boschlaser.ui.AndroidProjectThumbnail
import com.example.boschlaser.ui.ProjectLabels
import com.example.boschlaser.ui.rememberAndroidProjectListState
import com.example.boschlaser.ui.DeviceLabels
import com.example.boschlaser.ui.DeviceScreen
import com.example.boschlaser.ui.DeviceScreenState
import com.example.boschlaser.ui.HomeDeviceDetail
import com.example.boschlaser.ui.HomeDeviceInput
import com.example.boschlaser.ui.HomeScanOutcome
import com.example.boschlaser.ui.HomeScanRound
import com.example.boschlaser.ui.homeDeviceDetailForFailure
import com.example.boschlaser.ui.projectHomeDevice
import com.example.boschlaser.shared.ble.BleFailure
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import com.example.boschlaser.shared.measurement.MeasurementRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity(), BoschBleManager.Listener {
    companion object {
        /** Test-only hooks; production uses the real manager and platform permission check. */
        internal var bleControllerFactory: ((MainActivity, BoschBleManager.Listener) -> BoschBleController)? = null
        @Volatile internal var permissionStateOverride: Boolean? = null
        @Volatile internal var permissionRequestOverride: ((MainActivity, Array<String>) -> Unit)? = null
        @Volatile internal var projectExportLaunchOverride: ((MainActivity, String) -> Unit)? = null
        @Volatile internal var openSketchProjectOverride: ((String) -> Unit)? = null
    }

    private lateinit var ble: BoschBleController
    private var showDevice by mutableStateOf(false)
    private var showMeasurements by mutableStateOf(false)
    private var projectFilter by mutableStateOf(ProjectFilter.ALL)
    private var deviceUi by mutableStateOf(DeviceScreenState("", ""))
    private var connectedName by mutableStateOf<String?>(null)
    private var deviceLocalNotice by mutableStateOf(HomeDeviceDetail.NONE)
    private var permissionDenied by mutableStateOf(false)
    private var permissionsGranted by mutableStateOf(false)
    private var scanRound by mutableStateOf(HomeScanRound())
    private var pendingCandidates by mutableStateOf<List<BoschBleManager.ScanCandidate>>(emptyList())
    private var panelInteractionId = 0L
    private var scanPanelInteractionId = -1L
    private var candidatePicker: AlertDialog? = null
    private var pickerScanId: Long? = null
    private var pickerPanelInteractionId = -1L
    private var homeVisible = false
    private var homeFocused = false
    private var permissionRequestInFlight by mutableStateOf(false)
    private var manualDisconnectPaused = false
    private var connectRequestInFlight by mutableStateOf(false)
    /** READY connection session currently owned by the host; stale callbacks from older sessions are ignored. */
    private var connectionSessionId: Long = 0L
    private var connectionActive = false
    private var retiredConnectionSession: Long? = null
    private var createSketchInFlight by mutableStateOf(false)

    private val measurementScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val projectServices by lazy { ProjectServices.get(this) }
    private var projectJob: Job? = null
    private var pendingExportProjectId: String? = null
    private val measurementServices by lazy { MeasurementServices.get(this) }
    private val measurements: List<Measurement>
        get() = measurementServices.service.records.value.map { it.toLegacyMeasurement(this) }
    private val handler = Handler(Looper.getMainLooper())
    private var autoReconnectEnabled = true
    private var reconnectAttempt = 0

    private val reconnectRunnable = Runnable {
        if (!autoReconnectEnabled || ble.isConnected || ble.savedAddress == null || !hasPermissions()) return@Runnable
        reconnectAttempt++
        connectRequestInFlight = true
        deviceLocalNotice = HomeDeviceDetail.RECONNECTING
        deviceUi = deviceUi.copy(status = getString(R.string.device_reconnecting, reconnectAttempt))
        ble.connectSaved()
        handler.removeCallbacks(reconnectTimeout)
        handler.postDelayed(reconnectTimeout, 10_000)
    }

    private val reconnectTimeout = Runnable {
        if (!autoReconnectEnabled || ble.isConnected) return@Runnable
        connectRequestInFlight = false
        deviceLocalNotice = HomeDeviceDetail.RECONNECT_TIMEOUT
        deviceUi = deviceUi.copy(status = getString(R.string.device_retry_timeout))
        ble.disconnect()
        scheduleAutoReconnect(reconnectDelay())
    }

    private enum class PermissionAction { SCAN, CONNECT_SAVED }
    private var pendingPermissionAction: PermissionAction? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result -> onPermissionResult(result) }

    /**
     * A result is consumed at most once and trusts the real permission state, never the map's
     * shape: a cancelled picker returns an empty map. Missing/cancelled grants must not act.
     */
    internal fun onPermissionResult(@Suppress("UNUSED_PARAMETER") result: Map<String, Boolean>) {
        if (!permissionRequestInFlight) return
        permissionRequestInFlight = false
        if (hasPermissions()) {
            permissionDenied = false
            permissionsGranted = true
            deviceLocalNotice = HomeDeviceDetail.NONE
            updateDisconnectedControls()
            deviceUi = deviceUi.copy(status = getString(R.string.device_permission_granted))
            val action = pendingPermissionAction
            pendingPermissionAction = null
            if (action != null) performPermissionAction(action) else startAutoReconnect()
        } else {
            pendingPermissionAction = null
            permissionDenied = true
            permissionsGranted = false
            deviceLocalNotice = HomeDeviceDetail.NONE
            openDevicePanel()
            deviceUi = deviceUi.copy(status = getString(R.string.device_permission_needed), canConnectSaved = false)
        }
    }

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val pending = measurementServices.exportCsv(uri)
        measurementScope.launch {
            try { pending.await(); toast(getString(R.string.measurement_csv_complete)) }
            catch (failure: CancellationException) { throw failure }
            catch (_: Exception) { toast(getString(R.string.measurement_csv_failed)) }
        }
    }

    private val projectImportLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val pending = projectServices.importProject(uri)
        measurementScope.launch {
            try { toast(getString(R.string.project_import_complete, pending.await().manifest.name)) }
            catch (failure: CancellationException) { throw failure }
            catch (_: Exception) { projectServices.acknowledgeError(); toast(getString(R.string.project_import_failed)) }
        }
    }
    private val projectExportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        onExportDocumentResult(uri)
    }

    internal fun onExportDocumentResult(uri: Uri?) {
        val id = pendingExportProjectId
        pendingExportProjectId = null
        if (uri == null || id == null) return
        val pending = projectServices.exportProject(id, uri)
        measurementScope.launch {
            try { pending.await(); toast(getString(R.string.project_export_complete)) }
            catch (failure: CancellationException) { throw failure }
            catch (_: Exception) { projectServices.acknowledgeError(); toast(getString(R.string.project_export_failed)) }
        }
    }

    internal fun exportProject(id: String) {
        pendingExportProjectId = id
        val override = projectExportLaunchOverride
        if (override != null) override(this, "LaserSketch-${dateForFile()}.lsk")
        else projectExportLauncher.launch("LaserSketch-${dateForFile()}.lsk")
    }

    internal fun pendingExportProjectIdForTest(): String? = pendingExportProjectId

    override fun onSaveInstanceState(outState: Bundle) {
        pendingExportProjectId?.let { outState.putString("exportProjectId", it) }
        pendingPermissionAction?.let { outState.putString("permissionAction", it.name) }
        if (permissionRequestInFlight) outState.putBoolean("permissionRequestInFlight", true)
        if (manualDisconnectPaused) outState.putBoolean("manualDisconnectPaused", true)
        outState.putString("projectFilter", projectFilter.name)
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingExportProjectId = savedInstanceState?.getString("exportProjectId")
        pendingPermissionAction = PermissionAction.entries.firstOrNull { it.name == savedInstanceState?.getString("permissionAction") }
        permissionRequestInFlight = savedInstanceState?.getBoolean("permissionRequestInFlight", false) == true
        manualDisconnectPaused = savedInstanceState?.getBoolean("manualDisconnectPaused", false) == true
        if (manualDisconnectPaused) autoReconnectEnabled = false
        projectFilter = ProjectFilter.entries.firstOrNull { it.name == savedInstanceState?.getString("projectFilter") } ?: ProjectFilter.ALL
        supportActionBar?.hide()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        @Suppress("DEPRECATION")
        window.statusBarColor = ContextCompat.getColor(this, R.color.home_page_background)
        @Suppress("DEPRECATION")
        window.navigationBarColor = ContextCompat.getColor(this, R.color.home_page_background)
        deviceUi = DeviceScreenState(getString(R.string.device_disconnected), getString(R.string.device_none_saved))
        ble = bleControllerFactory?.invoke(this, this) ?: BoschBleManager(this, this)
        deviceUi = deviceUi.copy(device = if (ble.savedAddress != null) {
            getString(R.string.device_saved, ble.savedName ?: getString(R.string.ble_default_device), ble.savedAddress)
        } else getString(R.string.device_none_saved))
        updateDisconnectedControls()
        buildInterface()
        measurementScope.launch {
            measurementServices.errors.collect { toast(getString(R.string.measurement_storage_failed)) }
        }
        ensurePermissions()
    }

    override fun onStart() {
        super.onStart()
        homeVisible = true
        projectJob = measurementScope.launch {
            launch { projectServices.errors.collect { pending ->
                if (pending) { toast(getString(R.string.project_storage_failed)); projectServices.acknowledgeError() }
            } }
            launch { projectServices.migrationNotices.collect { pending ->
                if (pending) { toast(getString(R.string.project_migration_notice)); projectServices.acknowledgeMigrationNotice() }
            } }
            launch { projectServices.corruptedProjects.collect { count ->
                if (count > 0) { toast(getString(R.string.project_corrupted_notice, count)); projectServices.acknowledgeCorruptedProjects() }
            } }
        }
    }

    override fun onPause() {
        homeFocused = false
        if (!permissionRequestInFlight) {
            invalidatePanelInteraction()
            detachCandidatePicker()
            showDevice = false
        }
        super.onPause()
    }

    override fun onStop() {
        homeVisible = false
        homeFocused = false
        invalidatePanelInteraction()
        detachCandidatePicker()
        showDevice = false
        projectJob?.cancel()
        projectJob = null
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        homeFocused = true
        projectServices.refresh()
        if (::ble.isInitialized) syncBluetoothPermissionState()
    }

    private fun buildInterface() {
        setContentView(ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MaterialTheme(colorScheme = appLightColorScheme()) {
                    val records by measurementServices.service.records.collectAsStateWithLifecycle()
                    // Hoisted above the history branch so returning home, rotation and measurement updates
                    // keep the user's scroll position; items are keyed by stable project ID.
                    val homeGridState = rememberLazyGridState()
                    if (showMeasurements) {
                        Column(Modifier.fillMaxSize().systemBarsPadding()) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                TextButton(onClick = { showMeasurements = false }) { Text(getString(R.string.annotation_back)) }
                                Text(getString(R.string.home_measurement_history), style = MaterialTheme.typography.titleLarge)
                            }
                            Box(Modifier.fillMaxWidth().weight(1f)) {
                                AndroidMeasurements(measurementServices.service, deviceUi.connected,
                                    onMeasure = { ble.send(BoschProtocol.greenMeasureKey) }, onClear = ::confirmClearMeasurements,
                                    onExport = { exportLauncher.launch("bosch-glm-${dateForFile()}.csv") },
                                    onDelete = { id -> measurementServices.enqueue { delete(id) } })
                            }
                        }
                    } else {
                        val latestValue = records.lastOrNull()?.measurement?.valueMm
                            ?.let { getString(R.string.measurement_distance, "%.1f".format(Locale.US, it)) }
                            ?: getString(R.string.measurement_distance_empty)
                        val bleState by ble.connectionState.collectAsStateWithLifecycle()
                        val stalePermissionFailure = permissionsGranted && !permissionDenied &&
                            deviceLocalNotice != HomeDeviceDetail.PERMISSION_NEEDED
                        val devicePresentation = projectHomeDevice(HomeDeviceInput(
                            bluetooth = bleState.transportPhase,
                            transportFailure = bleState.transportFailure?.takeUnless {
                                stalePermissionFailure && it == BleFailure.PERMISSION
                            },
                            device = bleState.devicePhase,
                            deviceFailure = bleState.deviceFailure?.takeUnless {
                                stalePermissionFailure && it == BleFailure.PERMISSION
                            },
                            localNotice = deviceLocalNotice, permissionDenied = permissionDenied,
                            deviceName = connectedName, savedName = ble.savedName,
                            hasSavedDevice = ble.savedAddress != null && permissionsGranted,
                            permissionsGranted = permissionsGranted,
                            allowScanWhenReady = true, allowDisconnectWhileActive = false,
                            scanRound = scanRound))
                        val projectList = rememberAndroidProjectListState(
                            services = projectServices,
                            filter = projectFilter,
                            updatedLabel = { timestamp ->
                                getString(R.string.project_updated, SimpleDateFormat(
                                    "yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp)))
                            },
                        )
                        val projectLabels = ProjectLabels(
                            emptyTitle = getString(R.string.project_empty_title_all),
                            emptyAll = getString(R.string.project_empty_all),
                            emptySketchTitle = getString(R.string.project_empty_title_sketch),
                            emptySketch = getString(R.string.project_empty_sketch),
                            emptyPhotoTitle = getString(R.string.project_empty_title_photo),
                            emptyPhoto = getString(R.string.project_empty_photo),
                            showAll = getString(R.string.project_filter_show_all),
                            importAction = getString(R.string.project_import_action),
                            loading = getString(R.string.project_loading),
                            loadFailedTitle = getString(R.string.project_load_failed_title),
                            loadFailed = getString(R.string.project_load_failed),
                            retry = getString(R.string.project_retry),
                            preview = getString(R.string.project_preview),
                            rename = getString(R.string.project_rename),
                            delete = getString(R.string.project_delete),
                            export = getString(R.string.project_export),
                            more = getString(R.string.project_actions),
                            moreFor = getString(R.string.project_actions_for),
                            sketchBadge = getString(R.string.project_badge_sketch),
                            photoBadge = getString(R.string.project_badge_photo),
                        )
                        HomeScreen(
                            labels = HomeLabels(
                                importProject = getString(R.string.project_import_copy),
                                addPhoto = getString(R.string.home_add_photo), addSketch = getString(R.string.home_add_sketch),
                                device = getString(R.string.device_title), settings = getString(R.string.app_settings),
                                close = getString(R.string.annotation_status_close), brand = getString(R.string.home_brand),
                                deviceDisconnected = getString(R.string.home_device_disconnected),
                                deviceScanning = getString(R.string.home_device_scanning),
                                deviceConnecting = getString(R.string.home_device_connecting),
                                deviceReconnecting = getString(R.string.home_device_reconnecting),
                                deviceReady = getString(R.string.home_device_ready),
                                devicePermission = getString(R.string.home_device_permission),
                                deviceBluetoothOff = getString(R.string.home_device_bluetooth_off),
                                deviceError = getString(R.string.home_device_error),
                                deviceScanEmpty = getString(R.string.home_device_scan_empty),
                                deviceAwaitingChoice = getString(R.string.home_device_awaiting_choice),
                                latestMeasurement = getString(R.string.home_latest_reading),
                                lastMeasurement = getString(R.string.home_last_reading),
                                measure = getString(R.string.measurement_measure),
                                history = getString(R.string.home_measurement_history),
                                projects = getString(R.string.home_projects),
                                filterAll = getString(R.string.project_filter_all),
                                filterSketch = getString(R.string.project_filter_sketch),
                                filterPhoto = getString(R.string.project_filter_photo)),
                            style = HomeStyle(),
                            devicePresentation = devicePresentation,
                            showDevice = showDevice, latestValue = latestValue, canMeasure = deviceUi.connected,
                            filter = projectFilter, onFilterChange = { projectFilter = it },
                            onImport = { closeDevicePanel(); projectImportLauncher.launch(arrayOf("*/*")) },
                            onSettings = { closeDevicePanel(); showAppSettings() },
                            onMeasure = { ble.send(BoschProtocol.greenMeasureKey) },
                            onOpenHistory = { closeDevicePanel(); showMeasurements = true },
                            onAddPhoto = { closeDevicePanel(); showImageSourceChooser() },
                            onAddSketch = { closeDevicePanel(); createSketchProject() },
                            onOpenDevice = { openDevicePanel() }, onDismissDevice = { closeDevicePanel() },
                            projects = HomeProjects(
                                cards = projectList.cards,
                                labels = projectLabels,
                                loadState = projectList.loadState,
                                hasAnyProjects = projectList.hasAnyProjects,
                                onOpen = ::openProjectFromHome,
                                onRename = { id ->
                                    projectServices.projects.value.firstOrNull { it.info.id == id }?.info?.let {
                                        showRenameSketchDialog(SketchProjectSummary(it.id, it.name, it.updatedAt))
                                    }
                                },
                                onDelete = { id ->
                                    projectServices.projects.value.firstOrNull { it.info.id == id }?.info?.let {
                                        confirmDeleteSketch(SketchProjectSummary(it.id, it.name, it.updatedAt))
                                    }
                                },
                            onExport = ::exportProject,
                            onRetry = { projectServices.refresh() },
                            thumbnail = { card ->
                                projectList.entries[card.id]?.let { AndroidProjectThumbnail(projectServices, it) }
                            },
                        ),
                        gridState = homeGridState,
                            canCreateSketch = !createSketchInFlight,
                            device = {
                                val scanRequestActive = scanRound.outcome == HomeScanOutcome.SCANNING ||
                                    (permissionRequestInFlight && pendingPermissionAction == PermissionAction.SCAN)
                                val connectRequestActive = connectRequestInFlight ||
                                    (permissionRequestInFlight && pendingPermissionAction == PermissionAction.CONNECT_SAVED)
                                DeviceScreen(
                                    deviceUi.copy(scanInFlight = scanRequestActive, connectSavedInFlight = connectRequestActive),
                                    DeviceLabels(getString(R.string.device_title), getString(R.string.device_scan),
                                    getString(R.string.device_connect_saved), getString(R.string.device_disconnect)),
                                    onScan = { requirePermissionThen(PermissionAction.SCAN) },
                                    onConnectSaved = { requirePermissionThen(PermissionAction.CONNECT_SAVED) },
                                    onDisconnect = {
                                        manualDisconnectPaused = true
                                        autoReconnectEnabled = false
                                        connectRequestInFlight = false
                                        cancelAutoReconnect()
                                        endScanRound(clearCandidates = true)
                                        ble.disconnect()
                                        onDisconnected(connectionSessionId)
                                    },
                                    candidates = if (scanRound.outcome == HomeScanOutcome.AWAITING_CHOICE) {
                                        pendingCandidates.map { it.displayText }
                                    } else emptyList(),
                                    onSelectCandidate = ::selectPendingCandidate)
                            },
                            deviceIcon = { Icon(painterResource(R.drawable.ic_device), contentDescription = null) },
                        )
                    }
                }
            }
        })
    }

    private fun showAppSettings() {
        closeDevicePanel()
        AlertDialog.Builder(this).setTitle(R.string.app_settings)
            .setItems(arrayOf(getString(R.string.app_language))) { _, _ -> showLanguageChooser() }
            .setNegativeButton(R.string.action_cancel, null).show()
    }

    private fun showLanguageChooser() {
        val tags = listOf("", "zh-Hans", "zh-Hant", "ja", "ko", "en")
        val names = arrayOf(getString(R.string.language_system), getString(R.string.language_zh_hans),
            getString(R.string.language_zh_hant), getString(R.string.language_ja),
            getString(R.string.language_ko), getString(R.string.language_en))
        val current = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().toLanguageTags()
        AlertDialog.Builder(this).setTitle(R.string.app_language)
            .setSingleChoiceItems(names, tags.indexOf(current)) { dialog, index ->
                dialog.dismiss()
                androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(
                    androidx.core.os.LocaleListCompat.forLanguageTags(tags[index]))
            }.setNegativeButton(R.string.action_cancel, null).show()
    }

    private fun showImageSourceChooser() {
        AlertDialog.Builder(this)
            .setTitle(R.string.add_annotation)
            .setItems(arrayOf(getString(R.string.take_photo), getString(R.string.choose_image))) { _, position ->
                val source = if (position == 0) {
                    AnnotationActivity.SOURCE_CAMERA
                } else {
                    AnnotationActivity.SOURCE_GALLERY
                }
                startActivity(
                    Intent(this, AnnotationActivity::class.java).apply {
                        putExtra(AnnotationActivity.EXTRA_START_SOURCE, source)
                    },
                )
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun createSketchProject() {
        if (createSketchInFlight) return
        closeDevicePanel()
        createSketchInFlight = true
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        val pending = projectServices.createSketch(getString(R.string.project_sketch_default_name, date))
        measurementScope.launch {
            try { openSketchProject(pending.await().manifest.projectId) }
            catch (failure: CancellationException) { throw failure }
            catch (_: Exception) { /* The active project error subscription presents the failure. */ }
            finally { createSketchInFlight = false }
        }
    }

    private fun openProjectFromHome(id: String) {
        closeDevicePanel()
        val entry = projectServices.projects.value.firstOrNull { it.info.id == id } ?: return
        val destinations = projectOpenDestinations(entry, projectFilter)
        if (destinations.size <= 1) {
            when (val destination = destinations.firstOrNull()) {
                ProjectOpenDestination.Sketch -> openSketchProject(id)
                is ProjectOpenDestination.Photo -> launchAnnotationProject(id, destination.assetId)
                null -> if (entry.hasSketch) openSketchProject(id) else launchAnnotationProject(id, null)
            }
            return
        }
        val labels = destinations.map { destination ->
            when (destination) {
                ProjectOpenDestination.Sketch -> getString(R.string.project_open_sketch)
                is ProjectOpenDestination.Photo -> getString(R.string.project_photo_number,
                    entry.photoAssetIds.indexOf(destination.assetId) + 1)
            }
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle(R.string.project_choose_content)
            .setItems(labels) { _, index ->
                when (val destination = destinations[index]) {
                    ProjectOpenDestination.Sketch -> openSketchProject(id)
                    is ProjectOpenDestination.Photo -> launchAnnotationProject(id, destination.assetId)
                }
            }
            .setNegativeButton(R.string.action_cancel, null).show()
    }

    private fun showRenameProjectDialog(project: AnnotationProjectSummary) {
        val input = EditText(this).apply {
            setText(project.name)
            setSelection(text.length)
            setSingleLine(true)
            selectAll()
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.project_rename)
            .setView(input)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) toast(getString(R.string.project_name_required))
                else projectServices.rename(project.id, name)
            }
            .show()
    }

    private fun confirmDeleteProject(project: AnnotationProjectSummary) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.project_delete_title, project.name))
            .setMessage(R.string.project_delete_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.project_delete) { _, _ ->
                projectServices.delete(project.id)
            }
            .show()
    }

    private fun openAnnotationProject(projectId: String) {
        closeDevicePanel()
        val photos = projectServices.projects.value.firstOrNull { it.info.id == projectId }?.photoAssetIds.orEmpty()
        if (photos.size > 1) {
            AlertDialog.Builder(this).setTitle(R.string.project_photo_choose)
                .setItems(photos.mapIndexed { index, _ -> getString(R.string.project_photo_number, index + 1) }.toTypedArray()) { _, index ->
                    launchAnnotationProject(projectId, photos[index])
                }.show()
        } else launchAnnotationProject(projectId, photos.firstOrNull())
    }

    private fun launchAnnotationProject(projectId: String, assetId: String?) {
        startActivity(
            Intent(this, AnnotationActivity::class.java).apply {
                putExtra(AnnotationActivity.EXTRA_PROJECT_ID, projectId)
                putExtra(AnnotationActivity.EXTRA_PHOTO_ASSET_ID, assetId)
            },
        )
    }

    override fun onConnectionStatus(message: String) {
        deviceUi = deviceUi.copy(status = message)
        if (::ble.isInitialized && !ble.isConnected) measurementServices.acquisition.onConnecting()
    }

    override fun onConnected(name: String, address: String, sessionId: Long) {
        connectionSessionId = sessionId
        connectionActive = true
        retiredConnectionSession = null
        manualDisconnectPaused = false
        connectRequestInFlight = false
        autoReconnectEnabled = true
        cancelAutoReconnect()
        reconnectAttempt = 0
        connectedName = name
        permissionDenied = false
        deviceLocalNotice = HomeDeviceDetail.NONE
        endScanRound(clearCandidates = true)
        deviceUi = deviceUi.copy(status = getString(R.string.device_ready))
        deviceUi = deviceUi.copy(device = getString(R.string.device_connected_name, name, address))
        updateConnectedControls()
        measurementServices.acquisition.onReady()
    }

    override fun onDisconnected(sessionId: Long) {
        val retired = retiredConnectionSession
        val replacingForScan = retired != null && retired == sessionId
        if (!replacingForScan) {
            // Callbacks from a superseded/nonexistent connection session must not touch the active scan.
            if (!connectionActive) return
            if (sessionId != connectionSessionId) return
            connectionActive = false
        } else {
            retiredConnectionSession = null
        }
        handler.removeCallbacksAndMessages(null)
        connectRequestInFlight = false
        measurementServices.acquisition.onDisconnected()
        connectedName = null
        if (!replacingForScan) endScanRound(clearCandidates = true)
        updateDisconnectedControls()
        if (replacingForScan && scanRound.outcome != HomeScanOutcome.IDLE) return
        deviceLocalNotice = if (autoReconnectEnabled) HomeDeviceDetail.RECONNECTING
            else HomeDeviceDetail.CONNECTION_CLOSED
        deviceUi = deviceUi.copy(status = getString(R.string.device_connection_closed))
        if (autoReconnectEnabled) scheduleAutoReconnect(reconnectDelay())
    }

    override fun onMeasurement(measurement: MeasurementRecord) {
        measurementServices.receive(measurement)
    }

    override fun onScanCandidates(devices: List<BoschBleManager.ScanCandidate>, scanId: Long) {
        if (devices.isEmpty() || isFinishing || isDestroyed) return
        if (!scanRound.accepts(scanId)) return
        val visible = devices.take(30)
        scanRound = scanRound.completed(scanId, visible.size)
        pendingCandidates = visible
        val keepInteraction = homeVisible && homeFocused && showDevice && scanPanelInteractionId == panelInteractionId
        if (!keepInteraction) return
        // Hide the Compose sheet before the native chooser; the picker callback runs after dismiss.
        showDevice = false
        val panelId = panelInteractionId
        pickerScanId = scanId
        pickerPanelInteractionId = panelId
        candidatePicker = com.example.boschlaser.platform.showBleDevicePicker(this, visible.map { it.displayText },
            onSelected = { position -> onCandidatePickerSelected(scanId, panelId, visible, position) },
            onDismiss = { onCandidatePickerDismissed(scanId, panelId) })
    }

    override fun onScanEmpty(scanId: Long) {
        if (!scanRound.accepts(scanId)) return
        scanRound = scanRound.completed(scanId, 0)
        pendingCandidates = emptyList()
        deviceLocalNotice = HomeDeviceDetail.NONE
    }

    override fun onScanMatched(scanId: Long) {
        if (!scanRound.accepts(scanId)) return
        scanRound = scanRound.cancelled(scanId)
        pendingCandidates = emptyList()
        deviceLocalNotice = HomeDeviceDetail.NONE
    }

    override fun onBleFailure(reason: BleFailure, scanId: Long, sessionId: Long) {
        if (::ble.isInitialized && ble.isConnected &&
            (reason == BleFailure.WRITE || reason == BleFailure.NOT_CONNECTED)) return
        if (scanId != 0L) {
            if (!scanRound.accepts(scanId)) return
            scanRound = scanRound.failed(scanId, reason)
            pendingCandidates = emptyList()
            deviceLocalNotice = HomeDeviceDetail.NONE
            if (reason == BleFailure.PERMISSION) {
                permissionDenied = true
                permissionsGranted = hasPermissions()
                if (!ble.isConnected) deviceUi = deviceUi.copy(canConnectSaved = false)
            }
            return
        }
        if (sessionId != 0L) {
            if (retiredConnectionSession == sessionId) return
            if (!connectionActive || sessionId != connectionSessionId) return
        } else if (scanRound.outcome != HomeScanOutcome.IDLE) {
            // Unlabelled delayed failure from an earlier source must not replace an active scan outcome.
            return
        }
        connectRequestInFlight = false
        deviceLocalNotice = homeDeviceDetailForFailure(reason)
        if (reason == BleFailure.PERMISSION) {
            permissionDenied = true
            permissionsGranted = hasPermissions()
            if (!ble.isConnected) deviceUi = deviceUi.copy(canConnectSaved = false)
        }
    }

    override fun onError(message: String, scanId: Long, sessionId: Long) {
        if (scanId != 0L) {
            if (scanRound.operation != scanId || scanRound.outcome == HomeScanOutcome.IDLE) return
        } else if (sessionId != 0L) {
            if (retiredConnectionSession == sessionId) return
            if (!connectionActive || sessionId != connectionSessionId) return
        } else if (scanRound.outcome == HomeScanOutcome.SCANNING || scanRound.outcome == HomeScanOutcome.AWAITING_CHOICE) {
            // Legacy/unlabelled errors arriving while a newer scan owns the UI are stale.
            return
        }
        connectRequestInFlight = false
        deviceUi = deviceUi.copy(status = message)
        if (!ble.isConnected) {
            measurementServices.acquisition.onFailed()
            updateDisconnectedControls()
            if (autoReconnectEnabled) scheduleAutoReconnect(reconnectDelay()) else toast(message)
        } else {
            toast(message)
        }
    }

    private fun confirmClearMeasurements() {
        if (measurementServices.service.records.value.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.measurement_clear_title)
            .setMessage(R.string.measurement_clear_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.measurement_clear) { _, _ -> measurementServices.enqueue { clear() } }
            .show()
    }

    private fun updateConnectedControls() {
        deviceUi = deviceUi.copy(connected = true, canConnectSaved = false)
    }

    private fun updateDisconnectedControls() {
        val permitted = hasPermissions()
        permissionsGranted = permitted
        deviceUi = deviceUi.copy(connected = false, canConnectSaved = permitted && ::ble.isInitialized && ble.savedAddress != null)
    }

    /** Uses permission declarations only to update affordances; never starts an operation or drops READY. */
    private fun syncBluetoothPermissionState() {
        val permitted = hasPermissions()
        permissionsGranted = permitted
        if (permitted) {
            // Only explicit host state decides whether a denial was being shown; never inspect localized text.
            val wasDenied = permissionDenied || deviceLocalNotice == HomeDeviceDetail.PERMISSION_NEEDED ||
                (scanRound.outcome == HomeScanOutcome.FAILED && scanRound.failure == BleFailure.PERMISSION)
            permissionDenied = false
            if (deviceLocalNotice == HomeDeviceDetail.PERMISSION_NEEDED) deviceLocalNotice = HomeDeviceDetail.NONE
            if (scanRound.outcome == HomeScanOutcome.FAILED && scanRound.failure == BleFailure.PERMISSION) {
                scanRound = scanRound.cancelled()
            }
            if (wasDenied && !ble.isConnected) {
                deviceUi = deviceUi.copy(status = if (deviceLocalNotice == HomeDeviceDetail.RECONNECTING) {
                    getString(R.string.device_reconnecting, reconnectAttempt)
                } else getString(R.string.device_disconnected))
            }
        }
        if (!ble.isConnected) {
            deviceUi = deviceUi.copy(canConnectSaved = permitted && ble.savedAddress != null)
        }
    }

    private fun currentRealStatus(): String = when {
        ::ble.isInitialized && ble.isConnected -> getString(R.string.device_ready)
        deviceLocalNotice == HomeDeviceDetail.RECONNECTING -> getString(R.string.device_reconnecting, reconnectAttempt)
        else -> getString(R.string.device_disconnected)
    }

    private fun openDevicePanel() {
        if (candidatePicker != null) return
        panelInteractionId++
        showDevice = true
    }

    private fun closeDevicePanel() {
        invalidatePanelInteraction()
        showDevice = false
    }

    private fun invalidatePanelInteraction() {
        panelInteractionId++
        scanPanelInteractionId = -1L
    }

    private fun detachCandidatePicker() {
        val dialog = candidatePicker ?: return
        candidatePicker = null
        pickerScanId = null
        pickerPanelInteractionId = -1L
        dialog.setOnDismissListener(null)
        try { if (dialog.isShowing) dialog.dismiss() } catch (_: Exception) { }
    }

    private fun beginScanRound(): Long {
        val next = scanRound.operation + 1
        scanRound = HomeScanRound().started(next)
        return next
    }

    private fun endScanRound(clearCandidates: Boolean) {
        if (scanRound.outcome != HomeScanOutcome.IDLE) scanRound = scanRound.cancelled()
        if (clearCandidates) pendingCandidates = emptyList()
    }

    private fun onCandidatePickerSelected(scanId: Long, panelId: Long,
        visible: List<BoschBleManager.ScanCandidate>, position: Int) {
        if (pickerScanId != scanId || pickerPanelInteractionId != panelId) return
        if (isFinishing || isDestroyed || !homeVisible || !homeFocused || panelInteractionId != panelId) return
        candidatePicker = null
        pickerScanId = null
        pickerPanelInteractionId = -1L
        val selected = visible.getOrNull(position) ?: return
        connectCandidate(selected, restoreDevicePanel = true)
    }

    private fun onCandidatePickerDismissed(scanId: Long, panelId: Long) {
        if (pickerScanId != scanId || pickerPanelInteractionId != panelId) return
        if (isFinishing || isDestroyed || !homeVisible || !homeFocused || panelInteractionId != panelId) return
        candidatePicker = null
        pickerScanId = null
        pickerPanelInteractionId = -1L
        scanRound = scanRound.cancelled(scanId)
        pendingCandidates = emptyList()
        deviceLocalNotice = HomeDeviceDetail.NONE
        deviceUi = deviceUi.copy(status = currentRealStatus())
        showDevice = true
    }

    private fun connectCandidate(selected: BoschBleManager.ScanCandidate, restoreDevicePanel: Boolean) {
        scanRound = scanRound.cancelled()
        pendingCandidates = emptyList()
        deviceLocalNotice = HomeDeviceDetail.CONNECTING
        deviceUi = deviceUi.copy(device = getString(R.string.device_trying, selected.displayText),
            status = getString(R.string.ble_connecting))
        if (restoreDevicePanel && homeVisible && !isFinishing && !isDestroyed) showDevice = true
        ble.connectAddress(selected.address)
    }

    private fun selectPendingCandidate(position: Int) {
        if (scanRound.outcome != HomeScanOutcome.AWAITING_CHOICE) return
        val selected = pendingCandidates.getOrNull(position) ?: return
        connectCandidate(selected, restoreDevicePanel = showDevice)
    }

    private fun ensurePermissions() {
        if (manualDisconnectPaused || permissionRequestInFlight) return
        if (!hasPermissions()) {
            permissionRequestInFlight = true
            launchPermissionRequest()
        } else startAutoReconnect()
    }

    private fun launchPermissionRequest() {
        val override = permissionRequestOverride
        if (override != null) override(this, requiredPermissions)
        else permissionLauncher.launch(requiredPermissions)
    }

    private fun startAutoReconnect() {
        endScanRound(clearCandidates = true)
        if (ble.savedAddress == null) {
            connectRequestInFlight = false
            deviceLocalNotice = HomeDeviceDetail.NO_SAVED_DEVICE
            deviceUi = deviceUi.copy(status = getString(R.string.device_no_saved_hint))
            return
        }
        autoReconnectEnabled = true
        connectRequestInFlight = true
        reconnectAttempt = 0
        deviceLocalNotice = HomeDeviceDetail.RECONNECTING
        scheduleAutoReconnect(0)
    }

    private fun scheduleAutoReconnect(delayMillis: Long) {
        if (!autoReconnectEnabled || ble.isConnected || ble.savedAddress == null || !hasPermissions()) return
        handler.removeCallbacks(reconnectRunnable)
        handler.removeCallbacks(reconnectTimeout)
        handler.postDelayed(reconnectRunnable, delayMillis)
    }

    private fun reconnectDelay(): Long = when {
        reconnectAttempt < 2 -> 1_000
        reconnectAttempt < 5 -> 2_500
        else -> 5_000
    }

    private fun cancelAutoReconnect() {
        handler.removeCallbacks(reconnectRunnable)
        handler.removeCallbacks(reconnectTimeout)
    }

    private fun performPermissionAction(action: PermissionAction) {
        when (action) {
            PermissionAction.SCAN -> {
                permissionDenied = false
                connectRequestInFlight = false
                autoReconnectEnabled = false
                cancelAutoReconnect()
                if (connectionActive) {
                    retiredConnectionSession = connectionSessionId
                    connectionActive = false
                }
                val scanId = beginScanRound()
                scanPanelInteractionId = if (showDevice && homeVisible && homeFocused) panelInteractionId else -1L
                pendingCandidates = emptyList()
                deviceLocalNotice = HomeDeviceDetail.NONE
                deviceUi = deviceUi.copy(status = getString(R.string.ble_scanning))
                ble.scanAndConnect(scanId)
            }
            PermissionAction.CONNECT_SAVED -> {
                permissionDenied = false
                manualDisconnectPaused = false
                endScanRound(clearCandidates = true)
                startAutoReconnect()
            }
        }
    }

    private fun requirePermissionThen(action: PermissionAction) {
        syncBluetoothPermissionState()
        if (permissionRequestInFlight) return
        if (action == PermissionAction.SCAN && scanRound.outcome == HomeScanOutcome.SCANNING) return
        if (action == PermissionAction.CONNECT_SAVED && connectRequestInFlight) return
        if (hasPermissions()) performPermissionAction(action) else {
            pendingPermissionAction = action
            permissionRequestInFlight = true
            launchPermissionRequest()
        }
    }

    private fun hasPermissions(): Boolean = permissionStateOverride ?: requiredPermissions.all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private val requiredPermissions = arrayOf(
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT,
    )

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    private fun dateForFile(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

    override fun onDestroy() {
        homeVisible = false
        homeFocused = false
        invalidatePanelInteraction()
        detachCandidatePicker()
        handler.removeCallbacksAndMessages(null)
        if (::ble.isInitialized) ble.close()
        measurementServices.acquisition.onDisconnected()
        measurementScope.cancel()
        super.onDestroy()
    }

    private fun showRenameSketchDialog(project: SketchProjectSummary) {
        val input = EditText(this).apply { setText(project.name); setSelection(text.length); setSingleLine(true); selectAll() }
        AlertDialog.Builder(this)
            .setTitle(R.string.project_rename).setView(input).setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) toast(getString(R.string.project_name_required))
                else projectServices.rename(project.id, name)
            }.show()
    }

    private fun confirmDeleteSketch(project: SketchProjectSummary) {
        AlertDialog.Builder(this).setTitle(getString(R.string.project_delete_title, project.name))
            .setMessage(R.string.project_delete_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.project_delete) { _, _ ->
                projectServices.delete(project.id)
            }.show()
    }

    private fun openSketchProject(projectId: String) {
        val override = openSketchProjectOverride
        if (override != null) { override(projectId); return }
        startActivity(Intent(this, SketchActivity::class.java).apply {
            putExtra(SketchActivity.EXTRA_PROJECT_ID, projectId)
        })
    }
}
