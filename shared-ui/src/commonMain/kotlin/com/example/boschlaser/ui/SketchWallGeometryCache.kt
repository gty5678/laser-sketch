package com.example.boschlaser.ui

import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.WallNetworkGeometry
import com.example.boschlaser.shared.model.Wall

internal data class SketchWallPolygons(
    val bodies: Map<String, List<Vec2>>,
    val joints: List<WallNetworkGeometry.Joint>,
)

/** Canvas-owned derived geometry. Retains only the current wall map and two display widths. */
internal class SketchWallGeometryCache {
    val rooms = com.example.boschlaser.shared.geometry.RoomPlanCache()
    val shadows = PlanShadowCache()
    val paths = SketchWallPathCache<SketchWallPaths>()
    private var walls: Map<String, Wall>? = null
    private var minimumThickness = Double.POSITIVE_INFINITY
    private val entries = mutableMapOf<Double, SketchWallPolygons>()

    fun polygons(current: Map<String, Wall>, minimumHalfWidth: Double): SketchWallPolygons {
        if (walls !== current) {
            walls = current
            minimumThickness = current.values.minOfOrNull { it.thickness } ?: Double.POSITIVE_INFINITY
            entries.clear()
        }
        // Normal walls have the same polygons at both screen and magnifier scales.
        val width = if (minimumThickness / 2.0 >= minimumHalfWidth) 0.0 else minimumHalfWidth
        entries[width]?.let { return it }
        val values = current.values
        val polygons = SketchWallPolygons(
            current.mapValues { WallNetworkGeometry.bodyPolygon(it.value, values, width) },
            WallNetworkGeometry.joints(values, width),
        )
        if (entries.size == 2) entries.clear()
        entries[width] = polygons
        return polygons
    }
}
