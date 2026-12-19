package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.model.BoardShape
import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.SketchDocument

enum class WholeDeleteKind { NONE, GENERIC, BOARD, CEILING }
enum class VertexDeleteBlock { NONE, MINIMUM_VERTICES, INVALID_OUTLINE }

data class SketchDeleteControls(
    val showWholeDelete: Boolean = false,
    val wholeInObjectMenu: Boolean = false,
    val wholeDeleteKind: WholeDeleteKind = WholeDeleteKind.NONE,
    val showVertexDelete: Boolean = false,
    val vertexDeleteEnabled: Boolean = false,
    val vertexDeleteBlock: VertexDeleteBlock = VertexDeleteBlock.NONE,
)

/**
 * Shared deletion routing for both hosts: an active polygon vertex switches the right-side action
 * to vertex deletion and moves whole-object deletion into the explicit object menu.
 */
fun sketchDeleteControls(
    document: SketchDocument,
    selection: Selection?,
    selectedBoardVertex: Int?,
    selectedLineVertex: Int?,
    hasBoxSelection: Boolean,
    boxSelectedCount: Int,
    selectedRoomId: String?,
    tool: ToolType,
    allowWholeDeleteWhilePlacing: Boolean = false,
): SketchDeleteControls {
    if (tool != ToolType.SELECT) {
        if (!allowWholeDeleteWhilePlacing) return SketchDeleteControls()
        val hasWholeTarget = (hasBoxSelection && boxSelectedCount > 0) || selectedRoomId != null || selection != null
        return if (hasWholeTarget) SketchDeleteControls(showWholeDelete = true, wholeDeleteKind = WholeDeleteKind.GENERIC)
        else SketchDeleteControls()
    }
    if (hasBoxSelection) {
        return SketchDeleteControls(showWholeDelete = boxSelectedCount > 0, wholeDeleteKind = WholeDeleteKind.GENERIC)
    }
    if (selectedRoomId != null) {
        return SketchDeleteControls(showWholeDelete = true, wholeDeleteKind = WholeDeleteKind.GENERIC)
    }
    if (selection == null) return SketchDeleteControls()
    if (selection is Selection.Board && selectedBoardVertex != null) {
        val board = document.boards[selection.id]
        if (board != null && board.shape == BoardShape.POLYGON && selectedBoardVertex in board.vertices.indices) {
            val enabled = board.removedVertex(selectedBoardVertex) != null
            return SketchDeleteControls(
                showWholeDelete = true,
                wholeInObjectMenu = true,
                wholeDeleteKind = WholeDeleteKind.BOARD,
                showVertexDelete = true,
                vertexDeleteEnabled = enabled,
                vertexDeleteBlock = when {
                    enabled -> VertexDeleteBlock.NONE
                    board.vertices.size <= 3 -> VertexDeleteBlock.MINIMUM_VERTICES
                    else -> VertexDeleteBlock.INVALID_OUTLINE
                },
            )
        }
    }
    if (selection is Selection.Line && selectedLineVertex != null) {
        val line = document.lines[selection.id]
        if (line != null && line.shape == LineShape.POLYGON && line.closed && selectedLineVertex in line.vertices.indices) {
            val enabled = line.removedVertex(selectedLineVertex) != null
            return SketchDeleteControls(
                showWholeDelete = true,
                wholeInObjectMenu = true,
                wholeDeleteKind = if (line.purpose == LinePurpose.CEILING_PROJECTION)
                    WholeDeleteKind.CEILING else WholeDeleteKind.GENERIC,
                showVertexDelete = true,
                vertexDeleteEnabled = enabled,
                vertexDeleteBlock = when {
                    enabled -> VertexDeleteBlock.NONE
                    line.vertices.size <= 3 -> VertexDeleteBlock.MINIMUM_VERTICES
                    else -> VertexDeleteBlock.INVALID_OUTLINE
                },
            )
        }
    }
    return SketchDeleteControls(showWholeDelete = true, wholeDeleteKind = WholeDeleteKind.GENERIC)
}

/** A menu item may delete only the object/selection captured when that menu was opened. */
fun sketchMenuWholeDeleteAllowed(openedIdentity: String?, currentIdentity: String?,
    controls: SketchDeleteControls): Boolean =
    openedIdentity != null && openedIdentity == currentIdentity &&
        controls.showWholeDelete && controls.wholeInObjectMenu
