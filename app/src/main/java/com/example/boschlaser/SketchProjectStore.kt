package com.example.boschlaser

import java.util.UUID

data class SketchPoint(val x: Float, val y: Float)

enum class SketchWallControlLine { CENTER, INNER, OUTER }

data class SketchWall(
    val id: String = UUID.randomUUID().toString(),
    val start: SketchPoint,
    val end: SketchPoint,
    val thickness: Float = 240f,
    val measuredLength: Float? = null,
    val controlLine: SketchWallControlLine = SketchWallControlLine.CENTER,
    val fill: com.example.boschlaser.shared.model.WallFill = com.example.boschlaser.shared.model.WallFill.BLANK,
    val height: Double = 2800.0,
)

enum class SketchColumnType { RECTANGLE, CIRCLE }

data class SketchColumn(
    val id: String = UUID.randomUUID().toString(),
    val type: SketchColumnType,
    val center: SketchPoint,
    val width: Float = 400f,
    val depth: Float = 400f,
    val rotationDegrees: Float = 0f,
    val fill: com.example.boschlaser.shared.model.ColumnFill = com.example.boschlaser.shared.model.ColumnFill.BLACK,
)

enum class SketchOpeningType { DOOR, WINDOW }

data class SketchOpening(
    val id: String = UUID.randomUUID().toString(),
    val type: SketchOpeningType,
    val wallId: String,
    val position: Float,
    val width: Float = if (type == SketchOpeningType.DOOR) 900f else 1200f,
    val flipped: Boolean = false,
    val hingeFlipped: Boolean = false,
    val doorStyle: com.example.boschlaser.shared.model.DoorStyle = com.example.boschlaser.shared.model.DoorStyle.SINGLE,
    val height: Double = if (type == SketchOpeningType.DOOR) 2200.0 else 800.0,
    val sillHeight: Double = if (type == SketchOpeningType.DOOR) 0.0 else 800.0,
)

data class SketchState(
    val decorations: List<com.example.boschlaser.shared.model.Decoration> = emptyList(),
    val stairs: List<com.example.boschlaser.shared.model.Stair> = emptyList(),
    val boards: List<com.example.boschlaser.shared.model.Board> = emptyList(),
    val floors: List<com.example.boschlaser.shared.model.Floor> = emptyList(),
    val rooms: List<com.example.boschlaser.shared.model.RoomLabel> = emptyList(),
    val walls: List<SketchWall> = emptyList(),
    val columns: List<SketchColumn> = emptyList(),
    val openings: List<SketchOpening> = emptyList(),
)

data class SketchProjectSummary(val id: String, val name: String, val updatedAt: Long)
