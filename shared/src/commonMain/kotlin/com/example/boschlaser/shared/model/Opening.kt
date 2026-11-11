package com.example.boschlaser.shared.model

enum class OpeningType { DOOR, WINDOW }
enum class DoorStyle { SINGLE, DOUBLE, SLIDING, OPENING }
/** Offset is the opening CENTER distance from the host reference-line start, in mm. */
data class Opening(
    val id: String,
    val hostWallId: String,
    val offset: Double,
    val width: Double,
    val type: OpeningType,
    val flipped: Boolean = false,
    val hingeFlipped: Boolean = false,
    val doorStyle: DoorStyle = DoorStyle.SINGLE,
    val height: Double = if (type == OpeningType.DOOR) 2200.0 else 800.0,
    val sillHeight: Double = if (type == OpeningType.DOOR) 0.0 else 800.0,
) {
    init {
        require(id.isNotBlank() && hostWallId.isNotBlank())
        require(offset.isFinite() && offset >= 0.0)
        require(height.isFinite() && height > 0.0 && height <= 100000.0)
        require(sillHeight.isFinite() && sillHeight >= 0.0 && sillHeight <= 100000.0)
        require(width.isFinite() && width > 0.0)
    }
}

