package com.example.boschlaser.ui

import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.sketchContentBounds
import com.example.boschlaser.shared.model.*
import kotlin.test.*

class SketchExportLayoutTest {
    @Test fun hidingAnnotationsPreservesScaleBarAndAutomaticDimensionPreference() {
        val options = SketchSceneOptions(100.0, rotationHandleOffsetPx = 0.0)
        val hidden = options.withAnnotationVisibility(false)
        assertFalse(hidden.showDimensions)
        assertFalse(hidden.showAutomaticDimensions)
        assertFalse(hidden.showNotes)
        assertFalse(hidden.showRoomLabels)
        assertFalse(hidden.showStairDirectionLabels)
        assertFalse(hidden.showStairArrows)
        assertTrue(hidden.showScaleBar)
        assertTrue(options.withAnnotationVisibility(true).showDimensions)
        assertFalse(options.copy(showAutomaticDimensions = false).withAnnotationVisibility(true).showAutomaticDimensions)
    }

    @Test fun distantRoomIsFramedForExportButDoesNotShrinkTheThumbnail() {
        val room = RoomLabel("room", "Room", Vec2(50000.0, 0.0))
        val document = SketchDocument(rooms = mapOf(room.id to room))
        val size = Vec2(1600.0, 1200.0)
        assertEquals(size * .5, sketchExportViewport(document, size).worldToScreen(room.anchor))
        assertEquals(SketchDocument(), sketchThumbnailDocument(document))
    }

