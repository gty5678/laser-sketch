package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.SketchPreview
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.editor.WallEditOperation
import com.example.boschlaser.shared.model.OpeningType
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.BoardShape
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.Stair
import com.example.boschlaser.shared.model.StairDirection
import com.example.boschlaser.shared.model.StairShape

/** Stable command identities shared by command mapping, accessibility and host dispatch. */
enum class SketchUiCommand {
    MAIN_SELECT, MAIN_WALL, MAIN_DOOR, MAIN_WINDOW, MAIN_DIMENSION, MAIN_TOOLS,
    MODE_SELECT, MODE_PAN, MODE_BOX_SELECT, MODE_TRIM, MODE_EXTEND, MODE_PERPENDICULAR,
    MODE_SPLIT, MODE_MEASURE,
    TOOL_RECT_COLUMN, TOOL_CIRCLE_COLUMN, TOOL_BOARD, TOOL_FLOOR, TOOL_STAIR,
    TOOL_ROOM, TOOL_CEILING, TOOL_NOTE, TOOL_ANGLE, TOOL_DECORATION,
}

enum class SketchContextActionId {
    WALL_CONTINUOUS, WALL_THICKNESS, WALL_CONTROL_LINE, WALL_FILL,
    STRAIGHTEN, DELETE, DELETE_VERTEX, PROPERTIES, OBJECT_MENU,
    ROOM_NAME, ROOM_UNIT,
    WIDTH, DOOR_STYLE, FLIP_HINGE, FLIP_SIDE,
    COLUMN_SHAPE_SQUARE, COLUMN_SHAPE_ROUND, COLUMN_SIZE, COLUMN_ANGLE, COLUMN_FILL,
    BOARD_SHAPE_RECT, BOARD_SHAPE_POLYGON, BOARD_SHAPE_CIRCLE, BOARD_FILL, FLOOR_FILL,
    CEILING_SHAPE_RECT, CEILING_SHAPE_POLYGON, CEILING_SHAPE_CIRCLE,
    STAIR_STRAIGHT, STAIR_RETURN, STAIR_MIRROR, STAIR_UP, STAIR_DOWN, STAIR_DIMENSIONS,
    DIMENSION_LINEAR, DIMENSION_ANGLE,
    FINISH,
}

enum class SketchContextKind {
    NONE,
    DRAGGING,
    QUICK_WALL, QUICK_DOOR, QUICK_WINDOW, QUICK_STAIR, QUICK_COLUMN, QUICK_BOARD,
    QUICK_FLOOR, QUICK_LINE, QUICK_NOTE, QUICK_DECORATION, QUICK_DIMENSION, QUICK_VERTEX,
    QUICK_ROOM,
    BOX_SELECT, WALL_EDIT,
    PARAM_PAN, PARAM_WALL, PARAM_COLUMN, PARAM_DOOR, PARAM_WINDOW, PARAM_BOARD,
    PARAM_FLOOR, PARAM_STAIR, PARAM_CEILING, PARAM_DIMENSION, PARAM_ROOM, PARAM_NOTE,
    PARAM_SPLIT, PARAM_MEASURE, PARAM_DECORATION,
}

data class SketchTopModeItem(
    val command: SketchUiCommand,
    val selected: Boolean,
    val enabled: Boolean = true,
)

data class SketchTopModeModel(
    val active: SketchUiCommand,
    val menuItems: List<SketchTopModeItem>,
)

data class SketchMainToolItem(
    val command: SketchUiCommand,
    val selected: Boolean,
    val enabled: Boolean = true,
)

data class SketchMainToolbarModel(
    val items: List<SketchMainToolItem>,
    val toolsSelected: Boolean,
    val toolsCommand: SketchUiCommand = SketchUiCommand.MAIN_TOOLS,
)

data class SketchToolMenuItem(
    val command: SketchUiCommand,
    val selected: Boolean,
    val enabled: Boolean = true,
)

data class SketchToolMenuGroup(
    val id: String,
    val items: List<SketchToolMenuItem>,
)

data class SketchToolsMenuModel(
    val groups: List<SketchToolMenuGroup>,
    val selected: SketchUiCommand,
)

data class SketchSnapModel(
    val gridEnabled: Boolean,
    val moveTogetherEnabled: Boolean,
)

