package com.example.boschlaser.shared.storage

import com.example.boschlaser.shared.model.Project
import com.example.boschlaser.shared.model.ProjectInfo

/** A catalog scan keeps readable projects and counts unreadable files without deleting them. */
data class ProjectCatalogScan(val entries: List<ProjectCatalogEntry>, val failedCount: Int = 0)

/** Assets are addressed by logical IDs; the platform owns byte streams and filesystem locations. */
interface ProjectRepository {
    suspend fun save(project: Project)
    suspend fun load(id: String): Project?
    suspend fun list(): List<ProjectInfo>
    suspend fun listCatalog(): List<ProjectCatalogEntry> =
        list().mapNotNull { load(it.id)?.toCatalogEntry() }
    /** Directory-level failures must throw; only individual unreadable projects are isolated. */
    suspend fun scanCatalog(): ProjectCatalogScan = ProjectCatalogScan(listCatalog())
    suspend fun delete(id: String)
}
