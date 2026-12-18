package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.geometry.ColumnGeometry
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.LineworkGeometry
import com.example.boschlaser.shared.geometry.NoteGeometry
import com.example.boschlaser.shared.geometry.OpeningGeometry
import com.example.boschlaser.shared.geometry.RoomPlan
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.WallGeometry
import com.example.boschlaser.shared.model.Column
import com.example.boschlaser.shared.model.Opening
import com.example.boschlaser.shared.model.OpeningType
import com.example.boschlaser.shared.model.DoorStyle
import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.topology.WallEndpoint

sealed interface HitResult {
    data class Decoration(val decorationId: String) : HitResult
    data class Stair(val stairId: String) : HitResult
    data class Board(val boardId: String) : HitResult
    data class Floor(val floorId: String) : HitResult
    data class Wall(val wallId: String) : HitResult
    data class WallEndpoint(val wallId: String, val endpoint: com.example.boschlaser.shared.topology.WallEndpoint) : HitResult
    data class Opening(val openingId: String) : HitResult
    data class Column(val columnId: String) : HitResult
    data class Note(val noteId: String) : HitResult
    data class Line(val lineId: String) : HitResult
}

data class HitTestContext(
    val endpointTolerance: Double,
    val openingTolerance: Double,
    val columnTolerance: Double,
    val wallTolerance: Double,
    val selectedWallId: String? = null,
    val includeCeiling: Boolean = true,
    val linePriority: LinePurpose? = null,
) {
    init {
        require(listOf(endpointTolerance, openingTolerance, columnTolerance, wallTolerance)
            .all { it.isFinite() && it >= 0.0 })
    }
}

class HitTestEngine {
    /** Selected locator endpoints precede other endpoints, symbols, columns and wall bodies. */
    fun hitTest(document: SketchDocument, point: Vec2, context: HitTestContext, roomPlan: RoomPlan? = null): List<HitResult> = buildList {
        val selected = context.selectedWallId?.let(document.walls::get)
        val walls = listOfNotNull(selected) + document.walls.values.toList().asReversed().filter { it.id != selected?.id }
        val ceilingLines = lineHits(document, point, context.wallTolerance, ceiling = true, include = context.includeCeiling)
        val planLines = lineHits(document, point, context.wallTolerance, ceiling = false, include = true)
        val ceilingFirst = context.includeCeiling && context.linePriority == LinePurpose.CEILING_PROJECTION
        if (ceilingFirst) addAll(ceilingLines)
        walls.forEach { wall ->
            val endpoint = when {
                Geometry.distance(point, wall.start) <= context.endpointTolerance -> WallEndpoint.START
                Geometry.distance(point, wall.end) <= context.endpointTolerance -> WallEndpoint.END
                else -> null
            }
            if (endpoint != null) add(HitResult.WallEndpoint(wall.id, endpoint))
        }
        document.openings.values.toList().asReversed().forEach { opening ->
            if (hitsOpening(opening, document.walls.getValue(opening.hostWallId), point, context.openingTolerance))
                add(HitResult.Opening(opening.id))
        }
        document.columns.values.toList().asReversed().forEach { column ->
            if (hitsColumn(column, point, context.columnTolerance)) add(HitResult.Column(column.id))
        }
        document.walls.values.toList().asReversed().forEach { wall ->
            if (hitsWall(wall, point, context.wallTolerance)) add(HitResult.Wall(wall.id))
        }
        addAll(planLines)
        document.decorations.values.toList().asReversed().forEach { if (it.contains(point)) add(HitResult.Decoration(it.id)) }
        document.stairs.values.toList().asReversed().forEach { if (it.contains(point)) add(HitResult.Stair(it.id)) }
        document.boards.values.toList().asReversed().forEach { if (it.contains(point)) add(HitResult.Board(it.id)) }
        if (context.includeCeiling && !ceilingFirst) addAll(ceilingLines)
        document.notes.values.toList().asReversed().forEach { if (NoteGeometry.hitsLeader(it, point, context.wallTolerance)) add(HitResult.Note(it.id)) }
        if (document.floors.isNotEmpty()) {
            val plan = roomPlan ?: RoomPlan.from(document.walls.values)
            plan.floorRegions(document.floors.values).asReversed().forEach { item ->
                val region = item.region ?: return@forEach
                if (region.contains(point)) add(HitResult.Floor(item.floor.id))
            }
        }
    }

