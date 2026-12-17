package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.geometry.StairGeometry
import com.example.boschlaser.shared.model.*

data class AddStairCommand(val stair: Stair) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? = if (stair.id in document.stairs) null
        else document.copy(stairs = document.stairs + (stair.id to stair))
}
data class UpdateStairCommand(val stair: Stair) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? = if (stair.id !in document.stairs) null
        else document.copy(stairs = document.stairs + (stair.id to stair))
}
/** Rotates about the entrance origin; aligned stairs stay a no-op without history. */
data class StraightenStairCommand(val stairId: String) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? {
        val stair = document.stairs[stairId] ?: return null
        val rotation = StairGeometry.alignedRotation(stair.rotation)
        if (rotation == stair.rotation) return document
        return UpdateStairCommand(stair.copy(rotation = rotation)).apply(document)
    }
}
data class DeleteStairCommand(val id: String) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? = if (id !in document.stairs) null else document.copy(stairs = document.stairs - id)
}
