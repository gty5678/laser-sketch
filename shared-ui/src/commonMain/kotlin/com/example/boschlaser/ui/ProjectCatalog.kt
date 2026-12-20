package com.example.boschlaser.ui

import com.example.boschlaser.shared.storage.ProjectCatalogEntry

enum class ProjectFilter { ALL, SKETCH, PHOTO }

sealed interface ProjectOpenDestination {
    data object Sketch : ProjectOpenDestination
    data class Photo(val assetId: String) : ProjectOpenDestination
}

/** Host route plan: photo filter can never reach the sketch/detail page; all keeps the detail page. */
sealed interface ProjectOpenRoute {
    data object SketchDirect : ProjectOpenRoute
    data class Detail(val projectId: String) : ProjectOpenRoute
    data class PhotoOnly(val projectId: String, val assetIds: List<String>) : ProjectOpenRoute
    data object None : ProjectOpenRoute
}

fun projectOpenRoute(entry: ProjectCatalogEntry, filter: ProjectFilter): ProjectOpenRoute = when (filter) {
    ProjectFilter.ALL -> ProjectOpenRoute.Detail(entry.info.id)
    ProjectFilter.SKETCH -> if (entry.hasSketch) ProjectOpenRoute.SketchDirect else ProjectOpenRoute.None
    ProjectFilter.PHOTO -> if (entry.photoAssetIds.isEmpty()) ProjectOpenRoute.None
    else ProjectOpenRoute.PhotoOnly(entry.info.id, entry.photoAssetIds.toList())
}

/** Single deduplicated projection from one catalog: stable ID, newest first, tie by ID. */
fun projectCatalogProjection(catalog: List<ProjectCatalogEntry>, filter: ProjectFilter): List<ProjectCatalogEntry> =
    catalog.asSequence()
        .filter { entry ->
            when (filter) {
                ProjectFilter.ALL -> true
                ProjectFilter.SKETCH -> entry.hasSketch
                ProjectFilter.PHOTO -> entry.photoAssetIds.isNotEmpty()
            }
        }
        .distinctBy { it.info.id }
        .sortedWith(compareByDescending<ProjectCatalogEntry> { it.info.updatedAt }.thenBy { it.info.id })
        .toList()

/** Contents reachable from a filtered list without duplicating projects or changing storage. */
fun projectOpenDestinations(entry: ProjectCatalogEntry, filter: ProjectFilter): List<ProjectOpenDestination> = when (filter) {
    ProjectFilter.SKETCH -> if (entry.hasSketch) listOf(ProjectOpenDestination.Sketch) else emptyList()
    ProjectFilter.PHOTO -> entry.photoAssetIds.map { ProjectOpenDestination.Photo(it) }
    ProjectFilter.ALL -> buildList {
        if (entry.hasSketch) add(ProjectOpenDestination.Sketch)
        entry.photoAssetIds.forEach { add(ProjectOpenDestination.Photo(it)) }
    }
}
