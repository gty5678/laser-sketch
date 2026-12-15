package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.command.ChangeElevationCommand
import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.storage.*
import kotlin.test.*

class PlanShadowTest {
    private val wall = Wall("w", Vec2(0.0, 0.0), Vec2(4000.0, 0.0))
    @Test fun customCutHeightChangesSectionsAndRejectsInvalidSettings() {
        assertEquals(1200.0, PlanLighting().cutHeight)
        assertEquals(listOf(0.0 to 600.0), PlanShadowGeometry.sections(wall, emptyList(), 600.0))
        assertEquals(listOf(0.0 to 2800.0), PlanShadowGeometry.sections(wall, emptyList(), 4000.0))
        for (invalid in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, 100001.0)) {
            assertFailsWith<IllegalArgumentException> { PlanLighting(cutHeight = invalid) }
        }
        assertEquals(100000.0, PlanLighting(cutHeight = 100000.0).cutHeight)
    }
    @Test fun stairCutMovesAndDxfUsesSameHeight() {
        val stair = Stair("s")
        val low = StairGeometry.lines(stair, 600.0)
        val high = StairGeometry.lines(stair, 2400.0)
        assertTrue(low.count { it.dashed } > high.count { it.dashed })
        assertTrue(StairGeometry.displayLines(stair, 3000.0).none { it.dashed })
        val document = SketchDocument(stairs = mapOf("s" to stair))
        assertNotEquals(com.example.boschlaser.shared.export.sketchDxf(document, 600.0),
            com.example.boschlaser.shared.export.sketchDxf(document, 2400.0))
        assertEquals(StairGeometry.displayLines(stair), StairGeometry.displayLines(stair, 1200.0))
    }
    @Test fun defaultHeightsAndCutSections() {
        val window = Opening("o", "w", 2000.0, 1000.0, OpeningType.WINDOW)
        assertEquals(800.0, window.height)
        assertEquals(2200.0, Opening("door", "w", 2000.0, 900.0, OpeningType.DOOR).height)
        assertEquals(listOf(0.0 to 800.0, 800.0 to 1200.0), PlanShadowGeometry.sections(wall, listOf(window)))
        assertEquals(listOf(0.0 to 400.0), PlanShadowGeometry.sections(wall.copy(height = 400.0), listOf(window)))
    }
    @Test fun aperturesOnlyTransmitWithinTheirVerticalSpan() {
        val window = Opening("o", "w", 2000.0, 1000.0, OpeningType.WINDOW)
        assertEquals(listOf(-1e9 to 1e9), shadowSolidSlabs(wall, listOf(window), 799.0))
        assertEquals(listOf(-1e9 to 1500.0, 2500.0 to 1e9), shadowSolidSlabs(wall, listOf(window), 900.0))
        val door = window.copy(type = OpeningType.DOOR, height = 2200.0, sillHeight = 0.0)
        assertEquals(listOf(-1e9 to 1500.0, 2500.0 to 1e9), shadowSolidSlabs(wall, listOf(door), 0.0))
        val overlapping = window.copy(id = "second", offset = 2300.0)
        assertEquals(listOf(-1e9 to 1500.0, 2800.0 to 1e9), shadowSolidSlabs(wall, listOf(window, overlapping), 900.0))
    }
    @Test fun slabClipPreservesThicknessAndRejectsEmptyIntervals() {
        val polygon = listOf(Vec2(0.0, -120.0), Vec2(4000.0, -120.0), Vec2(4000.0, 120.0), Vec2(0.0, 120.0))
        val clipped = shadowSlab(polygon, Vec2(0.0, 0.0), Vec2(1.0, 0.0), 1500.0, 2500.0)
        assertEquals(4, clipped.size)
        assertTrue(clipped.all { it.x in 1500.0..2500.0 && it.y in -120.0..120.0 })
        assertTrue(shadowSlab(polygon, Vec2(0.0, 0.0), Vec2(1.0, 0.0), 5000.0, 6000.0).isEmpty())
    }
    @Test fun directionAndAltitudeUseWorldCoordinates() {
        val offset = PlanLighting(true, 0.0, 45.0).offset(1200.0)
        assertEquals(-1200.0, offset.x, 1e-6)
        assertEquals(0.0, offset.y, 1e-6)
        assertEquals(0.0, PlanLighting(true, 90.0, 90.0).offset(1200.0).y, 1e-6)
        assertFailsWith<IllegalArgumentException> { PlanLighting(true, Double.NaN) }
        assertFailsWith<IllegalArgumentException> { PlanLighting(true, 0.0, 0.0) }
    }
    @Test fun heightChangesAreAtomicAndUndoable() {
        val editor = SketchEditor(SketchDocument(walls = mapOf(wall.id to wall)))
        assertFalse(editor.execute(ChangeElevationCommand("w", Double.NaN)))
        assertEquals(wall, editor.document.walls["w"])
        assertTrue(editor.execute(ChangeElevationCommand("w", 900.0)))
        assertEquals(900.0, editor.document.walls.getValue("w").height)
        editor.undo()
        assertEquals(wall, editor.document.walls["w"])
    }
    @Test fun portableFormatPreservesHeightsAndReadsLegacyDefaults() {
        val opening = Opening("o", "w", 2000.0, 900.0, OpeningType.WINDOW, height = 700.0, sillHeight = 500.0)
        val project = Project(ProjectManifest("p", "Test", 0), SketchDocument(walls = mapOf("w" to wall.copy(height = 3100.0)), openings = mapOf("o" to opening)))
        val encoded = ProjectSerializer.encode(project)
        assertEquals(project, ProjectSerializer.decode(encoded))
        val legacy = encoded.toMutableMap()
        legacy["sketch.json"] = encoded.getValue("sketch.json").replace(Regex(",?\\\"height\\\":[0-9.]+"), "").replace(Regex(",?\\\"sillHeight\\\":[0-9.]+"), "")
        val loaded = ProjectSerializer.decode(legacy)
        assertEquals(2800.0, loaded.sketch.walls.getValue("w").height)
        assertEquals(800.0, loaded.sketch.openings.getValue("o").height)
    }
}
