package com.example.boschlaser.shared.geometry

import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.SketchLine
import kotlin.math.PI
import kotlin.math.abs

/** Pure geometry for free 2D linework. Hit and snap tests always use full logical segments. */
object LineworkGeometry {
    fun segments(line: SketchLine): List<Segment2> {
        val count = if (line.closed) line.vertices.size else line.vertices.size - 1
        return (0 until count).map { index ->
            Segment2(line.vertices[index], line.vertices[(index + 1) % line.vertices.size])
        }
    }

    private fun isCircle(line: SketchLine) = line.shape == LineShape.CIRCLE && line.closed

    fun length(line: SketchLine): Double =
        if (isCircle(line)) 2.0 * PI * line.radius else segments(line).sumOf(Geometry::length)

    fun hit(line: SketchLine, point: Vec2, tolerance: Double): Boolean {
        require(tolerance.isFinite() && tolerance >= 0.0)
        if (isCircle(line)) return abs(Geometry.distance(point, line.center) - line.radius) <= tolerance
        return segments(line).any { Geometry.distanceToSegment(point, it) <= tolerance }
    }

    fun distance(line: SketchLine, point: Vec2): Double =
        if (isCircle(line)) abs(Geometry.distance(point, line.center) - line.radius)
        else segments(line).minOfOrNull { Geometry.distanceToSegment(point, it) } ?: Double.POSITIVE_INFINITY

    fun nearestPoint(line: SketchLine, point: Vec2): Vec2? {
        if (isCircle(line)) {
            val center = line.center
            val delta = point - center
            val distance = Geometry.distance(point, center)
            return if (distance < 1e-9) center + Vec2(line.radius, 0.0) else center + delta * (line.radius / distance)
        }
        return segments(line).minByOrNull { Geometry.distance(point, Geometry.closestPoint(point, it)) }
            ?.let { Geometry.closestPoint(point, it) }
    }

    fun nearestPoint(line: SketchLine, point: Vec2, tolerance: Double): Vec2? {
        val nearest = nearestPoint(line, point) ?: return null
        return nearest.takeIf { Geometry.distance(nearest, point) <= tolerance }
    }

    fun bounds(line: SketchLine): Rect2 = Rect2(
        Vec2(line.vertices.minOf { it.x }, line.vertices.minOf { it.y }),
        Vec2(line.vertices.maxOf { it.x }, line.vertices.maxOf { it.y }),
    )

    /** Later-created ceiling line wins equal-distance ties, matching other hit-test collections. */
    fun nearestCeilingLine(document: SketchDocument, point: Vec2, tolerance: Double,
        includeCeiling: Boolean = true): String? {
        require(tolerance.isFinite() && tolerance >= 0.0)
        if (!includeCeiling) return null
        return document.lines.values.toList().asReversed()
            .filter { it.purpose == LinePurpose.CEILING_PROJECTION }
            .map { it.id to distance(it, point) }
            .filter { it.second <= tolerance }
            .minByOrNull { it.second }?.first
    }
}
