package com.example.boschlaser.ui

import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.SketchDocument

/** Union all projected solids before painting once, so overlaps remain pale. */
internal class PlanShadowCache {
    var document: SketchDocument? = null
    var lighting: PlanLighting? = null
    var path: Path? = null
}

internal fun DrawScope.drawPlanShadow(document: SketchDocument, viewport: Viewport, lighting: PlanLighting, cache: PlanShadowCache?) {
    if (!lighting.enabled) return
    val worldViewport = Viewport(1.0, Vec2(0.0, 0.0))
    var union = cache?.path?.takeIf { cache.document === document && cache.lighting == lighting }
    if (union == null) {
        union = Path()
        val walls = document.walls.values
        val joints = WallNetworkGeometry.jointPolygons(walls, 0.0).groupBy { polygon ->
            val center = polygon.reduce { a, b -> a + b } * (1.0 / polygon.size)
            walls.minByOrNull { Geometry.distanceToSegment(center, WallGeometry.referenceLine(it)) }?.id
        }
        walls.forEach { wall ->
            val polygons = listOf(WallNetworkGeometry.bodyPolygon(wall, walls, 0.0)) + joints[wall.id].orEmpty()
            val openings = document.openings.values.filter { it.hostWallId == wall.id }
            val centerLine = WallGeometry.build(wall).centerLine
            val axis = Geometry.normalize(centerLine.end - centerLine.start)
            PlanShadowGeometry.sections(wall, openings, lighting.cutHeight).forEach { (bottom, top) ->
                shadowSolidSlabs(wall, openings, (bottom + top) / 2).forEach { (low, high) ->
                    polygons.forEach { polygon ->
                        val solid = shadowSlab(polygon, centerLine.start, axis, low, high)
                        val near = solid.map { it + lighting.offset(bottom) }
                        val far = solid.map { it + lighting.offset(top) }
                        fun add(points: List<Vec2>) {
                            if (points.size >= 3) union = Path.combine(PathOperation.Union, union!!,
                                polygonDrawingPath(points, worldViewport))
                        }
                        add(near)
                        add(far)
                        solid.indices.forEach { i ->
                            val j = (i + 1) % solid.size
                            add(listOf(near[i], near[j], far[j], far[i]))
                        }
                    }
                }
            }
        }
        cache?.apply { this.document = document; this.lighting = lighting; path = union }
    }
    withTransform({
        translate(viewport.offset.x.toFloat(), viewport.offset.y.toFloat())
        scale(viewport.scale.toFloat(), viewport.scale.toFloat(), androidx.compose.ui.geometry.Offset.Zero)
    }) { drawPath(union!!, Color.Black.copy(alpha = 0.10f)) }
}
