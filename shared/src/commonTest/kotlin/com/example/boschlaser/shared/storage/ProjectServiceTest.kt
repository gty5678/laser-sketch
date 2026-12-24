package com.example.boschlaser.shared.storage

import com.example.boschlaser.shared.annotation.*
import com.example.boschlaser.shared.command.*
import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.WallGeometry
import com.example.boschlaser.shared.measurement.Measurement
import com.example.boschlaser.shared.measurement.MeasurementRecord
import com.example.boschlaser.shared.model.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.*

class ProjectServiceTest {
    private class Repository : ProjectRepository {
        val contents = linkedMapOf<String, Project>()
        var failSave = false
        var failDelete = false
        var writes = 0
        override suspend fun save(project: Project) {
            yield()
            check(!failSave)
            contents[project.manifest.projectId] = project
            writes++
        }
        override suspend fun load(id: String): Project? { yield(); return contents[id] }
        override suspend fun list() = contents.values.map { it.manifest.let { item -> ProjectInfo(item.projectId, item.name, item.updatedAt) } }
        override suspend fun delete(id: String) { check(!failDelete); contents.remove(id) }
    }
    private val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(2000.0, 0.0))
    private val asset = ProjectAsset("photo", "assets/photo.jpg", "image/jpeg")
    private fun fixture() = Project(ProjectManifest("p", "Fixture", 1), SketchDocument(walls = mapOf(wall.id to wall)),
        listOf(MeasurementRecord(Measurement("record", 2000.0, 1))),
        mapOf(asset.id to AnnotationDocument(photoAssetId = asset.id)), mapOf(asset.id to asset),
        listOf(MeasurementBinding("record", wall.id, MeasurementProperty.WALL_LENGTH)))
    @Test fun concurrentSectionsAndRenameKeepOneCompleteProject() = runTest {
        val repository = Repository().apply { contents["p"] = fixture() }
        val service = ProjectService(repository, { 10 }, { "new" })
        val document = AnnotationDocument(mapOf("text" to TextAnnotation("text", PhotoPoint(0.2, 0.3), "Label", -1)), asset.id)
        coroutineScope {
            val sketch = async { service.saveSketch("p", SketchDocument(walls = mapOf(wall.id to wall.copy(thickness = 300.0)))) }
            val annotation = async { service.saveAnnotation("p", asset.id, document) }
            val rename = async { service.rename("p", " Renamed ") }
            sketch.await(); annotation.await(); rename.await()
        }
        val project = service.load("p")!!
        assertEquals(300.0, project.sketch.walls.getValue(wall.id).thickness)
        assertEquals(document, project.annotations.getValue(asset.id))
        assertEquals("Renamed", project.manifest.name)
        assertEquals(fixture().measurements, project.measurements)
        assertEquals(fixture().assets, project.assets)
        assertEquals(fixture().bindings, project.bindings)
        assertEquals(10, service.projects.value.single().info.updatedAt)
    }
    @Test fun deletingGeometryRemovesOnlyItsInvalidMeasurementBindings() = runTest {
        val repository = Repository().apply { contents["p"] = fixture() }
        val service = ProjectService(repository, { 2 }, { "new" })
        val project = service.saveSketch("p", SketchDocument())
        assertTrue(project.bindings.isEmpty())
        assertEquals(fixture().measurements, project.measurements)
        assertEquals(fixture().annotations, project.annotations)
    }
    @Test fun changingColumnTypeDropsIncompatibleBindingEvenWithSameEntityId() = runTest {
        val column = RectColumn("column", Vec2(0.0, 0.0), 200.0, 300.0)
        val original = fixture()
        val binding = MeasurementBinding("record", column.id, MeasurementProperty.COLUMN_WIDTH)
        val project = original.copy(sketch = original.sketch.copy(columns = mapOf(column.id to column)),
            bindings = original.bindings + binding)
        val repository = Repository().apply { contents["p"] = project }
        val service = ProjectService(repository, { 2 }, { "new" })
        val changed = project.sketch.copy(columns = mapOf(column.id to CircularColumn(column.id, column.center, 200.0)))
        assertFailsWith<IllegalArgumentException> { project.copy(sketch = changed) }
        assertEquals(original.bindings, service.saveSketch("p", changed).bindings)
        assertFailsWith<IllegalArgumentException> { project.copy(measurements = project.measurements + project.measurements) }
    }

    @Test fun failedPersistenceAndNoOpEditsDoNotPublishNewState() = runTest {
        val repository = Repository().apply { contents["p"] = fixture() }
        val service = ProjectService(repository, { 2 }, { "new" })
        service.refresh()
        val original = service.projects.value
        service.rename("p", "Fixture")
        service.saveSketch("p", fixture().sketch)
        assertEquals(0, repository.writes)
        repository.failSave = true
        assertFailsWith<IllegalStateException> { service.rename("p", "Failed") }
        assertEquals(original, service.projects.value)
        assertEquals(fixture(), service.load("p"))
        repository.failDelete = true
        assertFailsWith<IllegalStateException> { service.delete("p") }
        assertEquals(original, service.projects.value)
    }
    @Test fun createRefreshAndDeletePublishStableOrderedCatalog() = runTest {
        val repository = Repository().apply { contents["p"] = fixture() }
        val service = ProjectService(repository, { 3 }, { "new" })
        service.refresh()
        val created = service.createSketch(" New sketch ")
        assertEquals("New sketch", created.manifest.name)
        assertEquals(listOf("new", "p"), service.projects.value.map { it.info.id })
        assertTrue(service.projects.value.first().hasSketch)
        service.delete("new")
        assertNull(service.load("new"))
        assertEquals(listOf("p"), service.projects.value.map { it.info.id })
    }
    @Test fun invalidAnnotationHostAndMissingProjectFailWithoutMutation() = runTest {
        val repository = Repository().apply { contents["p"] = fixture() }
        val service = ProjectService(repository, { 2 }, { "new" })
        assertFailsWith<IllegalArgumentException> { service.saveAnnotation("p", "missing", AnnotationDocument(photoAssetId = "missing")) }
        assertFailsWith<NoSuchElementException> { service.rename("missing", "Name") }
        assertEquals(fixture(), service.load("p"))
        assertEquals(0, repository.writes)
    }

    @Test fun splittingBoundWallInvalidatesOnlyItsLengthBindingAndKeepsMeasurements() = runTest {
        val original = fixture()
        val thickness = MeasurementBinding("record", wall.id, MeasurementProperty.WALL_THICKNESS)
        val project = original.copy(bindings = original.bindings + thickness)
        val repository = Repository().apply { contents["p"] = project }
        val service = ProjectService(repository, { 2 }, { "new" })
        val editor = SketchEditor(project.sketch, initialBindings = project.bindings)
        assertTrue(editor.execute(SplitWallCommand(wall.id, Vec2(1000.0, 0.0), "second")))
        assertEquals(listOf(thickness), editor.bindings)
        val saved = service.saveSketch("p", editor.document, editor.bindings)
        assertEquals(listOf(thickness), saved.bindings)
        assertEquals(project.measurements, saved.measurements)
        assertEquals(project.annotations, saved.annotations)
        assertEquals(project.assets, saved.assets)
        assertEquals(editor.document, saved.sketch)
    }

    @Test fun splitSaveUndoSaveRedoSaveRestoresAndReappliesBindingsWithContinuousSplits() = runTest {
        val longWall = Wall("wall", Vec2(0.0, 0.0), Vec2(4000.0, 0.0))
        val original = fixture().let { it.copy(sketch = it.sketch.copy(walls = mapOf(wall.id to longWall))) }
        val thickness = MeasurementBinding("record", wall.id, MeasurementProperty.WALL_THICKNESS)
        val project = original.copy(bindings = original.bindings + thickness)
        val repository = Repository().apply { contents["p"] = project }
        val service = ProjectService(repository, { 2 }, { "new" })
        val editor = SketchEditor(project.sketch, initialBindings = project.bindings)

        // Two splits before one save: old wall id ends as the 0..1000 segment; no wall-length binding may linger.
        assertTrue(editor.execute(SplitWallCommand(wall.id, Vec2(2000.0, 0.0), "right")))
        assertTrue(editor.execute(SplitWallCommand(wall.id, Vec2(1000.0, 0.0), "middle")))
        assertEquals(1000.0, Geometry.length(WallGeometry.referenceLine(editor.document.walls.getValue(wall.id))), 1e-6)
        assertEquals(listOf(thickness), editor.bindings)
        val splitSaved = service.saveSketch("p", editor.document, editor.bindings)
        assertEquals(listOf(thickness), splitSaved.bindings)
        assertEquals(project.measurements, splitSaved.measurements)
        assertEquals(project.annotations, splitSaved.annotations)
        assertEquals(project.assets, splitSaved.assets)

        // Undo once removes the second split and must still keep the length binding invalidated after the first split.
        assertTrue(editor.undo())
        assertTrue(editor.redo())
        // Undo both splits restores the original wall and its binding in the same session.
        assertTrue(editor.undo())
        assertTrue(editor.undo())
        assertEquals(project.sketch, editor.document)
        assertEquals(project.bindings, editor.bindings)
        val restoredSaved = service.saveSketch("p", editor.document, editor.bindings)
        assertEquals(project.bindings, restoredSaved.bindings)
        assertEquals(project.manifest.name, restoredSaved.manifest.name)

        assertTrue(editor.redo())
        assertEquals(listOf(thickness), editor.bindings)
        val firstSplitSaved = service.saveSketch("p", editor.document, editor.bindings)
        assertEquals(listOf(thickness), firstSplitSaved.bindings)
        assertTrue(editor.redo())
        assertEquals(listOf(thickness), editor.bindings)
        val redoSaved = service.saveSketch("p", editor.document, editor.bindings)
        assertEquals(listOf(thickness), redoSaved.bindings)
        assertEquals(project.measurements, redoSaved.measurements)
        assertEquals(project.annotations, redoSaved.annotations)
        assertEquals(project.assets, redoSaved.assets)
        assertEquals(project.assets.keys, redoSaved.assets.keys)
        assertTrue(repository.contents.getValue("p") == redoSaved)
    }

    @Test fun splitThenResizeNewSegmentNeverLeavesStaleLengthBindingAndNormalEditsKeepBindings() = runTest {
        val longWall = Wall("wall", Vec2(0.0, 0.0), Vec2(4000.0, 0.0))
        val original = fixture().let { it.copy(sketch = it.sketch.copy(walls = mapOf(wall.id to longWall))) }
        val repository = Repository().apply { contents["p"] = original }
        val service = ProjectService(repository, { 2 }, { "new" })
        val editor = SketchEditor(original.sketch, initialBindings = original.bindings)
        assertTrue(editor.execute(SplitWallCommand(wall.id, Vec2(2000.0, 0.0), "second")))
        assertTrue(editor.execute(ChangeWallLengthCommand("second", 2500.0, WallAnchor.START)))
        assertEquals(emptyList(), editor.bindings)
        val saved = service.saveSketch("p", editor.document, editor.bindings)
        assertTrue(saved.bindings.isEmpty())
        assertTrue(editor.undo())
        assertTrue(editor.undo())
        assertEquals(original.bindings, editor.bindings)

        // Normal shortening and an independent collinear wall are not splits and keep the wall binding.
        val normal = SketchEditor(original.sketch, initialBindings = original.bindings)
        assertTrue(normal.execute(ChangeWallLengthCommand(wall.id, 3500.0, WallAnchor.START)))
        assertEquals(original.bindings, normal.bindings)
        assertTrue(normal.execute(AddWallCommand(Wall("other", Vec2(4000.0, 0.0), Vec2(6000.0, 0.0)))))
        assertEquals(original.bindings, normal.bindings)
        val normalSaved = service.saveSketch("p", normal.document, normal.bindings)
        assertEquals(original.bindings, normalSaved.bindings)
    }

    @Test fun deleteAndColumnTypeConversionTrackBindingsThroughUndoRedoAndFailedSaveIsAtomic() = runTest {
        val opening = Opening("door", wall.id, 1500.0, 800.0, com.example.boschlaser.shared.model.OpeningType.DOOR)
        val column = RectColumn("column", Vec2(500.0, 1000.0), 300.0, 200.0)
        val record = originalRecord()
        val base = fixture()
        val project = base.copy(
            sketch = base.sketch.copy(walls = mapOf(wall.id to wall), openings = mapOf(opening.id to opening),
                columns = mapOf(column.id to column)),
            bindings = listOf(
                MeasurementBinding(record, wall.id, MeasurementProperty.WALL_LENGTH),
                MeasurementBinding(record, opening.id, MeasurementProperty.OPENING_WIDTH),
                MeasurementBinding(record, column.id, MeasurementProperty.COLUMN_WIDTH),
                MeasurementBinding(record, column.id, MeasurementProperty.COLUMN_DEPTH),
            ),
        )
        val repository = Repository().apply { contents["p"] = project }
        val service = ProjectService(repository, { 2 }, { "new" })
        val editor = SketchEditor(project.sketch, initialBindings = project.bindings)

        assertTrue(editor.execute(UpdateColumnCommand(CircularColumn(column.id, column.center, 300.0))))
        assertEquals(listOf(project.bindings[0], project.bindings[1]), editor.bindings)
        assertTrue(editor.undo())
        assertEquals(project.bindings, editor.bindings)

        assertTrue(editor.execute(DeleteWallCommand(wall.id)))
        assertEquals(project.bindings.filter { it.targetEntityId == column.id }, editor.bindings)
        repository.failSave = true
        assertFailsWith<IllegalStateException> { service.saveSketch("p", editor.document, editor.bindings) }
        assertEquals(project, service.load("p"))
        assertTrue(editor.undo())
        assertEquals(project.sketch, editor.document)
        assertEquals(project.bindings, editor.bindings)
        repository.failSave = false
        val saved = service.saveSketch("p", editor.document, editor.bindings)
        assertEquals(project.bindings, saved.bindings)
        assertEquals(project.measurements, saved.measurements)
        assertEquals(project.annotations, saved.annotations)
        assertEquals(project.assets, saved.assets)
    }
    private fun originalRecord() = fixture().measurements.single().measurement.id

    @Test fun catalogEntryIncludesTextOnlySketchesAndSurvivesSerialization() = runTest {
        val note = Note("note", "Check corner", Vec2(100.0, 200.0))
        val asset = ProjectAsset("photo", "assets/photo.jpg", "image/jpeg")
        val annotations = mapOf(asset.id to AnnotationDocument(photoAssetId = asset.id))
        val assets = mapOf(asset.id to asset)
        val cases = listOf(
            Project(ProjectManifest("photo", "Photo", 1), annotations = annotations, assets = assets) to false,
            Project(ProjectManifest("blank", "Blank", 2)) to true,
            Project(ProjectManifest("text", "Text", 3), SketchDocument(notes = mapOf(note.id to note))) to true,
            Project(ProjectManifest("mixed-text", "Mixed text", 4), SketchDocument(notes = mapOf(note.id to note)),
                annotations = annotations, assets = assets) to true,
            Project(ProjectManifest("mixed-geometry", "Mixed geometry", 5),
                SketchDocument(walls = mapOf(wall.id to wall)), annotations = annotations, assets = assets) to true,
        )
        for ((project, expected) in cases) {
            assertEquals(expected, project.toCatalogEntry().hasSketch, project.manifest.projectId)
            assertFalse(project.sketch.hasGeometry && note.id in project.sketch.notes &&
                project.manifest.projectId == "text")
            val reopened = ProjectSerializer.decode(ProjectSerializer.encode(project))
            assertEquals(project.toCatalogEntry(), reopened.toCatalogEntry())
        }
    }
}
