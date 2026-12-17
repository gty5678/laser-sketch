package com.example.boschlaser.shared.geometry

import com.example.boschlaser.shared.model.Floor
import com.example.boschlaser.shared.model.RoomLabel
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToLong

class RoomRegion internal constructor(val outline: List<Vec2>, val holes: List<List<Vec2>>) {
    val areaSquareMeters = (signedArea(outline) + holes.sumOf(::signedArea)) / 1_000_000
    val perimeterMeters = (perimeter(outline) + holes.sumOf(::perimeter)) / 1_000

    val boundaries = listOf(outline) + holes

    /** Follow each X arm only as far as its first encounter with an outer edge or a hole. */
    fun diagonalEnds(anchor: Vec2): List<Vec2> {
        if (!contains(anchor)) return emptyList()
        val edges = boundaries.flatMap(::segments)
        return listOf(Vec2(-1.0, -1.0), Vec2(1.0, -1.0), Vec2(1.0, 1.0), Vec2(-1.0, 1.0))
            .mapNotNull { direction ->
                val distance = edges.mapNotNull edgeDistance@{ edge ->
                    val along = edge.end - edge.start
                    val offset = edge.start - anchor
                    val cross = direction.cross(along)
                    if (abs(cross) <= 1e-9) return@edgeDistance null
                    val t = offset.cross(along) / cross
                    val u = offset.cross(direction) / cross
                    t.takeIf { it > 0 && u in -1e-9..1.000000001 }
                }.minOrNull()
                distance?.let { anchor + direction * it }
            }
    }

    internal fun contains(point: Vec2) = inside(outline, point) &&
        !onBoundary(outline, point) && holes.none { inside(it, point) || onBoundary(it, point) }
}

data class RoomQuantity(val label: RoomLabel, val region: RoomRegion?, val duplicate: Boolean = false)
data class RoomEdit(val anchor: Vec2, val label: RoomLabel?, val region: RoomRegion?)
data class FloorRegion(val floor: Floor, val region: RoomRegion?)

class RoomPlan private constructor(private val regions: List<RoomRegion>) {
    fun at(point: Vec2): RoomRegion? = regions.firstOrNull { it.contains(point) }

    // After combining rooms, report the first label only until the duplicate is removed.
    fun quantities(labels: Collection<RoomLabel>): List<RoomQuantity> {
        val assigned = mutableSetOf<RoomRegion>()
        return labels.map { label ->
            val region = at(label.anchor)
            if (region != null && !assigned.add(region)) RoomQuantity(label, null, duplicate = true)
            else RoomQuantity(label, region)
        }
    }

    // A merged region keeps the first floor only, matching the room label rule.
    fun floorRegions(floors: Collection<Floor>): List<FloorRegion> {
        val assigned = mutableSetOf<RoomRegion>()
        return floors.map { floor ->
            val region = at(floor.anchor)?.takeIf { assigned.add(it) }
            FloorRegion(floor, region)
        }
    }

    companion object {
        fun from(walls: Collection<Wall>): RoomPlan {
            // Use complete wall footprints, so hosted doors and windows do not leak rooms.
            // Slightly separated wall ends still close their compartment instead of merging rooms.
            val polygons = (walls.map { WallNetworkGeometry.bodyPolygon(it, walls, joinTolerance = ROOM_JOIN_TOLERANCE) } +
                WallNetworkGeometry.jointPolygons(walls)).filter { it.size >= 3 }.map(::Polygon)
            val edges = polygons.flatMap { it.edges }
            val boundary = mutableMapOf<Pair<Node, Node>, Segment2>()
            for (edge in edges) {
                val cuts = mutableListOf(0.0, 1.0)
                for (other in edges) {
                    if (edge !== other && overlaps(edge, other)) addCuts(edge, other, cuts)
                }
                val direction = edge.end - edge.start
                if (Geometry.length(edge) <= EPSILON) continue
                val unit = Geometry.normalize(direction)
                val sorted = cuts.sorted()
                for (i in 1..sorted.lastIndex) {
                    val start = edge.start + direction * sorted[i - 1]
                    val end = edge.start + direction * sorted[i]
                    val length = Geometry.distance(start, end)
                    if (length <= EPSILON) continue
                    val middle = (start + end) * .5
                    val normal = Vec2(-unit.y, unit.x) * minOf(EPSILON, length * .1)
                    val left = middle + normal
                    val right = middle - normal
                    val leftSolid = polygons.any { it.contains(left) }
                    val rightSolid = polygons.any { it.contains(right) }
                    if (leftSolid == rightSolid) continue
                    // All retained edges have free space to their left.
                    val segment = if (rightSolid) Segment2(start, end) else Segment2(end, start)
                    boundary[segment.start.node() to segment.end.node()] = segment
                }
            }
            val rings = traceRings(boundary)
            val outlines = rings.filter { signedArea(it) > EPSILON }.sortedBy(::signedArea)
            val holes = rings.filter { signedArea(it) < -EPSILON }.groupBy { ring ->
                outlines.firstOrNull { inside(it, ring.first()) && !onBoundary(it, ring.first()) }
            }
            return RoomPlan(outlines.map { RoomRegion(it, holes[it].orEmpty()) }
                .filter { it.areaSquareMeters > 0 })
        }
    }
}

