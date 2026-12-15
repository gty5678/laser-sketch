package com.example.boschlaser

import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.geometry.Vec2
import org.junit.Assert.*
import org.junit.Test

class SketchElevationProjectionTest {
    @Test fun legacyProjectionRetainsVerticalProperties() {
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(4000.0, 0.0), height = 3100.0)
        val opening = Opening("window", "wall", 2000.0, 1200.0, OpeningType.WINDOW, height = 650.0, sillHeight = 950.0)
        val document = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(opening.id to opening))
        val roundTrip = document.toSketchState().toDocument()
        assertEquals(document, roundTrip)
        assertEquals(opening, opening.let { document.toSketchState().openings.single().toCoreOpening(wall.toSketchWall()) })
    }
}
