package com.example.boschlaser.shared.geometry

import com.example.boschlaser.shared.model.Stair
import com.example.boschlaser.shared.model.StairDirection
import com.example.boschlaser.shared.model.StairShape
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StairGeometryTest {
    private fun inside(polygon: List<Vec2>, point: Vec2): Boolean {
        var result = false
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[(i + 1) % polygon.size]
            if ((a.y > point.y) != (b.y > point.y) &&
                point.x < a.x + (point.y - a.y) / (b.y - a.y) * (b.x - a.x)) result = !result
        }
        return result
    }

    @Test fun straightFootprintMatchesOccupiedRectangleForBothDirections() {
        for (direction in StairDirection.entries) {
            val stair = Stair("s", direction = direction)
            val footprint = StairGeometry.footprint(stair)
            assertEquals(stair.corners, footprint)
            assertTrue(inside(footprint, Vec2(1500.0, 0.0)))
            assertFalse(inside(footprint, Vec2(1500.0, 600.0)))
        }
    }

    @Test fun returnFootprintCoversBothFlightsAndLandingButLeavesWellOpen() {
        for (mirrored in listOf(false, true)) {
            val stair = Stair("s", shape = StairShape.RETURN, mirrored = mirrored)
            val footprint = StairGeometry.footprint(stair)
            assertEquals(8, footprint.size)
            val well = stair.world(1500.0, (stair.width + stair.gap) / 2)
            assertTrue(inside(footprint, stair.world(1500.0, 0.0)))
            assertTrue(inside(footprint, stair.world(1500.0, stair.width + stair.gap)))
            assertTrue(inside(footprint, stair.world(stair.length + stair.landing / 2, 0.0)))
            assertFalse(inside(footprint, well))
            assertFalse(stair.contains(well))
        }
    }

    @Test fun footprintFollowsRotationMirrorAndMatchesContainsEverywhere() {
        val stair = Stair("s", origin = Vec2(300.0, -200.0), rotation = 35.0,
            shape = StairShape.RETURN, mirrored = true)
        val footprint = StairGeometry.footprint(stair)
        assertTrue(footprint.all { stair.contains(it, tolerance = 1e-6) })
        for (i in 0 until 30) for (j in 0 until 30) {
            val point = stair.world(stair.length * (i + .5) / 30.0,
                -stair.width / 2 + (stair.width * 2 + stair.gap) * (j + .5) / 30.0)
            assertEquals(stair.contains(point), inside(footprint, point), "Sample $i,$j")
        }
    }
}
