package com.example.boschlaser.shared.model

import com.example.boschlaser.shared.geometry.Vec2

/** Free text annotation anchored at its text centre, with an optional leader arrow tip. */
data class Note(
    val id: String,
    val text: String,
    val anchor: Vec2,
    val leader: Vec2? = null,
    /** Optional paper-space text height in millimetres; null uses AnnotationStyle.noteTextHeightMm. */
    val heightMm: Double? = null,
) {
    init {
        require(id.isNotBlank())
        require(validText(text))
        require(anchor.x.isFinite() && anchor.y.isFinite())
        require(leader == null || leader.x.isFinite() && leader.y.isFinite())
        require(heightMm == null || AnnotationStyle.validPaperSize(heightMm))
    }

    companion object {
        const val MAX_TEXT_LENGTH = 80
        fun validText(text: String): Boolean =
            text.isNotBlank() && text.length <= MAX_TEXT_LENGTH && text.none { it.isISOControl() }
    }
}
