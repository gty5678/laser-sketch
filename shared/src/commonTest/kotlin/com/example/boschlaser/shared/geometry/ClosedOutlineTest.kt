package com.example.boschlaser.shared.geometry

import com.example.boschlaser.shared.model.Board
import com.example.boschlaser.shared.model.BoardShape
import com.example.boschlaser.shared.model.SketchLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClosedOutlineTest {
    private val convex = listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0), Vec2(1000.0, 1000.0), Vec2(0.0, 1000.0))
    private val concave = listOf(
        Vec2(0.0, 0.0), Vec2(1000.0, 0.0), Vec2(1000.0, 400.0),
        Vec2(400.0, 400.0), Vec2(400.0, 1000.0), Vec2(0.0, 1000.0),
    )
    private val bowtie = listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0), Vec2(0.0, 1000.0), Vec2(1000.0, 1000.0))
    private val closingEdgeCrosses = listOf(
        Vec2(0.0, 500.0), Vec2(1000.0, 0.0), Vec2(1000.0, 1000.0),
        Vec2(500.0, 1000.0), Vec2(1000.0, 500.0),
    )
    private val collinearVertex = listOf(
        Vec2(0.0, 0.0), Vec2(500.0, 0.0), Vec2(1000.0, 0.0), Vec2(1000.0, 1000.0), Vec2(0.0, 1000.0),
    )

    @Test fun acceptsConvexConcaveAndCollinearVertexOutlines() {
        assertTrue(ClosedOutline.isSimplePolygon(convex))
        assertTrue(ClosedOutline.isSimplePolygon(concave))
        assertTrue(ClosedOutline.isSimplePolygon(collinearVertex))
        assertTrue(ClosedOutline.isSimplePolygon(convex.reversed()))
    }

    @Test fun rejectsSelfIntersectionIncludingClosingEdgeAndSharedEndpoints() {
        assertFalse(ClosedOutline.isSimplePolygon(bowtie))
        assertFalse(ClosedOutline.isSimplePolygon(closingEdgeCrosses))
        // A non-adjacent vertex touching an edge is rejected like a crossing.
        assertFalse(ClosedOutline.isSimplePolygon(listOf(
            Vec2(0.0, 0.0), Vec2(1000.0, 0.0), Vec2(1000.0, 1000.0),
            Vec2(500.0, 0.0), Vec2(0.0, 1000.0),
        )))
    }

    @Test fun rejectsDuplicateShortEdgesInvalidVerticesAndSmallArea() {
        assertFalse(ClosedOutline.isSimplePolygon(listOf(Vec2(0.0, 0.0), Vec2(0.0, 0.0), Vec2(1000.0, 0.0), Vec2(0.0, 1000.0))))
        assertFalse(ClosedOutline.isSimplePolygon(listOf(Vec2(0.0, 0.0), Vec2(0.5, 0.0), Vec2(0.5, 1000.0), Vec2(0.0, 1000.0))))
        assertFalse(ClosedOutline.isSimplePolygon(listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0))))
        assertFalse(ClosedOutline.isSimplePolygon(emptyList()))
        // Exactly 1 mm edges are allowed; 1 mm² (doubled area 2) is the minimum area.
        assertFalse(ClosedOutline.isSimplePolygon(listOf(Vec2(0.0, 0.0), Vec2(1.0, 0.0), Vec2(0.0, 1.0))))
        assertTrue(ClosedOutline.isSimplePolygon(listOf(Vec2(0.0, 0.0), Vec2(1.0, 0.0), Vec2(0.0, 2.0))))
        assertFalse(ClosedOutline.isSimplePolygon((0..4096).map { Vec2(it.toDouble() * 10.0, (it % 2) * 10.0) }))
    }

    @Test fun boardAndLineworkShareTheSameOutlineDecision() {
        val samples = listOf(convex, concave, bowtie, closingEdgeCrosses, collinearVertex, convex.reversed())
        for (points in samples) {
            val expected = ClosedOutline.isSimplePolygon(points)
            assertEquals(expected, Board.valid(points))
            assertEquals(expected, SketchLine.validSimplePolygon(points))
        }
    }

    @Test fun circleSamplingMatchesTheOriginalFormulaPointForPoint() {
        val center = Vec2(400.0, -250.0)
        val radius = 500.0
        val expected = (0 until 64).map {
            val angle = it * 2 * PI / 64
            center + Vec2(cos(angle) * radius, sin(angle) * radius)
        }
        assertEquals(64, expected.size)
        assertEquals(expected, ClosedOutline.circle(center, radius))
        assertEquals(expected, Board.circle(center, radius))
        assertEquals(expected, SketchLine.circle(center, radius))
        val board = Board("circle", Board.circle(center, radius), shape = BoardShape.CIRCLE)
        assertEquals(4, board.controls.size)
        assertEquals(center + Vec2(radius, 0.0), board.controls[0])
        assertEquals(center + Vec2(0.0, radius), board.controls[1])
        assertEquals(center - Vec2(radius, 0.0), board.controls[2])
        assertEquals(center - Vec2(0.0, radius), board.controls[3])
        val line = SketchLine("circle", SketchLine.circle(center, radius), closed = true, shape = com.example.boschlaser.shared.model.LineShape.CIRCLE)
        assertEquals(board.controls, line.controls)
        assertEquals(expected.first(), line.vertices.first())
        assertTrue(abs(expected[16].x - center.x) < 1e-9)
        assertTrue(abs(expected[32].y - center.y) < 1e-9)
    }
}
