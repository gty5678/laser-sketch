package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.Selection

/** Stable object type key; geometry edits of the same object never change panel identity. */
fun Selection.typeKey(): String = when (this) {
    is Selection.Wall -> "wall"
    is Selection.Column -> "column"
    is Selection.Opening -> "opening"
    is Selection.Dimension -> "dimension"
    is Selection.Decoration -> "decoration"
    is Selection.Stair -> "stair"
    is Selection.Board -> "board"
    is Selection.Floor -> "floor"
    is Selection.Note -> "note"
    is Selection.Line -> "line"
}

/** Property panel identity: project + object type + object ID, with rooms kept distinct. */
fun sketchPropertyIdentity(projectId: String?, selection: Selection?, selectedRoomId: String?): String? = when {
    selectedRoomId != null -> "${projectId.orEmpty()}|room|$selectedRoomId"
    selection != null -> "${projectId.orEmpty()}|${selection.typeKey()}|${selection.id}"
    else -> null
}

/** Menu identity additionally tracks vertex/box changes so an open menu closes on a stale target. */
fun sketchActionMenuIdentity(projectId: String?, state: EditorState): String {
    val selected = state.selection
    return buildString {
        append(projectId.orEmpty())
        append('|').append(state.tool)
        append('|').append(selected?.let { "${it.typeKey()}:${it.id}" }.orEmpty())
        append('|').append(state.selectedRoomId.orEmpty())
        append('|').append(state.selectedBoardVertex)
        append('|').append(state.selectedLineVertex)
        append('|').append(state.boxSelection?.selected?.map { "${it.typeKey()}:${it.id}" }?.sorted()?.joinToString(",").orEmpty())
    }
}
