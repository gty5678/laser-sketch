package com.example.boschlaser

import com.example.boschlaser.platform.*
import com.example.boschlaser.shared.annotation.DimensionAnnotation
import com.example.boschlaser.shared.annotation.TextAnnotation
import com.example.boschlaser.shared.model.ProjectManifest
import com.example.boschlaser.shared.model.RectColumn
import com.example.boschlaser.shared.model.WallAlignment
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID

class AndroidLegacyProjectMigrationTest {
    @get:Rule val temporary = TemporaryFolder()
    private fun source(root: File, kind: LegacyProjectKind, id: String, version: Int = 1): File = File(root, "${kind.directory}/$id").apply {
        check(mkdirs())
        File(this, "project.json").writeText("""{"version":$version,"id":"$id","name":"Original","updatedAt":7,"walls":[],"dimensions":[]}""", Charsets.UTF_8)
        if (kind == LegacyProjectKind.ANNOTATION) File(this, "photo.jpg").writeBytes(byteArrayOf(1, -1, 3))
        File(this, "preview.png").writeBytes(byteArrayOf(4, 5))
    }
    @Test fun bothKindsWithSameIdRemainSeparateAndAllOriginalBytesSurvive() = runBlocking {
        val root = temporary.newFolder()
        val id = UUID.randomUUID().toString()
        val sketch = source(root, LegacyProjectKind.SKETCH, id)
        val annotation = source(root, LegacyProjectKind.ANNOTATION, id)
        val originals = (sketch.listFiles()!!.toList() + annotation.listFiles()!!.toList()).associateWith { it.readBytes() }
        val repository = AndroidProjectRepository(File(root, "projects"))
        val result = AndroidLegacyProjectMigration(root, repository).migrate()
        assertEquals(2, result.size)
        assertTrue(result.all { it.status == LegacyMigrationStatus.MIGRATED })
        assertEquals(setOf("sketch-$id", "annotation-$id"), repository.list().map { it.id }.toSet())
        val output = ByteArrayOutputStream()
        repository.export("annotation-$id", output)
        assertArrayEquals(byteArrayOf(1, -1, 3), AndroidProjectArchive().read(ByteArrayInputStream(output.toByteArray())).assets.getValue("photo"))
        originals.forEach { (file, bytes) -> assertArrayEquals(bytes, file.readBytes()) }
    }
    @Test fun repeatMigrationCannotOverwriteLaterEdits() = runBlocking {
        val root = temporary.newFolder()
        val id = UUID.randomUUID().toString()
        source(root, LegacyProjectKind.SKETCH, id)
        val repository = AndroidProjectRepository(File(root, "projects"))
        val migration = AndroidLegacyProjectMigration(root, repository)
        migration.migrate()
        val project = repository.load("sketch-$id")!!
        repository.save(project.copy(manifest = ProjectManifest(project.manifest.projectId, "Edited", 10)))
        assertEquals(LegacyMigrationStatus.ALREADY_PRESENT, migration.migrate().single().status)
        assertEquals("Edited", repository.load("sketch-$id")!!.manifest.name)
    }
    @Test fun fixedV1FixturesKeepDoorHingeControlLineColumnRotationAndPhotoMarks() = runBlocking {
        val root = temporary.newFolder()
        val sketchId = UUID.randomUUID().toString()
        val sketchJson = """{"version":1,"id":"$sketchId","name":"Legacy sketch fixture","updatedAt":7,"walls":[{"id":"wall","start":{"x":0,"y":0},"end":{"x":3000,"y":0},"thickness":240,"controlLine":"OUTER","measuredLength":3000,"fill":"BLANK"}],"columns":[{"id":"column","type":"RECTANGLE","center":{"x":500,"y":400},"width":400,"depth":600,"rotationDegrees":315,"fill":"BLACK"}],"openings":[{"id":"door","type":"DOOR","wallId":"wall","position":0.5,"width":900,"flipped":true,"hingeFlipped":true,"doorStyle":"SINGLE"}]}"""
        val sketchDirectory = File(root, "sketch-projects/$sketchId").apply { check(mkdirs()) }
        File(sketchDirectory, "project.json").writeText(sketchJson, Charsets.UTF_8)
        val photoId = UUID.randomUUID().toString()
        val photoJson = """{"version":1,"id":"$photoId","name":"Legacy photo fixture","updatedAt":7,"dimensions":[{"startX":0.25,"startY":0.5,"endX":0.75,"endY":0.5,"label":"Original","color":-65536,"thickness":2}],"texts":[{"x":0.1,"y":0.2,"text":"Room A","color":-1,"textSize":3,"whiteBackground":false}]}"""
        val photoBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 16, 74, 70, 73, 70, 0, 1)
        val photoDirectory = File(root, "annotation-projects/$photoId").apply { check(mkdirs()) }
        File(photoDirectory, "project.json").writeText(photoJson, Charsets.UTF_8)
        File(photoDirectory, "photo.jpg").writeBytes(photoBytes)