/** Retain wall topology and resolved labels for the current drawing. */
class RoomPlanCache {
    private var walls: Map<String, Wall>? = null
    private var plan: RoomPlan? = null
    private var labels: Map<String, RoomLabel>? = null
    private var quantities: List<RoomQuantity> = emptyList()

    fun get(document: SketchDocument): RoomPlan {
        if (walls != document.walls) {
            plan = RoomPlan.from(document.walls.values)
            walls = document.walls
            labels = null
            quantities = emptyList()
        }
        return checkNotNull(plan)
    }

    fun quantities(document: SketchDocument): List<RoomQuantity> {
        if (document.rooms.isEmpty()) return emptyList()
        val current = get(document)
        // Insertion order decides which label is kept when two labels share a region.
        if (labels !== document.rooms) {
            quantities = current.quantities(document.rooms.values)
            labels = document.rooms
        }
        return quantities
    }
}

private const val EPSILON = .0001
/** Wall ends this close to another wall body count as joined when tracing enclosed rooms. */
private const val ROOM_JOIN_TOLERANCE = 150.0
private data class Node(val x: Long, val y: Long)
private fun Vec2.node() = Node((x / EPSILON).roundToLong(), (y / EPSILON).roundToLong())
private fun segments(points: List<Vec2>) =
    points.indices.map { Segment2(points[it], points[(it + 1) % points.size]) }

private class Polygon(private val points: List<Vec2>) {
    val edges = segments(points)
    private val minX = points.minOf { it.x }
    private val maxX = points.maxOf { it.x }
    private val minY = points.minOf { it.y }
    private val maxY = points.maxOf { it.y }

    fun contains(point: Vec2) = point.x in minX..maxX && point.y in minY..maxY && inside(points, point)
}

private fun overlaps(a: Segment2, b: Segment2) =
    minOf(a.start.x, a.end.x) <= maxOf(b.start.x, b.end.x) + EPSILON &&
        minOf(b.start.x, b.end.x) <= maxOf(a.start.x, a.end.x) + EPSILON &&
        minOf(a.start.y, a.end.y) <= maxOf(b.start.y, b.end.y) + EPSILON &&
        minOf(b.start.y, b.end.y) <= maxOf(a.start.y, a.end.y) + EPSILON

private fun addCuts(edge: Segment2, other: Segment2, cuts: MutableList<Double>) {
    val a = edge.end - edge.start
    val b = other.end - other.start
    val offset = other.start - edge.start
    val cross = a.cross(b)
    if (abs(cross) <= 1e-10) {
        if (abs(Geometry.normalize(a).cross(offset)) > EPSILON) return
        val lengthSquared = a.dot(a)
        if (lengthSquared <= EPSILON * EPSILON) return
        for (end in listOf(other.start, other.end)) {
            val t = (end - edge.start).dot(a) / lengthSquared
            if (t > 0 && t < 1) cuts += t
        }
    } else {
        val t = offset.cross(b) / cross
        val u = offset.cross(a) / cross
        if (t > 0 && t < 1 && u in -1e-9..1.000000001) cuts += t
    }
}

private fun traceRings(boundary: Map<Pair<Node, Node>, Segment2>): List<List<Vec2>> {
    val outgoing = boundary.keys.groupBy { it.first }
    val visited = mutableSetOf<Pair<Node, Node>>()
    val rings = mutableListOf<List<Vec2>>()
    for (first in boundary.keys) {
        if (first in visited) continue
        val points = mutableListOf<Vec2>()
        var current = first
        while (visited.add(current)) {
            val edge = boundary.getValue(current)
            points += edge.start
            val reverse = edge.start - edge.end
            val next = outgoing[current.second]?.minByOrNull { candidate ->
                val continuation = boundary.getValue(candidate)
                val forward = continuation.end - continuation.start
                val clockwise = atan2(forward.cross(reverse), forward.dot(reverse))
                if (clockwise <= 0) clockwise + 2 * PI else clockwise
            } ?: break
            if (next == first) {
                if (points.size >= 3) rings += points
                break
            }
            current = next
        }
    }
    return rings
}

private fun inside(points: List<Vec2>, point: Vec2): Boolean {
    var inside = false
    var previous = points.last()
    for (current in points) {
        if ((current.y > point.y) != (previous.y > point.y) &&
            point.x < current.x + (point.y - current.y) * (previous.x - current.x) / (previous.y - current.y)
        ) inside = !inside
        previous = current
    }
    return inside
}

private fun onBoundary(points: List<Vec2>, point: Vec2) =
    segments(points).any { Geometry.distanceToSegment(point, it) <= EPSILON }

private fun signedArea(points: List<Vec2>): Double {
    val origin = points.first()
    return points.indices.sumOf { (points[it] - origin).cross(points[(it + 1) % points.size] - origin) } / 2
}

private fun perimeter(points: List<Vec2>) = segments(points).sumOf(Geometry::length)

fun formatRoomNumber(value: Double): String {
    val hundredths = (value * 100).roundToLong()
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
}
