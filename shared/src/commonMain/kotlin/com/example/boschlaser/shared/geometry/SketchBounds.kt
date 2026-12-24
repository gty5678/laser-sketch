package com.example.boschlaser.shared.geometry

import com.example.boschlaser.shared.model.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Include visible geometry and labels with the legacy 800 mm padding. */
fun sketchContentBounds(document: SketchDocument): Rect2 {
    var minX = Double.POSITIVE_INFINITY
    var minY = Double.POSITIVE_INFINITY
    var maxX = Double.NEGATIVE_INFINITY
    var maxY = Double.NEGATIVE_INFINITY
    fun include(point: Vec2) {
        minX = minOf(minX, point.x)
        minY = minOf(minY, point.y)
        maxX = maxOf(maxX, point.x)
        maxY = maxOf(maxY, point.y)
    }
    fun include(points: Iterable<Vec2>) { points.forEach(::include) }
    fun includeBox(center: Vec2, halfWidth: Double, halfHeight: Double) {
        include(center - Vec2(halfWidth, halfHeight))
        include(center + Vec2(halfWidth, halfHeight))
    }
    fun includeRotatedText(line: Segment2, text: String, textHeight: Double, gap: Double) {
        val width = approximateTextWidth(text, textHeight)
        val height = textHeight * 1.3
        var angle = kotlin.math.atan2(line.end.y - line.start.y, line.end.x - line.start.x)
        if (angle >= PI / 2.0) angle -= PI
        if (angle < -PI / 2.0) angle += PI
        val direction = Vec2(cos(angle), sin(angle))
        val anchor = if (Geometry.length(line) < width + gap * 2.0) {
            val outer = if (line.end.dot(direction) >= line.start.dot(direction)) line.end else line.start
            outer + direction * (width / 2.0 + gap)
        } else (line.start + line.end) * .5
        val center = anchor + Vec2(direction.y, -direction.x) * (height / 2.0 + gap)
        val radius = kotlin.math.hypot(width / 2.0, height / 2.0)
        includeBox(center, radius, radius)
    }

    val walls = document.walls.values
    for (wall in walls) {
        val body = WallNetworkGeometry.bodyPolygon(wall, walls)
        if (body.isEmpty()) {
            val reference = WallGeometry.referenceLine(wall)
            include(reference.start)
            include(reference.end)
        } else include(body)
    }
    if (walls.isNotEmpty()) {
        WallNetworkGeometry.jointPolygons(walls).forEach { include(it) }
    }
    for (opening in document.openings.values) {
        val host = document.walls[opening.hostWallId] ?: continue
        OpeningGeometry.symbolSegments(opening, host).forEach { segment ->
            include(segment.start)
            include(segment.end)
        }
    }
    for (column in document.columns.values) when (column) {
        is RectColumn -> include(ColumnGeometry.corners(column))
        is CircularColumn -> {
            val radius = column.diameter / 2.0
            includeBox(column.center, radius, radius)
        }
    }
    val paper = document.annotationStyle
    for (room in document.rooms.values) {
        include(room.anchor)
        val nameHeight = document.paperToModelMm(paper.roomNameHeightMm)
        val detailHeight = document.paperToModelMm(paper.roomAreaHeightMm)
        val gap = document.paperToModelMm(paper.roomLineGapMm)
        val width = maxOf(approximateTextWidth(room.name, nameHeight),
            approximateTextWidth("0000000000000000000000000000", detailHeight))
        val height = nameHeight * 1.3 + gap + detailHeight * 1.3
        includeBox(room.anchor, width / 2.0, height / 2.0)
    }
    for (floor in document.floors.values) include(floor.anchor)
    for (note in document.notes.values) {
        include(note.anchor)
        val textHeight = document.paperToModelMm(document.notePaperHeightMm(note))
        val padding = document.paperToModelMm(paper.notePaddingMm)
        val halfWidth = approximateTextWidth(note.text, textHeight) / 2.0 + padding
        val halfHeight = textHeight * 1.3 / 2.0 + padding
        includeBox(note.anchor, halfWidth, halfHeight)
        note.leader?.let { tip ->
            include(tip)
            val arrow = document.paperToModelMm(paper.noteArrowSizeMm)
            includeBox(tip, arrow, arrow)
        }
    }
    for (item in document.decorations.values) item.corners.forEach(::include)
    for (stair in document.stairs.values) stair.corners.forEach(::include)
    for (board in document.boards.values) board.vertices.forEach(::include)
    for (line in document.lines.values) line.vertices.forEach(::include)
    for (dimension in document.dimensions.values) {
        val layout = WallDimensionGeometry.layout(document, dimension)
        if (layout == null) {
            include(dimension.position)
            continue
        }
        include(layout.line.start)
        include(layout.line.end)
        val witnessOverrun = document.paperToModelMm(paper.dimensionWitnessOverrunMm)
        fun includeWitness(world: Vec2, target: Vec2) {
            include(world)
            include(target)
            val length = Geometry.distance(world, target)
            if (length > 1e-6) include(target + Geometry.normalize(target - world) * witnessOverrun)
        }
        includeWitness(layout.firstWitness, layout.line.start)
        includeWitness(layout.secondWitness, layout.line.end)
        val arcCenter = layout.arcCenter
        var textLine = layout.line
        if (arcCenter != null) {
            val radius = Geometry.distance(arcCenter, layout.line.start)
            val startAngle = kotlin.math.atan2(layout.line.start.y - arcCenter.y,
                layout.line.start.x - arcCenter.x)
            for (step in 0..64) {
                val angle = startAngle + layout.sweep * step / 64.0
                include(arcCenter + Vec2(cos(angle), sin(angle)) * radius)
            }
            val middleAngle = startAngle + layout.sweep / 2.0
            val middle = arcCenter + Vec2(cos(middleAngle), sin(middleAngle)) * radius
            val shift = middle - (layout.line.start + layout.line.end) * .5
            textLine = Segment2(layout.line.start + shift, layout.line.end + shift)
        }
        val label = if (layout.angleDegrees != null) {
            (kotlin.math.round(layout.valueMm * 100.0) / 100.0).toString() + "°"
        } else (kotlin.math.round(layout.valueMm * 10.0) / 10.0).toString()
        includeRotatedText(textLine, label, document.paperToModelMm(paper.dimensionTextHeightMm),
            document.paperToModelMm(paper.dimensionTextGapMm))
    }
    if (minX == Double.POSITIVE_INFINITY) return Rect2(Vec2(-2500.0, -1800.0), Vec2(2500.0, 1800.0))
    return Rect2(Vec2(minX - 800.0, minY - 800.0), Vec2(maxX + 800.0, maxY + 800.0))
}

/** Conservative model-space text width without depending on a platform font. */
private fun approximateTextWidth(text: String, height: Double): Double = text.sumOf { char ->
    when {
        char == ' ' -> height * 0.35
        char.code > 0x2E80 -> height * 1.05
        char.code > 0x7F -> height
        else -> height * 0.78
    }
}
