package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.command.*
import com.example.boschlaser.shared.model.SketchDocument

object SelectionManager {
    fun valid(document: SketchDocument, selection: Selection?): Selection? = when (selection) {
        is Selection.Wall -> selection.takeIf { it.id in document.walls }
        is Selection.Column -> selection.takeIf { it.id in document.columns }
        is Selection.Opening -> selection.takeIf { it.id in document.openings }
        is Selection.Dimension -> selection.takeIf { it.id in document.dimensions }
        is Selection.Note -> selection.takeIf { it.id in document.notes }
        is Selection.Decoration -> selection.takeIf { it.id in document.decorations }
        is Selection.Stair -> selection.takeIf { it.id in document.stairs }
        is Selection.Board -> selection.takeIf { it.id in document.boards }
        is Selection.Floor -> selection.takeIf { it.id in document.floors }
        is Selection.Line -> selection.takeIf { it.id in document.lines }
        null -> null
    }

    fun delete(selection: Selection): SketchCommand = when (selection) {
        is Selection.Wall -> DeleteWallCommand(selection.id)
        is Selection.Column -> DeleteColumnCommand(selection.id)
        is Selection.Opening -> DeleteOpeningCommand(selection.id)
        is Selection.Dimension -> DeleteWallDimensionCommand(selection.id)
        is Selection.Note -> DeleteNoteCommand(selection.id)
        is Selection.Decoration -> DeleteDecorationCommand(selection.id)
        is Selection.Stair -> DeleteStairCommand(selection.id)
        is Selection.Board -> DeleteBoardCommand(selection.id)
        is Selection.Floor -> DeleteFloorCommand(selection.id)
        is Selection.Line -> DeleteLineCommand(selection.id)
    }

    internal fun deleteAll(selections: Set<Selection>) = SketchCommand { document ->
        if (selections.isEmpty() || selections.any { valid(document, it) == null }) return@SketchCommand null
        var result = document
        for (selection in selections) {
            // An earlier deletion may already have removed a hosted opening or dependent dimension.
            if (valid(result, selection) != null) result = delete(selection).apply(result) ?: return@SketchCommand null
        }
        result
    }
}
