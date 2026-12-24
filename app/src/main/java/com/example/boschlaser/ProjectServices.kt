package com.example.boschlaser

import android.content.Context
import android.net.Uri
import com.example.boschlaser.platform.*
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.annotation.AnnotationDocument
import com.example.boschlaser.shared.storage.ProjectService
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID

data class PhotoProject(val project: Project, val assetId: String, val bytes: ByteArray)

/** Application-owned queue accepts immutable documents, never Views or Activity callbacks. */
class ProjectServices private constructor(context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private val files = context.applicationContext.filesDir
    private val repository = AndroidProjectRepository(File(files, "projects"))
    private val migration = AndroidLegacyProjectMigration(files, repository)
    private val service = ProjectService(repository, System::currentTimeMillis) { UUID.randomUUID().toString() }
    val projects = service.projects
    private val loadState = MutableStateFlow(com.example.boschlaser.ui.ProjectLoadState.LOADING)
    /** First-round read state, separate from catalog data; an existing catalog never falls back to it. */
    val projectsLoadState = loadState.asStateFlow()
    private val failures = MutableStateFlow(false)
    val errors = failures.asStateFlow()
    fun acknowledgeError() { failures.value = false }
    private val notices = MutableStateFlow(false)
    val migrationNotices = notices.asStateFlow()
    fun acknowledgeMigrationNotice() { notices.value = false }
    private val corrupted = MutableStateFlow(0)
    /** Latest catalog scan's unreadable-file count; cleared only after the host reports it. */
    val corruptedProjects = corrupted.asStateFlow()
    fun acknowledgeCorruptedProjects() { corrupted.value = 0 }
    private val reported = mutableSetOf<LegacyMigrationItem>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val requests = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private var initialized = false
    init {
        scope.launch { for (request in requests) request() }
        submit { Unit }
    }
    private fun <T> submit(action: suspend () -> T): Deferred<T> {
        val result = CompletableDeferred<T>()
        check(requests.trySend {
            var initializing = false
            try {
                if (!initialized) {
                    initializing = true
                    migrateLegacyProjects(); refreshService(); initialized = true
                    loadState.value = com.example.boschlaser.ui.ProjectLoadState.LOADED
                }
                result.complete(action())
            } catch (failure: CancellationException) { result.cancel(failure); throw failure }
            catch (failure: Exception) {
                if (initializing && !initialized) loadState.value = com.example.boschlaser.ui.ProjectLoadState.FAILED
                result.completeExceptionally(failure); failures.value = true
            }
        }.isSuccess)
        return result
    }
    private suspend fun migrateLegacyProjects() {
        migration.migrate().forEach { item ->
            if ((item.status == LegacyMigrationStatus.FAILED || item.notices.isNotEmpty()) && reported.add(item)) notices.value = true
        }
    }
    private suspend fun refreshService() {
        service.refresh()
        corrupted.value = service.unreadableProjects.value
    }
    fun refresh() = submit { migrateLegacyProjects(); refreshService() }
    /** Test-only gate to hold the serial save queue; production never sets it. */
    @Volatile internal var createSketchGate: CompletableDeferred<Unit>? = null
    fun createSketch(name: String) = submit {
        createSketchGate?.await()
        service.createSketch(name)
    }
    fun loadSketch(id: String): Deferred<Project?> = submit {
        service.load(id) ?: if (runCatching { UUID.fromString(id) }.isSuccess) {
            migrateLegacyProjects()
            refreshService()
            service.load(LegacyProjectKind.SKETCH.prefix + id)
        } else null
    }
    fun createAnnotation(name: String, jpeg: ByteArray, width: Int, height: Int, id: String = UUID.randomUUID().toString()): Deferred<Project> {
        val bytes = jpeg.copyOf()
        return submit {
            service.load(id)?.let { return@submit it }
            val asset = ProjectAsset(UUID.randomUUID().toString(), "assets/photo.jpg", "image/jpeg", width, height)
            val project = Project(ProjectManifest(id, name.trim(), System.currentTimeMillis()),
                annotations = mapOf(asset.id to AnnotationDocument(photoAssetId = asset.id)), assets = mapOf(asset.id to asset))
            repository.save(project, mapOf(asset.id to bytes))
            refreshService()
            project
        }
    }
    fun loadAnnotation(id: String, assetId: String? = null): Deferred<PhotoProject?> = submit {
        val project = service.load(id) ?: if (runCatching { UUID.fromString(id) }.isSuccess) {
            migrateLegacyProjects()
            refreshService()
            service.load(LegacyProjectKind.ANNOTATION.prefix + id)
        } else null
        if (project == null) return@submit null
        val photoId = assetId ?: project.annotations.keys.firstOrNull() ?: return@submit null
        require(photoId in project.annotations)
        val bytes = repository.loadAsset(project.manifest.projectId, photoId) ?: throw NoSuchElementException()
        PhotoProject(project, photoId, bytes)
    }
    fun saveSketch(id: String, document: SketchDocument) = submit { service.saveSketch(id, document) }
    fun saveSketch(id: String, document: SketchDocument, bindings: List<com.example.boschlaser.shared.model.MeasurementBinding>) =
        submit { service.saveSketch(id, document, bindings) }
    fun saveAnnotation(id: String, assetId: String, document: AnnotationDocument) =
        submit { service.saveAnnotation(id, assetId, document) }
    fun rename(id: String, name: String) = submit { service.rename(id, name) }
    fun delete(id: String) = submit { service.delete(id) }
    /** Picker grants are used immediately; the application queue owns and closes every stream. */
    fun importProject(uri: Uri): Deferred<Project> = submit {
        val imported = resolver.openInputStream(uri).use { input ->
            repository.import(requireNotNull(input), UUID.randomUUID().toString(), System.currentTimeMillis())
        }
        refreshService()
        imported
    }
    fun exportProject(id: String, uri: Uri): Deferred<Unit> = submit {
        resolver.openOutputStream(uri, "wt").use { output -> repository.export(id, requireNotNull(output)) }
    }
    fun flush() = submit { Unit }
    internal suspend fun loadSketchPreview(id: String): SketchDocument? {
        flush().await()
        return repository.loadSketchPreview(id)
    }
    internal suspend fun loadPhotoPreview(id: String, assetId: String): Pair<AnnotationDocument, ByteArray>? {
        flush().await()
        return repository.loadPhotoPreview(id, assetId)
    }
    companion object {
        @Volatile private var instance: ProjectServices? = null
        fun get(context: Context): ProjectServices = instance ?: synchronized(this) {
            instance ?: ProjectServices(context.applicationContext).also { instance = it }
        }
    }
}
