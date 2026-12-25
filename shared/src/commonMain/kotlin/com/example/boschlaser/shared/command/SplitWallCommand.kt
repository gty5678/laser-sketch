package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Line2
import com.example.boschlaser.shared.geometry.OpeningGeometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.WallDimensionGeometry
import com.example.boschlaser.shared.geometry.WallGeometry
import com.example.boschlaser.shared.model.DimensionReference
import com.example.boschlaser.shared.model.MeasurementBinding
import com.example.boschlaser.shared.model.MeasurementProperty
import com.example.boschlaser.shared.model.Opening
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.model.WallDimension
import com.example.boschlaser.shared.model.WallFaceReference
import com.example.boschlaser.shared.model.WallFaceSide
import com.example.boschlaser.shared.model.canDimensionWith
import com.example.boschlaser.shared.topology.EndpointMove
import com.example.boschlaser.shared.topology.WallEditPlanner
import com.example.boschlaser.shared.topology.WallEndpoint
import com.example.boschlaser.shared.topology.WallEndpointRef

/** Splitting never cuts through an opening. Each retained opening keeps its world position. */
data class SplitWallCommand(val wallId: String, val point: Vec2, val newWallId: String) : SketchCommand, BindingTransitionCommand {
    override fun transitionBindings(bindings: List<MeasurementBinding>, after: SketchDocument): List<MeasurementBinding> =
        bindings.filter { !(it.property == MeasurementProperty.WALL_LENGTH && it.targetEntityId == wallId) }

    override fun apply(document: SketchDocument): SketchDocument? {
        val wall = document.walls[wallId] ?: return null
        if (newWallId.isBlank() || newWallId in document.walls) return null
        val line = WallGeometry.referenceLine(wall)
        if (Geometry.distanceToSegment(point, line) > .01) return null
        val parameter = Geometry.parameter(point, line)
        if (parameter <= 0.0 || parameter >= 1.0) return null
        val splitPoint = line.start + (line.end - line.start) * parameter
        val firstLength = Geometry.distance(line.start, splitPoint)
        val secondLength = Geometry.distance(splitPoint, line.end)
        if (firstLength < 100.0 || secondLength < 100.0) return null
        // Any reference that cannot be assigned unambiguously rejects the split atomically.
        val dimensions = linkedMapOf<String, WallDimension>()
        for (dimension in document.dimensions.values) {
            val migrated = migrateDimension(document, wall, splitPoint, parameter, dimension) ?: return null
            dimensions[dimension.id] = migrated
        }
        val first = wall.copy(end = splitPoint, measuredLength = null)
        val second = wall.copy(id = newWallId, start = splitPoint, measuredLength = null)
        val openings = document.openings.toMutableMap()
        for (opening in document.openings.values.filter { it.hostWallId == wallId }) {
            val before = opening.offset - opening.width / 2.0
            val after = opening.offset + opening.width / 2.0
            val retained: Opening = when {
                after <= firstLength -> opening
                before >= firstLength -> opening.copy(hostWallId = newWallId, offset = opening.offset - firstLength)
                else -> return null
            }
            // Both resulting segments obey the same host rule as add/update commands and the serializer.
            val host = if (retained.hostWallId == newWallId) second else first
            if (!OpeningGeometry.fitsHost(retained, host)) return null
            openings[opening.id] = retained
        }
        val walls = linkedMapOf<String, Wall>()
        document.walls.forEach { (id, current) ->
            if (id == wallId) { walls[id] = first; walls[newWallId] = second }
            else walls[id] = current
        }
        return document.copy(walls = walls, openings = openings.toMap(), dimensions = dimensions)
    }

    /**
     * START stays on the first segment and END moves to the second so an end-to-end length keeps its
     * value. Other references follow the original geometry; a reference on the split point is ambiguous.
     */
    private fun migrateDimension(document: SketchDocument, wall: Wall, splitPoint: Vec2, splitParameter: Double,
        dimension: WallDimension): WallDimension? {
        fun migrateReference(reference: DimensionReference): DimensionReference? {
            if (reference !is WallFaceReference || reference.wallId != wallId) return reference
            if (dimension.angular) {
                val center = WallDimensionGeometry.angularLayout(document, dimension)?.arcCenter ?: return null
                val parameter = Geometry.parameter(center, WallGeometry.referenceLine(wall))
                // angularLayout chooses the endpoint farther from the vertex; keep that ray on its segment.
                val owner = if (parameter > .500001) wallId else newWallId
                return reference.copy(wallId = owner)
            }
            return when (reference.side) {
                WallFaceSide.START -> reference
                WallFaceSide.END -> reference.copy(wallId = newWallId)
                WallFaceSide.LEFT, WallFaceSide.RIGHT, WallFaceSide.CENTER, WallFaceSide.CONTROL -> {
                    val face = WallDimensionGeometry.face(document, reference) ?: return null
                    val direction = Geometry.normalize(wall.end - wall.start)
                    val projection = Geometry.project(dimension.position, Line2(face.start, direction))
                    val along = (projection - wall.start).dot(direction)
                    val splitAlong = Geometry.distance(wall.start, splitPoint)
                    val owner = when {
                        kotlin.math.abs(along - splitAlong) <= .5 -> return null
                        along < splitAlong -> wallId
                        else -> newWallId
                    }
                    reference.copy(wallId = owner)
                }
            }
        }
        val first = migrateReference(dimension.first) ?: return null
        val second = migrateReference(dimension.second) ?: return null
        if (!first.canDimensionWith(second)) return null
        return dimension.copy(first = first, second = second)
    }
}

/** Explicit endpoint merge; crossing lines alone never invokes this operation. */
data class JoinWallsCommand(val first: WallEndpointRef, val second: WallEndpointRef, val point: Vec2) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? {
        if (first.wallId == second.wallId || first.wallId !in document.walls || second.wallId !in document.walls) return null
        val moves = listOf(EndpointMove(first.wallId, first.endpoint == WallEndpoint.START, point),
            EndpointMove(second.wallId, second.endpoint == WallEndpoint.START, point))
        return UpdateWallsCommand(WallEditPlanner.endpointChanges(document, moves)).apply(document)
    }
}
