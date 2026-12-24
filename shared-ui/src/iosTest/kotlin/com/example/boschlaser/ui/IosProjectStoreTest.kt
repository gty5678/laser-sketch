@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.boschlaser.ui

import com.example.boschlaser.shared.annotation.AnnotationDocument
import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.tool.PointerContext
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.storage.toCatalogEntry
import platform.Foundation.*
import kotlin.test.*

class IosProjectStoreTest {
    private val directory = NSTemporaryDirectory() + NSUUID().UUIDString
    private val store = IosProjectStore(directory)

    @AfterTest
    fun clean() { NSFileManager.defaultManager.removeItemAtPath(directory, null) }

    @Test
    fun freshStoreRestoresSharedDocumentAndOrdersProjects() {
        assertTrue(store.list().isEmpty())
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(1500.5, 0.0), 240.0)
        val project = Project(ProjectManifest("first", "测试草图", 1), SketchDocument(walls = mapOf(wall.id to wall)))
        store.save(project)
        store.save(Project(ProjectManifest("second", "Other", 2)))
        val reopened = IosProjectStore(directory)
        assertEquals(project, reopened.load("first"))
        assertEquals(listOf("second", "first"), reopened.list().map { it.manifest.projectId })
    }

    @Test
    fun failedEncodePreservesPreviouslySavedProject() {
        val project = Project(ProjectManifest("first", "Original", 1))
        store.save(project)
        val invalid = project.copy(sketch = SketchDocument(walls = mapOf(
            "short" to Wall("short", Vec2(0.0, 0.0), Vec2(0.0, 0.0), 240.0))))
        assertFails { store.save(invalid) }
        assertEquals(project, store.load("first"))
    }

    @Test
    fun editorCommitsOnlyReleasedWallAndRestoresFromDisk() {
        val editor = SketchEditor()
        editor.setTool(ToolType.WALL)
        fun context(point: Vec2) = PointerContext(point, 24.0, 20.0, 10.0, 14.0, 20.0, 12.0)
        val start = Vec2(0.0, 0.0)
        val end = Vec2(2000.0, 0.0)
        editor.pointerDown(start, context(start))
        editor.pointerUp(start, context(start))
        editor.pointerDown(end, context(end))
        val project = Project(ProjectManifest("gesture", "Drawing", 1))
        store.save(project.copy(sketch = editor.document))
        assertTrue(store.load("gesture").sketch.walls.isEmpty())
        editor.pointerUp(end, context(end))
        store.save(project.copy(sketch = editor.document))
        val reopened = SketchEditor(IosProjectStore(directory).load("gesture").sketch)
        assertEquals(editor.document, reopened.document)
        assertEquals(end, reopened.document.walls.values.single().end)
        assertTrue(editor.undo())
        assertTrue(editor.document.walls.isEmpty())
        assertEquals(1, reopened.document.walls.size)
    }

    @Test
    fun rejectsPathsOutsideProjectDirectoryAndIsolatesCorruptFiles() {
        assertFailsWith<IllegalArgumentException> { store.load("../outside") }
        val valid = Project(ProjectManifest("valid", "Original", 1))
        store.save(valid)
        val corruptPath = "$directory/first.json"
        ("invalid" as NSString).writeToFile(corruptPath, true, NSUTF8StringEncoding, null)
        val scan = store.scan()
        assertEquals(listOf(valid), scan.projects)
        assertEquals(1, scan.failedCount)
        assertEquals("invalid", NSString.stringWithContentsOfFile(corruptPath, NSUTF8StringEncoding, null))
        assertEquals(1, IosProjectStore(directory).scan().failedCount)
        store.save(valid.copy(manifest = valid.manifest.copy(name = "Renamed", updatedAt = 2)))
        assertEquals("Renamed", store.load("valid").manifest.name)
        store.save(Project(ProjectManifest("new", "New", 3)))
        assertEquals(setOf("valid", "new"), store.scan().projects.map { it.manifest.projectId }.toSet())
        assertTrue(NSFileManager.defaultManager.removeItemAtPath(corruptPath, null))
        val recovered = store.scan()
        assertEquals(0, recovered.failedCount)
        assertEquals(setOf("valid", "new"), recovered.projects.map { it.manifest.projectId }.toSet())
    }

    @Test
    fun unreadableProjectDirectoryFailsInsteadOfReturningAnEmptyList() {
        val blocked = NSTemporaryDirectory() + NSUUID().UUIDString
        check(("not a directory" as NSString).writeToFile(blocked, true, NSUTF8StringEncoding, null))
        try {
            val broken = IosProjectStore(blocked)
            assertFails { broken.scan() }
        } finally {
            NSFileManager.defaultManager.removeItemAtPath(blocked, null)
        }
    }

    @Test
    fun mixedPhotoAndTextOnlySketchKeepsCatalogEntryThroughSaveReopenAndImport() {
        val asset = ProjectAsset("photo", "assets/photo.jpg", "image/jpeg")
        val note = Note("note", "Text only", Vec2(100.0, 200.0))
        val mixed = Project(ProjectManifest("mixed-text", "Mixed text", 4),
            sketch = SketchDocument(notes = mapOf(note.id to note)),
            annotations = mapOf(asset.id to AnnotationDocument(photoAssetId = asset.id)),
            assets = mapOf(asset.id to asset))
        store.putAsset(mixed.manifest.projectId, asset.path, byteArrayOf(1, 2, 3))
        store.save(mixed)
        assertTrue(IosProjectStore(directory).scan().projects.single().toCatalogEntry().hasSketch)
        val imported = IosProjectStore(directory).import(IosProjectArchive.write(mixed, mapOf(asset.id to byteArrayOf(1, 2, 3))))
        assertTrue(IosProjectStore(directory).scan().projects.first { it.manifest.projectId == imported.manifest.projectId }.toCatalogEntry().hasSketch)
        assertEquals(mixed.sketch, imported.sketch)
    }
}
