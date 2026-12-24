package com.example.boschlaser.shared.export

import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.WallDimensionGeometry
import com.example.boschlaser.shared.model.*
import kotlin.test.*
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class SketchDxfTest {
    @Test fun emptyDrawingHasValidEnvelopeAndMillimetres() {
        val text = sketchDxf(SketchDocument())
        assertTrue(text.contains("9\n\$INSUNITS\n70\n4\n"))
        assertTrue(text.endsWith("0\nENDSEC\n0\nEOF\n"))
        assertFalse(text.contains("0\nLINE\n"))
    }

    @Test fun columnExportsExactRadiusAndReflectedCoordinates() {
        val column = CircularColumn("column", Vec2(-125.5, 230.0), 400.0)
        val text = sketchDxf(SketchDocument(columns = mapOf(column.id to column)))
        assertTrue(text.contains("10\n-125.5\n20\n-230.0\n40\n200.0\n"))
    }

    @Test fun openingCutsWallOutlinesAndExportsJambs() {
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(3000.0, 0.0))
        val opening = Opening("door", wall.id, 1500.0, 1000.0, OpeningType.DOOR, doorStyle = DoorStyle.OPENING)
        val document = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(opening.id to opening))
        val text = sketchDxf(document)
        assertTrue(text.contains("11\n1000.0\n"))
        assertTrue(text.contains("10\n2000.0\n"))
        assertTrue(text.contains("8\nOPENINGS\n"))
    }

    @Test fun angleDimensionsIncludeEscapedDegreeSymbolWhileLinearDimensionsKeepMillimetres() {
        val east = Wall("east", Vec2(0.0, 0.0), Vec2(30000.0, 0.0), 200.0)
        val diagonal = Wall("diagonal", Vec2(0.0, 0.0), Vec2(-20000.0, 20000.0), 200.0)
        val angle = WallDimension("angle", WallFaceReference(east.id, WallFaceSide.CONTROL),
            WallFaceReference(diagonal.id, WallFaceSide.CONTROL), Vec2(30000.0, 30000.0), angular = true)
        val document = SketchDocument(walls = mapOf(east.id to east, diagonal.id to diagonal),
            dimensions = mapOf(angle.id to angle))
        val layout = assertNotNull(WallDimensionGeometry.layout(document, angle))
        val center = assertNotNull(layout.arcCenter)
        val radius = Geometry.distance(center, layout.line.start)
        val startAngle = atan2(layout.line.start.y - center.y, layout.line.start.x - center.x)
        val middleAngle = startAngle + layout.sweep / 2.0
        val expectedPoint = center + Vec2(cos(middleAngle), sin(middleAngle)) * radius
        val dxf = sketchDxf(document)
        assertTrue(dxf.contains("0\nTEXT\n8\nDIMENSIONS\n10\n${expectedPoint.x}\n20\n${-expectedPoint.y}\n40\n"))
        assertTrue(dxf.contains("1\n135.0\\U+00B0\n"))
        assertTrue(dxf.endsWith("0\nEOF\n"))
    }

    @Test fun nonIntegerAndStandardAnglesUseAtMostTwoDecimalsAndLinearHasNoDegreeSymbol() {
        for (degrees in listOf(45.0, 67.5, 90.0, 135.0)) {
            val first = Wall("first", Vec2(0.0, 0.0), Vec2(40000.0, 0.0), 200.0)
            val radians = degrees * PI / 180.0
            val second = Wall("second", Vec2(0.0, 0.0),
                Vec2(cos(radians), sin(radians)) * 40000.0, 200.0)
            val angle = WallDimension("angle", WallFaceReference(first.id, WallFaceSide.CONTROL),
                WallFaceReference(second.id, WallFaceSide.CONTROL), Vec2(30000.0, 30000.0), angular = true)
            val document = SketchDocument(walls = mapOf(first.id to first, second.id to second),
                dimensions = mapOf(angle.id to angle))
            val text = sketchDxf(document)
            val expected = numericText(degrees) + "\\U+00B0"
            assertTrue(text.contains("1\n$expected\n"), "angle $degrees: $expected")
            assertTrue(text.contains("0\nENDSEC\n0\nEOF\n"))
        }
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(4000.0, 0.0), 200.0)
        val linearDimension = WallDimension("length", WallFaceReference(wall.id, WallFaceSide.START),
            WallFaceReference(wall.id, WallFaceSide.END), Vec2(2000.0, 600.0))
        val linear = sketchDxf(SketchDocument(walls = mapOf(wall.id to wall),
            dimensions = mapOf(linearDimension.id to linearDimension)))
        assertTrue(linear.contains("1\n4000.0\n"))
        assertFalse(linear.contains("\\U+00B0"))
    }

    private fun numericText(value: Double): String {
        val rounded = kotlin.math.round(value * 100.0) / 100.0
        return rounded.toString()
    }
}
