package com.example.boschlaser.shared.annotation

import com.example.boschlaser.shared.geometry.Vec2
import kotlin.math.hypot
import kotlin.math.max

/** Normalized source corners, clockwise from top left. */
data class FourPointCorrection(val corners: List<Vec2>, val ratio: Double? = null) {
    fun valid(): Boolean = runCatching { QuadMapping(this, 1.0) }.isSuccess
}

internal class QuadMapping(input: FourPointCorrection, aspect: Double) {
    private val a: Double
    private val b: Double
    private val c: Double
    private val d: Double
    private val e: Double
    private val f: Double
    private val g: Double
    private val h: Double
    private val width: Double
    private val height: Double

    init {
        val points = input.corners
        require(points.size == 4 && points.all { it.x in 0.0..1.0 && it.y in 0.0..1.0 })
        for (i in points.indices) {
            val p = points[i]
            val q = points[(i + 1) % 4]
            val r = points[(i + 2) % 4]
            require((q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x) > 1e-6)
        }
        val (p, q, r, s) = points
        // Unit square to source, with the bottom-right matrix entry fixed at one.
        val x1 = q.x - r.x
        val x2 = s.x - r.x
        val x3 = p.x - q.x + r.x - s.x
        val y1 = q.y - r.y
        val y2 = s.y - r.y
        val y3 = p.y - q.y + r.y - s.y
        val det = x1 * y2 - x2 * y1
        g = (x3 * y2 - x2 * y3) / det
        h = (x1 * y3 - x3 * y1) / det
        c = p.x
        f = p.y
        a = q.x * (1 + g) - c
        b = s.x * (1 + h) - c
        d = q.y * (1 + g) - f
        e = s.y * (1 + h) - f
        // The inverse denominator is affine. Check its minimum over the entire photo.
        require(a * e - b * d + minOf(0.0, d * h - e * g) + minOf(0.0, b * g - a * h) > 1e-9)
        fun length(u: Vec2, v: Vec2) = hypot((u.x - v.x) * aspect, u.y - v.y)
        val w = length(p, q) + length(s, r)
        val t = length(p, s) + length(q, r)
        val ratio = input.ratio ?: (w / t)
        require(ratio.isFinite() && ratio > 0)
        height = max(t, w / ratio)
        width = height * ratio / aspect
        require(width.isFinite() && height.isFinite())
    }

    fun forward(x: Double, y: Double): Vec2 {
        val z = (d * h - e * g) * x + (b * g - a * h) * y + a * e - b * d
        return Vec2(width * ((e - f * h) * x + (c * h - b) * y + b * f - c * e) / z,
            height * ((f * g - d) * x + (a - c * g) * y + c * d - a * f) / z)
    }

    fun sourceInto(x: Double, y: Double, output: DoubleArray) {
        val u = x / width
        val v = y / height
        val z = g * u + h * v + 1
        output[0] = if (z > 0) (a * u + b * v + c) / z else -1.0
        output[1] = if (z > 0) (d * u + e * v + f) / z else -1.0
    }
}
