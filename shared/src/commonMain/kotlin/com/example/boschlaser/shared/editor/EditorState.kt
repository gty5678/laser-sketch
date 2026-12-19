package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.geometry.Segment2
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Column as SketchColumn
import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.LineStyle
import com.example.boschlaser.shared.model.WallAlignment

enum class ToolType { SELECT, PAN, WALL, RECT_COLUMN, CIRCLE_COLUMN, DOOR, WINDOW, MEASURE, SPLIT, DIMENSION, BOARD, STAIR, DECORATION, ROOM, NOTE, LINE }
sealed interface Selection {
    val id: String
    data class Wall(override val id: String) : Selection
    data class Column(override val id: String) : Selection
    data class Opening(override val id: String) : Selection
    data class Dimension(override val id: String) : Selection
    data class Decoration(override val id: String) : Selection
    data class Stair(override val id: String) : Selection
    data class Board(override val id: String) : Selection
    data class Floor(override val id: String) : Selection
    data class Note(override val id: String) : Selection
    data class Line(override val id: String) : Selection
}
sealed interface SketchPreview {
    data class Decoration(val decoration: com.example.boschlaser.shared.model.Decoration) : SketchPreview
    data class Stair(val stair: com.example.boschlaser.shared.model.Stair) : SketchPreview
    data class Board(val vertices: List<Vec2>) : SketchPreview
    data class Measurement(val line: Segment2, val complete: Boolean = false) : SketchPreview
    data class Wall(val line: Segment2) : SketchPreview
    data class Column(val column: SketchColumn) : SketchPreview
    data class Dimension(val dimension: com.example.boschlaser.shared.model.WallDimension) : SketchPreview
    data class Note(val anchor: Vec2, val leader: Vec2? = null) : SketchPreview
    data class Line(val vertices: List<Vec2>, val closed: Boolean = false,
        val purpose: LinePurpose = LinePurpose.PLAN,
        val lineStyle: LineStyle = purpose.defaultLineStyle,
        val shape: LineShape = LineShape.POLYGON) : SketchPreview
}
sealed interface SelectionGestureTarget {
    data object Pan : SelectionGestureTarget
    data class WallEndpoint(val id: String, val start: Boolean) : SelectionGestureTarget
    data class WallBody(val id: String) : SelectionGestureTarget
    data class Column(val id: String) : SelectionGestureTarget
    data class ColumnRotation(val id: String) : SelectionGestureTarget
    data class Opening(val id: String) : SelectionGestureTarget
    data class Dimension(val id: String) : SelectionGestureTarget
    data class BoardEdge(val id: String, val index: Int) : SelectionGestureTarget
    data class BoardVertex(val id: String, val index: Int) : SelectionGestureTarget
    data class StairEndpoint(val id: String, val start: Boolean) : SelectionGestureTarget
    data class Decoration(val id: String) : SelectionGestureTarget
    data class DecorationRotation(val id: String) : SelectionGestureTarget
    data class Stair(val id: String) : SelectionGestureTarget
    data class Room(val id: String) : SelectionGestureTarget
    data class Board(val id: String) : SelectionGestureTarget
    data class Note(val id: String) : SelectionGestureTarget
    data class NoteLeader(val id: String) : SelectionGestureTarget
    data class Line(val id: String) : SelectionGestureTarget
    data class LineVertex(val id: String, val index: Int) : SelectionGestureTarget
    data class LineEdge(val id: String, val index: Int) : SelectionGestureTarget
    data class FaceDimension(val dimension: com.example.boschlaser.shared.model.WallDimension) : SelectionGestureTarget
}

/** Stable target and last pointer positions belong to the editor, never a platform View. */
data class SelectionGesture(
    val target: SelectionGestureTarget,
    val lastWorld: Vec2,
    val lastScreen: Vec2,
    val startWorld: Vec2 = lastWorld,
    val selectOnTap: Boolean = false,
    val tapSelection: Selection? = null,
    val tapRoomId: String? = null,
    /** Enlarged editable-dimension fallback: tap opens input, dragging or navigation pans instead. */
    val tapFaceDimension: com.example.boschlaser.shared.model.WallDimension? = null,
)

