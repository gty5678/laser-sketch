package com.example.boschlaser.ui

import androidx.compose.ui.text.input.TextFieldValue
import com.example.boschlaser.shared.command.DriveWallDimensionCommand
import com.example.boschlaser.shared.command.DriveWallFaceDistanceCommand
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Opening
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.model.WallDimension
import com.example.boschlaser.shared.model.WallFaceReference
import com.example.boschlaser.shared.model.WallFaceSide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DimensionInputModelTest {
    private val leftWall = Wall("left", Vec2(0.0, 0.0), Vec2(0.0, 2000.0), 200.0)
    private val rightWall = Wall("right", Vec2(3000.0, 0.0), Vec2(3000.0, 2000.0), 200.0)
    private val gap = WallDimension("gap", WallFaceReference("right", WallFaceSide.LEFT),
        WallFaceReference("left", WallFaceSide.RIGHT), Vec2(1500.0, 1000.0))
    private val document = SketchDocument(walls = mapOf(leftWall.id to leftWall, rightWall.id to rightWall))

    @Test fun movingReferenceMatchesActuallyMovedWallForBothSelections() {
        for (selected in listOf("left", "right")) {
            val selection = Selection.Wall(selected)
            val oriented = assertNotNull(com.example.boschlaser.shared.geometry.WallDimensionGeometry.forMovingSelection(gap, selection))
            val summary = assertNotNull(dimensionEditSummary(document, oriented, selection))
            assertEquals(selected, summary.moving.entityId)
            assertEquals(if (selected == "left") DimensionReferenceDirection.RIGHT else DimensionReferenceDirection.LEFT,
                summary.moving.direction)
            val fixedId = if (selected == "left") "right" else "left"
            assertEquals(fixedId, summary.fixed.entityId)
            assertEquals(2800.0, summary.currentValueMm, 0.001)
            val result = assertNotNull(DriveWallFaceDistanceCommand(oriented, 2400.0).apply(document))
            val movedWall = if (selected == "left") leftWall else rightWall
            val expected = if (selected == "left") movedWall.copy(start = Vec2(400.0, 0.0), end = Vec2(400.0, 2000.0))
            else movedWall.copy(start = Vec2(2600.0, 0.0), end = Vec2(2600.0, 2000.0))
            assertEquals(expected.start.x, result.walls.getValue(selected).start.x, 0.01)
            assertEquals(expected.end.x, result.walls.getValue(selected).end.x, 0.01)
            assertEquals(document.walls.getValue(fixedId), result.walls.getValue(fixedId))
            assertEquals(document.dimensions, result.dimensions)
        }
    }

    @Test fun sameWallEndsKeepStoredFirstSelectedFixedAndSecondMoving() {
        val wall = Wall("length", Vec2(0.0, 0.0), Vec2(3000.0, 0.0), 200.0)
        val length = WallDimension("length-dim", WallFaceReference("length", WallFaceSide.START),
            WallFaceReference("length", WallFaceSide.END), Vec2(1500.0, 500.0))
        val doc = SketchDocument(walls = mapOf(wall.id to wall), dimensions = mapOf(length.id to length))
        val summary = assertNotNull(dimensionEditSummary(doc, length, Selection.Wall("length")))
        assertEquals("length", summary.fixed.entityId)
        assertEquals("length", summary.moving.entityId)
        assertEquals(DimensionReferenceDirection.START, summary.fixed.direction)
        assertEquals(DimensionReferenceDirection.END, summary.moving.direction)
        val result = assertNotNull(DriveWallDimensionCommand(length.id, 3600.0).apply(doc))
        assertEquals(wall.start, result.walls.getValue("length").start)
        assertEquals(3600.0, result.walls.getValue("length").end.x, 0.001)

        // Reversing the stored references swaps which end is fixed and which moves.
        val reverse = length.copy(first = length.second, second = length.first)
        val reverseSummary = assertNotNull(dimensionEditSummary(doc.copy(dimensions = mapOf(reverse.id to reverse)),
            reverse, Selection.Wall("length")))
        assertEquals(DimensionReferenceDirection.END, reverseSummary.fixed.direction)
        assertEquals(DimensionReferenceDirection.START, reverseSummary.moving.direction)
        val reverseResult = assertNotNull(DriveWallDimensionCommand(reverse.id, 3600.0)
            .apply(doc.copy(dimensions = mapOf(reverse.id to reverse))))
        assertEquals(-600.0, reverseResult.walls.getValue("length").start.x, 0.001)
        assertEquals(wall.end, reverseResult.walls.getValue("length").end)
    }

    @Test fun angleSummaryShowsDegreesValidRangeAndBothWalls() {
        val horizontal = Wall("a", Vec2(0.0, 0.0), Vec2(3000.0, 0.0), 200.0)
        val vertical = Wall("b", Vec2(0.0, 0.0), Vec2(0.0, 2000.0), 200.0)
        val angle = WallDimension("angle", WallFaceReference("a", WallFaceSide.CONTROL),
            WallFaceReference("b", WallFaceSide.CONTROL), Vec2(500.0, 500.0), angular = true)
        val doc = SketchDocument(walls = mapOf("a" to horizontal, "b" to vertical), dimensions = mapOf(angle.id to angle))
        val summary = assertNotNull(dimensionEditSummary(doc, angle, Selection.Wall("b")))
        assertTrue(summary.angular)
        assertEquals(90.0, summary.currentValueMm, 0.001)
        assertEquals(0.0, summary.minValue)
        assertEquals(180.0, summary.maxValue)
        assertEquals("angle", summary.rangeTextKey)
        assertEquals(1 to DimensionReferenceEntity.WALL, summary.fixed.ordinal to summary.fixed.entity)
        assertEquals(2 to DimensionReferenceEntity.WALL, summary.moving.ordinal to summary.moving.entity)
        assertEquals(DimensionReferenceDirection.CONTROL, summary.fixed.direction)
        assertEquals(DimensionReferenceDirection.CONTROL, summary.moving.direction)
        assertNull(dimensionEditSummary(doc, gap, Selection.Dimension(gap.id)))
    }

    @Test fun temporaryNetDistanceDoesNotBecomePermanentAndSelectionChangeInvalidatesTarget() {
        val temporary = gap.copy(id = "temporary:left:right")
        val selection = Selection.Wall("left")
        val summary = assertNotNull(dimensionEditSummary(document, temporary, selection))
        assertTrue(summary.temporary)
        val result = assertNotNull(DriveWallFaceDistanceCommand(temporary, 2000.0).apply(document))
        assertTrue(temporary.id !in result.dimensions)
        assertEquals(emptyMap(), result.dimensions)
        assertTrue(isDimensionEditTargetValid(document, temporary, selection))
        assertFalse(isDimensionEditTargetValid(document, temporary, Selection.Wall("right")))
        assertFalse(isDimensionEditTargetValid(document, temporary, Selection.Dimension(temporary.id)))
        assertFalse(isDimensionEditTargetValid(document.copy(walls = emptyMap()), temporary, selection))
        // A stored dimension with references still present is invalid after deletion from the document.
        val stored = gap
        val storedDoc = document.copy(dimensions = mapOf(stored.id to stored))
        assertTrue(isDimensionEditTargetValid(storedDoc, stored, Selection.Wall("left")))
        assertFalse(isDimensionEditTargetValid(document, stored, Selection.Wall("left")))
    }

    @Test fun manualRecentAndReceivedValuesShareOneDraftAndBlockDuplicateSubmit() {
        val state = DimensionInputState("3000", angular = false)
        state.update(TextFieldValue("bad"))
        assertFalse(state.submit { false })
        assertEquals(DimensionInputError.INVALID_VALUE, state.error)
        assertEquals("bad", state.text.text)
        state.replaceText("2400")
        assertNull(state.error)
        var attempts = 0
        var lastValue = 0.0
        assertFalse(state.submit { lastValue = it; attempts++; false })
        assertEquals(DimensionInputError.GEOMETRY_FAILED, state.error)
        assertEquals("2400", state.text.text)
        assertEquals(2400.0, lastValue, 0.0)
        assertTrue(state.submit { lastValue = it; attempts++; true })
        assertEquals(2, attempts)
        assertTrue(state.closed)
        assertFalse(state.submit { attempts++; true })
        assertEquals(2, attempts)
        assertEquals(2400.0, lastValue, 0.0)
    }

    @Test fun applyingTheSameValueDoesNotAddHistoryForStoredOrTemporaryDimensions() {
        val wall = Wall("same", Vec2(0.0, 0.0), Vec2(3000.0, 0.0), 200.0)
        val stored = WallDimension("stored", WallFaceReference("same", WallFaceSide.START),
            WallFaceReference("same", WallFaceSide.END), Vec2(1500.0, 500.0))
        val doc = SketchDocument(walls = mapOf(wall.id to wall), dimensions = mapOf(stored.id to stored))
        val editor = com.example.boschlaser.shared.editor.SketchEditor(doc)
        assertFalse(editor.execute(DriveWallDimensionCommand(stored.id, 3000.0)))
        assertFalse(editor.canUndo)
        assertEquals(doc, editor.document)
        val temporary = gap.copy(id = "temporary:left:right")
        assertFalse(editor.execute(DriveWallFaceDistanceCommand(temporary, 2800.0)))
        assertFalse(editor.canUndo)
        assertEquals(doc, editor.document)
        assertTrue(editor.execute(DriveWallDimensionCommand(stored.id, 3200.0)))
        assertTrue(editor.canUndo)
        assertTrue(editor.undo())
        assertEquals(doc, editor.document)
    }

    @Test fun savedIdCommandAndOrientedCommandMoveDifferentWallsSoHostMustUseOrientedReference() {
        val storedDoc = document.copy(dimensions = mapOf(gap.id to gap))
        val selectedRight = Selection.Wall("right")
        val oriented = assertNotNull(com.example.boschlaser.shared.geometry.WallDimensionGeometry.forMovingSelection(gap, selectedRight))
        assertNotNull(dimensionEditSummary(storedDoc, oriented, selectedRight))
        // The stored ID command re-reads stored refs and moves the stored second side (left) even when the
        // panel selection declares the right wall as moving; the host must use the oriented command instead.
        val staleEditor = com.example.boschlaser.shared.editor.SketchEditor(storedDoc)
        staleEditor.select(selectedRight)
        assertTrue(staleEditor.execute(DriveWallDimensionCommand(gap.id, 2400.0)))
        assertEquals(400.0, staleEditor.document.walls.getValue("left").start.x, 0.001)
        assertEquals(rightWall, staleEditor.document.walls.getValue("right"))
        // The oriented command moves the selected/moving right wall and returns an equal document object.
        val editor = com.example.boschlaser.shared.editor.SketchEditor(storedDoc)
        editor.select(selectedRight)
        assertTrue(editor.execute(DriveWallFaceDistanceCommand(oriented, 2400.0)))
        val rightMoved = editor.document
        assertEquals(leftWall, rightMoved.walls.getValue("left"))
        assertEquals(2600.0, rightMoved.walls.getValue("right").start.x, 0.001)
        assertEquals(2600.0, rightMoved.walls.getValue("right").end.x, 0.001)
        assertEquals(storedDoc.dimensions, rightMoved.dimensions)
        assertEquals(gap.first, rightMoved.dimensions.getValue(gap.id).first)
        assertEquals(gap.second, rightMoved.dimensions.getValue(gap.id).second)
        assertTrue(editor.undo())
        assertEquals(storedDoc, editor.document)
        assertTrue(editor.redo())
        assertEquals(rightMoved, editor.document)
        // Reversed stored reference order and opposite selection must still move the selected wall.
        val reversed = gap.copy(first = gap.second, second = gap.first)
        val reversedDoc = document.copy(dimensions = mapOf(reversed.id to reversed))
        val reversedOriented = assertNotNull(com.example.boschlaser.shared.geometry.WallDimensionGeometry.forMovingSelection(reversed, Selection.Wall("left")))
        val reversedResult = assertNotNull(DriveWallFaceDistanceCommand(reversedOriented, 2400.0).apply(reversedDoc))
        assertEquals(400.0, reversedResult.walls.getValue("left").start.x, 0.001)
        assertEquals(reversedDoc.walls.getValue("right"), reversedResult.walls.getValue("right"))
        assertEquals(reversedDoc.dimensions, reversedResult.dimensions)
    }

    @Test fun uneditedDisplayTextKeepsExactBusinessValueWhileManualEditsParseInput() {
        val exact = 1234.56
        val state = DimensionInputState("1235", angular = false, initialValue = exact)
        // Cursor/selection-only update is not a text edit.
        state.update(TextFieldValue("1235", androidx.compose.ui.text.TextRange(2)))
        var submitted: Double? = null
        assertTrue(state.submit { submitted = it; true })
        assertEquals(exact, assertNotNull(submitted), 0.0)
        assertTrue(state.closed)

        val recent = DimensionInputState("1000", false, 1000.0)
        recent.update(TextFieldValue("1000", androidx.compose.ui.text.TextRange(1)))
        recent.replaceText("1234.6", 1234.56)
        var recentValue: Double? = null
        assertTrue(recent.submit { recentValue = it; true })
        assertEquals(1234.56, assertNotNull(recentValue), 0.0)

        val manual = DimensionInputState("1235", false, 1234.56)
        manual.update(TextFieldValue("1235.5"))
        var manualValue: Double? = null
        assertTrue(manual.submit { manualValue = it; true })
        assertEquals(1235.5, assertNotNull(manualValue), 0.0)

        val angle = DimensionInputState("45.7", angular = true, initialValue = 45.67)
        var angleValue: Double? = null
        assertTrue(angle.submit { angleValue = it; true })
        assertEquals(45.67, assertNotNull(angleValue), 0.0)
        val badAngle = DimensionInputState("45.7", angular = true, initialValue = 45.67)
        badAngle.update(TextFieldValue("180"))
        assertFalse(badAngle.submit { error("angle must not consume distance rules") })
        assertEquals(DimensionInputError.INVALID_VALUE, badAngle.error)
    }

    @Test fun editableNumberTextPreservesStoredSettingsPrecisionWithoutRounding() {
        assertEquals("100", editableNumberText(100.0))
        assertEquals("250.25", editableNumberText(250.25))
        assertEquals("2.6", editableNumberText(2.6))
        assertEquals("1234.56", editableNumberText(1234.56))
    }

    @Test fun angleDraftRejectsOutOfRangeAndKeepsErrorUntilEdited() {
        val state = DimensionInputState("90", angular = true)
        state.replaceText("180")
        assertFalse(state.submit { true })
        assertEquals(DimensionInputError.INVALID_VALUE, state.error)
        state.replaceText("45.5")
        assertNull(state.error)
        assertTrue(state.submit { it == 45.5 })
    }

    @Test fun missingOpeningReferenceIsInvalid() {
        // Ensure summarize handles a document without the referenced opening instead of crashing.
        val missing = WallDimension("missing", com.example.boschlaser.shared.model.OpeningFrameReference("door", com.example.boschlaser.shared.model.OpeningFrameSide.LEFT),
            WallFaceReference("left", WallFaceSide.RIGHT), Vec2(100.28, 500.0))
        assertNull(dimensionEditSummary(document, missing, Selection.Wall("left")))
    }
}
