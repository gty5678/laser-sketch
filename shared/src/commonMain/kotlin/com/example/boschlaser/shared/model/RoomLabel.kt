package com.example.boschlaser.shared.model

import com.example.boschlaser.shared.geometry.Vec2

enum class RoomUnit(val symbol: String, private val unitsPerMeter: Double) {
    METERS("m", 1.0),
    CENTIMETERS("cm", 100.0),
    MILLIMETERS("mm", 1000.0);

    val areaSymbol get() = "$symbol²"

    fun length(meters: Double) = meters * unitsPerMeter
    fun area(squareMeters: Double) = squareMeters * unitsPerMeter * unitsPerMeter
}

/** A point inside the room identifies the wall-bounded region after edits. */
data class RoomLabel(
    val id: String,
    val name: String,
    val anchor: Vec2,
    val unit: RoomUnit = RoomUnit.METERS,
) {
    init {
        require(id.isNotBlank() && name.isNotBlank() && name.length <= MAX_NAME_LENGTH)
        require(name.none { it.isISOControl() })
        require(anchor.x.isFinite() && anchor.y.isFinite())
    }

    companion object {
        const val MAX_NAME_LENGTH = 80
    }
}