        val repository = AndroidProjectRepository(File(root, "projects"))
        val migration = AndroidLegacyProjectMigration(root, repository)
        assertEquals(2, migration.migrate().count { it.status == LegacyMigrationStatus.MIGRATED })
        val sketch = repository.load("sketch-$sketchId")!!.sketch
        assertEquals(WallAlignment.RIGHT, sketch.walls.getValue("wall").alignment)
        assertEquals(315.0, (sketch.columns.getValue("column") as RectColumn).rotationDegrees, 0.0)
        val door = sketch.openings.getValue("door")
        assertTrue(door.flipped && door.hingeFlipped)
        assertEquals(1500.0, door.offset, 0.0)
        val annotations = repository.load("annotation-$photoId")!!.annotations.values.single().annotations
        val dimension = annotations.getValue("dimension-0") as DimensionAnnotation
        assertEquals("Original", dimension.label)
        assertEquals(-65536, dimension.colorArgb)
        assertEquals(2, dimension.thicknessPreset)
        val text = annotations.getValue("text-0") as TextAnnotation
        assertEquals("Room A", text.text)
        assertFalse(text.whiteBackground)
        assertArrayEquals(photoBytes, repository.loadAsset("annotation-$photoId", "photo")!!)
        assertEquals(sketchJson, File(sketchDirectory, "project.json").readText(Charsets.UTF_8))
        assertEquals(photoJson, File(photoDirectory, "project.json").readText(Charsets.UTF_8))
        assertArrayEquals(photoBytes, File(photoDirectory, "photo.jpg").readBytes())
        assertEquals(2, migration.migrate().count { it.status == LegacyMigrationStatus.ALREADY_PRESENT })
    }

    @Test fun failedSourceIsRetainedAndOtherProjectsStillMigrate() = runBlocking {
        val root = temporary.newFolder()
        val bad = source(root, LegacyProjectKind.SKETCH, UUID.randomUUID().toString(), 2)
        source(root, LegacyProjectKind.SKETCH, UUID.randomUUID().toString())
        val repository = AndroidProjectRepository(File(root, "projects"))
        val result = AndroidLegacyProjectMigration(root, repository).migrate()
        assertEquals(LegacyMigrationFailure.UNSUPPORTED_VERSION, result.single { it.status == LegacyMigrationStatus.FAILED }.failure)
        assertEquals(1, repository.list().size)
        assertTrue(File(bad, "project.json").isFile)
    }
    @Test fun deletedMigratedProjectDoesNotReturnAfterRepositoryReopen() = runBlocking {
        val root = temporary.newFolder()
        val id = UUID.randomUUID().toString()
        val original = source(root, LegacyProjectKind.SKETCH, id)
        val directory = File(root, "projects")
        val repository = AndroidProjectRepository(directory)
        AndroidLegacyProjectMigration(root, repository).migrate()
        repository.delete("sketch-$id")
        val reopened = AndroidProjectRepository(directory)
        assertEquals(LegacyMigrationStatus.ALREADY_PRESENT, AndroidLegacyProjectMigration(root, reopened).migrate().single().status)
        assertNull(reopened.load("sketch-$id"))
        assertTrue(reopened.list().isEmpty())
        assertTrue(File(original, "project.json").isFile)
    }
    @Test fun missingPhotoIdentityMismatchAndInvalidTextLeaveNoPartialProject() = runBlocking {
        val root = temporary.newFolder()
        val noPhoto = source(root, LegacyProjectKind.ANNOTATION, UUID.randomUUID().toString())
        File(noPhoto, "photo.jpg").delete()
        val wrongId = source(root, LegacyProjectKind.SKETCH, UUID.randomUUID().toString())
        File(wrongId, "project.json").writeText("""{"version":1,"id":"other","name":"Mismatch"}""")
        val invalid = source(root, LegacyProjectKind.SKETCH, UUID.randomUUID().toString())
        File(invalid, "project.json").writeBytes(byteArrayOf(-61, 40))
        val repository = AndroidProjectRepository(File(root, "projects"))
        val result = AndroidLegacyProjectMigration(root, repository).migrate()
        assertEquals(3, result.size)
        assertTrue(result.all { it.status == LegacyMigrationStatus.FAILED })
        assertTrue(repository.list().isEmpty())
        assertTrue(File(noPhoto, "project.json").isFile)
    }
}
