package com.example.boschlaser.shared.geometry

import com.example.boschlaser.shared.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SketchBoundsTest {
    private fun assertInside(bounds: Rect2, point: Vec2, message: String = "") {
        assertTrue(point.x >= bounds.min.x - 1e-6 && point.x <= bounds.max.x + 1e-6 &&
            point.y >= bounds.min.y - 1e-6 && point.y <= bounds.max.y + 1e-6,
            "$message point $point outside $bounds")
    }

    @Test fun columnsUseTheirRealOutlinesForCircularAndRotatedRectangularShapes() {
        val circular = CircularColumn("circle", Vec2(1000.0, -2000.0), 4000.0)
        val circleBounds = sketchContentBounds(SketchDocument(columns = mapOf(circular.id to circular)))
        for (point in listOf(Vec2(-1000.0, -2000.0), Vec2(3000.0, -2000.0),
            Vec2(1000.0, -4000.0), Vec2(1000.0, 0.0))) assertInside(circleBounds, point, "circle")
        assertEquals(-1800.0, circleBounds.min.x, 1e-9)
        assertEquals(3800.0, circleBounds.max.x, 1e-9)
        assertEquals(-4800.0, circleBounds.min.y, 1e-9)
        assertEquals(800.0, circleBounds.max.y, 1e-9)

        val rotated = RectColumn("rect", Vec2(-500.0, 700.0), 4000.0, 1000.0, rotationDegrees = 45.0)
        val corners = ColumnGeometry.corners(rotated)
        val rectBounds = sketchContentBounds(SketchDocument(columns = mapOf(rotated.id to rotated)))
        corners.forEach { assertInside(rectBounds, it, "rotated rectangle") }
        assertEquals(corners.minOf { it.x } - 800.0, rectBounds.min.x, 1e-9)
        assertEquals(corners.maxOf { it.x } + 800.0, rectBounds.max.x, 1e-9)
        assertEquals(corners.minOf { it.y } - 800.0, rectBounds.min.y, 1e-9)
        assertEquals(corners.maxOf { it.y } + 800.0, rectBounds.max.y, 1e-9)
    }

    @Test fun thickAlignedWallsAndObliqueJointPolygonsStayInsideBoundsIncludingNegativeCoordinates() {
        val walls = linkedMapOf(
            "host" to Wall("host", Vec2(-3000.0, -2000.0), Vec2(1000.0, -2000.0), 1000.0, WallAlignment.LEFT),
            "stem" to Wall("stem", Vec2(-1000.0, -2000.0), Vec2(500.0, -500.0), 800.0, WallAlignment.RIGHT),
        )
        val bounds = sketchContentBounds(SketchDocument(walls = walls))
        val polygons = walls.values.map { WallNetworkGeometry.bodyPolygon(it, walls.values) } +
            WallNetworkGeometry.jointPolygons(walls.values)
        polygons.flatten().forEach { assertInside(bounds, it, "wall body") }
        // LEFT alignment with 1000 mm thickness reaches 1000 mm from the reference line, beyond the legacy 800 mm margin.
        assertTrue(bounds.max.y >= -1000.0)
        assertEquals(polygons.flatten().minOf { it.y } - 800.0, bounds.min.y, 1e-9)
    }

    @Test fun doorSwingArcAndSashOutsideTheWallBodyAreInsideBounds() {
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(12000.0, 0.0), 240.0)
        val door = Opening("door", wall.id, 6000.0, 5000.0, OpeningType.DOOR, doorStyle = DoorStyle.SINGLE)
        val document = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(door.id to door))
        val bounds = sketchContentBounds(document)
        val segments = OpeningGeometry.symbolSegments(door, wall)
        segments.forEach { segment ->
            assertInside(bounds, segment.start, "door symbol")
            assertInside(bounds, segment.end, "door symbol")
        }
        val swing = OpeningGeometry.doorSwings(door, wall).single()
        assertInside(bounds, swing.leafEnd, "door leaf")
        // The leaf swings 5000 mm away from the reference line, far beyond the legacy 800 mm padding.
        assertTrue(bounds.max.y >= 5000.0 || bounds.min.y <= -5000.0)
    }

    @Test fun wideAngularDimensionArcBulgeAndLabelFitInsideBounds() {
        val rays = Wall("east", Vec2(0.0, 0.0), Vec2(30000.0, 0.0), 200.0) to
            Wall("diagonal", Vec2(0.0, 0.0), Vec2(-20000.0, 20000.0), 200.0)
        val angle = WallDimension("angle", WallFaceReference(rays.first.id, WallFaceSide.CONTROL),
            WallFaceReference(rays.second.id, WallFaceSide.CONTROL), Vec2(30000.0, 30000.0), angular = true)
        val document = SketchDocument(walls = mapOf(rays.first.id to rays.first, rays.second.id to rays.second),
            dimensions = mapOf(angle.id to angle))
        val layout = requireNotNull(WallDimensionGeometry.layout(document, angle))
        assertEquals(135.0, layout.valueMm, 1e-6)
        val center = requireNotNull(layout.arcCenter)
        val radius = Geometry.distance(center, layout.line.start)
        val startAngle = kotlin.math.atan2(layout.line.start.y - center.y, layout.line.start.x - center.x)
        val arcMiddle = center + Vec2(kotlin.math.cos(startAngle + layout.sweep / 2.0),
            kotlin.math.sin(startAngle + layout.sweep / 2.0)) * radius
        val bounds = sketchContentBounds(document)
        for (step in 0..16) {
            val angleAt = startAngle + layout.sweep * step / 16.0
            assertInside(bounds, center + Vec2(kotlin.math.cos(angleAt), kotlin.math.sin(angleAt)) * radius, "dimension arc")
        }
        assertInside(bounds, arcMiddle, "arc middle")
        assertTrue(bounds.max.y >= arcMiddle.y + 799.0)
    }

    @Test fun noteTextBoxAndLeaderArrowFitInsideBounds() {
        val note = Note("note", "Measurement note", Vec2(0.0, 0.0), Vec2(-5000.0, -4000.0), heightMm = 20.0)
        val bounds = sketchContentBounds(SketchDocument(notes = mapOf(note.id to note)))
        // Text is centred on the anchor; with 1000 mm model text height it reaches far past the legacy margin.
        assertInside(bounds, Vec2(3000.0, 0.0), "note text box")
        assertInside(bounds, note.anchor, "note anchor")
        assertInside(bounds, note.leader!!, "note leader tip")
        assertTrue(bounds.max.x >= 3800.0)
        assertTrue(bounds.min.x <= -5800.0)
    }
}
