package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.model.Note
import com.example.boschlaser.shared.model.SketchDocument

data class AddNoteCommand(val note: Note) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? = if (note.id in document.notes) null
        else document.copy(notes = document.notes + (note.id to note))
}

data class UpdateNoteCommand(val note: Note) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? = if (note.id !in document.notes) null
        else document.copy(notes = document.notes + (note.id to note))
}

data class DeleteNoteCommand(val id: String) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? = if (id !in document.notes) null
        else document.copy(notes = document.notes - id)
}
