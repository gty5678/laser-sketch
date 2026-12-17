package com.example.boschlaser.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipPath
import com.example.boschlaser.shared.model.WallFill
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.boschlaser.shared.editor.Viewport
import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import kotlin.math.max
import kotlin.math.min

private fun combineDrawingPaths(current: Path, other: Path, operation: PathOperation): Path {
    val result = Path()
    return if (result.op(current, other, operation)) result else current
}

data class WallDrawingStyle(val fill: Color, val outline: Color, val outlineWidthPx: Float,
    val blankFill: Color = Color.White, val blackFill: Color = Color.Black)

internal fun polygonDrawingPath(points: List<Vec2>, viewport: Viewport): Path = Path().apply {
    points.forEachIndexed { index, point ->
        val screen = viewport.worldToScreen(point)
        if (index == 0) moveTo(screen.x.toFloat(), screen.y.toFloat()) else lineTo(screen.x.toFloat(), screen.y.toFloat())
    }
    if (points.isNotEmpty()) close()
}

/** Boolean paths are disposable drawing products; the semantic document is never changed. */
fun DrawScope.drawSketchWallNetwork(document: SketchDocument, viewport: Viewport, style: WallDrawingStyle) {
    drawSketchWallNetwork(document, viewport, style, null)
}

internal fun DrawScope.drawSketchWallNetwork(document: SketchDocument, viewport: Viewport, style: WallDrawingStyle,
    geometryCache: SketchWallGeometryCache?) {
    val paths = if (geometryCache == null) {
        buildSketchWallPaths(document, viewport, null, viewport.scale)
    } else {
        geometryCache.paths.get(document, wallPathGeometryKey(document, viewport.scale)) {
            buildSketchWallPaths(document, Viewport(1.0, Vec2(0.0, 0.0)), geometryCache, viewport.scale)
        }.transformed(viewport)
    }
    paths.outline?.let { path ->
        val singleFill = paths.fills.keys.singleOrNull()
        if (singleFill != null) {
            drawWallFill(path, singleFill, style)
        } else {
            // Two antialiased edges leave translucent pixels. Give the whole network
            // one opaque base, then paint only the black areas and the hatch strokes.
            drawPath(path, style.blankFill)
            clipPath(path) {
                paths.fills[WallFill.BLACK]?.let { drawPath(it, style.blackFill) }
                paths.fills[WallFill.HATCH]?.let { drawWallHatch(it, style) }
            }
        }
        drawPath(path, style.outline, style = Stroke(style.outlineWidthPx))
    }
}

internal data class SketchWallPaths(val outline: Path?, val fills: Map<WallFill, Path>) {
    fun transformed(viewport: Viewport): SketchWallPaths {
        val matrix = Matrix().apply {
            translate(viewport.offset.x.toFloat(), viewport.offset.y.toFloat())
            scale(viewport.scale.toFloat(), viewport.scale.toFloat())
        }
        fun moved(path: Path) = Path().apply {
            // addPath copies contours only. Preserve holes in the merged wall network.
            addPath(path)
            fillType = path.fillType
            transform(matrix)
        }
        return SketchWallPaths(outline?.let { moved(it) }, fills.mapValues { moved(it.value) })
    }
}

