package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.topology.EndpointMove
import com.example.boschlaser.shared.topology.WallEditPlanner
import kotlin.math.abs

data class AddWallDimensionCommand(val dimension: WallDimension) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? {
        if (dimension.id in document.dimensions) return null
        val layout = WallDimensionGeometry.layout(document, dimension) ?: return null
        if (layout.valueMm < 1.0) return null
        return document.copy(dimensions = document.dimensions + (dimension.id to dimension))
    }
}

data class DeleteWallDimensionCommand(val id: String) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? =
        if (id !in document.dimensions) null else document.copy(dimensions = document.dimensions - id)
}

/** Temporary dimensions drive geometry in one command without becoming permanent annotations. */
data class DriveWallFaceDistanceCommand(val dimension: WallDimension, val valueMm: Double) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? {
        var id = dimension.id
        while (id in document.dimensions) id += ":temporary"
        val temporary = dimension.copy(id = id)
        val withDimension = AddWallDimensionCommand(temporary).apply(document) ?: return null
        val result = DriveWallDimensionCommand(id, valueMm).apply(withDimension) ?: return null
        return result.copy(dimensions = document.dimensions)
    }
}

/** Move a face parallel to itself and intersect attached walls on their original directions. */
data class DriveWallDimensionCommand(val id: String, val valueMm: Double) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? {
        val dimension = document.dimensions[id] ?: return null
        if (dimension.angular) return driveAngle(document, dimension, valueMm)
        if (!valueMm.isFinite() || valueMm !in 1.0..1_000_000.0) return null
        val layout = WallDimensionGeometry.layout(document, dimension) ?: return null
        if (layout.valueMm < 1e-6) return null
        if (abs(layout.valueMm - valueMm) < 1e-6) return document
        val delta = (layout.line.end - layout.line.start) * ((valueMm - layout.valueMm) / layout.valueMm)
        val lengthDimension = dimension.first.sameEntity(dimension.second)
        val result = (if (lengthDimension) resizeWall(document, dimension.first as WallFaceReference, valueMm)
        else when (val reference = dimension.second) {
            is WallFaceReference -> {
                val fixedFace = dimension.first as? WallFaceReference
                val chained = fixedFace?.let { chainedLengthTarget(document, it, reference) }
                if (chained != null) resizeWallTarget(document, chained.wallId, chained.anchor, valueMm - chained.fixedLength)
                else moveWall(document, document.walls[reference.wallId] ?: return null, delta)
            }
            is ColumnLineReference -> {
                val column = document.columns[reference.columnId] ?: return null
                val moved = when (column) {
                    is RectColumn -> column.copy(center = column.center + delta)
                    is CircularColumn -> column.copy(center = column.center + delta)
                }
                UpdateColumnCommand(moved).apply(document)
            }
            is OpeningFrameReference -> {
                val opening = document.openings[reference.openingId] ?: return null
                val host = document.walls[opening.hostWallId] ?: return null
                val direction = Geometry.normalize(host.end - host.start)
                // Hosted frames have only one translation degree of freedom. Never silently clamp.
                if (abs(direction.cross(delta)) > .01) return null
                val offset = opening.offset + direction.dot(delta)
                if (offset < 0.0 || !offset.isFinite()) return null
                UpdateOpeningCommand(opening.copy(offset = offset)).apply(document)
            }
        }) ?: return null
        // A moving wall may carry a supposedly fixed hosted reference along with it.
        val before = WallDimensionGeometry.face(document, dimension.first) ?: return null
        val after = WallDimensionGeometry.face(result, dimension.first) ?: return null
        if (Geometry.distance(before.start, after.start) > .01 || Geometry.distance(before.end, after.end) > .01) return null
        val fixedWall = dimension.first as? WallFaceReference
        if (!lengthDimension && fixedWall != null && document.walls[fixedWall.wallId] != result.walls[fixedWall.wallId]) return null
        val measured = WallDimensionGeometry.layout(result, dimension)?.valueMm ?: return null
        return result.takeIf { abs(measured - valueMm) < .01 }
    }

    private fun driveAngle(document: SketchDocument, dimension: WallDimension, degrees: Double): SketchDocument? {
        if (!degrees.isFinite() || degrees <= 0.0 || degrees >= 180.0) return null
        val layout = WallDimensionGeometry.angularLayout(document, dimension) ?: return null
        if (abs(layout.valueMm - degrees) < 1e-6) return document
        val fixed = (dimension.first as? WallFaceReference)?.wallId ?: return null
        val target = (dimension.second as? WallFaceReference)?.wallId ?: return null
        val result = WallAngleRotation.rotate(document, fixed, target, degrees) ?: return null
        val measured = WallDimensionGeometry.layout(result, dimension)?.valueMm ?: return null
        return result.takeIf { abs(measured - degrees) < .01 }
    }

    private data class ChainedLengthTarget(val wallId: String, val anchor: WallAnchor, val fixedLength: Double)

    /**
     * A split length dimension spans two collinear, contiguous walls from outer end to outer end.
     * Only that unambiguous chain can be driven by resizing the moving wall from the shared junction.
     */
    private fun chainedLengthTarget(document: SketchDocument, first: WallFaceReference,
        second: WallFaceReference): ChainedLengthTarget? {
        if (first.wallId == second.wallId) return null
        if (first.side !in listOf(WallFaceSide.START, WallFaceSide.END) ||
            second.side !in listOf(WallFaceSide.START, WallFaceSide.END)) return null
        val fixedWall = document.walls[first.wallId] ?: return null
        val movingWall = document.walls[second.wallId] ?: return null
        val outerFirst = if (first.side == WallFaceSide.START) fixedWall.start else fixedWall.end
        val junctionFirst = if (first.side == WallFaceSide.START) fixedWall.end else fixedWall.start
        val outerSecond = if (second.side == WallFaceSide.END) movingWall.end else movingWall.start
        val junctionSecond = if (second.side == WallFaceSide.END) movingWall.start else movingWall.end
        if (Geometry.distance(junctionFirst, junctionSecond) > .01) return null
        val fixedLength = Geometry.distance(outerFirst, junctionFirst)
        val movingLength = Geometry.distance(outerSecond, junctionSecond)
        if (fixedLength < 1.0 || movingLength < 1.0) return null
        val fixedRay = Geometry.normalize(outerFirst - junctionFirst)
        val movingRay = Geometry.normalize(outerSecond - junctionSecond)
        if (abs(fixedRay.cross(movingRay)) > 1e-6 || fixedRay.dot(movingRay) >= 0.0) return null
        return ChainedLengthTarget(movingWall.id,
            if (second.side == WallFaceSide.END) WallAnchor.START else WallAnchor.END, fixedLength)
    }

    private fun resizeWall(document: SketchDocument, fixed: WallFaceReference, valueMm: Double): SketchDocument? =
        resizeWallTarget(document, fixed.wallId,
            if (fixed.side == WallFaceSide.START) WallAnchor.START else WallAnchor.END, valueMm)

    private fun resizeWallTarget(document: SketchDocument, wallId: String, anchor: WallAnchor,
        valueMm: Double): SketchDocument? {
        if (valueMm < 100.0) return null
        val original = document.walls[wallId] ?: return null
        val result = ChangeWallLengthCommand(wallId, valueMm, anchor).apply(document) ?: return null
        val resized = result.walls.getValue(wallId)
        for ((id, wall) in result.walls) {
            val before = document.walls.getValue(id)
            if (wall != before && (Geometry.length(WallGeometry.referenceLine(wall)) < 100.0 ||
                (wall.end - wall.start).dot(before.end - before.start) <= 0.0)) return null
            if (id == wallId) continue
            // Do not shorten a host past an interior T attachment and leave that endpoint detached.
            for (point in listOf(before.start, before.end)) {
                val parameter = Geometry.parameter(point, WallGeometry.referenceLine(original))
                if (parameter > .0001 && parameter < .9999 &&
                    Geometry.distanceToSegment(point, WallGeometry.referenceLine(original)) < 5.0 &&
                    Geometry.parameter(point, WallGeometry.referenceLine(resized)) !in 0.0..1.0) return null
            }
        }
        return result
    }

    private fun moveWall(document: SketchDocument, target: Wall, delta: Vec2): SketchDocument? {
        var moved = target.copy(start = target.start + delta, end = target.end + delta, measuredLength = null)
        val moves = mutableListOf<EndpointMove>()
        for ((start, point) in listOf(true to target.start, false to target.end)) {
            val attachments = document.walls.values.filter { wall -> wall.id != target.id &&
                Geometry.distanceToSegment(point, WallGeometry.referenceLine(wall)) < 5.0 }
            val intersections = attachments.map { WallGeometry.intersection(moved, it) ?: return null }
            val joint = intersections.firstOrNull() ?: (point + delta)
            if (intersections.any { Geometry.distance(it, joint) > .01 }) return null
            moved = if (start) moved.copy(start = joint) else moved.copy(end = joint)
            moves += EndpointMove(target.id, start, joint)
        }
        val originalDirection = target.end - target.start
        if ((moved.end - moved.start).dot(originalDirection) <= 0.0) return null
        // T stems on the moving host must follow even when the new intersection leaves the old span.
        for (wall in document.walls.values) {
            if (wall.id == target.id) continue
            for ((start, point) in listOf(true to wall.start, false to wall.end)) {
                val line = WallGeometry.referenceLine(target)
                val parameter = Geometry.parameter(point, line)
                if (parameter <= .0001 || parameter >= .9999 || Geometry.distanceToSegment(point, line) >= 5.0) continue
                val joint = WallGeometry.intersection(wall, moved) ?: return null
                if (Geometry.parameter(joint, WallGeometry.referenceLine(moved)) !in 0.0..1.0) return null
                moves += EndpointMove(wall.id, start, joint)
            }
        }
        val changes = WallEditPlanner.endpointChanges(document, moves)
        // Preserve every affected wall's direction, prevent inversion, and keep the reference fixed.
        for ((wallId, updated) in changes) {
            val old = document.walls.getValue(wallId)
            val before = old.end - old.start
            val after = updated.end - updated.start
            if (after.dot(before) <= 0.0 || Geometry.length(WallGeometry.referenceLine(updated)) < 100.0) return null
            if (abs(Geometry.normalize(before).cross(Geometry.normalize(after))) > 1e-6) return null
        }
        return UpdateWallsCommand(changes).apply(document)
    }
}
