package com.example.boschlaser

import com.example.boschlaser.platform.*
import com.example.boschlaser.shared.annotation.AnnotationDocument
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.storage.ProjectCatalogScan
import com.example.boschlaser.shared.storage.ProjectSerializer
import com.example.boschlaser.shared.storage.ProjectService
import com.example.boschlaser.shared.storage.toCatalogEntry
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AndroidProjectRepositoryTest {
    @Test fun photoProjectKeepsSketchEntryAfterLastRoomWallIsRemoved() = runBlocking {
        val repository = AndroidProjectRepository(temporary.newFolder())
        val room = RoomLabel("room", "Room", com.example.boschlaser.shared.geometry.Vec2(50000.0, 0.0))
        val mixed = project.copy(sketch = SketchDocument(rooms = mapOf(room.id to room)),
            annotations = mapOf(asset.id to AnnotationDocument(photoAssetId = asset.id)))
        repository.save(mixed, mapOf(asset.id to bytes))
        val entry = repository.listCatalog().single()
        assertTrue(entry.hasSketch)
        assertEquals(listOf(asset.id), entry.photoAssetIds)
        assertEquals(mixed.sketch, repository.loadSketchPreview(entry.info.id))
    }

    @get:Rule val temporary = TemporaryFolder()
    private val asset = ProjectAsset("photo", "assets/photo.jpg", "image/jpeg")
    private val project = Project(ProjectManifest("../logical/id", "Fixture", 1), assets = mapOf(asset.id to asset))
    private val bytes = byteArrayOf(1, 2, -1)

    @Test fun catalogAndThumbnailsReadOnlyTheirRequiredPayloads() = runBlocking {
        val root = temporary.newFolder()
        val repository = AndroidProjectRepository(root)
        val other = ProjectAsset("other", "assets/other.jpg", "image/jpeg")
        val documents = listOf(asset, other).associate { it.id to AnnotationDocument(photoAssetId = it.id) }
        val photoProject = project.copy(assets = project.assets + (other.id to other), annotations = documents)
        val id = photoProject.manifest.projectId
        repository.save(photoProject, mapOf(asset.id to bytes, other.id to bytes))
        val archive = root.listFiles()!!.single()
        val damagedPhoto = byteArrayOf(-17, 51, -100, 22, -5)
        val entries = ProjectSerializer.encode(photoProject).mapValues { it.value.toByteArray() } +
            mapOf(asset.path to bytes, other.path to damagedPhoto)
        ZipOutputStream(archive.outputStream()).use { zip ->
            entries.forEach { (path, payload) ->
                zip.putNextEntry(ZipEntry(path).apply {
                    method = ZipEntry.STORED
                    size = payload.size.toLong()
                    crc = CRC32().apply { update(payload) }.value
                })
                zip.write(payload)
                zip.closeEntry()
            }
        }
        val content = archive.readBytes()
        val damagedOffset = (0..content.size - damagedPhoto.size).single { offset ->
            damagedPhoto.indices.all { content[offset + it] == damagedPhoto[it] }
        }
        content[damagedOffset] = 0
        archive.writeBytes(content)

        val service = ProjectService(repository, { 0L }, { "unused" })
        service.refresh()
        assertEquals(listOf(photoProject.toCatalogEntry()), service.projects.value)
        assertEquals(photoProject.sketch, repository.loadSketchPreview(id))
        val (document, photo) = requireNotNull(repository.loadPhotoPreview(id, asset.id))
        assertEquals(documents.getValue(asset.id), document)
        assertArrayEquals(bytes, photo)
        for (read in listOf<suspend () -> Any?>({ repository.loadPhotoPreview(id, other.id) }, { repository.load(id) })) {
            try { read(); fail("Expected the damaged photo to be rejected when read") }
            catch (failure: ProjectArchiveException) { assertEquals(ProjectArchiveFailure.INVALID_ARCHIVE, failure.reason) }
        }
    }
    @Test fun saveReopenRenameExportDeletePreservesImageAndSafeLogicalId() = runBlocking {
        val root = temporary.newFolder()
        val repository = AndroidProjectRepository(root)
        repository.save(project, mapOf(asset.id to bytes))
        assertEquals(project, AndroidProjectRepository(root).load(project.manifest.projectId))
        assertEquals(1, root.listFiles()!!.size)
        assertTrue(root.listFiles()!!.single().name.matches(Regex("[a-f0-9]{64}\\.lsk")))
        val updated = project.copy(manifest = project.manifest.copy(name = "Renamed", updatedAt = 2))
        repository.save(updated)
        assertEquals("Renamed", repository.list().single().name)
        val output = ByteArrayOutputStream()
        repository.export(project.manifest.projectId, output)
        assertArrayEquals(bytes, AndroidProjectArchive().read(ByteArrayInputStream(output.toByteArray())).assets.getValue(asset.id))
        repository.delete(project.manifest.projectId)
        assertNull(repository.load(project.manifest.projectId))
        assertTrue(repository.list().isEmpty())
    }
    @Test fun invalidReplacementPreservesLastCompleteProjectAndRemovesTemporaryFiles() = runBlocking {
        val root = temporary.newFolder()
        val repository = AndroidProjectRepository(root)
        repository.save(project, mapOf(asset.id to bytes))
        try { repository.save(project.copy(manifest = project.manifest.copy(name = "Failed")), emptyMap()); fail("Missing image") }
        catch (failure: ProjectArchiveException) { assertEquals(ProjectArchiveFailure.MISSING_ASSET, failure.reason) }
        assertEquals(project, repository.load(project.manifest.projectId))
        assertEquals(1, root.listFiles()!!.size)
    }
    @Test fun importAndConcurrentEditsKeepSeparateProjectsAndStableOrdering() = runBlocking {
        val repository = AndroidProjectRepository(temporary.newFolder())
        val output = ByteArrayOutputStream()
        AndroidProjectArchive().write(project, mapOf(asset.id to bytes), output)
        assertEquals(project, repository.import(ByteArrayInputStream(output.toByteArray())))
        coroutineScope {
            (1..10).map { index -> async {
                repository.save(Project(ProjectManifest("p-$index", "Project $index", index.toLong())))
            } }.forEach { it.await() }
        }
        assertEquals("p-10", repository.list().first().id)
        assertEquals(11, repository.list().size)
        assertEquals(project, repository.load(project.manifest.projectId))
    }
    @Test fun importingAnExistingIdCannotReplaceLocalEdits() = runBlocking {
        val root = temporary.newFolder()
        val repository = AndroidProjectRepository(root)
        val local = project.copy(manifest = project.manifest.copy(name = "Local edit"))
        repository.save(local, mapOf(asset.id to bytes))
        val incoming = ByteArrayOutputStream().also { AndroidProjectArchive().write(project, mapOf(asset.id to bytes), it) }.toByteArray()
        try { repository.import(ByteArrayInputStream(incoming)); fail("Existing ID must be rejected") }
        catch (_: IllegalStateException) { }
        assertEquals(local, repository.load(local.manifest.projectId))
        assertArrayEquals(bytes, repository.loadAsset(local.manifest.projectId, asset.id))
        assertEquals(1, root.listFiles()!!.size)
    }
    @Test fun importingACopyChangesOnlyManifestAndKeepsEveryScopedReference() = runBlocking {
        val repository = AndroidProjectRepository(temporary.newFolder())
        val wall = Wall("wall", com.example.boschlaser.shared.geometry.Vec2(0.123456789, 0.0), com.example.boschlaser.shared.geometry.Vec2(1000.123456789, 0.0), 200.0)
        val measurement = com.example.boschlaser.shared.measurement.MeasurementRecord(
            com.example.boschlaser.shared.measurement.Measurement("measurement", 1000.123456789, 1), byteArrayOf(1, 2))
        val original = project.copy(sketch = SketchDocument(walls = mapOf(wall.id to wall)),
            measurements = listOf(measurement), bindings = listOf(MeasurementBinding("measurement", wall.id, MeasurementProperty.WALL_LENGTH)),
            annotations = mapOf(asset.id to com.example.boschlaser.shared.annotation.AnnotationDocument(
                mapOf("text" to com.example.boschlaser.shared.annotation.TextAnnotation("text", com.example.boschlaser.shared.annotation.PhotoPoint(.123456789, .5), "Fixture", -1)), asset.id)))
        repository.save(original, mapOf(asset.id to bytes))
        val incoming = ByteArrayOutputStream().also { repository.export(original.manifest.projectId, it) }.toByteArray()
        val copy = repository.import(ByteArrayInputStream(incoming), "new-id", 25)
        assertEquals(original.copy(manifest = original.manifest.copy(projectId = "new-id", updatedAt = 25)), copy)
        assertEquals(copy, repository.load("new-id"))
        assertEquals(original, repository.load(original.manifest.projectId))
        assertArrayEquals(bytes, repository.loadAsset("new-id", asset.id))
        assertEquals(2, repository.list().size)
    }


    @Test fun unreadableArchiveIsCountedAndPreservedWhileValidProjectsRemainUsable() = runBlocking {
        val root = temporary.newFolder()
        val repository = AndroidProjectRepository(root)
        val first = Project(ProjectManifest("a", "Alpha", 1))
        val second = Project(ProjectManifest("b", "Beta", 2))
        repository.save(first)
        repository.save(second)
        val corrupt = File(root, "corrupt.lsk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val scan = repository.scanCatalog()
        assertEquals(setOf("a", "b"), scan.entries.map { it.info.id }.toSet())
        assertEquals(1, scan.failedCount)
        assertArrayEquals(byteArrayOf(1, 2, 3), corrupt.readBytes())

        val service = ProjectService(repository, { 5L }, { "new-id" })
        service.refresh()
        assertEquals(setOf("a", "b"), service.projects.value.map { it.info.id }.toSet())
        assertEquals(1, service.unreadableProjects.value)
        assertEquals("Alpha", service.load("a")?.manifest?.name)
        assertEquals("Renamed", service.rename("a", "Renamed").manifest.name)
        val created = service.createSketch("Created")
        assertEquals("Created", service.load(created.manifest.projectId)?.manifest?.name)
        val saved = service.saveSketch("b", SketchDocument(walls = mapOf(
            "wall" to Wall("wall", com.example.boschlaser.shared.geometry.Vec2(0.0, 0.0),
                com.example.boschlaser.shared.geometry.Vec2(2000.0, 0.0)))))
        assertEquals(1, saved.sketch.walls.size)
        repeat(2) { service.refresh() }
        assertEquals(1, service.unreadableProjects.value)
        assertEquals(setOf("a", "b", "new-id"), service.projects.value.map { it.info.id }.toSet())
        assertTrue(corrupt.delete())
        service.refresh()
        assertEquals(0, service.unreadableProjects.value)
        assertEquals(3, service.projects.value.size)
    }

    @Test fun unreadableProjectDirectoryFailsInsteadOfReturningAnEmptyCatalog() = runBlocking {
        val root = temporary.newFolder()
        val blocked = File(root, "projects").apply { writeText("not a directory") }
        val repository = AndroidProjectRepository(blocked)
        try {
            repository.scanCatalog()
            fail("Directory failure must not become an empty catalog")
        } catch (_: IOException) { }
        val service = ProjectService(repository, { 1L }, { "new" })
        try {
            service.refresh()
            fail("Directory failure must reach the caller")
        } catch (_: IOException) { }
        assertTrue(blocked.isFile)
    }

    @Test fun mixedPhotoAndTextOnlySketchKeepsCatalogEntryThroughSaveReopenAndImport() = runBlocking {
        val root = temporary.newFolder()
        val repository = AndroidProjectRepository(root)
        val note = Note("note", "Text only", com.example.boschlaser.shared.geometry.Vec2(100.0, 200.0))
        val mixed = project.copy(sketch = SketchDocument(notes = mapOf(note.id to note)),
            annotations = mapOf(asset.id to AnnotationDocument(photoAssetId = asset.id)))
        repository.save(mixed, mapOf(asset.id to bytes))
        val reopened = AndroidProjectRepository(root)
        assertTrue(reopened.listCatalog().single().hasSketch)
        val output = ByteArrayOutputStream()
        reopened.export(mixed.manifest.projectId, output)
        val copy = reopened.import(ByteArrayInputStream(output.toByteArray()), "imported")
        assertTrue(reopened.listCatalog().first { it.info.id == copy.manifest.projectId }.hasSketch)
        assertTrue(reopened.listCatalog().first { it.info.id == mixed.manifest.projectId }.hasSketch)
        assertEquals(mixed.sketch, reopened.load(copy.manifest.projectId)?.sketch)
    }

    @Test fun containerLimitFailureDuringReplacementKeepsPreviousProjectBytesAndRemovesTemporaryFile() = runBlocking {
        val root = temporary.newFolder()
        val assetProject = Project(ProjectManifest("p", "With photo", 2), assets = mapOf(asset.id to asset))
        val payload = ByteArray(64 * 1024).also { java.util.Random(11).nextBytes(it) }
        val content = ProjectSerializer.encode(assetProject).values.sumOf { it.toByteArray(Charsets.UTF_8).size } + payload.size
        val limits = ProjectArchiveLimits(totalBytes = content + 16L)
        val repository = AndroidProjectRepository(root, AndroidProjectArchive(limits))
        val original = Project(ProjectManifest("p", "Original", 1))
        repository.save(original)
        val file = root.listFiles()!!.single()
        val before = file.readBytes()
        try { repository.save(assetProject, mapOf(asset.id to payload)); fail("Container limit must fail") }
        catch (failure: ProjectArchiveException) { assertEquals(ProjectArchiveFailure.SIZE_LIMIT, failure.reason) }
        assertArrayEquals(before, file.readBytes())
        assertEquals(listOf(file.name), root.listFiles()!!.map { it.name })
        assertEquals(original, repository.load("p"))
    }
}
