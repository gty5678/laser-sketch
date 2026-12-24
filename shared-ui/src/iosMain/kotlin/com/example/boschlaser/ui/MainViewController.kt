@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.experimental.ExperimentalNativeApi::class)

package com.example.boschlaser.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeUIViewController
import com.example.boschlaser.shared.annotation.AnnotationDocument
import com.example.boschlaser.shared.measurement.LaserDevicePhase
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.storage.toCatalogEntry
import platform.UIKit.*
import platform.Foundation.*
import kotlin.native.Platform
import kotlinx.coroutines.*

fun MainViewController(): UIViewController {
    val platform = IosPlatform()
    return ComposeUIViewController {
        val services = remember {
            val testId = if (Platform.isDebugBinary) NSProcessInfo.processInfo.environment["LASERSKETCH_TEST_ID"] as? String else null
            val testRoot = testId?.takeIf { it.matches(Regex("[a-fA-F0-9-]{36}")) }?.let { NSTemporaryDirectory() + "LaserSketchUITest-$it" }
            IosAppServices(testRoot).also { selectAppLanguage(it.preferences.stringForKey("appLanguage").orEmpty(), it.preferences) }
        }
        DisposableEffect(services) { onDispose { services.close(); platform.close() } }
        MaterialTheme(colorScheme = appLightColorScheme()) { IosApplication(platform, services) }
    }.also { platform.controller = it }
}

