package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.geometry.Rect2
import com.example.boschlaser.shared.geometry.Vec2

data class SelectionWindow(val start: Vec2, val end: Vec2) {
    val crossing get() = end.x < start.x
    val bounds get() = Rect2(
        Vec2(minOf(start.x, end.x), minOf(start.y, end.y)),
        Vec2(maxOf(start.x, end.x), maxOf(start.y, end.y)),
    )
}

data class BoxSelection(
    val selected: Set<Selection> = emptySet(),
    val dependent: Set<Selection> = emptySet(),
    val window: SelectionWindow? = null,
    val candidates: Set<Selection> = emptySet(),
    internal val startWorld: Vec2? = null,
    internal val startScreen: Vec2? = null,
)
