package com.example.boschlaser

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.boschlaser.platform.*
import com.example.boschlaser.shared.annotation.DimensionAnnotation
import com.example.boschlaser.shared.annotation.PhotoPoint
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.storage.ProjectService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AndroidProjectMigrationInstrumentedTest {
    @Test fun realEncodedPhotoMigratesOnAndroidAndAtomicUpdatesPreserveItsBytes() = runBlocking {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.canonicalFile
        val root = File(cache, "project-migration-test-${UUID.randomUUID()}").apply { check(mkdir()) }
        try {
            val id = UUID.randomUUID().toString()
            val source = File(root, "annotation-projects/$id").apply { check(mkdirs()) }
            val bitmap = Bitmap.createBitmap(4, 3, Bitmap.Config.ARGB_8888)
            val photo = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 96, it) }.toByteArray()
            bitmap.recycle()
            File(source, "photo.jpg").writeBytes(photo)
            val metadata = """{"version":1,"id":"$id","name":"Fixture","updatedAt":1,"texts":[{"x":0.3,"y":0.6,"text":"Test"}]}"""
            File(source, "project.json").writeText(metadata, Charsets.UTF_8)
            val repository = AndroidProjectRepository(File(root, "projects"))
            val migration = AndroidLegacyProjectMigration(root, repository)
            assertEquals(LegacyMigrationStatus.MIGRATED, migration.migrate().single().status)
            val project = repository.load("annotation-$id")!!
            val service = ProjectService(repository, { 2L }, { UUID.randomUUID().toString() })
            service.refresh()
            service.rename(project.manifest.projectId, "Updated")
            assertEquals("Updated", service.projects.value.single().info.name)
            val output = ByteArrayOutputStream()
            AndroidProjectRepository(File(root, "projects")).export(project.manifest.projectId, output)
            val exported = AndroidProjectArchive().read(ByteArrayInputStream(output.toByteArray()))
            assertEquals("Updated", exported.project.manifest.name)
            assertArrayEquals(photo, exported.assets.getValue("photo"))
            assertEquals(metadata, File(source, "project.json").readText(Charsets.UTF_8))
            assertArrayEquals(photo, File(source, "photo.jpg").readBytes())
            assertEquals(LegacyMigrationStatus.ALREADY_PRESENT, migration.migrate().single().status)
            repository.delete(project.manifest.projectId)
            val reopened = AndroidProjectRepository(File(root, "projects"))
            assertEquals(LegacyMigrationStatus.ALREADY_PRESENT, AndroidLegacyProjectMigration(root, reopened).migrate().single().status)
            assertNull(reopened.load(project.manifest.projectId))
            assertTrue(File(source, "project.json").isFile)
        } finally {
            check(root.canonicalFile.parentFile == cache)
            root.deleteRecursively()
        }
    }

    @Test fun legacySketchAndPhotoOpenOnceStayByteIdenticalAndEditedCopyRoundTripsThroughArchive() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val services = ProjectServices.get(context)
        val sketchId = UUID.randomUUID().toString()
        val legacySketch = LegacyProjectFixture.writeSketch(
            context, sketchId,
            LegacyProjectFixture.sketchJson(
                sketchId,
                walls = """[{"id":"wall","start":{"x":0,"y":0},"end":{"x":3000,"y":0},"thickness":240,"controlLine":"OUTER","measuredLength":3000,"fill":"BLANK"}]""",
                columns = """[{"id":"column","type":"RECTANGLE","center":{"x":500,"y":400},"width":400,"depth":600,"rotationDegrees":315,"fill":"BLACK"}]""",
                openings = """[{"id":"door","type":"DOOR","wallId":"wall","position":0.5,"width":900,"flipped":true,"hingeFlipped":true,"doorStyle":"SINGLE"}]""",
            ),
        )
        val photoId = UUID.randomUUID().toString()
        val bitmap = LegacyProjectFixture.legacyPhoto()
        val legacyPhoto = LegacyProjectFixture.writeAnnotation(context, photoId, bitmap)
        bitmap.recycle()
        val repository = AndroidProjectRepository(File(context.filesDir, "projects"))
        val sketchProjectId = "sketch-$sketchId"
        val photoProjectId = "annotation-$photoId"
        val importIds = mutableListOf<String>()
        try {
            services.refresh().await()
            services.refresh().await()
            assertEquals(1, services.projects.value.count { it.info.id == sketchProjectId })
            assertEquals(1, services.projects.value.count { it.info.id == photoProjectId })
            legacySketch.assertUnchanged()
            legacyPhoto.assertUnchanged()

            val migratedSketch = services.loadSketch(sketchProjectId).await()!!
            assertEquals(WallAlignment.RIGHT, migratedSketch.sketch.walls.getValue("wall").alignment)
            assertEquals(315.0, (migratedSketch.sketch.columns.getValue("column") as RectColumn).rotationDegrees, 0.0)
            val door = migratedSketch.sketch.openings.getValue("door")
            assertTrue(door.flipped && door.hingeFlipped)
            assertEquals(1500.0, door.offset, 0.0)

            val room = RoomLabel("room", "Study", Vec2(1500.0, 0.0), RoomUnit.CENTIMETERS)
            services.saveSketch(sketchProjectId, migratedSketch.sketch.copy(rooms = mapOf(room.id to room))).await()
            services.flush().await()
            val editedSketch = services.loadSketch(sketchProjectId).await()!!
            assertEquals(room, editedSketch.sketch.rooms.getValue("room"))
            assertEquals(WallAlignment.RIGHT, editedSketch.sketch.walls.getValue("wall").alignment)
            assertEquals(315.0, (editedSketch.sketch.columns.getValue("column") as RectColumn).rotationDegrees, 0.0)
            assertTrue(editedSketch.sketch.openings.getValue("door").let { it.flipped && it.hingeFlipped })
            legacySketch.assertUnchanged()

            val sketchCopyId = UUID.randomUUID().toString()
            importIds += sketchCopyId
            val exportedSketch = ByteArrayOutputStream()
            repository.export(sketchProjectId, exportedSketch)
            val importedSketch = repository.import(ByteArrayInputStream(exportedSketch.toByteArray()), sketchCopyId, 11L)
            assertEquals(sketchCopyId, importedSketch.manifest.projectId)
            assertEquals(editedSketch.sketch, importedSketch.sketch)
            assertEquals(room, importedSketch.sketch.rooms.getValue("room"))

            val migratedPhoto = services.loadAnnotation(photoProjectId).await()!!
            val assetId = migratedPhoto.project.annotations.keys.single()
            assertArrayEquals(File(legacyPhoto.directory, "photo.jpg").readBytes(), migratedPhoto.bytes)
            val document = migratedPhoto.project.annotations.getValue(assetId)
            val mark = document.annotations.getValue("dimension-0") as DimensionAnnotation
            assertEquals("Original", mark.label)
            assertEquals(PhotoPoint(.25, .5), mark.start)
            assertEquals(PhotoPoint(.75, .5), mark.end)
            services.saveAnnotation(photoProjectId, assetId, document.copy(
                annotations = document.annotations + (mark.id to mark.copy(label = "Edited")),
            )).await()
            services.flush().await()
            val editedPhoto = services.loadAnnotation(photoProjectId).await()!!
            assertEquals("Edited", (editedPhoto.project.annotations.getValue(assetId).annotations.getValue(mark.id) as DimensionAnnotation).label)
            assertArrayEquals(File(legacyPhoto.directory, "photo.jpg").readBytes(), editedPhoto.bytes)
            legacyPhoto.assertUnchanged()

            val photoCopyId = UUID.randomUUID().toString()
            importIds += photoCopyId
            val exportedPhoto = ByteArrayOutputStream()
            repository.export(photoProjectId, exportedPhoto)
            val importedPhoto = repository.import(ByteArrayInputStream(exportedPhoto.toByteArray()), photoCopyId, 11L)
            assertEquals(editedPhoto.project.annotations, importedPhoto.annotations)
            assertArrayEquals(legacyPhoto.directory.resolve("photo.jpg").readBytes(), repository.loadAsset(photoCopyId, assetId)!!)
        } finally {
            services.flush().await()
            services.delete(sketchProjectId).await()
            services.delete(photoProjectId).await()
            importIds.forEach { repository.delete(it) }
            legacySketch.delete()
            legacyPhoto.delete()
        }
    }
}
