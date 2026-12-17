package com.example.boschlaser.shared.model

import com.example.boschlaser.shared.geometry.Vec2

/** A floor finish anchored inside a wall-enclosed room; its region follows the current walls. */
data class Floor(
    val id: String,
    val anchor: Vec2,
    val fill: BoardFill = BoardFill.WOOD,
) {
    init {
        require(id.isNotBlank())
        require(anchor.x.isFinite() && anchor.y.isFinite())
    }
}
