package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.WallGeometry
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.topology.EndpointMove
import com.example.boschlaser.shared.topology.WallEditPlanner
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Rotates one wall about the control-line intersection while keeping its connected neighbours intact. */
internal object WallAngleRotation {
    private const val MIN_WALL_LENGTH = 100.0

    fun rotate(document: SketchDocument, fixedWallId: String, movableWallId: String, degrees: Double): SketchDocument? {
        if (!degrees.isFinite() || degrees <= 0.0 || degrees >= 180.0) return null
        if (fixedWallId == movableWallId) return null
        val fixed = document.walls[fixedWallId] ?: return null
        val target = document.walls[movableWallId] ?: return null
        val center = WallGeometry.intersection(fixed, target) ?: return null
        fun ray(wall: Wall): Vec2 {
            val end = if (Geometry.parameter(center, WallGeometry.referenceLine(wall)) > .500001) wall.start else wall.end
            return Geometry.normalize(end - center)
        }
        val sweep = atan2(ray(fixed).cross(ray(target)), ray(fixed).dot(ray(target)))
        if (abs(abs(sweep) * 180.0 / PI - degrees) < 1e-6) return document
        val rotation = (if (sweep < 0) -degrees else degrees) * PI / 180.0 - sweep
        fun rotate(point: Vec2): Vec2 {
            val p = point - center
            return center + Vec2(p.x * cos(rotation) - p.y * sin(rotation),
                p.x * sin(rotation) + p.y * cos(rotation))
        }
        var moved = target.copy(start = rotate(target.start), end = rotate(target.end), measuredLength = null)
        val rotatedDirection = moved.end - moved.start
        val moves = mutableListOf<EndpointMove>()
        // Slide each connected node along its neighbours' original control lines.
        // A free end retains its rotated position; a connected end may change wall length.
        for ((start, point) in listOf(true to target.start, false to target.end)) {
            val attachments = document.walls.values.filter { it.id != target.id &&
                Geometry.distanceToSegment(point, WallGeometry.referenceLine(it)) < 5.0 }
            val intersections = attachments.map { WallGeometry.intersection(moved, it) ?: return null }
            var joint = intersections.firstOrNull() ?: if (start) moved.start else moved.end
            if (intersections.any { Geometry.distance(it, joint) > .01 }) return null
            // Preserve an unchanged node exactly, avoiding spurious changes to the fixed wall.
            if (Geometry.distance(point, joint) < 1e-6) joint = point
            moved = if (start) moved.copy(start = joint) else moved.copy(end = joint)
            if (Geometry.distance(point, joint) >= 1e-6) moves += EndpointMove(target.id, start, joint)
        }
        if ((moved.end - moved.start).dot(rotatedDirection) <= 0.0) return null
        for (wall in document.walls.values) {
            if (wall.id == target.id) continue
            for ((start, point) in listOf(true to wall.start, false to wall.end)) {
                val t = Geometry.parameter(point, WallGeometry.referenceLine(target))
                if (t > .0001 && t < .9999 && Geometry.distanceToSegment(point, WallGeometry.referenceLine(target)) < 5.0) {
                    val joint = WallGeometry.intersection(wall, moved) ?: return null
                    if (Geometry.parameter(joint, WallGeometry.referenceLine(moved)) !in 0.0..1.0) return null
                    if (Geometry.distance(point, joint) >= 1e-6) moves += EndpointMove(wall.id, start, joint)
                }
            }
        }
        val changes = WallEditPlanner.endpointChanges(document, moves)
        if (changes[fixedWallId]?.let { it != fixed } == true) return null
        for ((wallId, updated) in changes) {
            val old = document.walls.getValue(wallId)
            if (Geometry.length(WallGeometry.referenceLine(updated)) < MIN_WALL_LENGTH) return null
            if (wallId != target.id && ((updated.end - updated.start).dot(old.end - old.start) <= 0.0 ||
                abs(Geometry.normalize(updated.end - updated.start).cross(Geometry.normalize(old.end - old.start))) > 1e-6)) return null
        }
        val result = UpdateWallsCommand(changes).apply(document) ?: return null
        val measured = measuredAngle(result, fixedWallId, movableWallId) ?: return null
        return result.takeIf { abs(measured - degrees) < .01 }
    }

    private fun measuredAngle(document: SketchDocument, fixedWallId: String, movableWallId: String): Double? {
        val fixed = document.walls[fixedWallId] ?: return null
        val movable = document.walls[movableWallId] ?: return null
        val center = WallGeometry.intersection(fixed, movable) ?: return null
        fun ray(wall: Wall): Vec2 {
            val end = if (Geometry.parameter(center, WallGeometry.referenceLine(wall)) > .500001) wall.start else wall.end
            return Geometry.normalize(end - center)
        }
        val u = ray(fixed)
        val v = ray(movable)
        return abs(atan2(u.cross(v), u.dot(v))) * 180.0 / PI
    }
}
