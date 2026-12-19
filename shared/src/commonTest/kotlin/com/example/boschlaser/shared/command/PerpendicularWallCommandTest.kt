package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.editor.WallEditOperation
import com.example.boschlaser.shared.editor.WallEditPick
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.WallGeometry
import com.example.boschlaser.shared.model.Opening
import com.example.boschlaser.shared.model.OpeningType
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PerpendicularWallCommandTest {
    private val fixed = Wall("fixed", Vec2(0.0, 0.0), Vec2(2000.0, 0.0), 200.0)
    private fun wallAt(angleDegrees: Double, length: Double = 1000.0, start: Vec2 = Vec2(0.0, 0.0), id: String = "movable") =
        Wall(id, start, start + Vec2(cos(angleDegrees * PI / 180.0), sin(angleDegrees * PI / 180.0)) * length, 200.0)
    private fun document(vararg walls: Wall, openings: Map<String, Opening> = emptyMap()) =
        SketchDocument(walls = walls.associateBy { it.id }, openings = openings)

    private fun assertPerpendicular(first: Wall, movable: Wall, tolerance: Double = 1e-6) {
        val a = Geometry.normalize(WallGeometry.referenceLine(first).let { it.end - it.start })
        val b = Geometry.normalize(WallGeometry.referenceLine(movable).let { it.end - it.start })
        assertTrue(abs(a.dot(b)) <= tolerance, "dot=${a.dot(b)}")
    }

    @Test fun sharedEndpointRotatesMovableWallAndKeepsHostedOpeningDistance() {
        val movable = wallAt(60.0)
        val door = Opening("door", movable.id, 600.0, 400.0, OpeningType.DOOR)
        val original = document(fixed, movable, openings = mapOf(door.id to door))
        val plan = PerpendicularWallCommand(fixed.id, movable.id).plan(original)
        assertEquals(WallEditStatus.SUCCESS, plan.status)
        val result = assertNotNull(plan.command?.apply(original))
        assertEquals(fixed, result.walls.getValue(fixed.id))
        val rotated = result.walls.getValue(movable.id)
        assertEquals(Vec2(0.0, 0.0), rotated.start)
        assertTrue(Geometry.distance(Vec2(0.0, 1000.0), rotated.end) < 1e-6)
        assertEquals(1000.0, Geometry.length(WallGeometry.referenceLine(rotated)), 1e-6)
        assertPerpendicular(result.walls.getValue(fixed.id), rotated)
        assertEquals(door, result.openings.getValue(door.id))
    }

    @Test fun obtuseAnglesAndReversedStorageDirectionProduceTheSamePerpendicularAngle() {
        for (movable in listOf(wallAt(120.0), wallAt(60.0).copy(start = Vec2(500.0, -866.0254037844386),
                end = Vec2(0.0, 0.0)))) {
            val original = document(fixed, movable)
            val result = assertNotNull(PerpendicularWallCommand(fixed.id, movable.id).apply(original))
            assertEquals(fixed, result.walls.getValue(fixed.id))
            val rotated = result.walls.getValue(movable.id)
            assertPerpendicular(fixed, rotated)
            assertEquals(1000.0, Geometry.length(WallGeometry.referenceLine(rotated)), 1e-6)
        }
    }

    @Test fun crossingWallsRotateAroundTheirControlLineIntersection() {
        val direction = Vec2(cos(60.0 * PI / 180.0), sin(60.0 * PI / 180.0))
        val center = Vec2(1000.0, 0.0)
        val movable = Wall("movable", center - direction * 1000.0, center + direction * 1000.0, 200.0)
        val original = document(fixed, movable)
        val result = assertNotNull(PerpendicularWallCommand(fixed.id, movable.id).apply(original))
        val rotated = result.walls.getValue(movable.id)
        assertPerpendicular(fixed, rotated)
        assertEquals(2000.0, Geometry.length(WallGeometry.referenceLine(rotated)), 1e-6)
        assertTrue(Geometry.distance(center, (rotated.start + rotated.end) * 0.5) < 1e-6)
        assertTrue(Geometry.distanceToSegment(center, WallGeometry.referenceLine(rotated)) < 1e-6)
    }

    @Test fun tJunctionStemRotatesAboutItsAttachmentAndLeavesHostFixed() {
        val host = Wall("host", Vec2(0.0, 0.0), Vec2(3000.0, 0.0), 240.0)
        val stem = Wall("stem", Vec2(1000.0, 0.0), Vec2(1600.0, 800.0), 240.0)
        val original = document(host, stem)
        val result = assertNotNull(PerpendicularWallCommand(host.id, stem.id).apply(original))
        assertEquals(host, result.walls.getValue(host.id))
        val rotated = result.walls.getValue(stem.id)
        assertEquals(Vec2(1000.0, 0.0), rotated.start)
        assertTrue(Geometry.distance(Vec2(1000.0, 1000.0), rotated.end) < 1e-6)
        assertPerpendicular(host, rotated)
    }

    @Test fun parallelSameAndMissingWallsFailWithoutChanges() {
        val parallel = fixed.copy(id = "parallel", start = Vec2(0.0, 500.0), end = Vec2(2000.0, 500.0))
        val scene = document(fixed, parallel)
        assertEquals(WallEditStatus.PARALLEL, PerpendicularWallCommand(fixed.id, parallel.id).plan(scene).status)
        assertNull(PerpendicularWallCommand(fixed.id, parallel.id).apply(scene))
        assertEquals(WallEditStatus.SAME_WALL, PerpendicularWallCommand(fixed.id, fixed.id).plan(scene).status)
        assertEquals(WallEditStatus.WALL_NOT_FOUND, PerpendicularWallCommand(fixed.id, "missing").plan(scene).status)
    }

    @Test fun connectedNeighbourConflictIsAtomicAndResetsThePair() {
        val movable = Wall("movable", Vec2(0.0, 0.0), Vec2(1000.0, 600.0), 200.0)
        val guard = Wall("guard", Vec2(1000.0, 600.0), Vec2(1000.0, 1600.0), 200.0)
        val original = document(fixed, movable, guard)
        assertEquals(WallEditStatus.OPENING_CONFLICT, PerpendicularWallCommand(fixed.id, movable.id).plan(original).status)
        val editor = SketchEditor(original)
        editor.startWallEdit(WallEditOperation.PERPENDICULAR)
        editor.pickWallEdit(fixed.id, Vec2(1000.0, 0.0))
        val update = editor.pickWallEdit(movable.id, Vec2(500.0, 300.0))!!
        assertEquals(WallEditStatus.OPENING_CONFLICT, update.status)
        assertFalse(update.documentChanged)
        assertNull(editor.state.wallEditSession?.first)
        assertEquals(original, editor.document)
        assertFalse(editor.canUndo)
    }

    @Test fun alreadyPerpendicularCompletesWithoutHistoryAndSelectsMovableWall() {
        val movable = wallAt(90.0)
        val original = document(fixed, movable)
        val editor = SketchEditor(original)
        editor.startWallEdit(WallEditOperation.PERPENDICULAR)
        val firstPick = Vec2(1000.0, 0.0)
        assertNull(editor.pickWallEdit(fixed.id, firstPick)?.status)
        assertEquals(WallEditPick(fixed.id, firstPick), editor.state.wallEditSession?.first)
        assertEquals(Selection.Wall(fixed.id), editor.state.selection)
        val update = editor.pickWallEdit(movable.id, Vec2(0.0, 500.0))!!
        assertEquals(WallEditStatus.SUCCESS, update.status)
        assertFalse(update.documentChanged)
        assertNull(editor.state.wallEditSession)
        assertEquals(original, editor.document)
        assertFalse(editor.canUndo)
        assertEquals(Selection.Wall(movable.id), editor.state.selection)
        assertEquals(ToolType.SELECT, editor.state.tool)
    }

    @Test fun editorPreviewsOnlyAndCommitsOneUndoablePerpendicularEdit() {
        val movable = wallAt(60.0)
        val door = Opening("door", movable.id, 600.0, 400.0, OpeningType.DOOR)
        val original = document(fixed, movable, openings = mapOf(door.id to door))
        val editor = SketchEditor(original)
        editor.startWallEdit(WallEditOperation.PERPENDICULAR)
        editor.pickWallEdit(fixed.id, Vec2(1000.0, 0.0))
        val onMovable = Vec2(250.0, 250.0 * kotlin.math.sqrt(3.0))
        assertTrue(editor.previewWallEdit(onMovable, 20.0))
        assertTrue(editor.state.wallEditRemovedParts.isEmpty())
        assertNotEquals(original, editor.renderDocument)
        assertEquals(original, editor.document)
        assertFalse(editor.canUndo)
        editor.cancelEdit()
        assertEquals(original, editor.renderDocument)
        val update = editor.pickWallEdit(onMovable, 20.0)!!
        assertEquals(WallEditStatus.SUCCESS, update.status)
        assertTrue(update.documentChanged)
        assertNull(editor.state.wallEditSession)
        assertEquals(Selection.Wall(movable.id), editor.state.selection)
        val committed = editor.document
        assertPerpendicular(committed.walls.getValue(fixed.id), committed.walls.getValue(movable.id))
        assertEquals(door, committed.openings.getValue(door.id))
        assertTrue(editor.undo())
        assertEquals(original, editor.document)
        assertFalse(editor.undo())
        assertTrue(editor.redo())
        assertEquals(committed, editor.document)
    }
}
