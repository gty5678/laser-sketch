package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.model.*

data class AddDecorationCommand(val decoration: Decoration) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? = if (decoration.id in document.decorations) null
        else document.copy(decorations = document.decorations + (decoration.id to decoration))
}
data class UpdateDecorationCommand(val decoration: Decoration) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? = if (decoration.id !in document.decorations) null
        else document.copy(decorations = document.decorations + (decoration.id to decoration))
}
data class DeleteDecorationCommand(val id: String) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? = if (id !in document.decorations) null
        else document.copy(decorations = document.decorations - id)
}