data class SketchContextAction(
    val id: SketchContextActionId,
    val visible: Boolean = true,
    val enabled: Boolean = true,
    val selected: Boolean = false,
)

data class SketchContextRowModel(
    val kind: SketchContextKind,
    val visible: Boolean,
    val quickRow: Boolean,
    val actions: List<SketchContextAction>,
    val finishVisible: Boolean = false,
    val finishEnabled: Boolean = true,
    val exitOnly: Boolean = false,
    val deleteVisible: Boolean = false,
    val deleteEnabled: Boolean = true,
    val deleteInObjectMenu: Boolean = false,
    val showObjectMenu: Boolean = false,
    val showProperties: Boolean = false,
    val propertiesEnabled: Boolean = true,
    val detailSuppressed: Boolean = false,
    val vertexDeleteBlock: VertexDeleteBlock = VertexDeleteBlock.NONE,
    val wholeDeleteKind: WholeDeleteKind = WholeDeleteKind.NONE,
) {
    fun action(id: SketchContextActionId): SketchContextAction? = actions.firstOrNull { it.id == id }
    fun has(id: SketchContextActionId): Boolean = action(id)?.visible == true
    fun isSelected(id: SketchContextActionId): Boolean = action(id)?.selected == true
}

private val FIXED_MAIN_COMMANDS = listOf(
    SketchUiCommand.MAIN_SELECT,
    SketchUiCommand.MAIN_WALL,
    SketchUiCommand.MAIN_DOOR,
    SketchUiCommand.MAIN_WINDOW,
    SketchUiCommand.MAIN_DIMENSION,
)

private val TOP_MODE_MENU = listOf(
    SketchUiCommand.MODE_SELECT,
    SketchUiCommand.MODE_PAN,
    SketchUiCommand.MODE_BOX_SELECT,
    SketchUiCommand.MODE_MEASURE,
)

private val WALL_EDIT_COMMANDS = listOf(
    SketchUiCommand.MODE_TRIM,
    SketchUiCommand.MODE_EXTEND,
    SketchUiCommand.MODE_PERPENDICULAR,
    SketchUiCommand.MODE_SPLIT,
)

private val EXTENSION_TOOL_COMMANDS = WALL_EDIT_COMMANDS.toSet() + setOf(
    SketchUiCommand.TOOL_RECT_COLUMN,
    SketchUiCommand.TOOL_CIRCLE_COLUMN,
    SketchUiCommand.TOOL_BOARD,
    SketchUiCommand.TOOL_FLOOR,
    SketchUiCommand.TOOL_STAIR,
    SketchUiCommand.TOOL_ROOM,
    SketchUiCommand.TOOL_CEILING,
    SketchUiCommand.TOOL_NOTE,
    SketchUiCommand.TOOL_ANGLE,
)

private fun activeCommand(state: EditorState, boardFloor: Boolean): SketchUiCommand {
    state.wallEditSession?.operation?.let { operation ->
        return when (operation) {
            WallEditOperation.TRIM -> SketchUiCommand.MODE_TRIM
            WallEditOperation.EXTEND -> SketchUiCommand.MODE_EXTEND
            WallEditOperation.PERPENDICULAR -> SketchUiCommand.MODE_PERPENDICULAR
        }
    }
    if (state.tool == ToolType.SELECT && state.boxSelection != null) return SketchUiCommand.MODE_BOX_SELECT
    return when (state.tool) {
        ToolType.SELECT -> SketchUiCommand.MODE_SELECT
        ToolType.PAN -> SketchUiCommand.MODE_PAN
        ToolType.WALL -> SketchUiCommand.MAIN_WALL
        ToolType.RECT_COLUMN -> SketchUiCommand.TOOL_RECT_COLUMN
        ToolType.CIRCLE_COLUMN -> SketchUiCommand.TOOL_CIRCLE_COLUMN
        ToolType.DOOR -> SketchUiCommand.MAIN_DOOR
        ToolType.WINDOW -> SketchUiCommand.MAIN_WINDOW
        ToolType.MEASURE -> SketchUiCommand.MODE_MEASURE
        ToolType.SPLIT -> SketchUiCommand.MODE_SPLIT
        ToolType.DIMENSION -> if (state.angularDimension) SketchUiCommand.TOOL_ANGLE else SketchUiCommand.MAIN_DIMENSION
        ToolType.BOARD -> if (boardFloor) SketchUiCommand.TOOL_FLOOR else SketchUiCommand.TOOL_BOARD
        ToolType.STAIR -> SketchUiCommand.TOOL_STAIR
        ToolType.DECORATION -> SketchUiCommand.TOOL_DECORATION
        ToolType.ROOM -> SketchUiCommand.TOOL_ROOM
        ToolType.NOTE -> SketchUiCommand.TOOL_NOTE
        ToolType.LINE -> SketchUiCommand.TOOL_CEILING
    }
}

