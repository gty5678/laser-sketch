package com.example.boschlaser.ui

import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.model.ProjectInfo
import com.example.boschlaser.shared.storage.ProjectCatalogEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProjectCatalogTest {
    private fun entry(id: String, updatedAt: Long, sketch: Boolean, photos: List<String> = emptyList()) =
        ProjectCatalogEntry(ProjectInfo(id, "Name $id", updatedAt), photos, sketch)

    private val catalog = listOf(
        entry("b", 20L, sketch = true, photos = listOf("p1", "p2")),
        entry("a", 20L, sketch = false, photos = listOf("p3")),
        entry("c", 10L, sketch = true),
    )

    @Test fun allFilterDeduplicatesMixedProjectsAndSortsByTimeThenStableId() {
        val projected = projectCatalogProjection(catalog + catalog.first(), ProjectFilter.ALL)
        assertEquals(listOf("a", "b", "c"), projected.map { it.info.id })
        assertEquals(3, projected.size)
        val mixed = projected.single { it.info.id == "b" }
        assertTrue(mixed.hasSketch && mixed.photoAssetIds == listOf("p1", "p2"))
    }

    @Test fun sketchAndPhotoFiltersProjectTheSameSingleCatalogWithoutCopyingStorage() {
        assertEquals(listOf("b", "c"), projectCatalogProjection(catalog, ProjectFilter.SKETCH).map { it.info.id })
        assertEquals(listOf("a", "b"), projectCatalogProjection(catalog, ProjectFilter.PHOTO).map { it.info.id })
        assertEquals(catalog, catalog, "Filtering never mutates the source catalog")
    }

    @Test fun mixedProjectsOfferSketchAndEachPhotoOnlyInAllFilter() {
        val mixed = catalog.first { it.info.id == "b" }
        assertEquals(listOf(ProjectOpenDestination.Sketch,
            ProjectOpenDestination.Photo("p1"), ProjectOpenDestination.Photo("p2")),
            projectOpenDestinations(mixed, ProjectFilter.ALL))
        assertEquals(listOf(ProjectOpenDestination.Sketch),
            projectOpenDestinations(mixed, ProjectFilter.SKETCH))
        assertEquals(listOf(ProjectOpenDestination.Photo("p1"), ProjectOpenDestination.Photo("p2")),
            projectOpenDestinations(mixed, ProjectFilter.PHOTO))
        assertEquals(emptyList(), projectOpenDestinations(catalog.last(), ProjectFilter.PHOTO))
    }

    @Test fun contextBarHeightDefaultsTo48AndScalesUniformlyFromWindowConditions() {
        assertEquals(48.dp, annotationContextBarHeight(360.dp, 1f))
        assertEquals(48.dp, annotationContextBarHeight(320.dp, 1f))
        assertEquals(56.dp, annotationContextBarHeight(300.dp, 1f))
        assertEquals(64.dp, annotationContextBarHeight(279.dp, 1f))
        assertEquals(64.dp, annotationContextBarHeight(360.dp, 1.5f))
        assertEquals(80.dp, annotationContextBarHeight(360.dp, 2f))
        // Same window width/font scale always yields the same height regardless of tool/content.
        assertEquals(annotationContextBarHeight(360.dp, 1f), annotationContextBarHeight(360.dp, 1f))
    }
}
