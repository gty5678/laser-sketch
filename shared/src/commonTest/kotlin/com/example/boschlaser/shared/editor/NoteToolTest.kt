package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.command.AddNoteCommand
import com.example.boschlaser.shared.command.DeleteNoteCommand
import com.example.boschlaser.shared.command.UpdateNoteCommand
import com.example.boschlaser.shared.export.sketchDxf
import com.example.boschlaser.shared.geometry.NoteGeometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.sketchContentBounds
import com.example.boschlaser.shared.model.Note
import com.example.boschlaser.shared.model.Project
import com.example.boschlaser.shared.model.ProjectManifest
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.storage.ProjectFormatException
import com.example.boschlaser.shared.storage.ProjectFormatFailure
import com.example.boschlaser.shared.storage.ProjectSerializer
import com.example.boschlaser.shared.tool.NoteDraft
import com.example.boschlaser.shared.tool.PointerContext
import kotlin.test.*

class NoteToolTest {
    private fun context(p: Vec2, noteId: String? = null) = PointerContext(p,
        endpointTolerance = 20.0, wallTolerance = 10.0, columnTolerance = 10.0, openingTolerance = 10.0,
        snapTolerance = 10.0, columnSnapTolerance = 10.0, dragThreshold = 4.0, noteId = noteId)

    @Test fun hidingAnnotationsClearsNoteSelectionAndIgnoresLeaderHits() {
        val tip = Vec2(400.0, 0.0)
        val note = Note("note", "Check", Vec2(0.0, 0.0), tip)
        val source = SketchDocument(notes = mapOf(note.id to note))
        val editor = SketchEditor(source)
        editor.select(Selection.Note(note.id))
        editor.annotationsVisible = false
        assertNull(editor.state.selection)
        for (visible in listOf(false, true)) {
            editor.annotationsVisible = visible
            editor.pointerDown(tip, context(tip))
            editor.pointerUp(tip, context(tip))
            assertEquals(if (visible) Selection.Note(note.id) else null, editor.state.selection)
            assertEquals(source, editor.document)
        }
    }

    @Test fun noteToolTapAndDragReturnDraftsWithoutChangingTheDocument() {
        val editor = SketchEditor()
        editor.setTool(ToolType.NOTE)
        val anchor = Vec2(1200.0, 800.0)
        editor.pointerDown(anchor, context(anchor))
        assertEquals(SketchPreview.Note(anchor), editor.state.preview)
        val tap = editor.pointerUp(anchor, context(anchor))
        assertEquals(NoteDraft(anchor), tap.editNote)
        assertTrue(editor.document.notes.isEmpty())
        assertFalse(editor.canUndo)
        assertNull(editor.state.preview)

        val tip = Vec2(1700.0, 300.0)
        editor.pointerDown(anchor, context(anchor))
        editor.pointerMove(tip, context(tip))
        assertEquals(SketchPreview.Note(anchor, tip), editor.state.preview)
        val drag = editor.pointerUp(tip, context(tip))
        assertEquals(NoteDraft(anchor, tip), drag.editNote)
        assertTrue(editor.document.notes.isEmpty())

        editor.pointerDown(anchor, context(anchor))
        editor.pointerMove(tip, context(tip))
        editor.cancelPointer()
        assertNull(editor.state.preview)
        assertFalse(editor.canUndo)
    }

    @Test fun addNoteValidatesTrimsSelectsAndUndoesAtomically() {
        var next = 0
        val editor = SketchEditor(idFactory = { "note-${++next}" })
        val anchor = Vec2(100.0, 200.0)
        val leader = Vec2(600.0, -400.0)
        assertTrue(editor.addNote("  承重墙  ", anchor, leader))
        val note = editor.document.notes.values.single()
        assertEquals("note-1", note.id)
        assertEquals("承重墙", note.text)
        assertEquals(anchor, note.anchor)
        assertEquals(leader, note.leader)
        assertEquals(Selection.Note(note.id), editor.state.selection)

        assertFalse(editor.addNote("   ", anchor))
        assertFalse(editor.addNote("a".repeat(Note.MAX_TEXT_LENGTH + 1), anchor))
        assertFalse(editor.addNote("line\nbreak", anchor))
        assertEquals(1, editor.document.notes.size)

        assertTrue(editor.updateNote(note.id, "  非承重墙  "))
        assertEquals("非承重墙", editor.document.notes.getValue(note.id).text)
        assertFalse(editor.updateNote(note.id, ""))
        assertFalse(editor.updateNote("missing", "text"))
        assertTrue(editor.setNoteLeader(note.id, null))
        assertNull(editor.document.notes.getValue(note.id).leader)
        assertTrue(editor.setNoteLeader(note.id, Vec2(900.0, 100.0)))
        assertEquals(Vec2(900.0, 100.0), editor.document.notes.getValue(note.id).leader)

        assertTrue(editor.undo())
        assertNull(editor.document.notes.getValue(note.id).leader)
        assertTrue(editor.undo())
        assertEquals(leader, editor.document.notes.getValue(note.id).leader)
        assertTrue(editor.undo())
        assertEquals("承重墙", editor.document.notes.getValue(note.id).text)
        assertTrue(editor.undo())
        assertTrue(editor.document.notes.isEmpty())
        assertFalse(editor.canUndo)
        assertTrue(editor.redo())
        assertEquals(note, editor.document.notes.getValue(note.id))

        editor.select(Selection.Note(note.id))
        assertTrue(editor.deleteSelection())
        assertTrue(editor.document.notes.isEmpty())
        assertNull(editor.state.selection)
        assertTrue(editor.undo())
        assertEquals(note, editor.document.notes.getValue(note.id))
    }

