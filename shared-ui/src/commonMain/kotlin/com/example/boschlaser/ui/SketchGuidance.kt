package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.SketchPreview
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.editor.WallEditOperation

enum class SketchGuidanceKind {
    NONE,
    BOX_DEPENDENT,
    BOX_SELECTED,
    BOX_HINT,
    WALL_EDIT_TRIM_PICK_FIRST,
    WALL_EDIT_TRIM_PICK_SECOND,
    WALL_EDIT_TRIM_PREVIEW,
    WALL_EDIT_EXTEND_PICK_FIRST,
    WALL_EDIT_EXTEND_PICK_BOUNDARY,
    WALL_EDIT_EXTEND_PREVIEW,
    WALL_EDIT_PERPENDICULAR_PICK_REFERENCE,
    WALL_EDIT_PERPENDICULAR_PICK_MOVABLE,
    WALL_EDIT_PERPENDICULAR_PREVIEW,
    DIMENSION_LINEAR_PICK_FIRST,
    DIMENSION_LINEAR_PICK_SECOND,
    DIMENSION_LINEAR_PLACE,
    DIMENSION_ANGLE_PICK_FIRST,
    DIMENSION_ANGLE_PICK_SECOND,
    DIMENSION_ANGLE_PLACE,
    WALL_CHAIN,
    MEASURE_START,
    MEASURE_END,
    MEASURE_NEXT,
    SPLIT,
    DOOR,
    WINDOW,
    COLUMN,
    BOARD,
    FLOOR,
    STAIR,
    ROOM,
    NOTE,
    LINE,
}

data class SketchGuidance(
    val kind: SketchGuidanceKind,
    val selectedCount: Int = 0,
    val dependentCount: Int = 0,
)

/**
 * Derives the current short step from the existing editor state. Priority: box selection,
 * wall-edit session, then active tool; empty selection and plain panning intentionally show nothing.
 */
fun sketchGuidance(state: EditorState, boardFloor: Boolean = false): SketchGuidance {
    state.boxSelection?.let { box ->
        return when {
            box.dependent.isNotEmpty() -> SketchGuidance(SketchGuidanceKind.BOX_DEPENDENT, box.selected.size, box.dependent.size)
            box.selected.isNotEmpty() -> SketchGuidance(SketchGuidanceKind.BOX_SELECTED, box.selected.size)
            else -> SketchGuidance(SketchGuidanceKind.BOX_HINT)
        }
    }
    state.wallEditSession?.let { session ->
        val previewing = state.wallEditPreviewing && session.first != null
        val kind = when (session.operation) {
            WallEditOperation.TRIM -> when {
                session.first == null -> SketchGuidanceKind.WALL_EDIT_TRIM_PICK_FIRST
                previewing -> SketchGuidanceKind.WALL_EDIT_TRIM_PREVIEW
                else -> SketchGuidanceKind.WALL_EDIT_TRIM_PICK_SECOND
            }
            WallEditOperation.EXTEND -> when {
                session.first == null -> SketchGuidanceKind.WALL_EDIT_EXTEND_PICK_FIRST
                previewing -> SketchGuidanceKind.WALL_EDIT_EXTEND_PREVIEW
                else -> SketchGuidanceKind.WALL_EDIT_EXTEND_PICK_BOUNDARY
            }
            WallEditOperation.PERPENDICULAR -> when {
                session.first == null -> SketchGuidanceKind.WALL_EDIT_PERPENDICULAR_PICK_REFERENCE
                previewing -> SketchGuidanceKind.WALL_EDIT_PERPENDICULAR_PREVIEW
                else -> SketchGuidanceKind.WALL_EDIT_PERPENDICULAR_PICK_MOVABLE
            }
        }
        return SketchGuidance(kind)
    }
    if (state.tool == ToolType.DIMENSION) {
        val angular = state.angularDimension
        val preview = state.preview as? SketchPreview.Dimension
        val kind = when {
            preview != null -> if (angular) SketchGuidanceKind.DIMENSION_ANGLE_PLACE else SketchGuidanceKind.DIMENSION_LINEAR_PLACE
            state.dimensionFirst != null -> if (angular) SketchGuidanceKind.DIMENSION_ANGLE_PICK_SECOND
                else SketchGuidanceKind.DIMENSION_LINEAR_PICK_SECOND
            else -> if (angular) SketchGuidanceKind.DIMENSION_ANGLE_PICK_FIRST else SketchGuidanceKind.DIMENSION_LINEAR_PICK_FIRST
        }
        return SketchGuidance(kind)
    }
    val kind = when (state.tool) {
        ToolType.SELECT, ToolType.PAN -> SketchGuidanceKind.NONE
        ToolType.WALL -> SketchGuidanceKind.WALL_CHAIN
        ToolType.MEASURE -> when (val preview = state.preview as? SketchPreview.Measurement) {
            null -> SketchGuidanceKind.MEASURE_START
            else -> if (preview.complete) SketchGuidanceKind.MEASURE_NEXT else SketchGuidanceKind.MEASURE_END
        }
        ToolType.SPLIT -> SketchGuidanceKind.SPLIT
        ToolType.DOOR -> SketchGuidanceKind.DOOR
        ToolType.WINDOW -> SketchGuidanceKind.WINDOW
        ToolType.RECT_COLUMN, ToolType.CIRCLE_COLUMN -> SketchGuidanceKind.COLUMN
        ToolType.BOARD -> if (boardFloor) SketchGuidanceKind.FLOOR else SketchGuidanceKind.BOARD
        ToolType.STAIR -> SketchGuidanceKind.STAIR
        ToolType.ROOM -> SketchGuidanceKind.ROOM
        ToolType.NOTE -> SketchGuidanceKind.NOTE
        ToolType.LINE -> SketchGuidanceKind.LINE
        ToolType.DIMENSION -> SketchGuidanceKind.NONE
        ToolType.DECORATION -> SketchGuidanceKind.NONE
    }
    return SketchGuidance(kind)
}
