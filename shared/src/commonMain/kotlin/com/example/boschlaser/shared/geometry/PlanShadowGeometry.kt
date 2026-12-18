package com.example.boschlaser.shared.geometry

import com.example.boschlaser.shared.model.*
import kotlin.math.*

/** Direction points toward the light, clockwise in plan coordinates. Heights in mm. */
data class PlanLighting(val enabled: Boolean = false, val azimuth: Double = 225.0, val altitude: Double = 45.0, val cutHeight: Double = 1200.0) {
    init { require(cutHeight.isFinite() && cutHeight > 0.0 && cutHeight <= 100000.0); require(azimuth.isFinite() && azimuth in 0.0..360.0 && altitude.isFinite() && altitude in 10.0..90.0) }
    fun offset(height: Double): Vec2 {
        val distance = height / tan(altitude * PI / 180.0)
        val angle = azimuth * PI / 180.0
        return Vec2(-cos(angle) * distance, -sin(angle) * distance)
    }
}

object PlanShadowGeometry {
    const val CUT_HEIGHT = 1200.0
    const val DEFAULT_CEILING_HEIGHT = SketchLine.DEFAULT_CEILING_HEIGHT
    /** Horizontal solid sections. Window/door apertures remove only their actual vertical span. */
    fun sections(wall: Wall, openings: Collection<Opening>, cutHeight: Double = CUT_HEIGHT): List<Pair<Double, Double>> =
        (listOf(0.0, min(wall.height, cutHeight)) + openings.filter { it.hostWallId == wall.id }
            .flatMap { listOf(it.sillHeight, it.sillHeight + it.height) }
            .filter { it > 0.0 && it < min(wall.height, cutHeight) })
            .distinct().sorted().zipWithNext()

    /**
     * Closed ceiling-projection contours always cast the same pale floor shadow as wall solids:
     * each contour uses its own [SketchLine.ceilingHeightMm] (explicit property or the
     * [DEFAULT_CEILING_HEIGHT] default) and is translated by the light offset at that height.
     * Ceiling shadows do not depend on the wall pale-shadow switch. Open polylines and plain
     * plan lines cast nothing; ceiling elements sit above the wall cut plane and are never
     * clipped by it.
     */
    fun ceilingShadowPolygons(lines: Collection<SketchLine>, lighting: PlanLighting): List<List<Vec2>> =
        lines.mapNotNull { line ->
            if (line.purpose != LinePurpose.CEILING_PROJECTION || !line.closed) return@mapNotNull null
            val offset = lighting.offset(line.ceilingHeightMm)
            line.vertices.map { it + offset }
        }
}

/** Clip a polygon to a slab along the host center line, preserving wall end miters. */
fun shadowSlab(polygon: List<Vec2>, origin: Vec2, axis: Vec2, low: Double, high: Double): List<Vec2> {
    fun coordinate(p: Vec2): Double { val d = p - origin; return d.x * axis.x + d.y * axis.y }
    fun clip(points: List<Vec2>, bound: Double, lower: Boolean): List<Vec2> {
        if (points.isEmpty()) return points
        val result = mutableListOf<Vec2>()
        var previous = points.last()
        for (point in points) {
            val a = coordinate(previous); val b = coordinate(point)
            val insideA = if (lower) a >= bound else a <= bound
            val insideB = if (lower) b >= bound else b <= bound
            if (insideA != insideB) result += previous + (point - previous) * ((bound - a) / (b - a))
            if (insideB) result += point
            previous = point
        }
        return result
    }
    return clip(clip(polygon, low, true), high, false)
}

fun shadowSolidSlabs(wall: Wall, openings: Collection<Opening>, height: Double): List<Pair<Double, Double>> {
    val length = Geometry.length(WallGeometry.build(wall).centerLine)
    val gaps = openings.filter { it.hostWallId == wall.id && height >= it.sillHeight && height < it.sillHeight + it.height }
        .map { val center = OpeningGeometry.constrainedOffset(it.offset, length, it.width)
            (center - min(it.width, length) / 2) to (center + min(it.width, length) / 2) }.sortedBy { it.first }
    val result = mutableListOf<Pair<Double, Double>>()
    var start = -1e9
    gaps.forEach { (a, b) -> if (a > start) result += start to a; start = max(start, b) }
    result += start to 1e9
    return result
}
