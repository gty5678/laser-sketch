package com.example.boschlaser.shared.model

/** Semantic data only; render paths, selection, camera and previews are deliberately derived. */
data class SketchDocument(
    val formatVersion: Int = 1,
    /** Plan drawing scale denominator N in 1:N; independent of viewport zoom. */
    val drawingScale: Double = AnnotationStyle.DEFAULT_DRAWING_SCALE,
    /** Paper-space annotation sizes shared by dimensions, notes and room labels. */
    val annotationStyle: AnnotationStyle = AnnotationStyle(),
    val walls: Map<String, Wall> = emptyMap(),
    val openings: Map<String, Opening> = emptyMap(),
    val columns: Map<String, Column> = emptyMap(),
    val dimensions: Map<String, WallDimension> = emptyMap(),
    val decorations: Map<String, Decoration> = emptyMap(),
    val stairs: Map<String, Stair> = emptyMap(),
    val boards: Map<String, Board> = emptyMap(),
    val floors: Map<String, Floor> = emptyMap(),
    val rooms: Map<String, RoomLabel> = emptyMap(),
    val notes: Map<String, Note> = emptyMap(),
    val lines: Map<String, SketchLine> = emptyMap(),
) {
    val hasGeometry: Boolean
        get() = walls.isNotEmpty() || columns.isNotEmpty() || decorations.isNotEmpty() ||
            stairs.isNotEmpty() || boards.isNotEmpty() || floors.isNotEmpty() ||
            lines.isNotEmpty()

    init {
        require(formatVersion == 1)
        require(AnnotationStyle.validDrawingScale(drawingScale))
        require(rooms.all { (id, room) -> id == room.id })
        require(notes.all { (id, note) -> id == note.id })
        require(decorations.all { (id, item) -> id == item.id })
        require(stairs.all { (id, stair) -> id == stair.id })
        require(boards.all { (id, board) -> id == board.id })
        require(floors.all { (id, floor) -> id == floor.id })
        require(walls.all { (id, wall) -> id == wall.id })
        require(openings.all { (id, opening) -> id == opening.id && opening.hostWallId in walls })
        require(columns.all { (id, column) -> id == column.id })
        require(dimensions.all { (id, dimension) -> id == dimension.id &&
            dimension.first.exists(walls, openings, columns) && dimension.second.exists(walls, openings, columns) })
        require(lines.all { (id, line) -> id == line.id })
    }
}
