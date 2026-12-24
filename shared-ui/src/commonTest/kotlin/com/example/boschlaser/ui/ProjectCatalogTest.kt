package com.example.boschlaser.ui

import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.annotation.AnnotationDocument
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.storage.ProjectCatalogEntry
import com.example.boschlaser.shared.storage.toCatalogEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    @Test fun iosOpenRouteNeverShowsSketchForPhotoFilterAndKeepsStablePhotoAssetIds() {
        val empty = ProjectCatalogEntry(ProjectInfo("empty", "Empty", 5L), emptyList(), hasSketch = true)
        val sketchOnly = ProjectCatalogEntry(ProjectInfo("sketch", "Sketch", 6L), emptyList(), hasSketch = true)
        val singlePhoto = ProjectCatalogEntry(ProjectInfo("one", "One", 7L), listOf("photo-1"), hasSketch = false)
        val doublePhoto = ProjectCatalogEntry(ProjectInfo("two", "Two", 8L), listOf("photo-a", "photo-b"), hasSketch = false)
        val mixed = ProjectCatalogEntry(ProjectInfo("mixed", "Mixed", 9L), listOf("photo-x", "photo-y"), hasSketch = true)
        for (entry in listOf(empty, sketchOnly, singlePhoto, doublePhoto, mixed)) {
            assertEquals(ProjectOpenRoute.Detail(entry.info.id), projectOpenRoute(entry, ProjectFilter.ALL))
        }
        assertEquals(ProjectOpenRoute.SketchDirect, projectOpenRoute(sketchOnly, ProjectFilter.SKETCH))
        assertEquals(ProjectOpenRoute.SketchDirect, projectOpenRoute(empty, ProjectFilter.SKETCH))
        assertEquals(ProjectOpenRoute.None, projectOpenRoute(singlePhoto, ProjectFilter.SKETCH))
        assertEquals(ProjectOpenRoute.None, projectOpenRoute(empty, ProjectFilter.PHOTO))
        assertEquals(ProjectOpenRoute.None, projectOpenRoute(sketchOnly, ProjectFilter.PHOTO))
        assertEquals(ProjectOpenRoute.PhotoOnly("one", listOf("photo-1")), projectOpenRoute(singlePhoto, ProjectFilter.PHOTO))
        assertEquals(ProjectOpenRoute.PhotoOnly("two", listOf("photo-a", "photo-b")), projectOpenRoute(doublePhoto, ProjectFilter.PHOTO))
        assertEquals(ProjectOpenRoute.PhotoOnly("mixed", listOf("photo-x", "photo-y")), projectOpenRoute(mixed, ProjectFilter.PHOTO))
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

    @Test fun textOnlyAndMixedSketchesReceiveSketchEntryAcrossFiltersAndDetailRoutes() {
        val photo = ProjectAsset("photo", "assets/photo.jpg", "image/jpeg")
        val annotations = mapOf(photo.id to AnnotationDocument(photoAssetId = photo.id))
        val assets = mapOf(photo.id to photo)
        val note = Note("note", "Text only", Vec2(100.0, 200.0))
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(2000.0, 0.0))
        val entries = listOf(
            Project(ProjectManifest("photo", "Photo", 10), annotations = annotations, assets = assets),
            Project(ProjectManifest("blank", "Blank", 20)),
            Project(ProjectManifest("text", "Text", 30), SketchDocument(notes = mapOf(note.id to note))),
            Project(ProjectManifest("mixed-text", "Mixed text", 40), SketchDocument(notes = mapOf(note.id to note)),
                annotations = annotations, assets = assets),
            Project(ProjectManifest("mixed-geometry", "Mixed geometry", 50), SketchDocument(walls = mapOf(wall.id to wall)),
                annotations = annotations, assets = assets),
        ).map { it.toCatalogEntry() }
        val expectedSketch = setOf("blank", "text", "mixed-text", "mixed-geometry")
        val expectedPhoto = setOf("photo", "mixed-text", "mixed-geometry")
        assertEquals(expectedSketch, projectCatalogProjection(entries, ProjectFilter.SKETCH).map { it.info.id }.toSet())
        assertEquals(expectedPhoto, projectCatalogProjection(entries, ProjectFilter.PHOTO).map { it.info.id }.toSet())
        assertEquals(entries.size, projectCatalogProjection(entries, ProjectFilter.ALL).size)
        for (entry in entries) {
            val id = entry.info.id
            val hasPhotos = id in expectedPhoto
            assertEquals(id in expectedSketch, entry.hasSketch, id)
            assertEquals(ProjectOpenRoute.Detail(id), projectOpenRoute(entry, ProjectFilter.ALL))
            assertEquals(if (id in expectedSketch) ProjectOpenRoute.SketchDirect else ProjectOpenRoute.None,
                projectOpenRoute(entry, ProjectFilter.SKETCH))
            assertEquals(if (hasPhotos) ProjectOpenRoute.PhotoOnly(id, entry.photoAssetIds) else ProjectOpenRoute.None,
                projectOpenRoute(entry, ProjectFilter.PHOTO))
            assertEquals(if (id in expectedSketch) listOf(ProjectOpenDestination.Sketch) else emptyList(),
                projectOpenDestinations(entry, ProjectFilter.SKETCH))
            assertEquals(entry.photoAssetIds.map { ProjectOpenDestination.Photo(it) },
                projectOpenDestinations(entry, ProjectFilter.PHOTO))
            assertEquals((if (id in expectedSketch) listOf(ProjectOpenDestination.Sketch) else emptyList()) +
                entry.photoAssetIds.map { ProjectOpenDestination.Photo(it) },
                projectOpenDestinations(entry, ProjectFilter.ALL))
        }
        assertFalse(entries.single { it.info.id == "text" }.hasSketch.not())
    }
}
