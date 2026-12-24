package com.example.boschlaser.shared.export

import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.*
import kotlin.math.*

/** Millimetre model-space outlines. Screen Y is reflected into CAD Y. Materials are omitted. */
fun sketchDxf(document: SketchDocument, cutHeight: Double = StairGeometry.CUT_HEIGHT,
    includeCeiling: Boolean = true): String = buildString {
    fun pair(code: Int, value: Any) { append(code).append('\n').append(value).append('\n') }
    fun point(code: Int, p: Vec2) { pair(code, p.x); pair(code + 10, -p.y) }
    fun line(a: Vec2, b: Vec2, layer: String, lineType: String? = null) {
        if (Geometry.distance(a, b) < 1e-8) return
        pair(0, "LINE"); pair(8, layer); lineType?.let { pair(6, it) }; point(10, a); point(11, b)
    }
    fun polygon(points: List<Vec2>, layer: String, lineType: String? = null) {
        points.indices.forEach { line(points[it], points[(it + 1) % points.size], layer, lineType) }
    }
    fun lineType(style: LineStyle): String = when (style) {
        LineStyle.SOLID -> "CONTINUOUS"
        LineStyle.DASHED -> "DASHED"
        LineStyle.DASH_DOT -> "DASHDOT"
    }
    fun circle(center: Vec2, radius: Double, layer: String) {
        pair(0, "CIRCLE"); pair(8, layer); point(10, center); pair(40, radius)
    }
    pair(0, "SECTION"); pair(2, "HEADER")
    pair(9, "\$ACADVER"); pair(1, "AC1015")
    pair(9, "\$INSUNITS"); pair(70, 4)
    pair(0, "ENDSEC"); pair(0, "SECTION"); pair(2, "TABLES")
    pair(0, "TABLE"); pair(2, "LTYPE"); pair(70, 3)
    fun lineType(name: String, description: String, pattern: List<Double>) {
        pair(0, "LTYPE"); pair(2, name); pair(70, 0); pair(3, description); pair(72, 65); pair(73, pattern.size)
        pair(40, pattern.sumOf { abs(it) })
        pattern.forEach { pair(49, it) }
    }
    lineType("CONTINUOUS", "Solid line", emptyList())
    lineType("DASHED", "Dashed __ __ __", listOf(8.0, -4.0))
    lineType("DASHDOT", "Dash dot __ . __ .", listOf(8.0, -3.0, 0.0, -3.0))
    pair(0, "ENDTAB"); pair(0, "ENDSEC"); pair(0, "SECTION"); pair(2, "ENTITIES")
    document.walls.values.forEach { wall ->
        val openings = document.openings.values.filter { it.hostWallId == wall.id }
        val polygon = WallNetworkGeometry.bodyPolygon(wall, document.walls.values)
        val direction = Geometry.normalize(wall.end - wall.start)
        val cuts = openings.map { opening ->
            val length = Geometry.distance(wall.start, wall.end)
            val center = OpeningGeometry.constrainedOffset(opening.offset, length, opening.width)
            (center - opening.width / 2) to (center + opening.width / 2)
        }
        polygon.indices.forEach { index ->
            val a = polygon[index]; val b = polygon[(index + 1) % polygon.size]
            val start = (a - wall.start).dot(direction); val delta = (b - a).dot(direction)
            var intervals = listOf(0.0 to 1.0)
            cuts.forEach { (low, high) ->
                if (abs(delta) < 1e-9) {
                    if (start > low && start < high) intervals = emptyList()
                } else {
                    val t1 = (low - start) / delta; val t2 = (high - start) / delta
                    val left = min(t1, t2); val right = max(t1, t2)
                    intervals = intervals.flatMap { (l, r) ->
                        if (right <= l || left >= r) listOf(l to r)
                        else listOfNotNull((l to min(r, left)).takeIf { it.second > it.first },
                            (max(l, right) to r).takeIf { it.second > it.first })
                    }
                }
            }
            intervals.forEach { (l, r) -> line(a + (b - a) * l, a + (b - a) * r, "WALLS") }
        }
    }
    document.openings.values.forEach { opening ->
        OpeningGeometry.symbolSegments(opening, document.walls.getValue(opening.hostWallId)).forEach {
            line(it.start, it.end, "OPENINGS")
        }
    }
    document.columns.values.forEach { column -> when (column) {
        is RectColumn -> polygon(ColumnGeometry.corners(column), "COLUMNS")
        is CircularColumn -> circle(column.center, column.diameter / 2, "COLUMNS")
    } }
    document.decorations.values.forEach { item ->
        DecorationGeometry.lines(item).forEach { line(it.start, it.end, "DECORATIONS") }
    }
    document.stairs.values.forEach { stair ->
        StairGeometry.displayLines(stair, cutHeight).forEach { edge ->
            if (!edge.dashed) line(edge.start,edge.end,"STAIRS") else {
                val length = Geometry.distance(edge.start,edge.end)
                val unit = Geometry.normalize(edge.end-edge.start)
                var distance = 0.0
                while (distance < length) {
                    line(edge.start+unit*distance,edge.start+unit*min(distance+70.0,length),"STAIRS_ABOVE")
                    distance += 120.0
                }
            }
        }
        val arrow = StairGeometry.arrow(stair)
        StairGeometry.arrowShaft(stair, cutHeight).forEach { line(it.start, it.end, "STAIRS") }
        val tip = arrow.last(); val unit = Geometry.normalize(tip-arrow[arrow.lastIndex-1])
        val normal = Vec2(-unit.y,unit.x)*40.0
        line(tip,tip-unit*100.0+normal,"STAIRS"); line(tip,tip-unit*100.0-normal,"STAIRS")
        pair(0,"TEXT"); pair(8,"STAIRS"); point(10,arrow.first()); pair(40,60.0); pair(1,stair.direction.name)
    }
    document.boards.values.forEach { polygon(it.vertices, "BOARDS") }
    document.lines.values.forEach { item ->
        if (item.isCeilingProjection && !includeCeiling) return@forEach
        val layer = if (item.isCeilingProjection) "CEILING" else "LINES"
        val vertices = if (item.closed) item.vertices + item.vertices.first() else item.vertices
        vertices.zipWithNext().forEach { (a, b) -> line(a, b, layer, lineType(item.lineStyle)) }
    }
    val paper = document.annotationStyle
    val dimensionHeight = document.paperToModelMm(paper.dimensionTextHeightMm)
    val noteArrow = document.paperToModelMm(paper.noteArrowSizeMm)
    val dimensionOverrun = document.paperToModelMm(paper.dimensionWitnessOverrunMm)
    val dimensionGap = document.paperToModelMm(paper.dimensionExtensionGapMm)
    val dimensionTick = document.paperToModelMm(paper.dimensionTerminatorSizeMm)
    document.notes.values.forEach { note ->
        val height = document.paperToModelMm(document.notePaperHeightMm(note))
        pair(0, "TEXT"); pair(8, "NOTES"); point(10, note.anchor); pair(40, height); pair(1, dxfText(note.text))
        note.leader?.let { tip ->
            val length = Geometry.distance(note.anchor, tip)
            if (length > 1e-6) {
                line(note.anchor, tip, "NOTES")
                val unit = Geometry.normalize(tip - note.anchor)
                val normal = Vec2(-unit.y, unit.x) * (noteArrow * 0.5)
                line(tip, tip - unit * (noteArrow * 1.4) + normal, "NOTES")
                line(tip, tip - unit * (noteArrow * 1.4) - normal, "NOTES")
            }
        }
    }
    if (document.rooms.isNotEmpty()) {
        // DXF TEXT has a single height per entity; use the larger paper height for the combined room label.
        val roomHeight = document.paperToModelMm(maxOf(paper.roomNameHeightMm, paper.roomAreaHeightMm))
        RoomPlan.from(document.walls.values).quantities(document.rooms.values).forEach { quantity ->
            val region = quantity.region ?: return@forEach
            val name = dxfText(quantity.label.name)
            val unit = quantity.label.unit
            val area = formatRoomNumber(unit.area(region.areaSquareMeters))
            val perimeter = formatRoomNumber(unit.length(region.perimeterMeters))
            pair(0, "TEXT"); pair(8, "ROOMS"); point(10, quantity.label.anchor)
            pair(40, roomHeight)
            pair(1, "$name - $area ${unit.symbol}\\U+00B2 / $perimeter ${unit.symbol}")
        }
    }
    document.dimensions.values.forEach { dimension ->
        WallDimensionGeometry.layout(document, dimension)?.let { layout ->
            fun witness(world: Vec2, target: Vec2) {
                val length = Geometry.distance(world, target)
                if (length <= dimensionGap) return
                val unit = Geometry.normalize(target - world)
                line(world + unit * dimensionGap, target + unit * dimensionOverrun, "DIMENSIONS")
            }
            witness(layout.firstWitness, layout.line.start)
            witness(layout.secondWitness, layout.line.end)
            val center = layout.arcCenter
            if (center == null) {
                line(layout.line.start, layout.line.end, "DIMENSIONS")
                val direction = Geometry.normalize(layout.line.end - layout.line.start)
                val normal = Vec2(-direction.y, direction.x)
                val tick = (direction - normal) * (dimensionTick / (2.0 * sqrt(2.0)))
                line(layout.line.start - tick, layout.line.start + tick, "DIMENSIONS")
                line(layout.line.end - tick, layout.line.end + tick, "DIMENSIONS")
            } else {
                val radius = Geometry.distance(center, layout.line.start)
                val start = atan2(layout.line.start.y - center.y, layout.line.start.x - center.x)
                var previous = layout.line.start
                for (step in 1..48) {
                    val angle = start + layout.sweep * step / 48
                    val next = center + Vec2(cos(angle), sin(angle)) * radius
                    line(previous, next, "DIMENSIONS"); previous = next
                }
            }
            val angular = layout.angleDegrees != null
            val labelPoint = if (angular) {
                val arcCenter = layout.arcCenter ?: (layout.line.start + layout.line.end) * .5
                val radius = Geometry.distance(arcCenter, layout.line.start)
                val startAngle = atan2(layout.line.start.y - arcCenter.y, layout.line.start.x - arcCenter.x)
                val middleAngle = startAngle + layout.sweep / 2.0
                arcCenter + Vec2(cos(middleAngle), sin(middleAngle)) * radius
            } else (layout.line.start + layout.line.end) * .5
            val valueText = if (angular) (round(layout.valueMm * 100.0) / 100.0).toString() + "°"
            else ((layout.valueMm * 10).roundToInt() / 10.0).toString()
            pair(0, "TEXT"); pair(8, "DIMENSIONS"); point(10, labelPoint)
            pair(40, dimensionHeight); pair(1, dxfText(valueText))
        }
    }
    pair(0, "ENDSEC"); pair(0, "EOF")
}

private fun dxfText(value: String): String = buildString {
    value.forEach { char ->
        if (char in ' '..'~' && char != '\\') append(char)
        else append("\\U+").append(char.code.toString(16).uppercase().padStart(4, '0'))
    }
}
