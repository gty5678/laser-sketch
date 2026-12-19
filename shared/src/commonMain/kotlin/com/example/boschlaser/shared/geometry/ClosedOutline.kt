package com.example.boschlaser.shared.geometry

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Closed outline rules shared by boards and ceiling linework; shapes and display stay separate. */
object ClosedOutline {
    const val MAX_VERTICES = 4096
    const val CIRCLE_SAMPLES = 64
    private const val MIN_SEGMENT_MM = 1.0
    private const val MIN_AREA_MM2 = 2.0

    /** No crossing edges, no degenerate edges and a non-trivial area. */
    fun isSimplePolygon(points: List<Vec2>): Boolean {
        if (points.size !in 3..MAX_VERTICES || points.any { !it.x.isFinite() || !it.y.isFinite() }) return false
        fun cross(a: Vec2, b: Vec2, c: Vec2) = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
        var area = 0.0
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            if (Geometry.distance(a, b) < MIN_SEGMENT_MM) return false
            area += a.x * b.y - b.x * a.y
            for (j in i + 1 until points.size) {
                if (j == i + 1 || (i == 0 && j == points.lastIndex)) continue
                val c = points[j]
                val d = points[(j + 1) % points.size]
                if (maxOf(minOf(a.x, b.x), minOf(c.x, d.x)) <= minOf(maxOf(a.x, b.x), maxOf(c.x, d.x)) &&
                    maxOf(minOf(a.y, b.y), minOf(c.y, d.y)) <= minOf(maxOf(a.y, b.y), maxOf(c.y, d.y)) &&
                    cross(a, b, c) * cross(a, b, d) <= 0 && cross(c, d, a) * cross(c, d, b) <= 0) return false
            }
        }
        return area.isFinite() && abs(area) >= MIN_AREA_MM2
    }

    fun circle(center: Vec2, radius: Double): List<Vec2> = (0 until CIRCLE_SAMPLES).map {
        val angle = it * 2 * PI / CIRCLE_SAMPLES
        center + Vec2(cos(angle) * radius, sin(angle) * radius)
    }
}