    @Test fun longWallFitsTheThumbnailWithoutChangingExportScaleLimits() {
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(60000.0, 0.0))
        val document = SketchDocument(walls = mapOf(wall.id to wall))
        val size = Vec2(240.0, 240.0)
        val preview = sketchThumbnailViewport(document, size)
        assertTrue(preview.worldToScreen(wall.start).x > 0.0)
        assertTrue(preview.worldToScreen(wall.end).x < size.x)
        assertEquals(.03, sketchExportViewport(document, size).scale, 1e-12)
    }

    @Test fun thumbnailHidesStairDirectionsRoomLabelsAndNotesWhileEditingKeepsThem() {
        val thumbnail = sketchThumbnailSceneOptions()
        assertFalse(thumbnail.showStairDirectionLabels)
        assertFalse(thumbnail.showRoomLabels)
        assertFalse(thumbnail.showNotes)
        val editing = SketchSceneOptions(100.0, rotationHandleOffsetPx = 0.0)
        assertTrue(editing.showStairDirectionLabels)
        assertTrue(editing.showRoomLabels)
        assertTrue(editing.showNotes)
        val note = Note("note", "Check", Vec2(100.0, 100.0), Vec2(400.0, 0.0))
        val source = SketchDocument(notes = mapOf(note.id to note))
        assertTrue(sketchThumbnailDocument(source).notes.isEmpty())
        assertEquals(note, source.notes.getValue(note.id))
    }

    @Test fun thumbnailOmitsDimensionsWithoutChangingSourceAndScalesWithDensity() {
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(3000.0, 0.0))
        val other = wall.copy(id = "other", start = Vec2(0.0, 2000.0), end = Vec2(3000.0, 2000.0))
        val dimension = WallDimension("dimension", WallFaceReference(wall.id, WallFaceSide.LEFT),
            WallFaceReference(other.id, WallFaceSide.RIGHT), Vec2(50000.0, 50000.0))
        val source = SketchDocument(walls = mapOf(wall.id to wall, other.id to other), dimensions = mapOf(dimension.id to dimension))
        val thumbnail = sketchThumbnailDocument(source)
        assertTrue(thumbnail.dimensions.isEmpty())
        assertEquals(source.walls, thumbnail.walls)
        assertEquals(dimension, source.dimensions[dimension.id])
        val small = sketchThumbnailViewport(thumbnail, Vec2(180.0, 240.0))
        val large = sketchThumbnailViewport(thumbnail, Vec2(540.0, 720.0))
        assertEquals(small.scale * 3.0, large.scale, 1e-12)
        assertEquals(small.offset.x * 3.0, large.offset.x, 1e-9)
        assertEquals(small.offset.y * 3.0, large.offset.y, 1e-9)
    }

    @Test fun emptyExportRetainsDefaultBoundsAndNinetyPixelMargin() {
        val document = SketchDocument()
        val bounds = sketchContentBounds(document)
        assertEquals(Vec2(-2500.0, -1800.0), bounds.min)
        assertEquals(Vec2(2500.0, 1800.0), bounds.max)
        val viewport = sketchExportViewport(document, Vec2(1600.0, 1200.0))
        assertEquals(1020.0 / 3600.0, viewport.scale, 1e-12)
        assertEquals(Vec2(800.0, 600.0), viewport.offset)
        assertEquals(90.0, viewport.worldToScreen(bounds.min).y, 1e-9)
    }

    @Test fun framingUsesActualWallBodiesAndColumnOutlinesWithExistingPadding() {
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(2000.0, 0.0), 240.0, WallAlignment.LEFT)
        val column = RectColumn("column", Vec2(3000.0, 500.0), 200.0, 300.0)
        val document = SketchDocument(walls = mapOf(wall.id to wall), columns = mapOf(column.id to column))
        val body = com.example.boschlaser.shared.geometry.WallNetworkGeometry.bodyPolygon(wall, listOf(wall))
        val joints = com.example.boschlaser.shared.geometry.WallNetworkGeometry.jointPolygons(listOf(wall)).flatten()
        val corners = com.example.boschlaser.shared.geometry.ColumnGeometry.corners(column)
        val points = body + joints + corners
        val bounds = sketchContentBounds(document)
        assertEquals(points.minOf { it.x } - 800.0, bounds.min.x, 1e-9)
        assertEquals(points.minOf { it.y } - 800.0, bounds.min.y, 1e-9)
        assertEquals(points.maxOf { it.x } + 800.0, bounds.max.x, 1e-9)
        assertEquals(points.maxOf { it.y } + 800.0, bounds.max.y, 1e-9)
        val viewport = sketchExportViewport(document, Vec2(1600.0, 1200.0))
        points.forEach { point ->
            val screen = viewport.worldToScreen(point)
            assertTrue(screen.x >= 0.0 && screen.x <= 1600.0 && screen.y >= 0.0 && screen.y <= 1200.0)
        }
    }

    @Test fun largePreciseCoordinatesRemainCenteredWithoutFloatNarrowing() {
        val center = Vec2(123456789.123456789, -123456789.987654321)
        val column = CircularColumn("column", center, 100.0)
        val document = SketchDocument(columns = mapOf(column.id to column))
        val viewport = sketchExportViewport(document, Vec2(1600.0, 1200.0))
        val actual = viewport.worldToScreen(center)
        assertEquals(800.0, actual.x, 1e-7)
        assertEquals(600.0, actual.y, 1e-7)
        assertEquals(.5, viewport.scale, 0.0)
        assertEquals(center, document.columns.getValue(column.id).center)
    }

    @Test fun smallExportKeepsMinimumScaleAndRejectsNonPositiveSize() {
        val document = SketchDocument()
        assertEquals(.03, sketchExportViewport(document, Vec2(100.0, 100.0)).scale, 0.0)
        assertFailsWith<IllegalArgumentException> { sketchExportViewport(document, Vec2(0.0, 100.0)) }
        assertFailsWith<IllegalArgumentException> { sketchExportViewport(document, Vec2(100.0, -1.0)) }
    }

    @Test fun exportFramingIncludesCeilingContourShadowEvenWhenWallShadowIsOff() {
        val contour = SketchLine("c", listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0), Vec2(1000.0, 1000.0), Vec2(0.0, 1000.0)),
            closed = true, purpose = LinePurpose.CEILING_PROJECTION, heightMm = 2000.0)
        val document = SketchDocument(lines = mapOf("c" to contour))
        val size = Vec2(1600.0, 1200.0)
        val lighting = com.example.boschlaser.shared.geometry.PlanLighting(false, 0.0, 45.0)
        val viewport = sketchExportViewport(document, size, lighting)
        val shadowPoint = Vec2(-2000.0, 500.0)
        val screen = viewport.worldToScreen(shadowPoint)
        assertTrue(screen.x >= 0.0 && screen.x <= size.x && screen.y >= 0.0 && screen.y <= size.y)
        // An unset height uses the 3000 mm default, so framing must include that longer shadow too.
        val defaultViewport = sketchExportViewport(document.copy(lines = mapOf("c" to contour.copy(heightMm = null))), size, lighting)
        val defaultShadow = defaultViewport.worldToScreen(Vec2(-3000.0, 500.0))
        assertTrue(defaultShadow.x >= 0.0 && defaultShadow.x <= size.x)
        // Turning the separate ceiling shadow toggle off drops its shadow from export framing.
        val withoutShadow = sketchExportViewport(document, size, lighting, showCeilingShadow = false)
        assertTrue(withoutShadow.worldToScreen(shadowPoint).x < 0.0)
    }
}