/** Top mode label must always mirror the real editor tool / session / box-selection state. */
fun sketchActiveCommand(state: EditorState, boardFloor: Boolean = false): SketchUiCommand =
    activeCommand(state, boardFloor)

fun sketchTopModeModel(state: EditorState, boardFloor: Boolean = false): SketchTopModeModel {
    val active = activeCommand(state, boardFloor)
    return SketchTopModeModel(active, TOP_MODE_MENU.map { SketchTopModeItem(it, selected = active == it) })
}

fun sketchMainToolbarModel(state: EditorState, boardFloor: Boolean = false): SketchMainToolbarModel {
    val active = sketchActiveCommand(state, boardFloor)
    val items = FIXED_MAIN_COMMANDS.map { command ->
        val selected = when (command) {
            SketchUiCommand.MAIN_SELECT -> active == SketchUiCommand.MODE_SELECT || active == SketchUiCommand.MODE_BOX_SELECT
            else -> active == command
        }
        SketchMainToolItem(command, selected = selected)
    }
    return SketchMainToolbarModel(items, toolsSelected = active in EXTENSION_TOOL_COMMANDS)
}

fun sketchToolsMenuModel(state: EditorState, boardFloor: Boolean = false): SketchToolsMenuModel {
    val active = activeCommand(state, boardFloor)
    fun item(command: SketchUiCommand) = SketchToolMenuItem(command, selected = active == command)
    return SketchToolsMenuModel(listOf(
        SketchToolMenuGroup("wall_edit", WALL_EDIT_COMMANDS.map(::item)),
        SketchToolMenuGroup("building", listOf(
            item(SketchUiCommand.TOOL_RECT_COLUMN),
            item(SketchUiCommand.TOOL_CIRCLE_COLUMN),
            item(SketchUiCommand.TOOL_BOARD),
            item(SketchUiCommand.TOOL_STAIR),
        )),
        SketchToolMenuGroup("spaces", listOf(
            item(SketchUiCommand.TOOL_ROOM),
            item(SketchUiCommand.TOOL_FLOOR),
        )),
        SketchToolMenuGroup("projection", listOf(item(SketchUiCommand.TOOL_CEILING))),
        SketchToolMenuGroup("annotation", listOf(
            item(SketchUiCommand.TOOL_NOTE),
            item(SketchUiCommand.TOOL_ANGLE),
        )),
    ), active)
}

fun sketchSelectedToolCommand(state: EditorState, boardFloor: Boolean = false): SketchUiCommand =
    activeCommand(state, boardFloor)

fun sketchSnapModel(gridEnabled: Boolean, detachMultiWayEndpoints: Boolean): SketchSnapModel =
    SketchSnapModel(gridEnabled = gridEnabled, moveTogetherEnabled = !detachMultiWayEndpoints)

/** Active draft/preview/edit transaction or drag. Undo may step back a draft, but redo must never commit it. */
fun sketchHasUnfinishedDraft(state: EditorState): Boolean =
    state.preview != null || state.dragging || state.selectionGesture != null || state.dimensionGesture != null ||
        state.wallAnchor != null || state.stairAnchor != null ||
        state.boardPoints.isNotEmpty() || state.linePoints.isNotEmpty() || state.linePending != null ||
        state.dimensionFirst != null || state.wallEditSession != null || state.wallEditPreviewing