    @Test fun selectedNoteDragsTextAndLeaderTogetherWhileTipMovesAlone() {
        val note = Note("note", "Check here", Vec2(100.0, 100.0), Vec2(400.0, 100.0))
        val editor = SketchEditor(SketchDocument(notes = mapOf(note.id to note)))
        editor.select(Selection.Note(note.id))
        val start = Vec2(100.0, 100.0)
        val end = Vec2(400.0, 300.0)
        editor.pointerDown(start, context(start, noteId = note.id))
        assertEquals(SelectionGestureTarget.Note(note.id), editor.state.selectionGesture?.target)
        editor.pointerMove(end, context(end))
        val preview = editor.renderDocument.notes.getValue(note.id)
        assertEquals(Vec2(400.0, 300.0), preview.anchor)
        assertEquals(Vec2(700.0, 300.0), preview.leader)
        assertEquals(note, editor.document.notes.getValue(note.id))
        editor.interruptPointerForViewportChange()
        assertEquals(note, editor.renderDocument.notes.getValue(note.id))

        editor.pointerDown(start, context(start, noteId = note.id))
        editor.pointerMove(end, context(end))
        editor.pointerUp(end, context(end))
        assertEquals(Vec2(400.0, 300.0), editor.document.notes.getValue(note.id).anchor)
        assertEquals(Vec2(700.0, 300.0), editor.document.notes.getValue(note.id).leader)
        assertTrue(editor.undo())
        assertEquals(note, editor.document.notes.getValue(note.id))

        editor.select(Selection.Note(note.id))
        val tip = Vec2(400.0, 100.0)
        val newTip = Vec2(650.0, 450.0)
        editor.pointerDown(tip, context(tip))
        assertEquals(SelectionGestureTarget.NoteLeader(note.id), editor.state.selectionGesture?.target)
        editor.pointerMove(newTip, context(newTip))
        assertEquals(newTip, editor.renderDocument.notes.getValue(note.id).leader)
        assertEquals(note.anchor, editor.renderDocument.notes.getValue(note.id).anchor)
        editor.pointerUp(newTip, context(newTip))
        assertEquals(newTip, editor.document.notes.getValue(note.id).leader)
        assertEquals(note.anchor, editor.document.notes.getValue(note.id).anchor)
        assertTrue(editor.undo())
        assertEquals(note, editor.document.notes.getValue(note.id))
    }

    @Test fun unselectedNoteFirstDragPansAndTapSelects() {
        val note = Note("note", "Check here", Vec2(100.0, 100.0), Vec2(400.0, 100.0))
        val editor = SketchEditor(SketchDocument(notes = mapOf(note.id to note)))
        val start = Vec2(100.0, 100.0)
        val moved = Vec2(150.0, 100.0)
        editor.pointerDown(start, context(start, noteId = note.id))
        val update = editor.pointerMove(moved, context(moved))
        assertEquals(Vec2(50.0, 0.0), update.panBy)
        editor.pointerUp(moved, context(moved))
        assertNull(editor.state.selection)
        assertEquals(note, editor.document.notes.getValue(note.id))
        assertFalse(editor.canUndo)

        editor.pointerDown(start, context(start, noteId = note.id))
        editor.pointerUp(start, context(start, noteId = note.id))
        assertEquals(Selection.Note(note.id), editor.state.selection)
        assertFalse(editor.canUndo)
    }

