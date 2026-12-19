package com.example.boschlaser.shared.tool

import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.Vec2

/**
 * Screen-space tap/pan classification shared by tools whose tap has its own business command.
 * The first move past the threshold pans by the full displacement; later moves pan incrementally.
 */
internal class TapOrPanGesture {
    private var down: Vec2? = null
    private var last: Vec2? = null

    fun down(point: Vec2) {
        down = point
        last = null
    }

    fun drag(screen: Vec2, dragThreshold: Double): ToolUpdate {
        val start = down ?: return ToolUpdate()
        if (last == null && Geometry.distance(start, screen) <= dragThreshold) return ToolUpdate()
        val delta = screen - (last ?: start)
        last = screen
        return ToolUpdate(panBy = delta)
    }

    /** Clears the gesture and reports whether the pointer never left the tap threshold. */
    fun end(screen: Vec2, dragThreshold: Double): Boolean {
        val start = down
        val tapped = start != null && last == null && Geometry.distance(start, screen) <= dragThreshold
        cancel()
        return tapped
    }

    fun cancel() {
        down = null
        last = null
    }
}