    fun hitsWall(wall: Wall, point: Vec2, tolerance: Double): Boolean {
        require(tolerance.isFinite() && tolerance >= 0.0)
        val shape = WallGeometry.build(wall)
        return Geometry.distanceToSegment(point, shape.centerLine) <= wall.thickness / 2.0 + tolerance
    }
    fun hitsOpening(opening: Opening, wall: Wall, point: Vec2, tolerance: Double): Boolean {
        require(tolerance.isFinite() && tolerance >= 0.0)
        if (opening.type == OpeningType.DOOR && opening.doorStyle == DoorStyle.OPENING) {
            // A bare doorway has no leaf or arc to grab: its actual cutout is the handle.
            val polygon = OpeningGeometry.cutoutPolygon(opening, wall)
            val along = Geometry.normalize(polygon[1] - polygon[0])
            val across = Vec2(-along.y, along.x)
            val center = (polygon[0] + polygon[2]) * 0.5
            val delta = point - center
            val halfWidth = Geometry.distance(polygon[0], polygon[1]) / 2.0
            val halfThickness = Geometry.distance(polygon[1], polygon[2]) / 2.0
            return kotlin.math.abs(delta.x * along.x + delta.y * along.y) <= halfWidth + tolerance + 1e-7 &&
                kotlin.math.abs(delta.x * across.x + delta.y * across.y) <= halfThickness + tolerance + 1e-7
        }
        return OpeningGeometry.symbolSegments(opening, wall).any { Geometry.distanceToSegment(point, it) <= tolerance }
    }
    fun hitsColumn(column: Column, point: Vec2, tolerance: Double) = ColumnGeometry.contains(column, point, tolerance)
    private fun lineHits(document: SketchDocument, point: Vec2, tolerance: Double, ceiling: Boolean, include: Boolean): List<HitResult> {
        if (!include) return emptyList()
        return document.lines.values.toList().asReversed()
            .filter { it.isCeilingProjection == ceiling && LineworkGeometry.hit(it, point, tolerance) }
            .map { HitResult.Line(it.id) }
    }

    /** Body-only query for callers that do not display endpoint controls. */
    fun hitTest(document: SketchDocument, point: Vec2, tolerance: Double): List<HitResult> = buildList {
        document.openings.values.toList().asReversed().forEach { opening ->
            if (hitsOpening(opening, document.walls.getValue(opening.hostWallId), point, tolerance))
                add(HitResult.Opening(opening.id))
        }
        document.columns.values.toList().asReversed().forEach { column ->
            if (hitsColumn(column, point, tolerance)) add(HitResult.Column(column.id))
        }
        document.walls.values.toList().asReversed().forEach { wall ->
            if (hitsWall(wall, point, tolerance)) add(HitResult.Wall(wall.id))
        }
        document.decorations.values.toList().asReversed().forEach { if (it.contains(point)) add(HitResult.Decoration(it.id)) }
        document.stairs.values.toList().asReversed().forEach { if (it.contains(point)) add(HitResult.Stair(it.id)) }
        document.boards.values.toList().asReversed().forEach { if (it.contains(point)) add(HitResult.Board(it.id)) }
        document.lines.values.toList().asReversed().forEach { if (LineworkGeometry.hit(it, point, tolerance)) add(HitResult.Line(it.id)) }
        document.notes.values.toList().asReversed().forEach { if (NoteGeometry.hitsLeader(it, point, tolerance)) add(HitResult.Note(it.id)) }
        if (document.floors.isNotEmpty()) {
            val plan = RoomPlan.from(document.walls.values)
            plan.floorRegions(document.floors.values).asReversed().forEach { item ->
                val region = item.region ?: return@forEach
                if (region.contains(point)) add(HitResult.Floor(item.floor.id))
            }
        }
    }
}