private fun buildSketchWallPaths(document: SketchDocument, viewport: Viewport,
    geometryCache: SketchWallGeometryCache?, displayScale: Double): SketchWallPaths {
    val walls = document.walls.values
    val openingsByWall = document.openings.values.groupBy { it.hostWallId }
    var union: Path? = null
    val regions = mutableMapOf<String, Path>()
    fun add(polygon: List<Vec2>, vararg owners: Wall) {
        if (polygon.isEmpty()) return
        val path = polygonDrawingPath(polygon, viewport)
        union = union?.let { combineDrawingPaths(it, path, PathOperation.Union) } ?: path
        for (wall in owners) {
            regions[wall.id] = regions[wall.id]?.let { combineDrawingPaths(it, path, PathOperation.Union) } ?: path
        }
    }
    val sortedWalls = walls.sortedWith(compareBy<Wall>({ min(it.start.x, it.end.x) }, { min(it.start.y, it.end.y) },
        { max(it.start.x, it.end.x) }, { max(it.start.y, it.end.y) }, { it.id }))
    val cached = geometryCache?.polygons(document.walls, 2.5 / displayScale)
    sortedWalls.forEach { wall ->
        if (Geometry.length(WallGeometry.referenceLine(wall)) * displayScale >= 1.0) {
            val body = cached?.bodies?.getValue(wall.id) ?: WallNetworkGeometry.bodyPolygon(wall, walls, 2.5 / displayScale)
            WallNetworkGeometry.solidBodyPolygons(body, wall, openingsByWall[wall.id].orEmpty())
                .forEach { add(it, wall) }
        }
    }
    val joints = cached?.joints ?: WallNetworkGeometry.joints(walls, 2.5 / displayScale)
    for (joint in joints) {
        val branch = joint.branch
        for (sector in joint.sectors) {
            if (branch != null && (sector.first == branch || sector.second == branch)) {
                // Keep the two host bodies at their actual thickness, even at a step.
                add(sector.polygon, branch)
            } else {
                add(sector.polygon, sector.first, sector.second)
            }
        }
    }
    // A split run has the same priority as an uninterrupted T host. Clip the branch
    // before any pairwise seams, including where it matches just one host's fill.
    for (joint in joints) {
        val branch = joint.branch ?: continue
        var region = regions[branch.id] ?: continue
        for (host in joint.walls) {
            if (host == branch) continue
            val body = regions[host.id] ?: continue
            region = combineDrawingPaths(region, body, PathOperation.Difference)
        }
        regions[branch.id] = region
    }
    // Resolve ownership before grouping by material; a third wall with the same
    // material must never change which wall paints an existing intersection.
    for (i in sortedWalls.indices) for (j in i + 1 until sortedWalls.size) {
        val first = sortedWalls[i]
        val second = sortedWalls[j]
        if (first.fill == second.fill) continue
        val a = regions[first.id] ?: continue
        val b = regions[second.id] ?: continue
        if (!a.getBounds().overlaps(b.getBounds())) continue
        val seam = wallFillSeam(first, second)
        if (seam != null) {
            val overlap = combineDrawingPaths(a, b, PathOperation.Intersect)
            val bounds = overlap.getBounds()
            if (bounds.isEmpty) continue
            val screen = viewport.worldToScreen(seam.origin)
            val radius = (Geometry.distance(screen, Vec2(bounds.center.x.toDouble(), bounds.center.y.toDouble())) +
                bounds.width + bounds.height) / viewport.scale
            val n = seam.normal
            val t = Vec2(-n.y, n.x)
            val halfPlane = polygonDrawingPath(listOf(seam.origin + t * radius,
                seam.origin - t * radius, seam.origin - t * radius + n * radius,
                seam.origin + t * radius + n * radius), viewport)
            val firstPart = combineDrawingPaths(overlap, halfPlane, PathOperation.Intersect)
            regions[first.id] = combineDrawingPaths(a,
                combineDrawingPaths(overlap, firstPart, PathOperation.Difference), PathOperation.Difference)
            regions[second.id] = combineDrawingPaths(b, firstPart, PathOperation.Difference)
        } else {
            // At a T, keep the through wall continuous; at a crossing use a stable id.
            val firstIsBranch = listOf(first.start, first.end).any {
                Geometry.distanceToSegment(it, WallGeometry.referenceLine(second)) < 12.0
            }
            val secondIsBranch = listOf(second.start, second.end).any {
                Geometry.distanceToSegment(it, WallGeometry.referenceLine(first)) < 12.0
            }
            if (firstIsBranch || (!secondIsBranch && first.id > second.id)) {
                regions[first.id] = combineDrawingPaths(a, b, PathOperation.Difference)
            } else {
                regions[second.id] = combineDrawingPaths(b, a, PathOperation.Difference)
            }
        }
    }
    val fills = mutableMapOf<WallFill, Path>()
    sortedWalls.forEach { wall -> regions[wall.id]?.let { region ->
        fills[wall.fill] = fills[wall.fill]?.let { combineDrawingPaths(it, region, PathOperation.Union) } ?: region
    } }
    return SketchWallPaths(union, fills)
}

fun DrawScope.drawSketchWallBody(wall: Wall, neighbors: Collection<Wall>, viewport: Viewport, style: WallDrawingStyle) {
    if (Geometry.length(WallGeometry.referenceLine(wall)) * viewport.scale < 1.0) return
    val polygon = WallNetworkGeometry.bodyPolygon(wall, neighbors, 2.5 / viewport.scale)
    if (polygon.isEmpty()) return
    val path = polygonDrawingPath(polygon, viewport)
    drawWallFill(path, wall.fill, style)
    drawPath(path, style.outline, style = Stroke(style.outlineWidthPx))
}

/** Pattern is clipped again by the wall network outline for screen, magnifier and export. */
private fun DrawScope.drawWallFill(path: Path, fill: WallFill, style: WallDrawingStyle) {
    when (fill) {
        WallFill.BLANK -> drawPath(path, style.blankFill)
        WallFill.BLACK -> drawPath(path, style.blackFill)
        WallFill.HATCH -> {
            drawPath(path, style.blankFill)
            drawWallHatch(path, style)
        }
    }
}

private fun DrawScope.drawWallHatch(path: Path, style: WallDrawingStyle) {
    clipPath(path) {
        val spacing = max(8f, style.outlineWidthPx * 6f)
        val canvas = androidx.compose.ui.geometry.Rect(Offset.Zero, size)
        wallHatchLines(path.getBounds(), canvas, spacing, style.outlineWidthPx).forEach { line ->
            drawLine(style.outline, line.start, line.end, style.outlineWidthPx)
        }
    }
}
