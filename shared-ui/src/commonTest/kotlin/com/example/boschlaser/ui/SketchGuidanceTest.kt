package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.*
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.WallDimension
import com.example.boschlaser.shared.model.WallFaceReference
import com.example.boschlaser.shared.model.WallFaceSide
import kotlin.test.Test
import kotlin.test.assertEquals

class SketchGuidanceTest {
    private val reference = WallFaceReference("a", WallFaceSide.CONTROL)
    private val otherReference = WallFaceReference("b", WallFaceSide.CONTROL)
    private val dimension = WallDimension("dim", reference, otherReference, Vec2(0.0, 0.0))

    @Test fun boxSelectionAndDependencyCountsTakePriorityOverTool() {
        val state = EditorState(tool = ToolType.DIMENSION, boxSelection = BoxSelection(
            selected = setOf(Selection.Wall("a"), Selection.Wall("b")),
            dependent = setOf(Selection.Opening("door")),
        ))
        val guidance = sketchGuidance(state)
        assertEquals(SketchGuidanceKind.BOX_DEPENDENT, guidance.kind)
        assertEquals(2, guidance.selectedCount)
        assertEquals(1, guidance.dependentCount)
        assertEquals(SketchGuidanceKind.BOX_SELECTED,
            sketchGuidance(state.copy(boxSelection = BoxSelection(selected = setOf(Selection.Wall("a"))))).kind)
        assertEquals(SketchGuidanceKind.BOX_HINT, sketchGuidance(state.copy(boxSelection = BoxSelection())).kind)
    }

    @Test fun wallEditToolStepsChangeWithOperationFirstPickAndPreview() {
        fun kind(session: WallEditSession, previewing: Boolean = false) =
            sketchGuidance(EditorState(tool = ToolType.SELECT, wallEditSession = session,
                wallEditPreviewing = previewing)).kind
        assertEquals(SketchGuidanceKind.WALL_EDIT_TRIM_PICK_FIRST, kind(WallEditSession(WallEditOperation.TRIM)))
        assertEquals(SketchGuidanceKind.WALL_EDIT_TRIM_PICK_SECOND,
            kind(WallEditSession(WallEditOperation.TRIM, WallEditPick("a", Vec2(0.0, 0.0)))))
        assertEquals(SketchGuidanceKind.WALL_EDIT_TRIM_PREVIEW,
            kind(WallEditSession(WallEditOperation.TRIM, WallEditPick("a", Vec2(0.0, 0.0))), previewing = true))
        assertEquals(SketchGuidanceKind.WALL_EDIT_EXTEND_PICK_FIRST, kind(WallEditSession(WallEditOperation.EXTEND)))
        assertEquals(SketchGuidanceKind.WALL_EDIT_EXTEND_PICK_BOUNDARY,
            kind(WallEditSession(WallEditOperation.EXTEND, WallEditPick("a", Vec2(0.0, 0.0)))))
        assertEquals(SketchGuidanceKind.WALL_EDIT_EXTEND_PREVIEW,
            kind(WallEditSession(WallEditOperation.EXTEND, WallEditPick("a", Vec2(0.0, 0.0))), previewing = true))
        assertEquals(SketchGuidanceKind.WALL_EDIT_PERPENDICULAR_PICK_REFERENCE,
            kind(WallEditSession(WallEditOperation.PERPENDICULAR)))
        assertEquals(SketchGuidanceKind.WALL_EDIT_PERPENDICULAR_PICK_MOVABLE,
            kind(WallEditSession(WallEditOperation.PERPENDICULAR, WallEditPick("a", Vec2(0.0, 0.0)))))
        assertEquals(SketchGuidanceKind.WALL_EDIT_PERPENDICULAR_PREVIEW,
            kind(WallEditSession(WallEditOperation.PERPENDICULAR, WallEditPick("a", Vec2(0.0, 0.0))), previewing = true))
    }

    @Test fun linearAndAngleDimensionStepsUsePreviewThenFirstReferenceThenNames() {
        val base = EditorState(tool = ToolType.DIMENSION)
        assertEquals(SketchGuidanceKind.DIMENSION_LINEAR_PICK_FIRST, sketchGuidance(base).kind)
        assertEquals(SketchGuidanceKind.DIMENSION_LINEAR_PICK_SECOND,
            sketchGuidance(base.copy(dimensionFirst = reference)).kind)
        assertEquals(SketchGuidanceKind.DIMENSION_LINEAR_PLACE,
            sketchGuidance(base.copy(dimensionFirst = reference,
                preview = SketchPreview.Dimension(dimension))).kind)
        val angle = base.copy(angularDimension = true)
        assertEquals(SketchGuidanceKind.DIMENSION_ANGLE_PICK_FIRST, sketchGuidance(angle).kind)
        assertEquals(SketchGuidanceKind.DIMENSION_ANGLE_PICK_SECOND,
            sketchGuidance(angle.copy(dimensionFirst = reference)).kind)
        assertEquals(SketchGuidanceKind.DIMENSION_ANGLE_PLACE,
            sketchGuidance(angle.copy(dimensionFirst = reference,
                preview = SketchPreview.Dimension(dimension))).kind)
    }

    @Test fun toolsShowTheirOwnStepsAndMeasureDistanceFollowsItsStage() {
        assertEquals(SketchGuidanceKind.MEASURE_START, sketchGuidance(EditorState(tool = ToolType.MEASURE)).kind)
        val incomplete = SketchPreview.Measurement(com.example.boschlaser.shared.geometry.Segment2(
            Vec2(0.0, 0.0), Vec2(1000.0, 0.0)), complete = false)
        val complete = incomplete.copy(complete = true)
        assertEquals(SketchGuidanceKind.MEASURE_END,
            sketchGuidance(EditorState(tool = ToolType.MEASURE, preview = incomplete)).kind)
        assertEquals(SketchGuidanceKind.MEASURE_NEXT,
            sketchGuidance(EditorState(tool = ToolType.MEASURE, preview = complete)).kind)
        val expected = mapOf(
            ToolType.SPLIT to SketchGuidanceKind.SPLIT,
            ToolType.DOOR to SketchGuidanceKind.DOOR,
            ToolType.WINDOW to SketchGuidanceKind.WINDOW,
            ToolType.LINE to SketchGuidanceKind.LINE,
            ToolType.WALL to SketchGuidanceKind.WALL_CHAIN,
            ToolType.RECT_COLUMN to SketchGuidanceKind.COLUMN,
            ToolType.BOARD to SketchGuidanceKind.BOARD,
            ToolType.STAIR to SketchGuidanceKind.STAIR,
            ToolType.ROOM to SketchGuidanceKind.ROOM,
            ToolType.NOTE to SketchGuidanceKind.NOTE,
        )
        for ((tool, kind) in expected) assertEquals(kind, sketchGuidance(EditorState(tool = tool)).kind, tool.name)
        assertEquals(SketchGuidanceKind.FLOOR, sketchGuidance(EditorState(tool = ToolType.BOARD), boardFloor = true).kind)
    }

    @Test fun emptySelectionAndPlainPanShowNoPersistentLongExplanation() {
        assertEquals(SketchGuidanceKind.NONE, sketchGuidance(EditorState()).kind)
        assertEquals(SketchGuidanceKind.NONE, sketchGuidance(EditorState(selection = Selection.Wall("a"))).kind)
        assertEquals(SketchGuidanceKind.NONE, sketchGuidance(EditorState(tool = ToolType.PAN)).kind)
    }
}