    @Test fun leaderHitTestingAndGeometryHelpersMatchSelection() {
        val note = Note("note", "Check here", Vec2(100.0, 100.0), Vec2(500.0, 100.0))
        val document = SketchDocument(notes = mapOf(note.id to note))
        assertTrue(NoteGeometry.hitsLeader(note, Vec2(300.0, 102.0), 5.0))
        assertFalse(NoteGeometry.hitsLeader(note, Vec2(300.0, 120.0), 5.0))
        assertFalse(NoteGeometry.hitsLeader(note.copy(leader = null), Vec2(100.0, 100.0), 5.0))
        assertEquals(note.anchor + Vec2(600.0, -600.0), NoteGeometry.defaultLeader(note))
        assertEquals(Note(note.id, note.text, Vec2(150.0, 50.0), Vec2(550.0, 50.0)), NoteGeometry.translated(note, Vec2(50.0, -50.0)))
        val hit = HitTestEngine().hitTest(document, Vec2(300.0, 101.0), 8.0)
        assertTrue(HitResult.Note(note.id) in hit)

        val editor = SketchEditor(document)
        editor.setTool(ToolType.SELECT)
        val onLeader = Vec2(300.0, 102.0)
        editor.pointerDown(onLeader, context(onLeader))
        editor.pointerUp(onLeader, context(onLeader))
        assertEquals(Selection.Note(note.id), editor.state.selection)
    }

    @Test fun notesRoundTripAndLegacyProjectsStayReadable() {
        val anchored = Note("plain", "Note only", Vec2(1234.5, -678.25))
        val withLeader = Note("leader", "承重墙 \"A\"", Vec2(300.0, 400.0), Vec2(900.0, -200.0))
        val project = Project(ProjectManifest("p", "Notes", 42L),
            SketchDocument(notes = linkedMapOf(anchored.id to anchored, withLeader.id to withLeader)))
        val files = ProjectSerializer.encode(project)
        assertTrue(files.getValue("sketch.json").contains("\"notes\""))
        val restored = ProjectSerializer.decode(files)
        assertEquals(project, restored)
        assertEquals(listOf("plain", "leader"), restored.sketch.notes.keys.toList())
        assertEquals(files, ProjectSerializer.encode(restored))

        val legacy = Project(ProjectManifest("old", "Legacy", 0L))
        val legacyFiles = ProjectSerializer.encode(legacy)
        assertFalse(legacyFiles.getValue("sketch.json").contains("notes"))
        assertEquals(legacy, ProjectSerializer.decode(legacyFiles))

        fun decodeSketch(notesJson: String): Project {
            val mutated = legacyFiles.toMutableMap()
            mutated["sketch.json"] = legacyFiles.getValue("sketch.json").replace("}",
                ",\"notes\":$notesJson}")
            return ProjectSerializer.decode(mutated)
        }
        val valid = decodeSketch("""[{"id":"n","text":"Hi","anchor":[10.5,20.5],"leader":null}]""")
        assertEquals(Note("n", "Hi", Vec2(10.5, 20.5)), valid.sketch.notes.getValue("n"))
        for (invalid in listOf(
            """[{"id":"n","text":"  ","anchor":[0,0]}]""",
            """[{"id":"n","text":"Hi","anchor":[0,0],"extra":1}]""",
            """[{"id":"n","text":"Hi","anchor":[0,0]},{"id":"n","text":"Again","anchor":[1,1]}]""",
            """[{"id":"n","text":"Hi"}]""",
            """[{"id":"n","text":"Hi","anchor":[0,0],"leader":"bad"}]""",
        )) {
            val failure = assertFailsWith<ProjectFormatException> { decodeSketch(invalid) }
            assertEquals(ProjectFormatFailure.INVALID_DATA, failure.reason)
        }
    }

    @Test fun boundsDxfAndCommandsIncludeNotes() {
        val note = Note("note", "承重墙", Vec2(10000.0, 20000.0), Vec2(12000.0, 18000.0))
        val document = SketchDocument(notes = mapOf(note.id to note))
        val bounds = sketchContentBounds(document)
        // Bounds include the visible note text box and leader arrow, not only the anchor points.
        assertEquals(Vec2(8913.75, 17100.0), bounds.min)
        assertEquals(Vec2(12900.0, 20947.5), bounds.max)
        val dxf = sketchDxf(document)
        assertTrue(dxf.contains("NOTES"))
        assertTrue(dxf.contains("\\U+627F\\U+91CD\\U+5899"))
        assertTrue(dxf.contains("LINE"))
        assertFalse(sketchDxf(SketchDocument(notes = mapOf(note.id to note.copy(leader = null)))).contains("NOTES\n0\nLINE"))

        assertEquals(document, AddNoteCommand(note).apply(SketchDocument()))
        assertNull(AddNoteCommand(note).apply(document))
        assertNull(UpdateNoteCommand(note.copy(id = "missing")).apply(document))
        assertEquals(note.copy(text = "Edited"), UpdateNoteCommand(note.copy(text = "Edited")).apply(document)?.notes?.get("note"))
        assertTrue(DeleteNoteCommand("note").apply(document)?.notes?.isEmpty() == true)
        assertNull(DeleteNoteCommand("note").apply(SketchDocument()))
    }
}
