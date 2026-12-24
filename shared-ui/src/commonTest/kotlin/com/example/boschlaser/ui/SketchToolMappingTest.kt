package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.BoxSelection
import com.example.boschlaser.shared.editor.DimensionGesture
import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.SelectionGesture
import com.example.boschlaser.shared.editor.SelectionGestureTarget
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.editor.SketchPreview
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.editor.WallEditOperation
import com.example.boschlaser.shared.editor.WallEditSession
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Board
import com.example.boschlaser.shared.model.BoardFill
import com.example.boschlaser.shared.model.BoardShape
import com.example.boschlaser.shared.model.CircularColumn
import com.example.boschlaser.shared.model.Decoration
import com.example.boschlaser.shared.model.DoorStyle
import com.example.boschlaser.shared.model.Floor
import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.Note
import com.example.boschlaser.shared.model.Opening
import com.example.boschlaser.shared.model.OpeningType
import com.example.boschlaser.shared.model.RectColumn
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.SketchLine
import com.example.boschlaser.shared.model.Stair
import com.example.boschlaser.shared.model.StairDirection
import com.example.boschlaser.shared.model.StairShape
import com.example.boschlaser.shared.model.RoomLabel
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.model.WallFaceReference
import com.example.boschlaser.shared.model.WallFaceSide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SketchToolMappingTest {
    private val quad = listOf(Vec2(0.0, 0.0), Vec2(2000.0, 0.0), Vec2(2000.0, 2000.0), Vec2(0.0, 2000.0))
    private val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(2000.0, 0.0), 240.0)
    private val door = Opening("door", "wall", 900.0, 900.0, OpeningType.DOOR)
    private val window = Opening("window", "wall", 1300.0, 600.0, OpeningType.WINDOW)
    private val document = SketchDocument(
        walls = mapOf(wall.id to wall),
        openings = mapOf(door.id to door, window.id to window),
        columns = mapOf(
            "rect" to RectColumn("rect", Vec2(500.0, 500.0), 400.0, 400.0),
            "circle" to CircularColumn("circle", Vec2(1000.0, 500.0), 400.0),
        ),
        stairs = mapOf("stair" to Stair("stair")),
        boards = mapOf("board" to Board("board", quad, BoardFill.WOOD, BoardShape.POLYGON)),
        floors = mapOf("floor" to Floor("floor", Vec2(500.0, 500.0), BoardFill.GRID)),
        lines = mapOf("ceiling" to SketchLine("ceiling", quad, closed = true,
            purpose = LinePurpose.CEILING_PROJECTION, shape = LineShape.POLYGON)),
        notes = mapOf("note" to Note("note", "Text", Vec2(200.0, 200.0))),
        decorations = mapOf("decoration" to Decoration("decoration")),
    )

    @Test fun everyToolAndSubmodeMapsToAUniqueReachableCommand() {
        val cases = mapOf(
            ToolType.SELECT to SketchUiCommand.MODE_SELECT,
            ToolType.PAN to SketchUiCommand.MODE_PAN,
            ToolType.WALL to SketchUiCommand.MAIN_WALL,
            ToolType.RECT_COLUMN to SketchUiCommand.TOOL_RECT_COLUMN,
            ToolType.CIRCLE_COLUMN to SketchUiCommand.TOOL_CIRCLE_COLUMN,
            ToolType.DOOR to SketchUiCommand.MAIN_DOOR,
            ToolType.WINDOW to SketchUiCommand.MAIN_WINDOW,
            ToolType.MEASURE to SketchUiCommand.MODE_MEASURE,
            ToolType.SPLIT to SketchUiCommand.MODE_SPLIT,
            ToolType.DIMENSION to SketchUiCommand.MAIN_DIMENSION,
            ToolType.BOARD to SketchUiCommand.TOOL_BOARD,
            ToolType.STAIR to SketchUiCommand.TOOL_STAIR,
            ToolType.DECORATION to SketchUiCommand.TOOL_DECORATION,
            ToolType.ROOM to SketchUiCommand.TOOL_ROOM,
            ToolType.NOTE to SketchUiCommand.TOOL_NOTE,
            ToolType.LINE to SketchUiCommand.TOOL_CEILING,
        )
        val editors = mutableMapOf<ToolType, SketchEditor>()
        for ((tool, command) in cases) {
            val editor = SketchEditor(document)
            editor.setTool(tool)
            editors[tool] = editor
            val state = editor.state
            assertEquals(command, sketchActiveCommand(state), tool.name)
            val top = sketchTopModeModel(state)
            assertEquals(command, top.active)
            val main = sketchMainToolbarModel(state)
            assertEquals(5, main.items.size)
            val selectedMain = main.items.filter { it.selected }
            if (command == SketchUiCommand.TOOL_ANGLE) {
                assertTrue(main.toolsSelected)
            } else if (tool == ToolType.SELECT) {
                assertEquals(1, selectedMain.size)
                assertEquals(SketchUiCommand.MAIN_SELECT, selectedMain.single().command)
                assertFalse(main.toolsSelected)
            } else if (command in setOf(SketchUiCommand.MAIN_WALL,
                    SketchUiCommand.MAIN_DOOR, SketchUiCommand.MAIN_WINDOW, SketchUiCommand.MAIN_DIMENSION)) {
                assertEquals(1, selectedMain.size)
                assertEquals(command, selectedMain.single().command)
                assertFalse(main.toolsSelected)
            } else if (command in setOf(SketchUiCommand.MODE_PAN, SketchUiCommand.MODE_MEASURE)) {
                assertTrue(selectedMain.isEmpty())
                assertFalse(main.toolsSelected)
            } else if (tool == ToolType.DECORATION) {
                assertTrue(selectedMain.isEmpty())
                assertFalse(main.toolsSelected)
            } else {
                assertTrue(selectedMain.isEmpty())
                assertTrue(main.toolsSelected, tool.name)
            }
            val tools = sketchToolsMenuModel(state)
            val allItems = tools.groups.flatMap { it.items }
            assertTrue(allItems.all { it.command != SketchUiCommand.TOOL_DECORATION })
            assertEquals(allItems.size, allItems.map { it.command }.toSet().size)
            if (command in allItems.map { it.command }) {
                assertEquals(command, allItems.single { it.selected }.command)
            }
        }
        val floor = SketchEditor(document).apply { setTool(ToolType.BOARD); placement = placement.copy(boardFloor = true) }
        assertEquals(SketchUiCommand.TOOL_FLOOR, sketchActiveCommand(floor.state, boardFloor = true))
        assertTrue(sketchMainToolbarModel(floor.state, boardFloor = true).toolsSelected)
        val angle = SketchEditor(document).apply { setTool(ToolType.DIMENSION); setAngularDimension(true) }
        assertEquals(SketchUiCommand.TOOL_ANGLE, sketchActiveCommand(angle.state))
        assertEquals(SketchUiCommand.MODE_SELECT, sketchActiveCommand(EditorState()))
        // Main toolbar has stable unique command IDs and the required six entries.
        val mainCommands = sketchMainToolbarModel(EditorState()).items.map { it.command } + SketchUiCommand.MAIN_TOOLS
        assertEquals(listOf(SketchUiCommand.MAIN_SELECT, SketchUiCommand.MAIN_WALL, SketchUiCommand.MAIN_DOOR,
            SketchUiCommand.MAIN_WINDOW, SketchUiCommand.MAIN_DIMENSION, SketchUiCommand.MAIN_TOOLS), mainCommands)
        assertEquals(mainCommands.size, mainCommands.toSet().size)
        // All required mode-menu entries are present exactly once.
        val modeCommands = sketchTopModeModel(EditorState()).menuItems.map { it.command }
        assertEquals(modeCommands.size, modeCommands.toSet().size)
        assertEquals(listOf(SketchUiCommand.MODE_SELECT, SketchUiCommand.MODE_PAN,
            SketchUiCommand.MODE_BOX_SELECT, SketchUiCommand.MODE_MEASURE), modeCommands)
        // Tool groups contain every required extension entry once, including both column shapes.
        val tools = sketchToolsMenuModel(EditorState())
        assertEquals(listOf("wall_edit", "building", "spaces", "projection", "annotation"), tools.groups.map { it.id })
        val wallTools = listOf(SketchUiCommand.MODE_TRIM, SketchUiCommand.MODE_EXTEND,
            SketchUiCommand.MODE_PERPENDICULAR, SketchUiCommand.MODE_SPLIT)
        assertEquals(wallTools, tools.groups.first().items.map { it.command })
        for (command in wallTools) {
            val state = when (command) {
                SketchUiCommand.MODE_SPLIT -> EditorState(tool = ToolType.SPLIT)
                else -> EditorState(wallEditSession = WallEditSession(
                    WallEditOperation.valueOf(command.name.removePrefix("MODE_"))))
            }
            assertEquals(command, sketchTopModeModel(state).active)
            assertTrue(sketchMainToolbarModel(state).toolsSelected)
            assertFalse(sketchMainToolbarModel(state).items.any { it.selected })
            assertEquals(command, sketchToolsMenuModel(state).groups.flatMap { it.items }.single { it.selected }.command)
        }
        val allTools = tools.groups.flatMap { it.items }.map { it.command }
        for (command in listOf(SketchUiCommand.TOOL_RECT_COLUMN, SketchUiCommand.TOOL_CIRCLE_COLUMN,
            SketchUiCommand.TOOL_BOARD, SketchUiCommand.TOOL_STAIR, SketchUiCommand.TOOL_ROOM,
            SketchUiCommand.TOOL_FLOOR, SketchUiCommand.TOOL_CEILING, SketchUiCommand.TOOL_NOTE,
            SketchUiCommand.TOOL_ANGLE)) {
            assertTrue(command in allTools, command.name)
        }
        assertEquals(allTools.size, allTools.toSet().size)
        for (editor in editors.values) assertFalse(editor.canUndo)
    }

    @Test fun wallEditBoxAndDragStatesAreDerivedFromRealEditorState() {
        assertEquals(SketchUiCommand.MODE_TRIM, sketchActiveCommand(EditorState(tool = ToolType.SELECT,
            wallEditSession = WallEditSession(WallEditOperation.TRIM))))
        assertEquals(SketchUiCommand.MODE_EXTEND, sketchActiveCommand(EditorState(tool = ToolType.SELECT,
            wallEditSession = WallEditSession(WallEditOperation.EXTEND))))
        assertEquals(SketchUiCommand.MODE_PERPENDICULAR, sketchActiveCommand(EditorState(tool = ToolType.SELECT,
            wallEditSession = WallEditSession(WallEditOperation.PERPENDICULAR))))
        val editModel = sketchTopModeModel(EditorState(wallEditSession = WallEditSession(WallEditOperation.TRIM)))
        assertEquals(SketchUiCommand.MODE_TRIM, editModel.active)
        assertFalse(editModel.menuItems.any { it.selected })

        val boxState = EditorState(tool = ToolType.SELECT, boxSelection = BoxSelection())
        assertEquals(SketchUiCommand.MODE_BOX_SELECT, sketchActiveCommand(boxState))
        val emptyBox = sketchContextRowModel(boxState, document)
        assertEquals(SketchContextKind.BOX_SELECT, emptyBox.kind)
        assertTrue(emptyBox.visible && !emptyBox.quickRow && emptyBox.finishVisible && emptyBox.exitOnly)
        assertFalse(emptyBox.has(SketchContextActionId.DELETE))
        val resultBox = sketchContextRowModel(boxState.copy(boxSelection = BoxSelection(
            selected = setOf(Selection.Wall("wall")),
            dependent = setOf(Selection.Opening("door")))),
            document)
        assertEquals(SketchContextActionId.DELETE, resultBox.floatingDeleteId)
        assertFalse(resultBox.has(SketchContextActionId.DELETE))
        assertNull(emptyBox.floatingDeleteId)
        assertEquals(SketchGuidanceKind.BOX_DEPENDENT, sketchGuidance(boxState.copy(boxSelection = resultBox.let {
            BoxSelection(selected = setOf(Selection.Wall("wall")), dependent = setOf(Selection.Opening("door")))
        })).kind)

        val editContext = sketchContextRowModel(EditorState(wallEditSession = WallEditSession(WallEditOperation.TRIM)), document)
        assertEquals(SketchContextKind.WALL_EDIT, editContext.kind)
        assertTrue(editContext.finishVisible && editContext.exitOnly)
        assertTrue(editContext.actions.none { it.id == SketchContextActionId.DELETE || it.id == SketchContextActionId.PROPERTIES })

        val dragging = sketchContextRowModel(EditorState(tool = ToolType.SELECT,
            selection = Selection.Wall("wall"), dragging = true), document)
        assertEquals(SketchContextKind.DRAGGING, dragging.kind)
        assertFalse(dragging.visible)
        assertTrue(dragging.detailSuppressed)
        assertTrue(dragging.actions.isEmpty())
        // A simple press/tap without threshold keeps the quick row and has no drag suppression.
        val pressed = sketchContextRowModel(EditorState(tool = ToolType.SELECT,
            selection = Selection.Wall("wall"), dragging = false), document)
        assertEquals(SketchContextKind.QUICK_WALL, pressed.kind)
        assertTrue(pressed.visible && pressed.quickRow && !pressed.detailSuppressed)
    }

    @Test fun quickRowsCoverEmptySingleSelectionVertexAndEveryObjectType() {
        val empty = sketchContextRowModel(EditorState(), document)
        assertEquals(SketchContextKind.NONE, empty.kind)
        assertFalse(empty.visible)
        assertFalse(empty.quickRow)
        assertTrue(empty.actions.isEmpty())
        assertFalse(empty.finishVisible)

        fun quick(selection: Selection, vertex: Int? = null) = sketchContextRowModel(
            EditorState(tool = ToolType.SELECT, selection = selection, selectedBoardVertex = vertex), document)

        val wall = quick(Selection.Wall("wall"))
        assertEquals(SketchContextKind.QUICK_WALL, wall.kind)
        assertEquals(setOf(SketchContextActionId.WALL_THICKNESS, SketchContextActionId.WALL_CONTROL_LINE,
            SketchContextActionId.STRAIGHTEN, SketchContextActionId.PROPERTIES),
            wall.actions.map { it.id }.toSet())
        assertEquals(wall.actions.size, wall.actions.map { it.id }.toSet().size)
        assertEquals(SketchContextActionId.DELETE, wall.floatingDeleteId)

        val door = quick(Selection.Opening("door"))
        assertEquals(SketchContextKind.QUICK_DOOR, door.kind)
        val doorIds = door.actions.map { it.id }
        assertTrue(doorIds.containsAll(listOf(SketchContextActionId.WIDTH, SketchContextActionId.DOOR_STYLE,
            SketchContextActionId.FLIP_HINGE, SketchContextActionId.FLIP_SIDE, SketchContextActionId.PROPERTIES)))
        assertTrue(door.showProperties)
        assertEquals(SketchContextActionId.DELETE, door.floatingDeleteId)
        assertFalse(doorIds.contains(SketchContextActionId.DELETE))
        assertFalse(doorIds.contains(SketchContextActionId.OBJECT_MENU))
        assertEquals(doorIds.size, doorIds.toSet().size)
        assertEquals(DoorStyle.SINGLE, document.openings.getValue("door").doorStyle)

        val window = quick(Selection.Opening("window"))
        assertEquals(SketchContextKind.QUICK_WINDOW, window.kind)
        assertEquals(setOf(SketchContextActionId.WIDTH, SketchContextActionId.PROPERTIES), window.actions.map { it.id }.toSet())
        assertEquals(SketchContextActionId.DELETE, window.floatingDeleteId)
        assertFalse(window.has(SketchContextActionId.DOOR_STYLE))
        assertFalse(window.has(SketchContextActionId.FLIP_HINGE))
        assertFalse(window.has(SketchContextActionId.FLIP_SIDE))

        val stair = quick(Selection.Stair("stair"))
        assertEquals(setOf(SketchContextActionId.STRAIGHTEN, SketchContextActionId.PROPERTIES), stair.actions.map { it.id }.toSet())
        val column = quick(Selection.Column("rect"))
        assertTrue(column.has(SketchContextActionId.COLUMN_ANGLE))
        assertEquals(setOf(SketchContextActionId.COLUMN_SIZE, SketchContextActionId.COLUMN_ANGLE,
            SketchContextActionId.COLUMN_FILL, SketchContextActionId.PROPERTIES), column.actions.map { it.id }.toSet())
        val round = quick(Selection.Column("circle"))
        assertFalse(round.has(SketchContextActionId.COLUMN_ANGLE))
        val board = quick(Selection.Board("board"))
        assertTrue(board.actions.map { it.id }.containsAll(listOf(SketchContextActionId.BOARD_SHAPE_RECT,
            SketchContextActionId.BOARD_SHAPE_POLYGON, SketchContextActionId.BOARD_SHAPE_CIRCLE,
            SketchContextActionId.BOARD_FILL, SketchContextActionId.PROPERTIES)))
        assertEquals(SketchContextKind.QUICK_FLOOR, quick(Selection.Floor("floor")).kind)
        assertEquals(SketchContextKind.QUICK_LINE, quick(Selection.Line("ceiling")).kind)
        assertEquals(SketchContextKind.QUICK_NOTE, quick(Selection.Note("note")).kind)
        assertEquals(SketchContextKind.QUICK_DECORATION, quick(Selection.Decoration("decoration")).kind)
        val dimension = quick(Selection.Dimension("dimension"))
        assertEquals(SketchContextKind.QUICK_DIMENSION, dimension.kind)
        assertFalse(dimension.showProperties)
        assertTrue(dimension.quickRow)
        assertFalse(dimension.hasContextRow)
        for (model in listOf(wall, door, window, stair, column, round, board, dimension,
            quick(Selection.Floor("floor")), quick(Selection.Line("ceiling")),
            quick(Selection.Note("note")), quick(Selection.Decoration("decoration")))) {
            assertEquals(SketchContextActionId.DELETE, model.floatingDeleteId, model.kind.name)
            assertFalse(model.has(SketchContextActionId.DELETE))
            assertFalse(model.has(SketchContextActionId.OBJECT_MENU))
        }

        // Selected polygon vertex shows vertex deletion and moves whole deletion to the object menu.
        val vertex = quick(Selection.Board("board"), vertex = 1)
        assertEquals(SketchContextKind.QUICK_VERTEX, vertex.kind)
        assertEquals(SketchContextActionId.DELETE_VERTEX, vertex.floatingDeleteId)
        assertFalse(vertex.has(SketchContextActionId.DELETE_VERTEX))
        assertTrue(vertex.has(SketchContextActionId.OBJECT_MENU))
        assertTrue(vertex.deleteInObjectMenu)
        assertFalse(vertex.actions.any { it.id == SketchContextActionId.DELETE })
        assertTrue(vertex.deleteEnabled)
    }

    @Test fun parameterRowsUseTheDocumentedFirstLayerActionsAndExitSemantics() {
        fun model(tool: ToolType, boardFloor: Boolean = false, angular: Boolean = false) =
            sketchContextRowModel(EditorState(tool = tool, angularDimension = angular), document, boardFloor)

        val wall = model(ToolType.WALL)
        assertEquals(SketchContextKind.PARAM_WALL, wall.kind)
        assertEquals(setOf(SketchContextActionId.WALL_CONTINUOUS, SketchContextActionId.WALL_THICKNESS,
            SketchContextActionId.WALL_CONTROL_LINE, SketchContextActionId.WALL_FILL, SketchContextActionId.FINISH),
            wall.actions.map { it.id }.toSet())
        assertTrue(wall.finishVisible && !wall.exitOnly)

        val column = model(ToolType.RECT_COLUMN)
        assertTrue(column.has(SketchContextActionId.COLUMN_SHAPE_SQUARE))
        assertTrue(column.has(SketchContextActionId.COLUMN_ANGLE))
        assertFalse(column.isSelected(SketchContextActionId.COLUMN_SHAPE_ROUND))
        val round = model(ToolType.CIRCLE_COLUMN)
        assertTrue(round.isSelected(SketchContextActionId.COLUMN_SHAPE_ROUND))
        assertFalse(round.has(SketchContextActionId.COLUMN_ANGLE))

        val door = model(ToolType.DOOR)
        assertTrue(door.has(SketchContextActionId.WIDTH) && door.has(SketchContextActionId.DOOR_STYLE))
        assertFalse(door.has(SketchContextActionId.FLIP_HINGE))
        val window = model(ToolType.WINDOW)
        assertTrue(window.has(SketchContextActionId.WIDTH) && !window.has(SketchContextActionId.DOOR_STYLE))

        val board = model(ToolType.BOARD)
        assertEquals(SketchContextKind.PARAM_BOARD, board.kind)
        assertTrue(board.has(SketchContextActionId.BOARD_FILL))
        val floor = model(ToolType.BOARD, boardFloor = true)
        assertEquals(SketchContextKind.PARAM_FLOOR, floor.kind)
        assertFalse(floor.has(SketchContextActionId.BOARD_SHAPE_RECT))
        assertTrue(floor.has(SketchContextActionId.FLOOR_FILL))
        assertEquals(SketchContextKind.PARAM_STAIR, model(ToolType.STAIR).kind)
        val ceiling = model(ToolType.LINE)
        assertTrue(ceiling.has(SketchContextActionId.CEILING_SHAPE_RECT) &&
            ceiling.has(SketchContextActionId.CEILING_SHAPE_POLYGON) &&
            ceiling.has(SketchContextActionId.CEILING_SHAPE_CIRCLE))

        val linear = model(ToolType.DIMENSION)
        assertEquals(SketchContextKind.PARAM_DIMENSION, linear.kind)
        assertTrue(linear.isSelected(SketchContextActionId.DIMENSION_LINEAR))
        assertTrue(linear.finishVisible && linear.exitOnly)
        val angle = model(ToolType.DIMENSION, angular = true)
        assertTrue(angle.isSelected(SketchContextActionId.DIMENSION_ANGLE))
        val split = model(ToolType.SPLIT)
        assertTrue(split.finishVisible && !split.exitOnly)
        for (tool in listOf(ToolType.PAN, ToolType.MEASURE,
            ToolType.ROOM, ToolType.NOTE, ToolType.SELECT)) {
            val m = model(tool)
            if (tool == ToolType.SELECT) assertFalse(m.visible)
            else {
                assertTrue(m.finishVisible)
                assertTrue(m.exitOnly, tool.name)
            }
        }
        // Empty box/wall edit have no floating quick row; finish is fixed in the parameter row.
        val box = sketchContextRowModel(EditorState(tool = ToolType.SELECT, boxSelection = BoxSelection()), document)
        assertTrue(box.finishVisible && box.exitOnly)
    }

    @Test fun snapFlagsStayIndependentAndMenuMappingNeverWritesDocumentOrHistory() {
        val a = sketchSnapModel(gridEnabled = true, detachMultiWayEndpoints = true)
        assertEquals(SketchSnapModel(true, false), a)
        val b = sketchSnapModel(gridEnabled = false, detachMultiWayEndpoints = true)
        assertEquals(SketchSnapModel(false, false), b)
        val c = sketchSnapModel(gridEnabled = false, detachMultiWayEndpoints = false)
        assertEquals(SketchSnapModel(false, true), c)
        val d = sketchSnapModel(gridEnabled = true, detachMultiWayEndpoints = false)
        assertEquals(SketchSnapModel(true, true), d)
        // Move-together is the inverse of detach on both hosts; neither flag aliases the other.
        assertTrue(a.gridEnabled && !a.moveTogetherEnabled)
        assertTrue(d.gridEnabled && d.moveTogetherEnabled)
        assertTrue(!c.gridEnabled && c.moveTogetherEnabled)

        val editor = SketchEditor(document)
        val before = editor.document
        sketchTopModeModel(editor.state)
        sketchMainToolbarModel(editor.state)
        sketchToolsMenuModel(editor.state)
        sketchContextRowModel(editor.state, editor.document)
        assertEquals(before, editor.document)
        assertFalse(editor.canUndo)
        assertFalse(editor.canRedo)
        assertFalse(sketchCanRedo(editor.state, editor.canRedo))
    }

    @Test fun redoAvailabilityUsesRealHistoryAndRejectsUnfinishedDrafts() {
        val editor = SketchEditor()
        assertTrue(editor.addNote("first", Vec2(0.0, 295.0)))
        assertTrue(editor.undo())
        assertTrue(editor.canRedo)
        assertTrue(sketchCanRedo(editor.state, editor.canRedo))
        assertTrue(editor.redo())
        assertNotNull(editor.document.notes.values.firstOrNull { it.text == "first" })
        assertFalse(sketchCanRedo(editor.state, editor.canRedo))

        // Empty history with a draft preview is undoable, but redo stays disabled.
        val editor2 = SketchEditor(document)
        val draftState = EditorState(tool = ToolType.NOTE, preview = SketchPreview.Note(Vec2(100.0, 100.0)))
        assertTrue(sketchCanUndo(draftState, editor2.canUndo))
        assertFalse(sketchCanRedo(draftState, documentCanRedo = true))
        assertFalse(sketchCanRedo(draftState.copy(tool = ToolType.WALL), documentCanRedo = true))
        assertFalse(sketchCanRedo(draftState.copy(preview = null, boardPoints = quad), documentCanRedo = true))
        assertTrue(sketchCanUndo(EditorState(tool = ToolType.MEASURE, preview = SketchPreview.Measurement(
            com.example.boschlaser.shared.geometry.Segment2(Vec2(0.0, 0.0), Vec2(100.0, 0.0)))), false))
        assertFalse(sketchCanUndo(EditorState(tool = ToolType.WALL, preview = SketchPreview.Wall(
            com.example.boschlaser.shared.geometry.Segment2(Vec2(0.0, 0.0), Vec2(100.0, 0.0)))), false))
        assertFalse(sketchHasUnfinishedDraft(EditorState(tool = ToolType.SELECT, selection = Selection.Wall("wall"))))
        assertTrue(sketchHasUnfinishedDraft(EditorState(tool = ToolType.SELECT,
            wallEditSession = WallEditSession(WallEditOperation.TRIM))))
    }

    @Test fun undoAndRedoModelPredicatesAreToolAwareAndBlockActiveEdits() {
        val historyTrue = listOf(
            Triple(EditorState(), true, "SELECT history"),
            Triple(EditorState(tool = ToolType.WALL), false, "WALL history without draft"),
            Triple(EditorState(tool = ToolType.MEASURE), false, "MEASURE history without preview"),
            Triple(EditorState(tool = ToolType.BOARD), true, "BOARD history without points"),
            Triple(EditorState(tool = ToolType.DIMENSION), true, "DIMENSION history"),
            Triple(EditorState(tool = ToolType.NOTE), true, "NOTE history"),
            Triple(EditorState(tool = ToolType.LINE), true, "LINE history"),
            Triple(EditorState(tool = ToolType.STAIR), true, "STAIR history"),
        )
        for ((state, expected, label) in historyTrue) {
            assertEquals(expected, sketchCanUndo(state, documentCanUndo = true), label)
        }
        val draftStates = listOf(
            EditorState(tool = ToolType.WALL, wallAnchor = Vec2(0.0, 0.0)) to true,
            EditorState(tool = ToolType.WALL, wallChainStarts = listOf(Vec2(0.0, 0.0))) to false,
            EditorState(tool = ToolType.BOARD, boardPoints = quad) to true,
            EditorState(tool = ToolType.LINE, linePoints = quad) to true,
            EditorState(tool = ToolType.LINE, linePending = Vec2(0.0, 0.0)) to true,
            EditorState(tool = ToolType.DIMENSION, dimensionFirst = WallFaceReference("wall", WallFaceSide.CENTER)) to true,
            EditorState(tool = ToolType.NOTE, preview = SketchPreview.Note(Vec2(0.0, 0.0))) to true,
            EditorState(tool = ToolType.STAIR, stairAnchor = Vec2(0.0, 0.0)) to true,
            EditorState(tool = ToolType.MEASURE, preview = SketchPreview.Measurement(
                com.example.boschlaser.shared.geometry.Segment2(Vec2(0.0, 0.0), Vec2(100.0, 0.0)))) to true,
            EditorState(tool = ToolType.BOARD, boardPoints = quad) to true,
        )
        for ((state, expected) in draftStates) {
            assertEquals(expected, sketchCanUndo(state, documentCanUndo = false), state.tool.name)
        }
        assertFalse(sketchCanUndo(EditorState(tool = ToolType.BOARD, boardPoints = quad), documentCanUndo = false, boardFloor = true))
        assertTrue(sketchCanUndo(EditorState(tool = ToolType.WALL, wallChainStarts = listOf(Vec2(0.0, 0.0))),
            documentCanUndo = true, boardFloor = false))

        assertTrue(sketchCanRedo(EditorState(tool = ToolType.SELECT), documentCanRedo = true))
        for (state in listOf(
            EditorState(tool = ToolType.SELECT, dragging = true),
            EditorState(tool = ToolType.SELECT, selectionGesture = SelectionGesture(SelectionGestureTarget.WallBody("wall"), Vec2(0.0, 0.0), Vec2(0.0, 0.0))),
            EditorState(tool = ToolType.SELECT, dimensionGesture = DimensionGesture(Vec2(0.0, 0.0), Vec2(0.0, 0.0), Vec2(0.0, 0.0), null)),
            EditorState(tool = ToolType.SELECT, wallEditPreviewing = true),
            EditorState(tool = ToolType.SELECT, wallEditSession = WallEditSession(WallEditOperation.TRIM)),
            EditorState(tool = ToolType.WALL, wallAnchor = Vec2(0.0, 0.0)),
            EditorState(tool = ToolType.BOARD, boardPoints = quad),
        )) {
            assertFalse(sketchCanRedo(state, documentCanRedo = true), state.toString())
        }
    }

    @Test fun roomQuickRowExposesNameUnitDeleteAndPropertiesWithoutOpeningTheFullPanel() {
        val room = RoomLabel("room-id", "Study", Vec2(500.0, 500.0))
        val roomDocument = document.copy(rooms = mapOf(room.id to room))
        val model = sketchContextRowModel(EditorState(tool = ToolType.SELECT, selectedRoomId = room.id), roomDocument)
        assertEquals(SketchContextKind.QUICK_ROOM, model.kind)
        assertTrue(model.visible && model.quickRow)
        assertEquals(listOf(SketchContextActionId.ROOM_NAME, SketchContextActionId.ROOM_UNIT,
            SketchContextActionId.PROPERTIES), model.actions.map { it.id })
        assertTrue(model.showProperties && model.has(SketchContextActionId.PROPERTIES))
        assertTrue(model.deleteVisible && !model.deleteInObjectMenu)
        assertEquals(SketchContextActionId.DELETE, model.floatingDeleteId)
        // Room selection without the label is not a room quick row; leaving SELECT keeps the old behavior.
        assertFalse(sketchContextRowModel(EditorState(tool = ToolType.SELECT, selectedRoomId = "missing"), roomDocument).visible)
        assertEquals(SketchContextKind.PARAM_WALL, sketchContextRowModel(EditorState(tool = ToolType.WALL, selectedRoomId = room.id), roomDocument).kind)
    }

    @Test fun shapeSelectionFollowsPlacementStateAndOpenCeilingLineHasNoClosedShapeSelected() {
        val rect = sketchContextRowModel(EditorState(tool = ToolType.BOARD), document,
            boardShape = BoardShape.CIRCLE)
        assertTrue(rect.isSelected(SketchContextActionId.BOARD_SHAPE_CIRCLE))
        assertEquals(1, rect.actions.count { it.selected && it.id.name.startsWith("BOARD_SHAPE_") })
        val polygon = sketchContextRowModel(EditorState(tool = ToolType.BOARD), document,
            boardShape = BoardShape.POLYGON)
        assertTrue(polygon.isSelected(SketchContextActionId.BOARD_SHAPE_POLYGON))
        val rectangle = sketchContextRowModel(EditorState(tool = ToolType.BOARD), document,
            boardShape = BoardShape.RECTANGLE)
        assertTrue(rectangle.isSelected(SketchContextActionId.BOARD_SHAPE_RECT))

        val ceilingRect = sketchContextRowModel(EditorState(tool = ToolType.LINE), document,
            ceilingShape = com.example.boschlaser.shared.model.LineShape.RECTANGLE)
        assertTrue(ceilingRect.isSelected(SketchContextActionId.CEILING_SHAPE_RECT))
        assertEquals(1, ceilingRect.actions.count { it.selected && it.id.name.startsWith("CEILING_SHAPE_") })
        val ceilingCircle = sketchContextRowModel(EditorState(tool = ToolType.LINE), document,
            ceilingShape = com.example.boschlaser.shared.model.LineShape.CIRCLE)
        assertTrue(ceilingCircle.isSelected(SketchContextActionId.CEILING_SHAPE_CIRCLE))
        val ceilingPolygon = sketchContextRowModel(EditorState(tool = ToolType.LINE), document,
            ceilingShape = com.example.boschlaser.shared.model.LineShape.POLYGON)
        assertTrue(ceilingPolygon.isSelected(SketchContextActionId.CEILING_SHAPE_POLYGON))

        val openLine = SketchLine("open-line", quad.take(3), closed = false,
            purpose = LinePurpose.CEILING_PROJECTION, shape = com.example.boschlaser.shared.model.LineShape.POLYGON)
        val openDoc = document.copy(lines = document.lines + (openLine.id to openLine))
        val openModel = sketchContextRowModel(EditorState(tool = ToolType.SELECT, selection = Selection.Line(openLine.id)), openDoc)
        assertEquals(0, openModel.actions.count { it.id.name.startsWith("CEILING_SHAPE_") && it.selected })
        val closedModel = sketchContextRowModel(EditorState(tool = ToolType.SELECT, selection = Selection.Line("ceiling")), document)
        assertTrue(closedModel.isSelected(SketchContextActionId.CEILING_SHAPE_POLYGON))
    }

    @Test fun stairQuickContextExposesTypeDirectionMirrorAndDimensionsFromPlacement() {
        val stair = Stair("placement", shape = StairShape.RETURN, direction = StairDirection.DOWN, mirrored = true)
        val model = sketchContextRowModel(EditorState(tool = ToolType.STAIR), document, stair = stair)
        assertEquals(SketchContextKind.PARAM_STAIR, model.kind)
        assertTrue(model.isSelected(SketchContextActionId.STAIR_RETURN))
        assertFalse(model.isSelected(SketchContextActionId.STAIR_STRAIGHT))
        assertTrue(model.isSelected(SketchContextActionId.STAIR_DOWN))
        assertFalse(model.isSelected(SketchContextActionId.STAIR_UP))
        assertTrue(model.isSelected(SketchContextActionId.STAIR_MIRROR))
        assertTrue(model.has(SketchContextActionId.STAIR_DIMENSIONS))
        assertTrue(model.finishVisible)
        assertEquals(3, model.actions.count { it.selected && it.id.name.startsWith("STAIR_") })

        val straight = sketchContextRowModel(EditorState(tool = ToolType.STAIR), document,
            stair = Stair("placement", shape = StairShape.STRAIGHT, direction = StairDirection.UP))
        assertTrue(straight.isSelected(SketchContextActionId.STAIR_STRAIGHT))
        assertTrue(straight.isSelected(SketchContextActionId.STAIR_UP))
        assertFalse(straight.has(SketchContextActionId.STAIR_MIRROR))
        // Selected existing stair (placing another) still exposes delete; placement settings never touch history.
        val selected = sketchContextRowModel(EditorState(tool = ToolType.STAIR, selection = Selection.Stair("stair")),
            document, stair = straight.let { Stair("placement") })
        assertEquals(SketchContextActionId.DELETE, selected.floatingDeleteId)
        assertEquals(1, document.stairs.size)
    }

    @Test fun stairDimensionValidationReusesDocumentBoundsAndRejectsInvalidFields() {
        val stair = Stair("stair", shape = StairShape.RETURN, width = 1200.0, length = 3200.0,
            rise = 2800.0, steps = 12, landing = 1100.0, gap = 80.0, rotation = 15.0)
        val values = stairDimensionValues(stair).map { it.toString() }
        assertEquals(stair, parseStairDimensions(stair, values))
        val straight = stair.copy(shape = StairShape.STRAIGHT)
        assertEquals(straight, parseStairDimensions(straight, values))
        assertNull(parseStairDimensions(stair, values.toMutableList().apply { this[0] = "" }))
        assertNull(parseStairDimensions(stair, values.toMutableList().apply { this[3] = "2.5" }))
        assertNull(parseStairDimensions(stair, values.toMutableList().apply { this[3] = "1" }))
        assertNull(parseStairDimensions(stair, values.toMutableList().apply { this[1] = "NaN" }))
        assertNull(parseStairDimensions(stair, values.toMutableList().apply { this[0] = "50" }))
        assertNull(parseStairDimensions(stair, values.toMutableList().apply { this[6] = "Infinity" }))
        assertNull(parseStairDimensions(stair, values.dropLast(1)))
    }
}