/** Read-only undo availability matching [com.example.boschlaser.shared.editor.SketchEditor.undoPlacement]. */
fun sketchCanUndo(state: EditorState, documentCanUndo: Boolean, boardFloor: Boolean = false): Boolean =
    when (state.tool) {
        ToolType.SELECT -> state.wallEditSession?.first != null || documentCanUndo
        ToolType.STAIR -> state.stairAnchor != null || documentCanUndo
        ToolType.BOARD -> (!boardFloor && state.boardPoints.isNotEmpty()) || documentCanUndo
        ToolType.WALL -> if (state.wallChainStarts.isNotEmpty()) documentCanUndo else state.wallAnchor != null
        ToolType.MEASURE -> state.preview is SketchPreview.Measurement
        ToolType.DIMENSION -> state.dimensionFirst != null || documentCanUndo
        ToolType.NOTE -> state.preview is SketchPreview.Note || documentCanUndo
        ToolType.LINE -> state.linePoints.isNotEmpty() || state.linePending != null || documentCanUndo
        else -> documentCanUndo
    }

fun sketchCanRedo(state: EditorState, documentCanRedo: Boolean): Boolean =
    documentCanRedo && !sketchHasUnfinishedDraft(state)

fun sketchContextRowModel(
    state: EditorState,
    document: SketchDocument?,
    boardFloor: Boolean = false,
    boardShape: BoardShape = BoardShape.RECTANGLE,
    ceilingShape: LineShape = LineShape.POLYGON,
    stair: Stair = Stair("placement"),
): SketchContextRowModel {
    val tool = state.tool
    val deleteControls = sketchDeleteControls(
        document ?: SketchDocument(),
        state.selection,
        state.selectedBoardVertex,
        state.selectedLineVertex,
        state.boxSelection != null,
        state.boxSelection?.selected?.size ?: 0,
        state.selectedRoomId,
        tool,
        allowWholeDeleteWhilePlacing = true,
    )
    val selection = state.selection
    val selectedOpening = (selection as? Selection.Opening)?.let { document?.openings?.get(it.id) }
    val selectedColumn = (selection as? Selection.Column)?.let { document?.columns?.get(it.id) }
    val selectedLine = (selection as? Selection.Line)?.let { document?.lines?.get(it.id) }

    fun model(
        kind: SketchContextKind,
        actions: List<SketchContextAction> = emptyList(),
        quick: Boolean = false,
        finish: Boolean = false,
        exitOnly: Boolean = false,
        finishEnabled: Boolean = true,
        delete: Boolean = deleteControls.showWholeDelete,
        deleteEnabled: Boolean = true,
        objectMenu: Boolean = deleteControls.wholeInObjectMenu,
        properties: Boolean = false,
        propertiesEnabled: Boolean = true,
        suppressed: Boolean = false,
    ) = SketchContextRowModel(
        kind = kind,
        visible = kind != SketchContextKind.NONE && !suppressed,
        quickRow = quick,
        actions = actions.filter { it.visible },
        finishVisible = finish,
        finishEnabled = finishEnabled,
        exitOnly = exitOnly,
        deleteVisible = delete,
        deleteEnabled = deleteEnabled,
        deleteInObjectMenu = deleteControls.wholeInObjectMenu,
        showObjectMenu = objectMenu,
        showProperties = properties,
        propertiesEnabled = propertiesEnabled,
        detailSuppressed = suppressed,
        vertexDeleteBlock = deleteControls.vertexDeleteBlock,
        wholeDeleteKind = deleteControls.wholeDeleteKind,
    )

    // Real drag past threshold temporarily folds the detailed sheet/quick row; press/tap keeps it.
    if (state.dragging && tool == ToolType.SELECT) {
        return model(SketchContextKind.DRAGGING, suppressed = true)
    }

    if (tool == ToolType.SELECT) {
        state.wallEditSession?.let { session ->
            return model(
                SketchContextKind.WALL_EDIT,
                actions = listOf(SketchContextAction(SketchContextActionId.FINISH)),
                finish = true, exitOnly = true,
                delete = false, objectMenu = false,
            )
        }
        state.boxSelection?.let { box ->
            val hasResult = box.selected.isNotEmpty() || box.dependent.isNotEmpty()
            return model(
                SketchContextKind.BOX_SELECT,
                actions = listOf(
                    SketchContextAction(SketchContextActionId.DELETE, visible = hasResult, enabled = hasResult),
                    SketchContextAction(SketchContextActionId.FINISH),
                ),
                finish = true, exitOnly = true,
                delete = hasResult, deleteEnabled = hasResult,
                objectMenu = false,
            )
        }
        if (state.selectedRoomId != null && document?.rooms?.containsKey(state.selectedRoomId) == true) {
            return model(
                SketchContextKind.QUICK_ROOM,
                actions = listOf(
                    SketchContextAction(SketchContextActionId.ROOM_NAME),
                    SketchContextAction(SketchContextActionId.ROOM_UNIT),
                    SketchContextAction(SketchContextActionId.DELETE),
                    SketchContextAction(SketchContextActionId.PROPERTIES),
                ),
                quick = true, properties = true, delete = true, objectMenu = false,
            )
        }
        if (deleteControls.showVertexDelete) {
            return model(
                SketchContextKind.QUICK_VERTEX,
                actions = listOf(
                    SketchContextAction(SketchContextActionId.DELETE_VERTEX,
                        enabled = deleteControls.vertexDeleteEnabled),
                    SketchContextAction(SketchContextActionId.OBJECT_MENU),
                    SketchContextAction(SketchContextActionId.PROPERTIES),
                ),
                quick = true,
                delete = true, deleteEnabled = deleteControls.vertexDeleteEnabled,
                objectMenu = true,
                properties = true,
            )
        }
        return when (selection) {
            is Selection.Wall -> model(
                SketchContextKind.QUICK_WALL,
                actions = listOf(
                    SketchContextAction(SketchContextActionId.WALL_THICKNESS),
                    SketchContextAction(SketchContextActionId.WALL_CONTROL_LINE),
                    SketchContextAction(SketchContextActionId.STRAIGHTEN),
                    SketchContextAction(SketchContextActionId.DELETE),
                    SketchContextAction(SketchContextActionId.PROPERTIES),
                ),
                quick = true, properties = true,
                delete = true, objectMenu = false,
            )
            is Selection.Opening -> if (selectedOpening?.type == OpeningType.DOOR) model(
                SketchContextKind.QUICK_DOOR,
                actions = listOf(
                    SketchContextAction(SketchContextActionId.WIDTH),
                    SketchContextAction(SketchContextActionId.DOOR_STYLE),
                    SketchContextAction(SketchContextActionId.FLIP_HINGE),
                    SketchContextAction(SketchContextActionId.FLIP_SIDE),
                    SketchContextAction(SketchContextActionId.PROPERTIES),
                    SketchContextAction(SketchContextActionId.OBJECT_MENU),
                ),
                quick = true, properties = true,
                delete = true, objectMenu = true,
            ) else model(
                SketchContextKind.QUICK_WINDOW,
                actions = listOf(
                    SketchContextAction(SketchContextActionId.WIDTH),
                    SketchContextAction(SketchContextActionId.PROPERTIES),
                    SketchContextAction(SketchContextActionId.OBJECT_MENU),
                ),
                quick = true, properties = true,
                delete = true, objectMenu = true,
            )
            is Selection.Stair -> model(
                SketchContextKind.QUICK_STAIR,
                actions = listOf(
                    SketchContextAction(SketchContextActionId.STRAIGHTEN),
                    SketchContextAction(SketchContextActionId.DELETE),
                    SketchContextAction(SketchContextActionId.PROPERTIES),
                ),
                quick = true, properties = true, delete = true, objectMenu = false,
            )
            is Selection.Column -> model(
                SketchContextKind.QUICK_COLUMN,
                actions = listOf(
                    SketchContextAction(SketchContextActionId.COLUMN_SIZE),
                    SketchContextAction(SketchContextActionId.COLUMN_ANGLE,
                        visible = selectedColumn?.let { it !is com.example.boschlaser.shared.model.CircularColumn } != false),
                    SketchContextAction(SketchContextActionId.COLUMN_FILL),
                    SketchContextAction(SketchContextActionId.DELETE),
                    SketchContextAction(SketchContextActionId.PROPERTIES),
                ),
                quick = true, properties = true, delete = true, objectMenu = false,
            )
            is Selection.Board -> model(
                SketchContextKind.QUICK_BOARD,
                actions = listOf(
                    SketchContextAction(SketchContextActionId.BOARD_SHAPE_RECT,
                        selected = document?.boards?.get(selection.id)?.shape == com.example.boschlaser.shared.model.BoardShape.RECTANGLE),
                    SketchContextAction(SketchContextActionId.BOARD_SHAPE_POLYGON,
                        selected = document?.boards?.get(selection.id)?.shape == com.example.boschlaser.shared.model.BoardShape.POLYGON),
                    SketchContextAction(SketchContextActionId.BOARD_SHAPE_CIRCLE,
                        selected = document?.boards?.get(selection.id)?.shape == com.example.boschlaser.shared.model.BoardShape.CIRCLE),
                    SketchContextAction(SketchContextActionId.BOARD_FILL),
                    SketchContextAction(SketchContextActionId.DELETE),
                    SketchContextAction(SketchContextActionId.PROPERTIES),
                ),
                quick = true, properties = true, delete = true, objectMenu = false,
            )
            is Selection.Floor -> model(
                SketchContextKind.QUICK_FLOOR,
                actions = listOf(
                    SketchContextAction(SketchContextActionId.FLOOR_FILL),
                    SketchContextAction(SketchContextActionId.DELETE),
                    SketchContextAction(SketchContextActionId.PROPERTIES),
                ),
                quick = true, properties = true, delete = true, objectMenu = false,
            )
            is Selection.Line -> model(
                SketchContextKind.QUICK_LINE,
                actions = buildList {
                    if (selectedLine?.purpose == com.example.boschlaser.shared.model.LinePurpose.CEILING_PROJECTION) {
                        val shape = selectedLine.shape
                        val closed = selectedLine.closed
                        add(SketchContextAction(SketchContextActionId.CEILING_SHAPE_RECT,
                            selected = closed && shape == com.example.boschlaser.shared.model.LineShape.RECTANGLE))
                        add(SketchContextAction(SketchContextActionId.CEILING_SHAPE_POLYGON,
                            selected = closed && shape == com.example.boschlaser.shared.model.LineShape.POLYGON))
                        add(SketchContextAction(SketchContextActionId.CEILING_SHAPE_CIRCLE,
                            selected = closed && shape == com.example.boschlaser.shared.model.LineShape.CIRCLE))
                    }
                    add(SketchContextAction(SketchContextActionId.DELETE))
                    add(SketchContextAction(SketchContextActionId.PROPERTIES))
                },
                quick = true, properties = true, delete = true, objectMenu = false,
            )
            is Selection.Note -> model(
                SketchContextKind.QUICK_NOTE,
                actions = listOf(
                    SketchContextAction(SketchContextActionId.PROPERTIES),
                    SketchContextAction(SketchContextActionId.DELETE),
                ),
                quick = true, properties = true, delete = true, objectMenu = false,
            )
            is Selection.Decoration -> model(
                SketchContextKind.QUICK_DECORATION,
                actions = listOf(
                    SketchContextAction(SketchContextActionId.PROPERTIES),
                    SketchContextAction(SketchContextActionId.DELETE),
                ),
                quick = true, properties = true, delete = true, objectMenu = false,
            )
            is Selection.Dimension -> model(
                SketchContextKind.QUICK_DIMENSION,
                actions = listOf(
                    SketchContextAction(SketchContextActionId.DELETE),
                    SketchContextAction(SketchContextActionId.OBJECT_MENU, visible = false),
                ),
                quick = true, properties = false, delete = true, objectMenu = false,
            )
            null -> model(SketchContextKind.NONE, delete = false, objectMenu = false)
        }
    }

    return when (tool) {
        ToolType.PAN -> model(
            SketchContextKind.PARAM_PAN,
            actions = listOf(SketchContextAction(SketchContextActionId.FINISH)),
            finish = true, exitOnly = true, delete = false, objectMenu = false,
        )
        ToolType.WALL -> model(
            SketchContextKind.PARAM_WALL,
            actions = listOf(
                SketchContextAction(SketchContextActionId.WALL_CONTINUOUS),
                SketchContextAction(SketchContextActionId.WALL_THICKNESS),
                SketchContextAction(SketchContextActionId.WALL_CONTROL_LINE),
                SketchContextAction(SketchContextActionId.WALL_FILL),
                SketchContextAction(SketchContextActionId.FINISH),
            ),
            finish = true, delete = false, objectMenu = false,
        )
        ToolType.RECT_COLUMN, ToolType.CIRCLE_COLUMN -> model(
            SketchContextKind.PARAM_COLUMN,
            actions = listOf(
                SketchContextAction(SketchContextActionId.COLUMN_SHAPE_SQUARE, selected = tool == ToolType.RECT_COLUMN),
                SketchContextAction(SketchContextActionId.COLUMN_SHAPE_ROUND, selected = tool == ToolType.CIRCLE_COLUMN),
                SketchContextAction(SketchContextActionId.COLUMN_SIZE),
                SketchContextAction(SketchContextActionId.COLUMN_ANGLE, visible = tool == ToolType.RECT_COLUMN),
                SketchContextAction(SketchContextActionId.COLUMN_FILL),
                SketchContextAction(SketchContextActionId.FINISH),
            ),
            finish = true, delete = false, objectMenu = false,
        )
        ToolType.DOOR -> model(
            SketchContextKind.PARAM_DOOR,
            actions = listOf(
                SketchContextAction(SketchContextActionId.WIDTH),
                SketchContextAction(SketchContextActionId.DOOR_STYLE),
                SketchContextAction(SketchContextActionId.FINISH),
            ),
            finish = true, delete = false, objectMenu = false,
        )
        ToolType.WINDOW -> model(
            SketchContextKind.PARAM_WINDOW,
            actions = listOf(
                SketchContextAction(SketchContextActionId.WIDTH),
                SketchContextAction(SketchContextActionId.FINISH),
            ),
            finish = true, delete = false, objectMenu = false,
        )
        ToolType.BOARD -> if (boardFloor) model(
            SketchContextKind.PARAM_FLOOR,
            actions = listOf(
                SketchContextAction(SketchContextActionId.FLOOR_FILL),
                SketchContextAction(SketchContextActionId.FINISH),
            ),
            finish = true, delete = false, objectMenu = false,
        ) else model(
            SketchContextKind.PARAM_BOARD,
            actions = listOf(
                SketchContextAction(SketchContextActionId.BOARD_SHAPE_RECT, selected = boardShape == BoardShape.RECTANGLE),
                SketchContextAction(SketchContextActionId.BOARD_SHAPE_POLYGON, selected = boardShape == BoardShape.POLYGON),
                SketchContextAction(SketchContextActionId.BOARD_SHAPE_CIRCLE, selected = boardShape == BoardShape.CIRCLE),
                SketchContextAction(SketchContextActionId.BOARD_FILL),
                SketchContextAction(SketchContextActionId.FINISH),
            ),
            finish = true, delete = false, objectMenu = false,
        )
        ToolType.STAIR -> {
            val hasStair = selection is Selection.Stair
            model(
                SketchContextKind.PARAM_STAIR,
                actions = buildList {
                    add(SketchContextAction(SketchContextActionId.STAIR_STRAIGHT,
                        selected = stair.shape == StairShape.STRAIGHT))
                    add(SketchContextAction(SketchContextActionId.STAIR_RETURN,
                        selected = stair.shape == StairShape.RETURN))
                    add(SketchContextAction(SketchContextActionId.STAIR_UP,
                        selected = stair.direction == StairDirection.UP))
                    add(SketchContextAction(SketchContextActionId.STAIR_DOWN,
                        selected = stair.direction == StairDirection.DOWN))
                    if (stair.shape == StairShape.RETURN) add(SketchContextAction(SketchContextActionId.STAIR_MIRROR,
                        selected = stair.mirrored))
                    add(SketchContextAction(SketchContextActionId.STAIR_DIMENSIONS))
                    if (hasStair) add(SketchContextAction(SketchContextActionId.DELETE))
                    add(SketchContextAction(SketchContextActionId.FINISH))
                },
                finish = true, delete = hasStair, objectMenu = false,
            )
        }
        ToolType.LINE -> model(
            SketchContextKind.PARAM_CEILING,
            actions = listOf(
                SketchContextAction(SketchContextActionId.CEILING_SHAPE_RECT, selected = ceilingShape == LineShape.RECTANGLE),
                SketchContextAction(SketchContextActionId.CEILING_SHAPE_POLYGON, selected = ceilingShape == LineShape.POLYGON),
                SketchContextAction(SketchContextActionId.CEILING_SHAPE_CIRCLE, selected = ceilingShape == LineShape.CIRCLE),
                SketchContextAction(SketchContextActionId.FINISH),
            ),
            finish = true, delete = false, objectMenu = false,
        )
        ToolType.DIMENSION -> model(
            SketchContextKind.PARAM_DIMENSION,
            actions = listOf(
                SketchContextAction(SketchContextActionId.DIMENSION_LINEAR, selected = !state.angularDimension),
                SketchContextAction(SketchContextActionId.DIMENSION_ANGLE, selected = state.angularDimension),
                SketchContextAction(SketchContextActionId.FINISH),
            ),
            finish = true, exitOnly = true, delete = false, objectMenu = false,
        )
        ToolType.ROOM -> model(
            SketchContextKind.PARAM_ROOM,
            actions = listOf(SketchContextAction(SketchContextActionId.FINISH)),
            finish = true, exitOnly = true, delete = false, objectMenu = false,
        )
        ToolType.NOTE -> model(
            SketchContextKind.PARAM_NOTE,
            actions = listOf(SketchContextAction(SketchContextActionId.FINISH)),
            finish = true, exitOnly = true, delete = false, objectMenu = false,
        )
        ToolType.SPLIT -> model(
            SketchContextKind.PARAM_SPLIT,
            actions = listOf(SketchContextAction(SketchContextActionId.FINISH)),
            finish = true, exitOnly = false, delete = false, objectMenu = false,
        )
        ToolType.MEASURE -> model(
            SketchContextKind.PARAM_MEASURE,
            actions = listOf(SketchContextAction(SketchContextActionId.FINISH)),
            finish = true, exitOnly = true, delete = false, objectMenu = false,
        )
        ToolType.DECORATION -> model(
            SketchContextKind.PARAM_DECORATION,
            actions = listOf(SketchContextAction(SketchContextActionId.FINISH)),
            finish = true, exitOnly = true, delete = false, objectMenu = false,
        )
        ToolType.SELECT -> model(SketchContextKind.NONE, delete = false, objectMenu = false)
    }
}

