package com.example.boschlaser.ui

/** Interactive viewport scale in pixels per millimetre. */
object SketchZoom {
    fun android(scale: Float): Float = scale.coerceIn(.0025f, 1.2f)

    fun ios(scale: Double, density: Double): Double = scale.coerceIn(.001 * density, 2.0 * density)
}
