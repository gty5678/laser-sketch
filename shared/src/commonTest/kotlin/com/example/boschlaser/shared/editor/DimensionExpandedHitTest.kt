package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.model.WallDimension
import com.example.boschlaser.shared.model.WallFaceReference
import com.example.boschlaser.shared.model.WallFaceSide
import com.example.boschlaser.shared.tool.PointerContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DimensionExpandedHitTest {
    private val first = Wall("fixed", Vec2(0.0, 0.0), Vec2(0.0, 2000.0), 200.0)
    private val second = Wall("moving", Vec2(3000.0, 0.0), Vec2(3000.0, 2000.0), 200.0)
    private val dimension = WallDimension("dim", WallFaceReference(first.id, WallFaceSide.RIGHT),
        WallFaceReference(second.id, WallFaceSide.LEFT), Vec2(1500.0, 1000.0))
    private val document = SketchDocument(walls = mapOf(first.id to first, second.id to second),
        dimensions = mapOf(dimension.id to dimension))

    private fun context(point: Vec2, expanded: String? = null, expandedFace: String? = null) = PointerContext(point,
        20.0, 20.0, 20.0, 20.0, 20.0, 20.0, dragThreshold = 8.0,
        expandedDimensionLabelId = expanded, expandedFaceDimensionLabelId = expandedFace)

    @Test fun enlargedEditableNumberOpensInputOnTapWithoutChangingHistory() {
        val editor = SketchEditor(document)
        editor.select(Selection.Wall(second.id))
        val point = Vec2(1500.0, 960.0)
        editor.pointerDown(point, context(point, expanded = dimension.id))
        val update = editor.pointerUp(point, context(point, expanded = dimension.id))
        assertEquals(dimension, update.editFaceDimension)
        assertTrue(editor.canUndo.not())
        assertEquals(document, editor.document)
    }

    @Test fun draggingFromExpandedRegionPansInsteadOfOpeningEditor() {
        val editor = SketchEditor(document)
        editor.select(Selection.Wall(second.id))
        val down = Vec2(1500.0, 960.0)
        editor.pointerDown(down, context(down, expanded = dimension.id))
        val moved = Vec2(1560.0, 960.0)
        val move = editor.pointerMove(moved, context(moved, expanded = dimension.id))
        assertEquals(60.0, move.panBy.x, 1e-6)
        assertTrue(editor.state.dragging)
        val up = editor.pointerUp(moved, context(moved, expanded = dimension.id))
        assertNull(up.editFaceDimension)
        assertEquals(document, editor.document)
        assertTrue(editor.canUndo.not())
    }

    @Test fun tapSequenceReportsTargetAndTwoFingerInterruptCancelsIt() {
        val editor = SketchEditor(document)
        editor.select(Selection.Wall(second.id))
        val point = Vec2(1500.0, 960.0)
        editor.pointerDown(point, context(point, expanded = dimension.id))
        val up = editor.pointerUp(point, context(point, expanded = dimension.id))
        val target = assertNotNull(up.editFaceDimension)
        assertEquals(dimension, target)
        assertEquals(second.id, target.second.entityId)
        editor.pointerDown(point, context(point, expanded = dimension.id))
        editor.interruptPointerForViewportChange()
        val cancelled = editor.pointerUp(point, context(point, expanded = dimension.id))
        assertNull(cancelled.editFaceDimension)
    }

    @Test fun exactAndHandleHitsKeepPriorityOverExpandedFallback() {
        val editor = SketchEditor(document)
        editor.select(Selection.Wall(second.id))
        val point = Vec2(1500.0, 1000.0)
        // Exact dimension label behavior stays on FaceDimension even without expanded fallback.
        val exactContext = PointerContext(point, 20.0, 20.0, 20.0, 20.0, 20.0, 20.0, dragThreshold = 8.0,
            dimensionLabelId = dimension.id, expandedDimensionLabelId = dimension.id)
        editor.pointerDown(point, exactContext)
        val up = editor.pointerUp(point, exactContext)
        assertEquals(dimension, up.editFaceDimension)
        assertTrue(editor.state.selectionGesture == null)

        // A wall endpoint handle cannot be stolen by the enlarged label fallback around the same point.
        val endpoint = second.start
        editor.pointerDown(endpoint, PointerContext(endpoint, 20.0, 20.0, 20.0, 20.0, 20.0, 20.0,
            dragThreshold = 8.0, expandedDimensionLabelId = dimension.id))
        assertTrue(editor.state.selectionGesture?.target is SelectionGestureTarget.WallEndpoint)
        editor.cancelPointer()
    }
}
