package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.model.AnnotationStyle
import com.example.boschlaser.shared.model.Decoration
import com.example.boschlaser.shared.model.Floor
import com.example.boschlaser.shared.model.Note
import com.example.boschlaser.shared.model.Stair
import com.example.boschlaser.shared.model.RoomLabel
import com.example.boschlaser.shared.model.Board
import com.example.boschlaser.shared.model.Column
import com.example.boschlaser.shared.model.Opening
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.SketchLine
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.model.WallDimension

/** History retains changed entities only, rather than a full document for every edit. */
class CommandManager(initial: SketchDocument = SketchDocument(), private val historyLimit: Int = 100) {
    init { require(historyLimit > 0) }
    var document: SketchDocument = initial.copy(
        rooms = initial.rooms.toMap(), notes = initial.notes.toMap(), walls = initial.walls.toMap(), openings = initial.openings.toMap(), columns = initial.columns.toMap(), dimensions = initial.dimensions.toMap(), boards = initial.boards.toMap(), floors = initial.floors.toMap(), stairs = initial.stairs.toMap(), decorations = initial.decorations.toMap(), lines = initial.lines.toMap(),
    )
        private set
    private val undoStack = ArrayDeque<DocumentDelta>()
    private val redoStack = ArrayDeque<DocumentDelta>()
    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    fun execute(command: SketchCommand, transform: (SketchDocument) -> SketchDocument = { it }): Boolean {
        val applied = command.apply(document) ?: return false
        val updated = transform(applied)
        if (updated == document) return false
        val delta = DocumentDelta.between(document, updated)
        document = updated
        undoStack.addLast(delta)
        if (undoStack.size > historyLimit) undoStack.removeFirst()
        redoStack.clear()
        return true
    }
    fun undo(): Boolean {
        val delta = undoStack.removeLastOrNull() ?: return false
        document = delta.apply(document, forward = false)
        redoStack.addLast(delta)
        return true
    }
    fun redo(): Boolean {
        val delta = redoStack.removeLastOrNull() ?: return false
        document = delta.apply(document, forward = true)
        undoStack.addLast(delta)
        return true
    }
    fun replace(document: SketchDocument) {
        this.document = document.copy(rooms = document.rooms.toMap(), notes = document.notes.toMap(), walls = document.walls.toMap(),
            openings = document.openings.toMap(), columns = document.columns.toMap(), dimensions = document.dimensions.toMap(), boards = document.boards.toMap(), floors = document.floors.toMap(), stairs = document.stairs.toMap(), decorations = document.decorations.toMap(), lines = document.lines.toMap())
        undoStack.clear()
        redoStack.clear()
    }
}

private data class EntityChange<T>(val before: T?, val after: T?)
private data class DrawingSettingsChange(val drawingScale: Double, val annotationStyle: AnnotationStyle)
private data class DocumentDelta(
    val drawingSettings: Pair<DrawingSettingsChange, DrawingSettingsChange>?,
    val rooms: Map<String, EntityChange<RoomLabel>>,
    val roomOrder: Pair<List<String>, List<String>>?,
    val notes: Map<String, EntityChange<Note>>,
    val noteOrder: Pair<List<String>, List<String>>?,
    val decorations: Map<String, EntityChange<Decoration>>,
    val decorationOrder: Pair<List<String>, List<String>>?,
    val stairs: Map<String, EntityChange<Stair>>,
    val stairOrder: Pair<List<String>, List<String>>?,
    val boards: Map<String, EntityChange<Board>>,
    val boardOrder: Pair<List<String>, List<String>>?,
    val lines: Map<String, EntityChange<SketchLine>>,
    val lineOrder: Pair<List<String>, List<String>>?,
    val floors: Map<String, EntityChange<Floor>>,
    val floorOrder: Pair<List<String>, List<String>>?,
    val walls: Map<String, EntityChange<Wall>>,
    val openings: Map<String, EntityChange<Opening>>,
    val columns: Map<String, EntityChange<Column>>,
    val dimensions: Map<String, EntityChange<WallDimension>>,
    val wallOrder: Pair<List<String>, List<String>>?,
    val openingOrder: Pair<List<String>, List<String>>?,
    val columnOrder: Pair<List<String>, List<String>>?,
    val dimensionOrder: Pair<List<String>, List<String>>?,
) {
    fun apply(document: SketchDocument, forward: Boolean): SketchDocument {
        val settings = drawingSettings?.let { if (forward) it.second else it.first }
        return document.copy(
            drawingScale = settings?.drawingScale ?: document.drawingScale,
            annotationStyle = settings?.annotationStyle ?: document.annotationStyle,
            rooms = applyChanges(document.rooms, rooms, roomOrder, forward),
        notes = applyChanges(document.notes, notes, noteOrder, forward),
        decorations = applyChanges(document.decorations, decorations, decorationOrder, forward),
        stairs = applyChanges(document.stairs, stairs, stairOrder, forward),
        boards = applyChanges(document.boards, boards, boardOrder, forward),
        lines = applyChanges(document.lines, lines, lineOrder, forward),
        floors = applyChanges(document.floors, floors, floorOrder, forward),
        walls = applyChanges(document.walls, walls, wallOrder, forward),
        openings = applyChanges(document.openings, openings, openingOrder, forward),
        columns = applyChanges(document.columns, columns, columnOrder, forward),
        dimensions = applyChanges(document.dimensions, dimensions, dimensionOrder, forward),
        )
    }
    companion object {
        fun between(before: SketchDocument, after: SketchDocument) = DocumentDelta(
            if (before.drawingScale == after.drawingScale && before.annotationStyle == after.annotationStyle) null
            else DrawingSettingsChange(before.drawingScale, before.annotationStyle) to
                DrawingSettingsChange(after.drawingScale, after.annotationStyle),
            changes(before.rooms, after.rooms), order(before.rooms, after.rooms),
            changes(before.notes, after.notes), order(before.notes, after.notes),
            changes(before.decorations, after.decorations), order(before.decorations, after.decorations),
            changes(before.stairs, after.stairs), order(before.stairs, after.stairs),
            changes(before.boards, after.boards), order(before.boards, after.boards),
            changes(before.lines, after.lines), order(before.lines, after.lines),
            changes(before.floors, after.floors), order(before.floors, after.floors),
            changes(before.walls, after.walls), changes(before.openings, after.openings), changes(before.columns, after.columns),
            changes(before.dimensions, after.dimensions),
            order(before.walls, after.walls), order(before.openings, after.openings), order(before.columns, after.columns),
            order(before.dimensions, after.dimensions),
        )
        private fun <T> order(before: Map<String, T>, after: Map<String, T>): Pair<List<String>, List<String>>? =
            if (before.keys.toList() == after.keys.toList()) null else before.keys.toList() to after.keys.toList()
        private fun <T> changes(before: Map<String, T>, after: Map<String, T>): Map<String, EntityChange<T>> =
            (before.keys + after.keys).filter { before[it] != after[it] }
                .associateWith { EntityChange(before[it], after[it]) }
        private fun <T> applyChanges(
            source: Map<String, T>, changes: Map<String, EntityChange<T>>,
            order: Pair<List<String>, List<String>>?, forward: Boolean,
        ): Map<String, T> {
            val updated = source.toMutableMap().apply {
                changes.forEach { (id, change) ->
                    val value = if (forward) change.after else change.before
                    if (value == null) remove(id) else put(id, value)
                }
            }
            if (order == null) return updated.toMap()
            val keys = if (forward) order.second else order.first
            return keys.associateWith { updated.getValue(it) }
        }
    }
}
