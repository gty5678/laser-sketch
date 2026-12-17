package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.command.StraightenStairCommand
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.StairGeometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Stair
import com.example.boschlaser.shared.model.StairDirection
import com.example.boschlaser.shared.model.StairShape
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StairStraightenTest {
    @Test fun alignedRotationSnapsToNearestAxisWithHorizontalTieBreak() {
        val cases = listOf(
            0.0 to 0.0, 15.0 to 0.0, 44.0 to 0.0, 45.0 to 0.0, 46.0 to 90.0,
            80.0 to 90.0, 100.0 to 90.0, 135.0 to 180.0, 170.0 to 180.0,
            190.0 to 180.0, 224.0 to 180.0, 225.0 to 180.0, 226.0 to 270.0,
            260.0 to 270.0, 280.0 to 270.0, 315.0 to 0.0, 350.0 to 0.0,
            -10.0 to 0.0, -80.0 to 270.0, -100.0 to 270.0, -170.0 to 180.0,
            360.0 to 0.0, 450.0 to 90.0, 540.0 to 180.0, 630.0 to 270.0, 720.0 to 0.0,
        )
        for ((input, expected) in cases) {
            assertEquals(expected, StairGeometry.alignedRotation(input), 1e-9, "rotation $input")
        }
    }

    @Test fun straightenKeepsOriginLengthAndOtherParametersAndIsOneUndoStep() {
        for (shape in StairShape.entries) {
            val original = Stair("s", origin = Vec2(120.0, -340.0), rotation = 37.0, shape = shape,
                direction = StairDirection.DOWN, width = 1200.0, length = 4200.0, rise = 2800.0,
                steps = 13, landing = 1100.0, gap = 150.0, mirrored = true)
            val editor = SketchEditor(SketchDocument(stairs = mapOf(original.id to original)))
            val length = Geometry.distance(original.origin, original.end)
            assertTrue(editor.execute(StraightenStairCommand(original.id)))
            val straight = editor.document.stairs.getValue(original.id)
            assertEquals(original.origin, straight.origin)
            assertEquals(0.0, straight.rotation, 1e-9)
            assertEquals(length, Geometry.distance(straight.origin, straight.end), 1e-6)
            assertEquals(original.length, straight.length, 1e-9)
            assertEquals(straight.origin.y, straight.end.y, 1e-6)
            assertEquals(original.copy(rotation = 0.0), straight)
            assertTrue(editor.undo())
            assertEquals(original, editor.document.stairs.getValue(original.id))
            assertTrue(editor.redo())
            assertEquals(straight, editor.document.stairs.getValue(original.id))
        }
    }

    @Test fun straightenPreservesOriginAndAlignedOrMissingStairIsNoOp() {
        val vertical = Stair("s", origin = Vec2(50.0, 60.0), rotation = 260.0, length = 3000.0)
        val editor = SketchEditor(SketchDocument(stairs = mapOf(vertical.id to vertical)))
        assertTrue(editor.execute(StraightenStairCommand(vertical.id)))
        val straight = editor.document.stairs.getValue(vertical.id)
        assertEquals(270.0, straight.rotation, 1e-9)
        assertEquals(vertical.origin, straight.origin)
        assertTrue(abs(straight.end.x - straight.origin.x) < 1e-6)
        assertTrue(straight.end.y < straight.origin.y)
        assertFalse(editor.execute(StraightenStairCommand(vertical.id)))
        assertEquals(straight, editor.document.stairs.getValue(vertical.id))
        assertTrue(editor.undo())
        assertNull(StraightenStairCommand("missing").apply(editor.document))
        assertFalse(editor.execute(StraightenStairCommand("missing")))
    }
}
