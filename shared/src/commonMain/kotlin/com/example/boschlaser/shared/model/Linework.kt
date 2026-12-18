package com.example.boschlaser.shared.model

import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Base 2D line patterns shared by plan linework and ceiling projections. */
enum class LineStyle { SOLID, DASHED, DASH_DOT }

/** Semantic group of free 2D linework; never inferred from the visual line style. */
enum class LinePurpose {
    PLAN,
    CEILING_PROJECTION;

    val defaultLineStyle: LineStyle
        get() = if (this == CEILING_PROJECTION) LineStyle.DASHED else LineStyle.SOLID
}

/** Editable outline form of a ceiling contour; open polylines remain [POLYGON]. */
enum class LineShape { RECTANGLE, POLYGON, CIRCLE }

/**
 * Free 2D line or polyline. Geometry stays in real millimetres and is independent of
 * walls, rooms, boards and floors; ceiling projections never enter plan topology.
 * [heightMm] is the ceiling projection height used for its pale floor shadow; null uses
 * [DEFAULT_CEILING_HEIGHT]. [shape] is explicit like [Board.shape]: rectangles stay
 * axis-aligned and circles keep 64 sampled vertices around a fixed centre.
 */
data class SketchLine(
    val id: String,
    val vertices: List<Vec2>,
    val closed: Boolean = false,
    val purpose: LinePurpose = LinePurpose.PLAN,
    val lineStyle: LineStyle = purpose.defaultLineStyle,
    val heightMm: Double? = null,
    val shape: LineShape = inferShape(vertices, closed),
) {
    init {
        require(id.isNotBlank())
        require(valid(vertices, closed))
        require(heightMm == null || (purpose == LinePurpose.CEILING_PROJECTION && validHeight(heightMm)))
        when (shape) {
            LineShape.RECTANGLE -> require(closed && inferShape(vertices, true) == LineShape.RECTANGLE)
            LineShape.CIRCLE -> require(closed && vertices.size == CIRCLE_SAMPLES && isCircle(vertices))
            LineShape.POLYGON -> Unit
        }
    }

    val isCeilingProjection: Boolean get() = purpose == LinePurpose.CEILING_PROJECTION

    /** Effective projection height in millimetres; explicit value or the 3000 mm default. */
    val ceilingHeightMm: Double get() = heightMm ?: DEFAULT_CEILING_HEIGHT

    val center: Vec2 get() = Vec2((vertices.minOf { it.x } + vertices.maxOf { it.x }) / 2.0,
        (vertices.minOf { it.y } + vertices.maxOf { it.y }) / 2.0)
    val radius: Double get() = Geometry.distance(center, vertices.first())

    /** Editable handles: four tangents for a circle, otherwise every vertex. */
    val controls: List<Vec2> get() = if (shape == LineShape.CIRCLE) listOf(
        center + Vec2(radius, 0.0), center + Vec2(0.0, radius),
        center - Vec2(radius, 0.0), center - Vec2(0.0, radius)) else vertices

    val edgeMidpoints: List<Vec2> get() = if (shape == LineShape.POLYGON && closed)
        vertices.indices.map { (vertices[it] + vertices[(it + 1) % vertices.size]) * .5 } else emptyList()

    fun translated(delta: Vec2): SketchLine = copy(vertices = vertices.map { it + delta })

    fun withPurpose(value: LinePurpose): SketchLine = copy(
        purpose = value,
        lineStyle = value.defaultLineStyle,
        heightMm = heightMm.takeIf { value == LinePurpose.CEILING_PROJECTION },
    )

    /** Explicit shape conversion; rectangles/circles use the bounding box, polygon keeps vertices. */
    fun withShape(value: LineShape): SketchLine? {
        if (shape == value) return this
        val minimum = Vec2(vertices.minOf { it.x }, vertices.minOf { it.y })
        val maximum = Vec2(vertices.maxOf { it.x }, vertices.maxOf { it.y })
        val points = when (value) {
            LineShape.CIRCLE -> circle(center, minOf(maximum.x - minimum.x, maximum.y - minimum.y) / 2.0)
            LineShape.RECTANGLE -> listOf(minimum, Vec2(maximum.x, minimum.y), maximum, Vec2(minimum.x, maximum.y))
            LineShape.POLYGON -> vertices
        }
        val closed = if (value == LineShape.POLYGON) closed else true
        return runCatching { copy(vertices = points, closed = closed, shape = value) }.getOrNull()
    }

    /** Candidate geometry validated against this line's shape constraints. */
    fun withGeometry(vertices: List<Vec2>, closed: Boolean): SketchLine? {
        if (!valid(vertices, closed)) return null
        when (shape) {
            LineShape.RECTANGLE -> if (!closed || inferShape(vertices, true) != LineShape.RECTANGLE) return null
            LineShape.CIRCLE -> if (!closed || vertices.size != CIRCLE_SAMPLES || !isCircle(vertices)) return null
            LineShape.POLYGON -> if (closed && !validSimplePolygon(vertices)) return null
        }
        return copy(vertices = vertices, closed = closed)
    }

    fun insertedVertex(edge: Int): SketchLine? {
        if (shape != LineShape.POLYGON || !closed || edge !in vertices.indices || vertices.size >= MAX_VERTICES) return null
        val points = vertices.toMutableList().apply { add(edge + 1, edgeMidpoints[edge]) }
        if (!valid(points, true) || !validSimplePolygon(points)) return null
        return copy(vertices = points)
    }

    fun removedVertex(index: Int): SketchLine? {
        if (shape != LineShape.POLYGON || !closed || vertices.size <= 3 || index !in vertices.indices) return null
        val points = vertices.filterIndexed { i, _ -> i != index }
        if (!valid(points, true) || !validSimplePolygon(points)) return null
        return copy(vertices = points)
    }

    fun editedControl(index: Int, point: Vec2): SketchLine? {
        if (index !in controls.indices) return null
        val points = when (shape) {
            LineShape.CIRCLE -> {
                val radius = Geometry.distance(center, point)
                if (radius < 1.0) return null
                circle(center, radius)
            }
            LineShape.RECTANGLE -> {
                val opposite = vertices[(index + 2) % vertices.size]
                listOf(Vec2(minOf(point.x, opposite.x), minOf(point.y, opposite.y)),
                    Vec2(maxOf(point.x, opposite.x), minOf(point.y, opposite.y)),
                    Vec2(maxOf(point.x, opposite.x), maxOf(point.y, opposite.y)),
                    Vec2(minOf(point.x, opposite.x), maxOf(point.y, opposite.y)))
            }
            LineShape.POLYGON -> vertices.mapIndexed { i, old -> if (i == index) point else old }
        }
        return if (shape == LineShape.POLYGON) {
            if (!valid(points, closed) || (closed && !validSimplePolygon(points))) null
            else copy(vertices = points)
        } else runCatching { copy(vertices = points, closed = true) }.getOrNull()
    }

    companion object {
        const val DEFAULT_CEILING_HEIGHT = 3000.0
        const val MAX_CEILING_HEIGHT_MM = 100000.0
        const val MAX_VERTICES = 4096
        const val CIRCLE_SAMPLES = 64
        private const val MIN_SEGMENT_MM = 1.0

        fun validHeight(value: Double): Boolean =
            value.isFinite() && value > 0.0 && value <= MAX_CEILING_HEIGHT_MM

        fun valid(vertices: List<Vec2>, closed: Boolean = false): Boolean {
            if (vertices.size !in 2..MAX_VERTICES) return false
            if (closed && vertices.size < 3) return false
            if (vertices.any { !it.x.isFinite() || !it.y.isFinite() }) return false
            val segmentCount = if (closed) vertices.size else vertices.size - 1
            for (index in 0 until segmentCount) {
                val a = vertices[index]
                val b = vertices[(index + 1) % vertices.size]
                if (kotlin.math.hypot(a.x - b.x, a.y - b.y) < MIN_SEGMENT_MM) return false
            }
            return true
        }

        fun circle(center: Vec2, radius: Double): List<Vec2> = (0 until CIRCLE_SAMPLES).map {
            val angle = it * 2.0 * PI / CIRCLE_SAMPLES
            center + Vec2(cos(angle) * radius, sin(angle) * radius)
        }

        fun isCircle(vertices: List<Vec2>): Boolean {
            if (vertices.size != CIRCLE_SAMPLES || vertices.any { !it.x.isFinite() || !it.y.isFinite() }) return false
            val center = Vec2((vertices.minOf { it.x } + vertices.maxOf { it.x }) / 2.0,
                (vertices.minOf { it.y } + vertices.maxOf { it.y }) / 2.0)
            val radius = Geometry.distance(center, vertices.first())
            if (!radius.isFinite() || radius <= 0.0) return false
            val tolerance = 1e-6 * max(1.0, radius)
            return circle(center, radius).zip(vertices).all { (a, b) -> Geometry.distance(a, b) <= tolerance }
        }

        fun inferShape(vertices: List<Vec2>, closed: Boolean): LineShape = when {
            closed && vertices.size == 4 && vertices.indices.all {
                val a = vertices[it]; val b = vertices[(it + 1) % 4]; a.x == b.x || a.y == b.y
            } -> LineShape.RECTANGLE
            closed && isCircle(vertices) -> LineShape.CIRCLE
            else -> LineShape.POLYGON
        }

        /** Simple closed polygon check matching board editing: no crossing edges, non-trivial area. */
        fun validSimplePolygon(points: List<Vec2>): Boolean {
            if (points.size !in 3..MAX_VERTICES || points.any { !it.x.isFinite() || !it.y.isFinite() }) return false
            fun cross(a: Vec2, b: Vec2, c: Vec2) = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
            var area = 0.0
            for (i in points.indices) {
                val a = points[i]; val b = points[(i + 1) % points.size]
                if (Geometry.distance(a, b) < MIN_SEGMENT_MM) return false
                area += a.x * b.y - b.x * a.y
                for (j in i + 1 until points.size) {
                    if (j == i + 1 || (i == 0 && j == points.lastIndex)) continue
                    val c = points[j]; val d = points[(j + 1) % points.size]
                    if (maxOf(minOf(a.x, b.x), minOf(c.x, d.x)) <= minOf(maxOf(a.x, b.x), maxOf(c.x, d.x)) &&
                        maxOf(minOf(a.y, b.y), minOf(c.y, d.y)) <= minOf(maxOf(a.y, b.y), maxOf(c.y, d.y)) &&
                        cross(a, b, c) * cross(a, b, d) <= 0 && cross(c, d, a) * cross(c, d, b) <= 0) return false
                }
            }
            return area.isFinite() && abs(area) >= 2.0
        }
    }
}
