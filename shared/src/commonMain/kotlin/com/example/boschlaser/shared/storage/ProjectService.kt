package com.example.boschlaser.shared.storage

import com.example.boschlaser.shared.annotation.AnnotationDocument
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.WallGeometry
import com.example.boschlaser.shared.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ProjectCatalogEntry(val info: ProjectInfo, val photoAssetIds: List<String>, val hasSketch: Boolean)

/** Catalog/detail entry rule; geometry-only semantics of hasGeometry stay unchanged. */
val SketchDocument.hasSketchContent: Boolean
    get() = hasGeometry || rooms.isNotEmpty() || notes.isNotEmpty()

fun Project.toCatalogEntry(): ProjectCatalogEntry {
    val hasSketch = annotations.isEmpty() || sketch.hasSketchContent
    return ProjectCatalogEntry(ProjectInfo(manifest.projectId, manifest.name, manifest.updatedAt),
        annotations.keys.toList(), hasSketch)
}

/** One application-owned instance serializes edits to different sections of the same project. */
class ProjectService(private val repository: ProjectRepository, private val epochTime: () -> Long,
    private val newId: () -> String) {
    private val mutex = Mutex()
    private val catalog = MutableStateFlow<List<ProjectCatalogEntry>>(emptyList())
    val projects: StateFlow<List<ProjectCatalogEntry>> = catalog.asStateFlow()
    private val unreadable = MutableStateFlow(0)
    /** Number of files skipped by the latest catalog scan; originals remain on disk. */
    val unreadableProjects: StateFlow<Int> = unreadable.asStateFlow()

    suspend fun refresh() = mutex.withLock {
        val scan = repository.scanCatalog()
        catalog.value = scan.entries.sortedWith(order)
        unreadable.value = scan.failedCount
    }
    suspend fun load(id: String): Project? = mutex.withLock { repository.load(id) }
    suspend fun createSketch(name: String): Project = mutex.withLock {
        val project = Project(ProjectManifest(newId(), name.trim(), epochTime()))
        check(repository.load(project.manifest.projectId) == null)
        repository.save(project)
        publish(project)
        project
    }
    suspend fun rename(id: String, name: String): Project = mutate(id) { project ->
        val value = name.trim()
        require(value.isNotBlank())
        project.copy(manifest = project.manifest.copy(name = value))
    }
    suspend fun saveSketch(id: String, document: SketchDocument): Project = mutate(id) { project ->
        project.copy(sketch = document, bindings = project.bindings.filter { binding ->
            binding.hasTargetIn(document) && !(binding.property == MeasurementProperty.WALL_LENGTH &&
                wallWasSplit(project.sketch, document, binding.targetEntityId))
        })
    }
    suspend fun saveAnnotation(id: String, assetId: String, document: AnnotationDocument): Project = mutate(id) { project ->
        require(document.photoAssetId == assetId && project.assets[assetId]?.mimeType?.startsWith("image/") == true)
        project.copy(annotations = project.annotations + (assetId to document))
    }
    suspend fun delete(id: String) = mutex.withLock {
        repository.delete(id)
        catalog.value = catalog.value.filter { it.info.id != id }
    }
    private suspend fun mutate(id: String, change: (Project) -> Project): Project = mutex.withLock {
        val before = repository.load(id) ?: throw NoSuchElementException()
        val changed = change(before)
        require(changed.manifest.projectId == id)
        if (before == changed) return@withLock before
        val project = changed.copy(manifest = changed.manifest.copy(updatedAt = epochTime()))
        repository.save(project)
        publish(project)
        project
    }
    /** A whole-wall length binding cannot silently become the first split segment's length. */
    private fun wallWasSplit(before: SketchDocument, after: SketchDocument, wallId: String): Boolean {
        val old = before.walls[wallId] ?: return false
        val current = after.walls[wallId] ?: return false
        val oldLine = WallGeometry.referenceLine(old)
        if (Geometry.length(WallGeometry.referenceLine(current)) >= Geometry.length(oldLine) - 1e-6) return false
        if (Geometry.distance(current.start, old.start) > .01 || Geometry.distance(current.end, old.end) <= .01) return false
        val split = current.end
        if (Geometry.parameter(split, oldLine) <= .0001 || Geometry.parameter(split, oldLine) >= .9999) return false
        val direction = Geometry.normalize(current.end - current.start)
        return after.walls.values.any { candidate ->
            candidate.id !in before.walls &&
                Geometry.distance(candidate.start, split) <= .01 &&
                Geometry.distance(candidate.end, old.end) <= .01 &&
                kotlin.math.abs(direction.cross(Geometry.normalize(candidate.end - candidate.start))) <= 1e-6
        }
    }

    private fun publish(project: Project) {
        catalog.value = (catalog.value.filter { it.info.id != project.manifest.projectId } + project.toCatalogEntry()).sortedWith(order)
    }
    private val order = compareByDescending<ProjectCatalogEntry> { it.info.updatedAt }.thenBy { it.info.id }
}
