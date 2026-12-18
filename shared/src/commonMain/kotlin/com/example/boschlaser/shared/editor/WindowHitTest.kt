package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.*
import kotlin.math.*

internal fun selectInWindow(document: SketchDocument, window: SelectionWindow, includeDimensions: Boolean = true,
    includeCeiling: Boolean = true): Set<Selection> {
    val bounds = window.bounds
    if (bounds.min.x == bounds.max.x || bounds.min.y == bounds.max.y) return emptySet()
    val corners = listOf(bounds.min, Vec2(bounds.max.x, bounds.min.y), bounds.max, Vec2(bounds.min.x, bounds.max.y))
    val edges = corners.mapIndexed { index, start -> Segment2(start, corners[(index + 1) % corners.size]) }

    fun inside(point: Vec2) = point.x in bounds.min.x..bounds.max.x && point.y in bounds.min.y..bounds.max.y
    fun intersects(line: Segment2) = inside(line.start) || inside(line.end) ||
        edges.any { Geometry.segmentIntersection(it, line) != null }

    fun matches(points: List<Vec2>, segments: List<Segment2>, contains: (Vec2) -> Boolean = { false }) =
        if (window.crossing) segments.any(::intersects) || corners.any(contains) else points.all(::inside)

    fun polygon(points: List<Vec2>, contains: (Vec2) -> Boolean) =
        matches(points, points.mapIndexed { index, start -> Segment2(start, points[(index + 1) % points.size]) }, contains)

    val openingsByWall = document.openings.values.groupBy { it.hostWallId }
    return buildSet {
        document.walls.values.forEach { wall ->
            val length = Geometry.length(WallGeometry.referenceLine(wall))
            if (length <= Geometry.EPSILON) return@forEach
            val shape = WallGeometry.build(wall)
            val axis = shape.centerLine.end - shape.centerLine.start
            val edge = shape.polygon[3] - shape.polygon[0]
            val cutouts = openingsByWall[wall.id].orEmpty().map { opening ->
                val center = OpeningGeometry.constrainedOffset(opening.offset, length, opening.width)
                val halfWidth = minOf(opening.width, length) / 2.0
                (center - halfWidth)..(center + halfWidth)
            }.sortedBy { it.start }
            var start = 0.0
            fun strip(end: Double): Boolean {
                val a = shape.polygon[0] + axis * (start / length)
                val b = shape.polygon[0] + axis * (end / length)
                return polygon(listOf(a, b, b + edge, a + edge)) { point ->
                    Geometry.parameter(point, Segment2(a, b)) in 0.0..1.0 &&
                        Geometry.parameter(point, Segment2(a, a + edge)) in 0.0..1.0
                }
            }
            val hits = buildList {
                cutouts.forEach { cutout ->
                    if (start < cutout.start) add(strip(cutout.start))
                    start = maxOf(start, cutout.endInclusive)
                }
                if (start < length) add(strip(length))
            }
            val hit = if (window.crossing) hits.any { it } else hits.isNotEmpty() && hits.all { it }
            if (hit) add(Selection.Wall(wall.id))
        }
        document.columns.values.forEach { column ->
            val hit = when (column) {
                is RectColumn -> polygon(ColumnGeometry.corners(column)) { ColumnGeometry.contains(column, it, 0.0) }
                is CircularColumn -> {
                    val radius = column.diameter / 2
                    if (window.crossing) {
                        Geometry.distance(column.center, Vec2(column.center.x.coerceIn(bounds.min.x, bounds.max.x),
                            column.center.y.coerceIn(bounds.min.y, bounds.max.y))) <= radius
                    } else inside(column.center - Vec2(radius, radius)) && inside(column.center + Vec2(radius, radius))
                }
            }
            if (hit) add(Selection.Column(column.id))
        }
        document.openings.values.forEach { opening ->
            val wall = document.walls.getValue(opening.hostWallId)
            if (Geometry.length(WallGeometry.referenceLine(wall)) <= Geometry.EPSILON) return@forEach
            val hit = if (opening.type == OpeningType.DOOR && opening.doorStyle == DoorStyle.OPENING) {
                val points = OpeningGeometry.cutoutPolygon(opening, wall)
                polygon(points) { point ->
                    Geometry.parameter(point, Segment2(points[0], points[1])) in 0.0..1.0 &&
                        Geometry.parameter(point, Segment2(points[0], points[3])) in 0.0..1.0
                }
            } else {
                val lines = OpeningGeometry.symbolSegments(opening, wall)
                lines.isNotEmpty() && matches(lines.flatMap { listOf(it.start, it.end) }, lines)
            }
            if (hit) add(Selection.Opening(opening.id))
        }
        document.boards.values.forEach { if (polygon(it.vertices) { point -> it.contains(point) }) add(Selection.Board(it.id)) }
        document.lines.values.forEach { line ->
            if (!includeCeiling && line.isCeilingProjection) return@forEach
            val segments = LineworkGeometry.segments(line)
            if (matches(line.vertices, segments)) add(Selection.Line(line.id))
        }
        document.stairs.values.forEach { if (polygon(it.corners) { point -> it.contains(point) }) add(Selection.Stair(it.id)) }
        document.decorations.values.forEach {
            val lines = DecorationGeometry.lines(it)
            if (lines.isNotEmpty() && matches(lines.flatMap { line -> listOf(line.start, line.end) }, lines)) add(Selection.Decoration(it.id))
        }
        if (includeDimensions) document.dimensions.values.forEach { dimension ->
            val layout = WallDimensionGeometry.layout(document, dimension) ?: return@forEach
            val center = layout.arcCenter
            val lines = if (center == null) {
                listOf(layout.line, Segment2(layout.firstWitness, layout.line.start), Segment2(layout.secondWitness, layout.line.end))
            } else {
                val ray = layout.line.start - center
                val angle = atan2(ray.y, ray.x)
                val radius = Geometry.length(Segment2(center, layout.line.start))
                (0..64).map {
                    val theta = angle + layout.sweep * it / 64
                    center + Vec2(cos(theta), sin(theta)) * radius
                }.zipWithNext(::Segment2) + listOf(Segment2(center, layout.line.start), Segment2(center, layout.line.end))
            }
            if (matches(lines.flatMap { listOf(it.start, it.end) }, lines)) add(Selection.Dimension(dimension.id))
        }
    }
}
