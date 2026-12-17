package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.model.Floor
import com.example.boschlaser.shared.model.SketchDocument

data class AddFloorCommand(val floor: Floor) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? =
        if (floor.id in document.floors) null else document.copy(floors = document.floors + (floor.id to floor))
}

data class UpdateFloorCommand(val floor: Floor) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? =
        if (floor.id !in document.floors) null else document.copy(floors = document.floors + (floor.id to floor))
}

data class DeleteFloorCommand(val id: String) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? =
        if (id !in document.floors) null else document.copy(floors = document.floors - id)
}
