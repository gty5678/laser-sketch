package com.example.boschlaser.shared.storage

import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.AnnotationStyle
import com.example.boschlaser.shared.model.Note
import com.example.boschlaser.shared.model.Project
import com.example.boschlaser.shared.model.ProjectManifest
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnnotationSerializationTest {
    private fun legacyFiles(sketch: String = """{"formatVersion":1,"walls":[],"openings":[],"columns":[],"bindings":[]}""") =
        linkedMapOf(
            "manifest.json" to """{"format":"LaserSketch","formatVersion":1,"projectId":"p","name":"Fixture","updatedAt":1,"unit":"mm","assets":[]}""",
            "sketch.json" to sketch,
            "measurements.json" to "[]", "annotations.json" to "[]",
        )

    private fun rejected(files: Map<String, String>) {
        assertEquals(ProjectFormatFailure.INVALID_DATA,
            assertFailsWith<ProjectFormatException> { ProjectSerializer.decode(files) }.reason)
    }

    @Test fun legacyProjectWithoutScaleOrStyleUsesDefaultsAndResavesIdempotently() {
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(4000.0, 0.0), 200.0)
        val note = Note("note", "Legacy", Vec2(1000.0, 500.0), Vec2(1500.0, 900.0))
        val project = Project(ProjectManifest("p", "Fixture", 1), SketchDocument(walls = mapOf(wall.id to wall),
            notes = mapOf(note.id to note)))
        val legacy = ProjectSerializer.encode(project)
        assertFalse(legacy.getValue("sketch.json").contains("drawingScale"))
        assertFalse(legacy.getValue("sketch.json").contains("annotationStyle"))
        assertFalse(legacy.getValue("sketch.json").contains("heightMm"))
        val decoded = ProjectSerializer.decode(legacy)
        assertEquals(50.0, decoded.sketch.drawingScale)
        assertEquals(AnnotationStyle(), decoded.sketch.annotationStyle)
        assertEquals(project, decoded)
        val encodedAgain = ProjectSerializer.encode(decoded)
        assertEquals(legacy, encodedAgain)
        assertEquals(decoded, ProjectSerializer.decode(encodedAgain))
    }

    @Test fun nonDefaultScaleStyleAndNoteHeightRoundTripWithoutDrift() {
        val note = Note("note", "Custom", Vec2(1000.0, 500.0), null, heightMm = 4.5)
        val style = AnnotationStyle(dimensionTextHeightMm = 4.0, noteTextHeightMm = 3.5,
            roomNameHeightMm = 5.0, roomAreaHeightMm = 2.0, dimensionTerminatorSizeMm = 2.0)
        val project = Project(ProjectManifest("p", "Fixture", 2),
            SketchDocument(drawingScale = 100.0, annotationStyle = style, notes = mapOf(note.id to note)))
        val files = ProjectSerializer.encode(project)
        assertTrue(files.getValue("sketch.json").contains("\"drawingScale\":100.0"))
        assertTrue(files.getValue("sketch.json").contains("\"heightMm\":4.5"))
        val decoded = ProjectSerializer.decode(files)
        assertEquals(project, decoded)
        assertEquals(100.0, decoded.sketch.drawingScale)
        assertEquals(style, decoded.sketch.annotationStyle)
        assertEquals(4.5, decoded.sketch.notes.getValue("note").heightMm)
        val reopened = ProjectSerializer.decode(ProjectSerializer.encode(decoded))
        assertEquals(decoded, reopened)
        assertEquals(files, ProjectSerializer.encode(reopened))
    }

    @Test fun illegalScaleStyleAndNoteHeightAreRejectedWithInvalidData() {
        rejected(legacyFiles("""{"formatVersion":1,"drawingScale":0,"walls":[],"openings":[],"columns":[],"bindings":[]}"""))
        rejected(legacyFiles("""{"formatVersion":1,"drawingScale":-50,"walls":[],"openings":[],"columns":[],"bindings":[]}"""))
        rejected(legacyFiles("""{"formatVersion":1,"drawingScale":"50","walls":[],"openings":[],"columns":[],"bindings":[]}"""))
        rejected(legacyFiles("""{"formatVersion":1,"annotationStyle":{"dimensionTextHeightMm":0},"walls":[],"openings":[],"columns":[],"bindings":[]}"""))
        rejected(legacyFiles("""{"formatVersion":1,"annotationStyle":{"noteTextHeightMm":-3},"walls":[],"openings":[],"columns":[],"bindings":[]}"""))
        rejected(legacyFiles("""{"formatVersion":1,"annotationStyle":{"unknown":1},"walls":[],"openings":[],"columns":[],"bindings":[]}"""))
        rejected(legacyFiles("""{"formatVersion":1,"notes":[{"id":"n","text":"x","anchor":[0,0],"heightMm":0}],"walls":[],"openings":[],"columns":[],"bindings":[]}"""))
    }

    @Test fun missingStyleFieldsFallBackToDefaultsAndExplicitNullUsesDefaults() {
        val explicitNull = legacyFiles("""{"formatVersion":1,"drawingScale":null,"annotationStyle":null,"walls":[],"openings":[],"columns":[],"bindings":[]}""")
        val decoded = ProjectSerializer.decode(explicitNull)
        assertEquals(50.0, decoded.sketch.drawingScale)
        assertEquals(AnnotationStyle(), decoded.sketch.annotationStyle)
        val partial = legacyFiles("""{"formatVersion":1,"annotationStyle":{"dimensionTextHeightMm":4.0},"walls":[],"openings":[],"columns":[],"bindings":[]}""")
        val partialDecoded = ProjectSerializer.decode(partial)
        assertEquals(4.0, partialDecoded.sketch.annotationStyle.dimensionTextHeightMm)
        assertEquals(3.0, partialDecoded.sketch.annotationStyle.noteTextHeightMm)
    }
}