@Composable
private fun IosApplication(platform: IosPlatform, services: IosAppServices) {
    val store = services.store
    val scope = rememberCoroutineScope()
    // Kept above route switches so returning from a project or the history page keeps the grid position.
    val homeGridState = rememberLazyGridState()
    var projects by remember { mutableStateOf<List<Project>>(emptyList()) }
    var loadState by remember { mutableStateOf(ProjectLoadState.LOADING) }
    var current by remember { mutableStateOf<Project?>(null) }
    var route by remember { mutableStateOf("home") }
    var photo by remember { mutableStateOf<String?>(null) }
    var isNewPhoto by remember { mutableStateOf(false) }
    var showMeasurements by remember { mutableStateOf(false) }
    var deviceExpanded by remember { mutableStateOf(false) }
    var projectFilter by remember { mutableStateOf(ProjectFilter.ALL) }
    var photoChooser by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var corruptedCount by remember { mutableStateOf(0) }
    val serviceError by services.failure.collectAsState()
    var naming by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }
    var appSettings by remember { mutableStateOf(false) }
    var languageChooser by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    suspend fun reload() {
        try {
            val scan = withContext(Dispatchers.Default) { store.scan() }
            projects = scan.projects
            corruptedCount = scan.failedCount
            loadState = ProjectLoadState.LOADED
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            // Existing data stays visible on a later refresh failure; only the initial read becomes a failure state.
            if (loadState != ProjectLoadState.LOADED) loadState = ProjectLoadState.FAILED
            throw failure
        }
    }
    fun work(action: suspend () -> Unit) { scope.launch {
        working = true
        try { action() } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { error = label("operation_failed") }
        finally { working = false }
    } }
    LaunchedEffect(Unit) {
        working = true
        try { reload() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { error = label("operation_failed") }
        finally { working = false }
    }
    fun save(close: Boolean, action: suspend () -> Project) {
        services.persist(action) { updated ->
            current = updated
            if (close) { route = "detail"; work { reload() } }
        }
    }
    var pendingPhoto by remember { mutableStateOf<ByteArray?>(null) }
    var pendingProject by remember { mutableStateOf<Project?>(null) }
    suspend fun importPhoto(bytes: ByteArray, project: Project?) {
            val base = project?.let { store.load(it.manifest.projectId) }
                ?: Project(ProjectManifest(uuid(), label("photo_project"), now()))
            val id = uuid()
            val asset = ProjectAsset(id, "assets/$id.png", "image/png")
            store.putAsset(base.manifest.projectId, asset.path, bytes)
            val updated = base.copy(assets = base.assets + (id to asset),
                annotations = base.annotations + (id to AnnotationDocument(photoAssetId = id)))
            store.save(updated); current = updated; photo = id; isNewPhoto = true; route = "photo"; reload()
        }
    fun addPhoto(project: Project?) {
        platform.pickPhoto(onError = { error = label("photo_error") }, onResult = { bytes ->
            pendingProject = project; pendingPhoto = bytes
        })
    }
    Surface(Modifier.fillMaxSize()) {
        val project = current
        val pending = pendingPhoto
        when {
            pending != null -> key(pending) {
                val source = remember { decodePhoto(pending, 3000) }
                val previewSource = remember { decodePhoto(pending, 700) }
                PhotoCorrectionScreen(source, PhotoCorrectionLabels(label("photo_correction_title"), label("photo_correction_hint"),
                    label("photo_correction_lens"), label("photo_correction_reset"), label("photo_correction_original"),
                    label("photo_correction_apply"), label("photo_correction_error"),
                    label("photo_correction_horizontal"), label("photo_correction_vertical"), label("photo_correction_rotation"),
                    label("photo_correction_quad"), label("photo_correction_manual"),
                    label("photo_correction_edit"), label("photo_correction_preview"),
                    label("photo_correction_width"), label("photo_correction_height"),
                    label("photo_correction_drag"), label("photo_correction_invalid"),
                    label("photo_correction_dimensions")),
                    render = { settings, maximum -> withContext(Dispatchers.Default) { correctedIosPhoto(previewSource, settings, maximum) } },
                    onDone = { settings ->
                        val bytes = if (settings == null) png(source) else withContext(Dispatchers.Default) { png(correctedIosPhoto(source, settings, 3000)) }
                        importPhoto(bytes, pendingProject)
                        pendingPhoto = null
                    })
            }
            project != null && route == "sketch" -> key(project.manifest.projectId) {
                IosSketch(project, platform, services) { document, bindings, close ->
                    save(close) { services.projects.saveSketch(project.manifest.projectId, document, bindings) }
                }
            }
            project != null && route == "photo" && photo != null -> key(project.manifest.projectId, photo) {
                val id = checkNotNull(photo)
                IosAnnotation(project, id, platform, services, isNewPhoto) { document, close ->
                    save(close) { services.projects.saveAnnotation(project.manifest.projectId, id, document) }
                }
            }
            else -> {
                if (project != null && route == "detail") {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp).verticalScroll(rememberScrollState())) {
                        Text(project.manifest.name, style = MaterialTheme.typography.headlineMedium)
                        TextButton(onClick = { current = null; route = "home"; work { reload() } }) { Text(label("back")) }
                        Button(onClick = { route = "sketch" }) { Text(label("sketch")) }
                        Button(onClick = { addPhoto(project) }) { Text(label("add_photo")) }
                        project.annotations.keys.forEachIndexed { index, id ->
                            OutlinedButton(onClick = { photo = id; isNewPhoto = false; route = "photo" }) { Text(label("photo_number").replace("%s", (index + 1).toString())) }
                        }
                        TextButton(onClick = { work { platform.share(withContext(Dispatchers.Default) { store.export(project) }, "lsk") } }) { Text(label("export_project")) }
                    }
                } else if (showMeasurements) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            TextButton(onClick = { showMeasurements = false }) { Text(label("back")) }
                            Text(label("measurement_history"), style = MaterialTheme.typography.titleLarge)
                        }
                        Box(Modifier.fillMaxWidth().weight(1f)) { IosMeasurementPanel(services, platform) }
                    }
                } else {
                    val records by services.measurements.records.collectAsState()
                    val device by services.device.state.collectAsState()
                    val transport by services.transport.state.collectAsState()
                    val busy by services.busy.collectAsState()
                    val connectionFailure by services.connectionFailure.collectAsState()
                    val connectionRequested by services.connectionRequested.collectAsState()
                    val scanRound by services.scanRound.collectAsState()
                    val reconnectingActive by services.reconnecting.collectAsState()
                    val presentation = remember(transport, device, busy, connectionRequested, connectionFailure, scanRound, reconnectingActive) {
                        projectHomeDevice(HomeDeviceInput(
                            bluetooth = transport.phase, transportFailure = transport.failure,
                            device = device.phase, deviceFailure = device.failure,
                            connectionFailure = connectionFailure, busy = busy,
                            connectionRequested = connectionRequested, reconnecting = reconnectingActive,
                            deviceName = transport.device?.name,
                            hasSavedDevice = false, permissionsGranted = true,
                            allowScanWhenReady = false, allowDisconnectWhileActive = true,
                            scanRound = scanRound))
                    }
                    val catalog = remember(projects) { projects.map { it.toCatalogEntry() } }
                    val projected = remember(catalog, projectFilter) { projectCatalogProjection(catalog, projectFilter) }
                    val cards = projected.map { ProjectCardState(it.info.id, it.info.name, iosUpdatedLabel(it.info.updatedAt),
                        it.hasSketch, it.photoAssetIds) }
                    val projectLabels = ProjectLabels(
                        emptyTitle = label("empty_projects_title"), emptyAll = label("empty_projects"),
                        emptySketchTitle = label("empty_projects_sketch_title"),
                        emptySketch = label("empty_projects_sketch"),
                        emptyPhotoTitle = label("empty_projects_photo_title"),
                        emptyPhoto = label("empty_projects_photo"),
                        showAll = label("filter_show_all"), importAction = label("import_action"),
                        loading = label("loading_projects"),
                        loadFailedTitle = label("project_load_failed_title"),
                        loadFailed = label("project_load_failed"), retry = label("project_retry"),
                        preview = label("project_preview"),
                        rename = label("rename"), delete = label("delete"),
                        export = label("export_project"), more = label("actions"),
                        moreFor = label("project_more_for"), sketchBadge = label("badge_sketch"),
                        photoBadge = label("badge_photo"),
                    )
                    HomeScreen(
                        labels = HomeLabels(
                            importProject = label("import_project"), addPhoto = label("add_photo"),
                            addSketch = label("new_sketch"), device = label("devices"),
                            settings = label("app_settings"), close = label("close"), brand = label("home_brand"),
                            deviceDisconnected = label("home_device_disconnected"),
                            deviceScanning = label("home_device_scanning"),
                            deviceConnecting = label("home_device_connecting"),
                            deviceReconnecting = label("home_device_reconnecting"),
                            deviceReady = label("home_device_ready"),
                            devicePermission = label("home_device_permission"),
                            deviceBluetoothOff = label("home_device_bluetooth_off"),
                            deviceError = label("home_device_error"),
                            deviceScanEmpty = label("home_device_scan_empty"),
                            deviceAwaitingChoice = label("home_device_awaiting_choice"),
                            latestMeasurement = label("latest_reading"), lastMeasurement = label("last_reading"),
                            measure = label("measure"), history = label("measurement_history"), projects = label("projects"),
                            filterAll = label("filter_all"), filterSketch = label("filter_sketch"),
                            filterPhoto = label("filter_photo")),
                        style = HomeStyle(),
                        devicePresentation = presentation,
                        showDevice = deviceExpanded,
                        latestValue = records.lastOrNull()?.let { millimeters(it.measurement.valueMm) }
                            ?: label("measurement_distance_empty"),
                        canMeasure = device.phase == LaserDevicePhase.READY,
                        filter = projectFilter, onFilterChange = { projectFilter = it },
                        onImport = { deviceExpanded = false; platform.importProject(onError = { error = label("import_error") }, onResult = { bytes -> work {
                            current = withContext(Dispatchers.Default) { store.import(bytes) }; route = "detail"; reload()
                        } }) },
                        onSettings = { deviceExpanded = false; appSettings = true },
                        onMeasure = { services.run { services.device.measure() } },
                        onOpenHistory = { deviceExpanded = false; showMeasurements = true },
                        onAddPhoto = { deviceExpanded = false; addPhoto(null) },
                        onAddSketch = { deviceExpanded = false; name = ""; naming = "" },
                        onOpenDevice = { deviceExpanded = true },
                        onDismissDevice = { deviceExpanded = false },
                        projects = HomeProjects(
                            cards = cards,
                            labels = projectLabels,
                            loadState = loadState,
                            hasAnyProjects = projects.isNotEmpty(),
                            onOpen = { id ->
                                deviceExpanded = false
                                val selected = projects.firstOrNull { it.manifest.projectId == id }
                                if (selected != null) when (val destination = projectOpenRoute(selected.toCatalogEntry(), projectFilter)) {
                                    ProjectOpenRoute.SketchDirect -> { current = selected; route = "sketch" }
                                    is ProjectOpenRoute.Detail -> { current = selected; route = "detail" }
                                    is ProjectOpenRoute.PhotoOnly -> {
                                        if (destination.assetIds.size == 1) {
                                            current = selected; photo = destination.assetIds.single(); isNewPhoto = false; route = "photo"
                                        } else photoChooser = destination.projectId to destination.assetIds
                                    }
                                    ProjectOpenRoute.None -> Unit
                                }
                            },
                            onRename = { id -> deviceExpanded = false; name = projects.first { it.manifest.projectId == id }.manifest.name; naming = id },
                            onDelete = { deviceExpanded = false; deleting = it },
                            onExport = { id -> work { platform.share(withContext(Dispatchers.Default) { store.export(store.load(id)) }, "lsk") } },
                            onRetry = { loadState = ProjectLoadState.LOADING; work { reload() } },
                            thumbnail = { card -> projects.firstOrNull { it.manifest.projectId == card.id }?.let { IosProjectThumbnail(it, store) } },
                        ),
                        device = { IosDevicePanel(services, presentation) },
                        deviceIcon = { DrawingIcon("device") },
                        gridState = homeGridState,
                    )
                }
            }
        }
        photoChooser?.let { (projectId, assetIds) ->
            AlertDialog(onDismissRequest = { photoChooser = null }, title = { Text(label("project_photo_choose")) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        assetIds.forEachIndexed { index, assetId ->
                            val source = projects.firstOrNull { it.manifest.projectId == projectId }
                            val position = source?.annotations?.keys?.toList()?.indexOf(assetId)
                                ?.takeIf { it >= 0 }?.plus(1) ?: (index + 1)
                            TextButton(onClick = {
                                photoChooser = null
                                val selected = projects.firstOrNull { it.manifest.projectId == projectId }
                                if (selected == null) error = label("operation_failed")
                                else {
                                    current = selected; photo = assetId; isNewPhoto = false; route = "photo"
                                }
                            }) { Text(label("photo_number").replace("%s", position.toString())) }
                        }
                    }
                }, confirmButton = {},
                dismissButton = { TextButton(onClick = { photoChooser = null }) { Text(label("cancel")) } })
        }
        if (appSettings) AlertDialog(onDismissRequest = { appSettings = false },
            title = { Text(label("app_settings")) },
            text = { TextButton(onClick = { appSettings = false; languageChooser = true }) { Text(label("app_language")) } },
            confirmButton = { TextButton(onClick = { appSettings = false }) { Text(label("ok")) } })
        if (languageChooser) AlertDialog(onDismissRequest = { languageChooser = false },
            title = { Text(label("app_language")) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                listOf("" to "language_system", "zh-Hans" to "language_zh_hans", "zh-Hant" to "language_zh_hant",
                    "ja" to "language_ja", "ko" to "language_ko", "en" to "language_en").forEach { (tag, key) ->
                    TextButton(onClick = { selectAppLanguage(tag, services.preferences); languageChooser = false }) {
                        RadioButton(selected = appLanguage == tag, onClick = null)
                        Text(label(key))
                    }
                }
            } },
            confirmButton = { TextButton(onClick = { languageChooser = false }) { Text(label("cancel")) } })
        if (naming != null) AlertDialog(onDismissRequest = { naming = null }, title = { Text(label("project_name")) },
            text = { OutlinedTextField(name, { name = it }, label = { Text(label("project_name")) }, singleLine = true) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { work {
                val id = checkNotNull(naming)
                val item = if (id.isEmpty()) services.projects.createSketch(name.trim())
                    else services.projects.rename(id, name.trim())
                naming = null; reload()
                if (id.isEmpty()) { current = item; route = "sketch" }
            } }) { Text(label("apply")) } },
            dismissButton = { TextButton(onClick = { naming = null }) { Text(label("cancel")) } })
        if (deleting != null) AlertDialog(onDismissRequest = { deleting = null }, text = { Text(label("delete_project_confirm")) },
            confirmButton = { TextButton(onClick = { work { services.projects.delete(checkNotNull(deleting)); deleting = null; reload() } }) { Text(label("delete")) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(label("cancel")) } })
        if (corruptedCount > 0) AlertDialog(onDismissRequest = { corruptedCount = 0 },
            text = { Text(label("project_corrupted_notice").replace("%1\$d", corruptedCount.toString())) },
            confirmButton = { TextButton(onClick = { corruptedCount = 0 }) { Text(label("ok")) } })
        (error ?: serviceError)?.let { message -> AlertDialog(onDismissRequest = { error = null; services.failure.value = null },
            text = { Text(message) }, confirmButton = { TextButton(onClick = { error = null; services.failure.value = null }) { Text(label("ok")) } }) }
    }
}
