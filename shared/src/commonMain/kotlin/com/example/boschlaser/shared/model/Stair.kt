package com.example.boschlaser.shared.model

import com.example.boschlaser.shared.geometry.*
import kotlin.math.*

enum class StairShape { STRAIGHT, RETURN }
enum class StairDirection { UP, DOWN }

/** Origin is the first flight entrance centre. Heights are relative to the current floor. */
data class Stair(
    val id: String,
    val origin: Vec2 = Vec2(0.0, 0.0),
    val rotation: Double = 0.0,
    val shape: StairShape = StairShape.STRAIGHT,
    val direction: StairDirection = StairDirection.UP,
    val width: Double = 1000.0,
    val length: Double = 3000.0,
    val rise: Double = 3000.0,
    val steps: Int = 10,
    val landing: Double = 1000.0,
    val gap: Double = 100.0,
    val mirrored: Boolean = false,
) {
    init {
        require(origin.x.isFinite() && origin.y.isFinite() && rotation.isFinite())
        require(listOf(width, length, rise, landing).all { it.isFinite() && it in 100.0..100000.0 })
        require(gap.isFinite() && gap in 0.0..10000.0)
        require(steps in 2..200)
    }
    val end: Vec2 get() = world(length, 0.0)

    /** Endpoint edits preserve the opposite endpoint and all non-plan parameters. */
    fun movedEndpoint(start: Boolean, point: Vec2): Stair? {
        val fixed = if (start) end else origin
        val delta = if (start) fixed - point else point - fixed
        val newLength = Geometry.distance(fixed, point)
        if (!newLength.isFinite() || newLength !in 100.0..100000.0) return null
        return copy(origin = if (start) point else origin, length = newLength,
            rotation = atan2(delta.y, delta.x) * 180.0 / PI)
    }

    fun world(x: Double, y: Double): Vec2 {
        val angle = rotation * PI / 180.0
        val side = if (mirrored) -y else y
        return origin + Vec2(cos(angle)*x - sin(angle)*side, sin(angle)*x + cos(angle)*side)
    }
    val corners: List<Vec2> get() {
        val far = if (shape == StairShape.RETURN) length + landing else length
        val side = if (shape == StairShape.RETURN) width * 1.5 + gap else width / 2
        return listOf(world(0.0, -width/2), world(far, -width/2), world(far, side), world(0.0, side))
    }
    fun contains(point: Vec2, tolerance: Double = 0.0): Boolean {
        val angle = rotation * PI / 180.0
        val d = point - origin
        val x = d.x*cos(angle) + d.y*sin(angle)
        val y = (-d.x*sin(angle) + d.y*cos(angle)) * if (mirrored) -1 else 1
        val inFlight = x in -tolerance..length+tolerance &&
            (y in -width/2-tolerance..width/2+tolerance || shape == StairShape.RETURN && y in width/2+gap-tolerance..width*1.5+gap+tolerance)
        return inFlight || shape == StairShape.RETURN && x in length-tolerance..length+landing+tolerance && y in -width/2-tolerance..width*1.5+gap+tolerance
    }
}
