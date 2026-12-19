package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Board
import com.example.boschlaser.shared.model.BoardFill
import com.example.boschlaser.shared.model.BoardShape
import com.example.boschlaser.shared.model.Project
import com.example.boschlaser.shared.model.ProjectManifest
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.storage.ProjectSerializer
import com.example.boschlaser.shared.tool.PointerContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EditorUndoAndDraftTest {
    private fun context(point: Vec2) = PointerContext(point, 20.0, 10.0, 10.0, 10.0, 10.0, 10.0,
        dragThreshold = 4.0)
    private fun tap(editor: SketchEditor, point: Vec2) {
        editor.pointerDown(point, context(point))
        editor.pointerUp(point, context(point))
    }

    @Test fun undoAvailabilityMatchesActualPlacementFallbackForHistoryAndEveryDraft() {
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(2000.0, 0.0))
        fun assertMatches(editor: SketchEditor, expected: Boolean, label: String) {
            assertEquals(expected, editor.canUndoPlacement, label)
            val before = editor.document
            val changed = editor.undoPlacement()
            assertEquals(expected, changed, label)
            if (!expected) assertEquals(before, editor.document, label)
        }

        // History only: select can undo history, but wall/measure without a draft must not advertise it.
        val history = SketchEditor()
        assertTrue(history.execute(com.example.boschlaser.shared.command.AddWallCommand(wall)))
        history.setTool(ToolType.SELECT)
        assertMatches(history, expected = true, "SELECT with history")
        val wallWithHistory = SketchEditor()
        assertTrue(wallWithHistory.execute(com.example.boschlaser.shared.command.AddWallCommand(wall)))
        wallWithHistory.setTool(ToolType.WALL)
        assertNull(wallWithHistory.state.wallAnchor)
        assertTrue(wallWithHistory.canUndo)
        assertFalse(wallWithHistory.canUndoPlacement)
        assertMatches(wallWithHistory, expected = false, "WALL history without draft")
        assertEquals(1, wallWithHistory.document.walls.size)
        val measureWithHistory = SketchEditor()
        assertTrue(measureWithHistory.execute(com.example.boschlaser.shared.command.AddWallCommand(wall)))
        measureWithHistory.setTool(ToolType.MEASURE)
        assertMatches(measureWithHistory, expected = false, "MEASURE history without preview")
        assertEquals(1, measureWithHistory.document.walls.size)

        // Empty history with each draft can step back only that draft.
        val wallDraft = SketchEditor().apply { setTool(ToolType.WALL) }
        tap(wallDraft, Vec2(0.0, 0.0))
        assertEquals(Vec2(0.0, 0.0), wallDraft.state.wallAnchor)
        assertFalse(wallDraft.canUndo)
        assertMatches(wallDraft, expected = true, "WALL first anchor")
        assertNull(wallDraft.state.wallAnchor)

        val boardDraft = SketchEditor().apply {
            setTool(ToolType.BOARD)
            placement = placement.copy(boardShape = BoardShape.POLYGON)
        }
        tap(boardDraft, Vec2(0.0, 0.0))
        tap(boardDraft, Vec2(1000.0, 0.0))
        assertEquals(2, boardDraft.state.boardPoints.size)
        assertFalse(boardDraft.canUndo)
        assertMatches(boardDraft, expected = true, "BOARD polygon points")
        assertEquals(1, boardDraft.state.boardPoints.size)

        val lineDraft = SketchEditor().apply { setTool(ToolType.LINE) }
        tap(lineDraft, Vec2(0.0, 0.0))
        assertEquals(1, lineDraft.state.linePoints.size)
        assertMatches(lineDraft, expected = true, "LINE first point")
        assertTrue(lineDraft.state.linePoints.isEmpty())

        val stairDraft = SketchEditor().apply { setTool(ToolType.STAIR) }
        tap(stairDraft, Vec2(0.0, 0.0))
        assertTrue(stairDraft.state.stairAnchor != null)
        assertMatches(stairDraft, expected = true, "STAIR first anchor")
        assertNull(stairDraft.state.stairAnchor)

        val noteDraft = SketchEditor().apply { setTool(ToolType.NOTE) }
        noteDraft.pointerDown(Vec2(100.0, 100.0), context(Vec2(100.0, 100.0)))
        assertTrue(noteDraft.state.preview is SketchPreview.Note)
        assertFalse(noteDraft.canUndo)
        assertMatches(noteDraft, expected = true, "NOTE preview")
        assertNull(noteDraft.state.preview)

        val measureDraft = SketchEditor().apply { setTool(ToolType.MEASURE) }
        tap(measureDraft, Vec2(0.0, 0.0))
        assertTrue(measureDraft.state.preview is SketchPreview.Measurement)
        assertFalse(measureDraft.canUndo)
        assertMatches(measureDraft, expected = true, "MEASURE preview")
        assertNull(measureDraft.state.preview)

        val dimensionWall = Wall("dimension-wall", Vec2(0.0, 0.0), Vec2(0.0, 3000.0), 200.0)
        val dimensionDraft = SketchEditor(SketchDocument(walls = mapOf(dimensionWall.id to dimensionWall)))
        dimensionDraft.setTool(ToolType.DIMENSION)
        tap(dimensionDraft, Vec2(100.0, 1500.0))
        assertTrue(dimensionDraft.state.dimensionFirst != null)
        assertFalse(dimensionDraft.canUndo)
        assertMatches(dimensionDraft, expected = true, "DIMENSION first reference")
        assertNull(dimensionDraft.state.dimensionFirst)
    }

    @Test fun wallChainStartsStayVisibleToUndoPredicateAcrossSingleAndContinuousModes() {
        val editor = SketchEditor(idFactory = { "wall-${documentCounter++}" })
        editor.setTool(ToolType.WALL)
        editor.continuousWallDrawing = false
        tap(editor, Vec2(0.0, 0.0))
        tap(editor, Vec2(1000.0, 0.0))
        assertEquals(1, editor.document.walls.size)
        assertNull(editor.state.wallAnchor)
        assertTrue(editor.state.wallChainStarts.isNotEmpty())
        assertTrue(editor.canUndoPlacement)
        assertTrue(editor.undoPlacement())
        assertTrue(editor.document.walls.isEmpty())
        assertEquals(Vec2(0.0, 0.0), editor.state.wallAnchor)
        assertTrue(editor.state.wallChainStarts.isEmpty())
        editor.setTool(ToolType.WALL)
        editor.cancelPointer()
        assertFalse(editor.canUndoPlacement)
    }

    @Test fun redoRejectsActiveDragWithoutCancellingPreviewAndRecoversAfterCancel() {
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(2000.0, 0.0))
        val editor = SketchEditor(SketchDocument(walls = mapOf(wall.id to wall)))
        assertTrue(editor.addNote("redo target", Vec2(100.0, 100.0)))
        assertTrue(editor.undo())
        assertTrue(editor.canRedo)
        assertTrue(editor.canRedoPlacement)
        assertNull(editor.document.notes.values.firstOrNull())

        val start = Vec2(1000.0, 0.0)
        val moved = Vec2(1000.0, 200.0)
        editor.select(Selection.Wall(wall.id))
        editor.pointerDown(start, context(start))
        editor.pointerMove(moved, context(moved))
        assertTrue(editor.state.dragging)
        assertNull(editor.state.preview)
        assertTrue(editor.hasPreview)
        val previewWall = editor.renderDocument.walls.getValue(wall.id)
        assertEquals(200.0, previewWall.start.y, 1e-9)
        val beforeDocument = editor.document
        assertFalse(editor.canRedoPlacement)
        assertFalse(editor.redo())
        assertTrue(editor.state.dragging)
        assertEquals(previewWall, editor.renderDocument.walls.getValue(wall.id))
        assertEquals(beforeDocument, editor.document)
        assertTrue(editor.canRedo)
        assertTrue(editor.document.notes.isEmpty())

        editor.cancelPointer()
        assertFalse(editor.state.dragging)
        assertEquals(beforeDocument, editor.renderDocument)
        assertTrue(editor.canRedoPlacement)
        assertTrue(editor.redo())
        assertEquals("redo target", editor.document.notes.values.single().text)

        // A new formal edit clears redo exactly as the command history defines.
        assertTrue(editor.undo())
        assertTrue(editor.canRedoPlacement)
        assertTrue(editor.execute(com.example.boschlaser.shared.command.AddWallCommand(
            Wall("second", Vec2(0.0, 1000.0), Vec2(1000.0, 1000.0)))))
        assertFalse(editor.canRedo)
        assertFalse(editor.canRedoPlacement)
    }

    @Test fun placementDraftBlocksRedoButFormalCommitKeepsOriginalHistoryRules() {
        val editor = SketchEditor()
        assertTrue(editor.addNote("existing", Vec2(100.0, 100.0)))
        assertTrue(editor.undo())
        assertTrue(editor.canRedoPlacement)
        editor.setTool(ToolType.WALL)
        tap(editor, Vec2(0.0, 0.0))
        assertFalse(editor.canRedoPlacement)
        assertFalse(editor.redo())
        assertTrue(editor.document.notes.isEmpty())
        assertEquals(Vec2(0.0, 0.0), editor.state.wallAnchor)
        editor.cancelPointer()
        assertEquals(Vec2(0.0, 0.0), editor.state.wallAnchor)
        editor.setTool(ToolType.SELECT)
        assertTrue(editor.canRedoPlacement)
        assertTrue(editor.redo())
        assertEquals("existing", editor.document.notes.values.single().text)
    }

    @Test fun boardMaterialChangePreservesPolygonDraftAndRoundTripsButShapeChangeCancelsDraft() {
        val a = Vec2(0.0, 0.0)
        val b = Vec2(1000.0, 0.0)
        val c = Vec2(0.0, 1000.0)
        val editor = SketchEditor()
        editor.setTool(ToolType.BOARD)
        editor.placement = editor.placement.copy(boardShape = BoardShape.POLYGON, boardFill = BoardFill.WHITE)
        val original = editor.document
        tap(editor, a)
        tap(editor, b)
        tap(editor, c)
        assertEquals(listOf(a, b, c), editor.state.boardPoints)
        assertFalse(editor.canUndo)
        assertFalse(editor.canRedoPlacement)
        val historyBeforeMaterial = editor.document
        // Non-geometric material change must not call cancelPointer: points and history stay untouched.
        editor.placement = editor.placement.copy(boardFill = BoardFill.WOOD)
        assertEquals(listOf(a, b, c), editor.state.boardPoints)
        assertEquals(historyBeforeMaterial, editor.document)
        assertFalse(editor.canUndo)
        val finished = editor.finishBoardPlacement()
        assertTrue(finished.documentChanged)
        assertEquals(original, editor.document.copy(boards = emptyMap()))
        val board = editor.document.boards.values.single()
        assertEquals(listOf(a, b, c), board.vertices)
        assertEquals(BoardShape.POLYGON, board.shape)
        assertEquals(BoardFill.WOOD, board.fill)
        assertTrue(editor.undo())
        assertEquals(original, editor.document)
        assertTrue(editor.canRedoPlacement)
        assertTrue(editor.redo())
        assertEquals(board, editor.document.boards.values.single())
        val project = Project(ProjectManifest("p", "draft", 0L), editor.document)
        val restored = ProjectSerializer.decode(ProjectSerializer.encode(project))
        assertEquals(board, restored.sketch.boards.values.single())

        // Negative control: switching polygon -> circle cancels the existing draft as before.
        val shapeSwitch = SketchEditor()
        shapeSwitch.setTool(ToolType.BOARD)
        shapeSwitch.placement = shapeSwitch.placement.copy(boardShape = BoardShape.POLYGON)
        tap(shapeSwitch, a)
        tap(shapeSwitch, b)
        assertEquals(2, shapeSwitch.state.boardPoints.size)
        shapeSwitch.cancelPointer()
        shapeSwitch.placement = shapeSwitch.placement.copy(boardShape = BoardShape.CIRCLE)
        assertTrue(shapeSwitch.state.boardPoints.isEmpty())
        assertTrue(shapeSwitch.document.boards.isEmpty())
    }

    companion object {
        private var documentCounter = 0
    }
}
