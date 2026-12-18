package com.example.boschlaser.shared.geometry

import com.example.boschlaser.shared.model.SketchDocument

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
    for (wall in document.walls.values) {
        val reference = WallGeometry.referenceLine(wall)
        val center = if (Geometry.length(reference) < 1.0) reference else WallGeometry.build(wall).centerLine
        include(center.start)
        include(center.end)
    }
    for (room in document.rooms.values) include(room.anchor)
    for (floor in document.floors.values) include(floor.anchor)
    for (note in document.notes.values) {
        include(note.anchor)
        note.leader?.let(::include)
    }
    for (item in document.decorations.values) item.corners.forEach(::include)
    for (stair in document.stairs.values) stair.corners.forEach(::include)
    for (board in document.boards.values) board.vertices.forEach(::include)
    for (line in document.lines.values) line.vertices.forEach(::include)
    for (column in document.columns.values) include(column.center)
    for (dimension in document.dimensions.values) {
        val line = WallDimensionGeometry.layout(document, dimension)?.line
        if (line == null) include(dimension.position) else {
            include(line.start)
            include(line.end)
        }
    }
    if (minX == Double.POSITIVE_INFINITY) return Rect2(Vec2(-2500.0, -1800.0), Vec2(2500.0, 1800.0))
    return Rect2(Vec2(minX - 800.0, minY - 800.0), Vec2(maxX + 800.0, maxY + 800.0))
}
