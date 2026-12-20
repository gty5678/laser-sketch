package com.example.boschlaser.ui

import com.example.boschlaser.shared.annotation.AnnotationDocument
import com.example.boschlaser.shared.annotation.AnnotationHitTest
import com.example.boschlaser.shared.annotation.AnnotationHitTolerances
import com.example.boschlaser.shared.annotation.AnnotationSelectionTarget
import com.example.boschlaser.shared.annotation.DimensionAnnotation
import com.example.boschlaser.shared.annotation.PhotoPoint
import com.example.boschlaser.shared.geometry.Vec2
import kotlin.math.abs
import kotlin.test.*

class PhotoViewportStateTest {
    @Test fun fitMatchesLegacyContainViewportAndRoundTripsInverse() {
        val canvas = Vec2(400.0, 700.0)
        val photo = Vec2(800.0, 400.0)
        val state = PhotoViewportState.fit(canvas, photo)
        val viewport = state.viewport()!!
        assertEquals(fitPhotoViewport(canvas, photo), viewport)
        val point = PhotoPoint(.25, .75)
        val screen = state.photoToScreen(point)!!
        assertEquals(point.x, state.screenToPhoto(screen)!!.x, 1e-12)
        assertEquals(point.y, state.screenToPhoto(screen)!!.y, 1e-12)
    }

    @Test fun panMovesDisplayedPhotoAndHitTestTogether() {
        val document = AnnotationDocument(mapOf("d" to DimensionAnnotation("d",
            PhotoPoint(.25, .5), PhotoPoint(.75, .5), "", -1)))
        val base = PhotoViewportState.fit(Vec2(400.0, 400.0), Vec2(400.0, 400.0))
        val moved = base.panBy(Vec2(40.0, -20.0))
        val before = base.photoToScreen(PhotoPoint(.5, .5))!!
        val after = moved.photoToScreen(PhotoPoint(.5, .5))!!
        assertEquals(before + Vec2(40.0, -20.0), after)
        val viewport = moved.viewport()!!
        val hit = AnnotationHitTest(document, Vec2(viewport.width, viewport.height),
            AnnotationHitTolerances(8.0, 8.0, 8.0, 8.0, 8.0))
        assertEquals(AnnotationSelectionTarget("d"), hit.pick(moved.screenToPhoto(after)!!))
        // The old screen location is no longer over the moved photo feature.
        val oldPoint = moved.screenToPhoto(before)!!
        assertNotEquals(AnnotationSelectionTarget("d"), hit.pick(oldPoint))
    }

    @Test fun zoomAroundFingerKeepsAnchorUnderSameScreenPointAtTwoX() {
        val state = PhotoViewportState.fit(Vec2(300.0, 500.0), Vec2(600.0, 300.0))
        val viewport = state.viewport()!!
        val anchor = viewport.screen(PhotoPoint(.8, .2))
        val zoomed = state.zoomAround(anchor, 2.0)
        assertTrue(abs(zoomed.zoom - 2.0) < 1e-9)
        val newViewport = zoomed.viewport()!!
        val screenAfter = newViewport.screen(PhotoPoint(.8, .2))
        assertEquals(anchor.x, screenAfter.x, 1e-6)
        assertEquals(anchor.y, screenAfter.y, 1e-6)
        assertEquals(newViewport.width, viewport.width * 2.0, 1e-6)
        // A two-times zoomed endpoint remains hittable with the same shared inverse transform.
        val document = AnnotationDocument(mapOf("d" to DimensionAnnotation("d",
            PhotoPoint(.8, .2), PhotoPoint(.9, .2), "", -1)))
        val hit = AnnotationHitTest(document, Vec2(newViewport.width, newViewport.height),
            AnnotationHitTolerances(8.0, 8.0, 8.0, 8.0, 8.0))
        assertEquals(AnnotationSelectionTarget("d"), hit.pick(zoomed.screenToPhoto(screenAfter)!!))
    }

    @Test fun twoPointerUpdatePansAndZoomsAroundMovingCentroid() {
        val state = PhotoViewportState.fit(Vec2(400.0, 400.0), Vec2(400.0, 400.0))
        val anchorPhoto = state.screenToPhoto(Vec2(150.0, 200.0))!!
        val updated = twoPointerNavigationUpdate(Vec2(150.0, 200.0), Vec2(170.0, 190.0), 100.0, 200.0, state)
        assertEquals(2.0, updated.zoom, 1e-9)
        val anchored = updated.photoToScreen(anchorPhoto)!!
        assertEquals(170.0, anchored.x, 1e-6)
        assertEquals(190.0, anchored.y, 1e-6)
    }

    @Test fun refitAfterRotationKeepsPhotoCenterAtSameRelativePlaceAndZoom() {
        val portrait = PhotoViewportState.fit(Vec2(360.0, 640.0), Vec2(1200.0, 800.0)).zoomAround(Vec2(180.0, 200.0), 2.0)
        val before = portrait.viewport()!!
        val centerBefore = before.screen(PhotoPoint(.5, .5))
        val relBefore = Vec2(centerBefore.x / 360.0, centerBefore.y / 640.0)
        val landscape = portrait.refit(Vec2(640.0, 360.0), Vec2(1200.0, 800.0))
        assertEquals(2.0, landscape.zoom, 1e-9)
        val centerAfter = landscape.viewport()!!.screen(PhotoPoint(.5, .5))
        assertEquals(relBefore.x, centerAfter.x / 640.0, 1e-6)
        assertEquals(relBefore.y, centerAfter.y / 360.0, 1e-6)
    }
}
