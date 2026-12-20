package com.example.boschlaser.ui

import com.example.boschlaser.shared.annotation.PhotoPoint
import com.example.boschlaser.shared.geometry.Vec2
import kotlin.math.max

/**
 * Photo-only viewport: contain-fit plus pan and zoom around a screen anchor. Display, hit
 * testing, inverse projection and the magnifier all consume [viewport] from this one state.
 */
data class PhotoViewportState(
    val canvasSize: Vec2 = Vec2(0.0, 0.0),
    val photoSize: Vec2 = Vec2(0.0, 0.0),
    val zoom: Double = 1.0,
    val pan: Vec2 = Vec2(0.0, 0.0),
) {
    init {
        require(canvasSize.x.isFinite() && canvasSize.y.isFinite() && canvasSize.x >= 0.0 && canvasSize.y >= 0.0)
        require(photoSize.x.isFinite() && photoSize.y.isFinite() && photoSize.x >= 0.0 && photoSize.y >= 0.0)
        require(zoom.isFinite() && zoom >= 1.0)
        require(pan.x.isFinite() && pan.y.isFinite())
    }

    private val baseViewport: PhotoDrawingViewport?
        get() = if (canvasSize.x > 0.0 && canvasSize.y > 0.0 && photoSize.x > 0.0 && photoSize.y > 0.0)
            fitPhotoViewport(canvasSize, photoSize) else null

    /** Null until both the canvas and photo have a positive finite size. */
    fun viewport(): PhotoDrawingViewport? {
        val base = baseViewport ?: return null
        val width = base.width * zoom
        val height = base.height * zoom
        val centerX = canvasSize.x / 2.0
        val centerY = base.top + base.height / 2.0
        return PhotoDrawingViewport(centerX + pan.x - width / 2.0, centerY + pan.y - height / 2.0,
            width, height)
    }

    fun screenToPhoto(screen: Vec2, clampToPhoto: Boolean = false): PhotoPoint? {
        val current = viewport() ?: return null
        return current.photo(screen, clampToPhoto)
    }

    fun photoToScreen(point: PhotoPoint): Vec2? = viewport()?.screen(point)

    fun contains(screen: Vec2): Boolean {
        val current = viewport() ?: return false
        return screen.x >= current.left && screen.x <= current.left + current.width &&
            screen.y >= current.top && screen.y <= current.top + current.height
    }

    fun panBy(delta: Vec2): PhotoViewportState {
        if (baseViewport == null) return this
        return copy(pan = clampPan(pan + delta))
    }

    /** Keeps the photo point under [focus] at the same screen location while changing zoom. */
    fun zoomAround(focus: Vec2, factor: Double): PhotoViewportState {
        if (!factor.isFinite() || factor <= 0.0) return this
        val base = baseViewport ?: return this
        val current = viewport() ?: return this
        val nextZoom = (zoom * factor).coerceIn(1.0, MAX_ZOOM)
        if (nextZoom == zoom) return this
        val normalized = current.photo(focus)
        val width = base.width * nextZoom
        val height = base.height * nextZoom
        val left = focus.x - normalized.x * width
        val top = focus.y - normalized.y * height
        val centerX = canvasSize.x / 2.0
        val centerY = base.top + base.height / 2.0
        return copy(zoom = nextZoom, pan = clampPan(Vec2(left - centerX + width / 2.0,
            top - centerY + height / 2.0), nextZoom))
    }

    /**
     * A real container/photo size change (rotation or keyboard) re-fits the photo while keeping
     * the previous photo center at the same relative place in the canvas as far as possible.
     */
    fun refit(newCanvasSize: Vec2, newPhotoSize: Vec2): PhotoViewportState {
        if (newCanvasSize.x <= 0.0 || newCanvasSize.y <= 0.0 || newPhotoSize.x <= 0.0 || newPhotoSize.y <= 0.0) {
            return PhotoViewportState(newCanvasSize, newPhotoSize)
        }
        val oldBase = baseViewport
        val oldViewport = viewport()
        if (oldBase == null || oldViewport == null || canvasSize.x <= 0.0 || canvasSize.y <= 0.0) {
            return PhotoViewportState(newCanvasSize, newPhotoSize)
        }
        val oldCenterScreen = oldViewport.screen(PhotoPoint(0.5, 0.5))
        val ratioX = if (canvasSize.x > 0.0) oldCenterScreen.x / canvasSize.x else 0.5
        val ratioY = if (canvasSize.y > 0.0) oldCenterScreen.y / canvasSize.y else 0.5
        val newBase = fitPhotoViewport(newCanvasSize, newPhotoSize)
        val width = newBase.width * zoom
        val height = newBase.height * zoom
        val targetCenter = Vec2(ratioX * newCanvasSize.x, ratioY * newCanvasSize.y)
        val left = targetCenter.x - width / 2.0
        val top = targetCenter.y - height / 2.0
        val centerX = newCanvasSize.x / 2.0
        val centerY = newBase.top + newBase.height / 2.0
        val next = PhotoViewportState(newCanvasSize, newPhotoSize, zoom,
            Vec2(left - centerX + width / 2.0, top - centerY + height / 2.0))
        return next.copy(pan = next.clampPan(next.pan))
    }

    private fun clampPan(value: Vec2, atZoom: Double = zoom): Vec2 {
        val base = baseViewport ?: return Vec2(0.0, 0.0)
        val limitX = max(canvasSize.x, base.width * atZoom) * 0.75
        val limitY = max(canvasSize.y, base.height * atZoom) * 0.75
        return Vec2(value.x.coerceIn(-limitX, limitX), value.y.coerceIn(-limitY, limitY))
    }

    companion object {
        const val MAX_ZOOM = 8.0

        fun fit(canvasSize: Vec2, photoSize: Vec2): PhotoViewportState =
            PhotoViewportState(canvasSize, photoSize, 1.0, Vec2(0.0, 0.0))
    }
}

/** Screen delta and centroid helpers shared by Android MotionEvent and iOS pointerInput adapters. */
fun twoPointerNavigationUpdate(previousCentroid: Vec2, currentCentroid: Vec2,
    previousDistance: Double, currentDistance: Double, state: PhotoViewportState): PhotoViewportState {
    val panned = state.panBy(currentCentroid - previousCentroid)
    if (!previousDistance.isFinite() || !currentDistance.isFinite() ||
        previousDistance <= 1e-6 || currentDistance <= 1e-6) return panned
    return panned.zoomAround(currentCentroid, currentDistance / previousDistance)
}
