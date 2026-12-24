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

    @Test fun longWallFitsThumbnailAndExportCanvasWithoutFixedMinimumScale() {
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(60000.0, 0.0))
        val document = SketchDocument(walls = mapOf(wall.id to wall))
        val size = Vec2(240.0, 240.0)
        val preview = sketchThumbnailViewport(document, size)
        assertTrue(preview.scale > 0.0 && preview.scale.isFinite())
        assertTrue(preview.worldToScreen(wall.start).x > 0.0)
        assertTrue(preview.worldToScreen(wall.end).x < size.x)
        val export = sketchExportViewport(document, Vec2(1600.0, 1200.0))
        assertTrue(export.scale > 0.0 && export.scale.isFinite())
        assertTrue(export.scale < .03)
        for (corner in frameCorners(sketchContentBounds(document))) assertVisible(export.worldToScreen(corner), Vec2(1600.0, 1200.0))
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
        points.forEach { assertVisible(viewport.worldToScreen(it), Vec2(1600.0, 1200.0)) }
    }

    @Test fun largePreciseCoordinatesRemainCenteredWithoutFloatNarrowing() {
        val center = Vec2(123456789.123456789, -123456789.987654321)
        val column = CircularColumn("column", center, 100.0)
        val document = SketchDocument(columns = mapOf(column.id to column))
        val viewport = sketchExportViewport(document, Vec2(1600.0, 1200.0))
        val actual = viewport.worldToScreen(center)
        assertEquals(800.0, actual.x, 1e-7)
        assertEquals(600.0, actual.y, 1e-7)
        assertEquals(1020.0 / 1700.0, viewport.scale, 1e-12)
        assertEquals(center, document.columns.getValue(column.id).center)
    }

    @Test fun smallExportKeepsPositiveFiniteScaleAndRejectsInvalidSizes() {
        val document = SketchDocument()
        val viewport = sketchExportViewport(document, Vec2(100.0, 100.0))
        assertEquals(80.0 / 5000.0, viewport.scale, 1e-12)
        for (corner in frameCorners(sketchContentBounds(document))) assertVisible(viewport.worldToScreen(corner), Vec2(100.0, 100.0))
        assertFailsWith<IllegalArgumentException> { sketchExportViewport(document, Vec2(0.0, 100.0)) }
        assertFailsWith<IllegalArgumentException> { sketchExportViewport(document, Vec2(100.0, -1.0)) }
        assertFailsWith<IllegalArgumentException> { sketchExportViewport(document, Vec2(Double.NaN, 100.0)) }
        assertFailsWith<IllegalArgumentException> { sketchExportViewport(document, Vec2(100.0, Double.POSITIVE_INFINITY)) }
    }

    @Test fun exportFramingCoversLongSpansVerticalExtremesNegativeCoordinatesAndTinyCanvases() {
        val documents = listOf(
            SketchDocument(walls = mapOf("h80" to Wall("h80", Vec2(0.0, 0.0), Vec2(80000.0, 0.0)))),
            SketchDocument(walls = mapOf("h100" to Wall("h100", Vec2(-50000.0, -20000.0), Vec2(50000.0, -20000.0)))),
            SketchDocument(walls = mapOf("h150" to Wall("h150", Vec2(0.0, 0.0), Vec2(150000.0, 0.0)))),
            SketchDocument(walls = mapOf("v150" to Wall("v150", Vec2(0.0, 0.0), Vec2(0.0, 150000.0)))),
            SketchDocument(walls = mapOf("wide" to Wall("wide", Vec2(-100000.0, 0.0), Vec2(100000.0, 0.0), 1000.0))),
            SketchDocument(
                walls = mapOf("w" to Wall("w", Vec2(-3000.0, -2000.0), Vec2(5000.0, -2000.0), 600.0, WallAlignment.LEFT)),
                columns = mapOf("c" to CircularColumn("c", Vec2(6000.0, 4000.0), 4000.0)),
                notes = mapOf("n" to Note("n", "A long note that must stay visible", Vec2(-6000.0, 5000.0), Vec2(9000.0, 8000.0))),
            ),
        )
        val sizes = listOf(Vec2(1600.0, 1200.0), Vec2(2000.0, 2000.0), Vec2(100.0, 100.0),
            Vec2(1600.0, 60.0), Vec2(60.0, 1600.0), Vec2(32.0, 32.0))
        for (document in documents) for (size in sizes) {
            val viewport = sketchExportViewport(document, size)
            assertTrue(viewport.scale.isFinite() && viewport.scale > 0.0, "scale=$viewport")
            val bounds = sketchContentBounds(document)
            for (corner in frameCorners(bounds)) assertVisible(viewport.worldToScreen(corner), size)
            // Every actual content anchor/outline point is inside the framed bounds and therefore the canvas.
            document.walls.values.forEach { wall -> assertVisible(viewport.worldToScreen(wall.start), size) }
        }
    }

    private fun frameCorners(bounds: com.example.boschlaser.shared.geometry.Rect2) = listOf(
        bounds.min, Vec2(bounds.max.x, bounds.min.y), bounds.max, Vec2(bounds.min.x, bounds.max.y))

    private fun assertVisible(point: Vec2, size: Vec2) {
        assertTrue(point.x.isFinite() && point.y.isFinite(), "Non-finite screen point $point")
        assertTrue(point.x >= -1e-6 && point.x <= size.x + 1e-6 && point.y >= -1e-6 && point.y <= size.y + 1e-6,
            "Point $point outside canvas $size")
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