/** Tool command -> underlying editor ToolType; null for non-tool commands. */
fun sketchCommandToolType(command: SketchUiCommand): ToolType? = when (command) {
    SketchUiCommand.MAIN_SELECT, SketchUiCommand.MODE_SELECT -> ToolType.SELECT
    SketchUiCommand.MAIN_WALL -> ToolType.WALL
    SketchUiCommand.MAIN_DOOR -> ToolType.DOOR
    SketchUiCommand.MAIN_WINDOW -> ToolType.WINDOW
    SketchUiCommand.MAIN_DIMENSION, SketchUiCommand.TOOL_ANGLE -> ToolType.DIMENSION
    SketchUiCommand.MODE_PAN -> ToolType.PAN
    SketchUiCommand.MODE_SPLIT -> ToolType.SPLIT
    SketchUiCommand.MODE_MEASURE -> ToolType.MEASURE
    SketchUiCommand.TOOL_RECT_COLUMN -> ToolType.RECT_COLUMN
    SketchUiCommand.TOOL_CIRCLE_COLUMN -> ToolType.CIRCLE_COLUMN
    SketchUiCommand.TOOL_BOARD, SketchUiCommand.TOOL_FLOOR -> ToolType.BOARD
    SketchUiCommand.TOOL_STAIR -> ToolType.STAIR
    SketchUiCommand.TOOL_ROOM -> ToolType.ROOM
    SketchUiCommand.TOOL_CEILING -> ToolType.LINE
    SketchUiCommand.TOOL_NOTE -> ToolType.NOTE
    SketchUiCommand.TOOL_DECORATION -> ToolType.DECORATION
    SketchUiCommand.MAIN_TOOLS, SketchUiCommand.MODE_BOX_SELECT, SketchUiCommand.MODE_TRIM,
    SketchUiCommand.MODE_EXTEND, SketchUiCommand.MODE_PERPENDICULAR -> null
}
