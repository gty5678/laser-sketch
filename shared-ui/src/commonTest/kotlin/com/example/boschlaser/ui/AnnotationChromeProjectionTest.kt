package com.example.boschlaser.ui

import com.example.boschlaser.shared.annotation.AnnotationKind
import com.example.boschlaser.shared.annotation.AnnotationMode
import kotlin.test.*

class AnnotationChromeProjectionTest {
    private val strings = AnnotationChromeStrings(
        toolLabels = AnnotationMode.entries.associateWith { it.name },
        toolHints = AnnotationMode.entries.associateWith { "hint-${it.name}" },
        selectionLabels = AnnotationKind.entries.associateWith { "selected-${it.name}" },
        waitingMeasurement = "waiting",
        anglePoints = { "angle-$it" },
        areaPoints = { "area-$it" },
        fallbackHint = "fallback",
    )
    private fun input(mode: AnnotationMode = AnnotationMode.MOVE, selection: AnnotationKind? = null,
        waiting: Boolean = false, notice: AnnotationNoticeState = AnnotationNoticeState(),
        areaPoints: Int = 0, anglePoints: Int = 0, drag: Boolean = false,
        panel: Boolean = false, dirty: Boolean = false, undo: Boolean = false, redo: Boolean = false) =
        AnnotationChromeInput(mode, selection, areaPoints, anglePoints, false, waiting, notice,
            false, drag, panel, dirty, undo, redo, strings)

    @Test fun statusPrecedenceIsWaitingThenErrorThenStepThenNoticeThenSelectionThenDefault() {
        assertEquals("waiting", projectAnnotationChrome(input(waiting = true,
            notice = AnnotationNoticeState(AnnotationNoticeKind.ERROR, "error"), areaPoints = 2,
            mode = AnnotationMode.AREA)).status)
        assertEquals("error", projectAnnotationChrome(input(
            notice = AnnotationNoticeState(AnnotationNoticeKind.ERROR, "error"), areaPoints = 2,
            mode = AnnotationMode.AREA)).status)
        assertEquals("area-2", projectAnnotationChrome(input(areaPoints = 2, mode = AnnotationMode.AREA,
            notice = AnnotationNoticeState(AnnotationNoticeKind.CREATED, "created"))).status)
        assertEquals("created", projectAnnotationChrome(input(
            notice = AnnotationNoticeState(AnnotationNoticeKind.CREATED, "created"),
            selection = AnnotationKind.TEXT)).status)
        assertEquals("selected-TEXT", projectAnnotationChrome(input(selection = AnnotationKind.TEXT)).status)
        assertEquals("hint-MOVE", projectAnnotationChrome(input()).status)
    }

    @Test fun toolChangeClearsCreatedButKeepsErrors() {
        val created = AnnotationNoticeState(AnnotationNoticeKind.CREATED, "created")
        val error = AnnotationNoticeState(AnnotationNoticeKind.ERROR, "error")
        assertEquals(AnnotationNoticeState(), created.afterToolChanged(true))
        assertEquals(created, created.afterToolChanged(false))
        assertEquals(error, error.afterToolChanged(true))
    }

    @Test fun draftGestureAndPendingPointTakeUndoPriorityAndDisableRedo() {
        val area = projectAnnotationChrome(input(areaPoints = 1, undo = true, redo = true))
        assertEquals(AnnotationUndoAction.PENDING_POINT, area.undoAction)
        assertTrue(area.canUndo)
        assertFalse(area.canRedo)
        val drag = projectAnnotationChrome(input(drag = true, undo = true, redo = true))
        assertEquals(AnnotationUndoAction.CANCEL_GESTURE, drag.undoAction)
        assertFalse(drag.canRedo)
        val draft = projectAnnotationChrome(input(panel = true, dirty = true, undo = true, redo = true))
        assertEquals(AnnotationUndoAction.DISCARD_DRAFT, draft.undoAction)
        assertFalse(draft.canRedo)
        val history = projectAnnotationChrome(input(undo = true, redo = true))
        assertEquals(AnnotationUndoAction.HISTORY, history.undoAction)
        assertTrue(history.canRedo)
        assertEquals(AnnotationUndoAction.NONE, projectAnnotationChrome(input()).undoAction)
    }

    @Test fun onlyNeededBottomContextIsShownAndInputReplacesBottomTools() {
        val move = projectAnnotationChrome(input())
        assertFalse(move.showContext)
        assertTrue(move.showBottomTools)
        assertFalse(move.showBottomInput)
        val selected = projectAnnotationChrome(input(selection = AnnotationKind.AREA))
        assertTrue(selected.showContext)
        assertTrue(selected.showPropertiesEntry)
        assertTrue(selected.showDeleteSelected)
        val placement = projectAnnotationChrome(input(mode = AnnotationMode.AREA))
        assertTrue(placement.showPlacement)
        assertTrue(placement.showFinish)
        assertTrue(placement.showCancelPlacement)
        assertFalse(placement.showDeleteSelected)
        val inputPanel = projectAnnotationChrome(input(selection = AnnotationKind.DIMENSION, panel = true))
        assertFalse(inputPanel.showContext)
        assertFalse(inputPanel.showBottomTools)
        assertTrue(inputPanel.showBottomInput)
    }
}
