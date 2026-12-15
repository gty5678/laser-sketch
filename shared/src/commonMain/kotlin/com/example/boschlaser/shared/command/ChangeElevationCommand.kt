package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.model.SketchDocument

/** Validates the entire draft before changing either entity. */
data class ChangeElevationCommand(val id: String, val height: Double, val sillHeight: Double? = null) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? {
        if (!height.isFinite() || height <= 0.0 || height > 100000.0 ||
            sillHeight?.let { !it.isFinite() || it < 0.0 || it > 100000.0 } == true) return null
        document.walls[id]?.let { return document.copy(walls = document.walls + (id to it.copy(height = height))) }
        document.openings[id]?.let { return document.copy(openings = document.openings +
            (id to it.copy(height = height, sillHeight = sillHeight ?: it.sillHeight))) }
        return null
    }
}