data class DimensionGesture(val startScreen: Vec2, val lastScreen: Vec2, val startWorld: Vec2, val previewBefore: SketchPreview.Dimension?,
    val movingDimension: Boolean = false, val dimensionMoved: Boolean = false)

data class EditorState(
    val tool: ToolType = ToolType.SELECT,
    val selection: Selection? = null,
    val boxSelection: BoxSelection? = null,
    val preview: SketchPreview? = null,
    val snap: SnapResult? = null,
    val wallAnchor: Vec2? = null,
    val wallChainStarts: List<Vec2> = emptyList(),
    val stairAnchor: Vec2? = null,
    val boardPoints: List<Vec2> = emptyList(),
    val selectedBoardVertex: Int? = null,
    val linePoints: List<Vec2> = emptyList(),
    val linePending: Vec2? = null,
    val selectedLineVertex: Int? = null,
    val magnifierTarget: Vec2? = null,
    val dragging: Boolean = false,
    val selectionGesture: SelectionGesture? = null,
    val wallEditSession: WallEditSession? = null,
    val wallEditRemovedParts: List<Segment2> = emptyList(),
    val wallEditPreviewing: Boolean = false,
    val angularDimension: Boolean = false,
    val dimensionFirst: com.example.boschlaser.shared.model.DimensionReference? = null,
    val dimensionGesture: DimensionGesture? = null,
    val selectedRoomId: String? = null,
    val failedFloorTap: Vec2? = null,
    val removedFloorAnchors: List<Vec2> = emptyList(),
) {
    val openFloorAnchors: List<Vec2>
        get() = failedFloorTap?.let { (removedFloorAnchors + it).distinct() } ?: removedFloorAnchors
}

data class PlacementSettings(
    val wallThickness: Double = 240.0,
    val alignment: WallAlignment = WallAlignment.CENTER,
    val doorWidth: Double = 900.0,
    val windowWidth: Double = 1200.0,
    val doorStyle: com.example.boschlaser.shared.model.DoorStyle = com.example.boschlaser.shared.model.DoorStyle.SINGLE,
    val columnWidth: Double = 400.0,
    val columnDepth: Double = 400.0,
    val columnRotation: Double = 0.0,
    val columnFill: com.example.boschlaser.shared.model.ColumnFill = com.example.boschlaser.shared.model.ColumnFill.BLACK,
    val wallFill: com.example.boschlaser.shared.model.WallFill = com.example.boschlaser.shared.model.WallFill.BLANK,
    val decoration: com.example.boschlaser.shared.model.Decoration = com.example.boschlaser.shared.model.Decoration("placement"),
    val stair: com.example.boschlaser.shared.model.Stair = com.example.boschlaser.shared.model.Stair("placement"),
    val boardShape: com.example.boschlaser.shared.model.BoardShape = com.example.boschlaser.shared.model.BoardShape.RECTANGLE,
    val boardFloor: Boolean = false,
    val boardFill: com.example.boschlaser.shared.model.BoardFill = com.example.boschlaser.shared.model.BoardFill.WHITE,
    val floorFill: com.example.boschlaser.shared.model.BoardFill = com.example.boschlaser.shared.model.BoardFill.WOOD,
    val ceilingShape: LineShape = LineShape.POLYGON,
) {
    init {
        require(columnWidth.isFinite() && columnWidth >= 50.0)
        require(columnDepth.isFinite() && columnDepth >= 50.0)
        require(columnRotation.isFinite())
        require(wallThickness.isFinite() && wallThickness in 50.0..1000.0)
        require(doorWidth.isFinite() && doorWidth in 100.0..5000.0)
        require(windowWidth.isFinite() && windowWidth in 100.0..5000.0)
    }
}
