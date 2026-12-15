package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.model.*

data class AddStairCommand(val stair: Stair) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? = if (stair.id in document.stairs) null
        else document.copy(stairs = document.stairs + (stair.id to stair))
}
data class UpdateStairCommand(val stair: Stair) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? = if (stair.id !in document.stairs) null
        else document.copy(stairs = document.stairs + (stair.id to stair))
}
data class DeleteStairCommand(val id: String) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? = if (id !in document.stairs) null else document.copy(stairs = document.stairs - id)
}
