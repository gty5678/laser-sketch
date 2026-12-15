package com.example.boschlaser.shared.geometry

import com.example.boschlaser.shared.model.Note

/** World-space helpers for text notes and their optional leader arrows. */
object NoteGeometry {
    fun hitsLeader(note: Note, point: Vec2, tolerance: Double): Boolean {
        require(tolerance.isFinite() && tolerance >= 0.0)
        val leader = note.leader ?: return false
        if (Geometry.distance(point, leader) <= tolerance) return true
        return Geometry.distanceToSegment(point, Segment2(note.anchor, leader)) <= tolerance
    }

    fun defaultLeader(note: Note): Vec2 = note.anchor + Vec2(600.0, -600.0)

    fun translated(note: Note, delta: Vec2): Note = note.copy(anchor = note.anchor + delta, leader = note.leader?.plus(delta))
}
