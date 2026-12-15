package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.command.*
import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.storage.*
import com.example.boschlaser.shared.export.sketchDxf
import com.example.boschlaser.shared.tool.PointerContext
import kotlin.test.*

class DecorationToolTest {
    private fun context(p: Vec2) = PointerContext(p,20.0,10.0,10.0,10.0,10.0,10.0)
    private fun tap(e: SketchEditor,p: Vec2) {
        e.pointerDown(p,context(p)); e.pointerUp(p,context(p))
    }
    @Test fun refinedTemplatesHaveStableBoundsAndIndependentOutlineAndDetailStrokes() {
        for (kind in DecorationKind.entries) {
            val item = Decoration("fixture",kind,width = 100.0,depth = 100.0)
            val strokes = DecorationGeometry.strokes(item)
            assertTrue(strokes.any { it.detail })
            assertTrue(strokes.any { !it.detail })
            assertEquals(strokes,DecorationGeometry.strokes(item))
            assertEquals(strokes.map { it.segment },DecorationGeometry.lines(item))
            for (stroke in strokes) for (point in listOf(stroke.segment.start,stroke.segment.end)) {
                assertTrue(point.x in -50.000001..50.000001,kind.name)
                assertTrue(point.y in -50.000001..50.000001,kind.name)
            }
        }
    }
    @Test fun everyKindPreviewsAndCommitsOnReleaseWithGridAndSingleUndo() {
        for (kind in DecorationKind.entries) {
            val e = SketchEditor()
            e.setTool(ToolType.DECORATION)
            e.placement = e.placement.copy(decoration = Decoration("placement",kind))
            val point = Vec2(149.0,251.0)
            val c = context(point).copy(gridStep = 100.0)
            e.pointerDown(point,c)
            assertTrue(e.document.decorations.isEmpty()); assertFalse(e.canUndo)
            assertEquals(Vec2(100.0,300.0),(e.state.preview as SketchPreview.Decoration).decoration.center)
            e.pointerUp(point,c)
            val item = e.document.decorations.values.single()
            assertEquals(kind,item.kind)
            assertEquals(Selection.Decoration(item.id),e.state.selection)
            assertNull(e.state.preview)
            assertTrue(e.undo()); assertTrue(e.document.decorations.isEmpty()); assertFalse(e.canUndo)
            assertTrue(e.redo()); assertEquals(item,e.document.decorations[item.id])
        }
    }
    @Test fun placementCancelDoesNotChangeDocumentAndFirstDragOnlyNavigates() {
        val item = Decoration("sofa",DecorationKind.SOFA)
        val e = SketchEditor(SketchDocument(decorations = mapOf(item.id to item)))
        e.setTool(ToolType.DECORATION); e.pointerDown(Vec2(3000.0,0.0),context(Vec2(3000.0,0.0))); e.cancelPointer()
        assertEquals(1,e.document.decorations.size); assertFalse(e.canUndo)
        e.setTool(ToolType.SELECT)
        e.pointerDown(Vec2(0.0,0.0),context(Vec2(0.0,0.0)))
        e.pointerMove(Vec2(300.0,100.0),context(Vec2(300.0,100.0)))
        e.pointerUp(Vec2(300.0,100.0),context(Vec2(300.0,100.0)))
        assertEquals(item,e.document.decorations[item.id]); assertFalse(e.canUndo)
        tap(e,Vec2(0.0,0.0)); assertEquals(Selection.Decoration(item.id),e.state.selection)
    }
    @Test fun selectedMoveAndRotationPreviewCancelAndUndoAtomically() {
        val item = Decoration("bed",DecorationKind.BED,rotation = 30.0,mirrorX = true)
        val e = SketchEditor(SketchDocument(decorations = mapOf(item.id to item)))
        e.select(Selection.Decoration(item.id))
        val a = Vec2(100.0,100.0); val b = Vec2(400.0,300.0)
        e.pointerDown(a,context(a)); e.pointerMove(b,context(b))
        assertEquals(Vec2(300.0,200.0),e.renderDocument.decorations.getValue(item.id).center)
        assertEquals(item,e.document.decorations[item.id])
        e.interruptPointerForViewportChange(); assertEquals(item,e.renderDocument.decorations[item.id])
        e.pointerDown(a,context(a)); e.pointerMove(b,context(b)); e.pointerUp(b,context(b))
        assertTrue(e.undo()); assertEquals(item,e.document.decorations[item.id])
        e.select(Selection.Decoration(item.id))
        val handle = DecorationGeometry.rotationHandle(item,1.0)
        val delta = handle-item.center
        val end = item.center+Vec2(-delta.y,delta.x)
        e.pointerDown(handle,context(handle))
        assertTrue(e.state.selectionGesture?.target is SelectionGestureTarget.DecorationRotation)
        e.pointerMove(end,context(end))
        assertEquals(120.0,e.renderDocument.decorations.getValue(item.id).rotation,1e-6)
        e.cancelPointer(); assertEquals(item,e.renderDocument.decorations[item.id])
        e.pointerDown(handle,context(handle)); e.pointerMove(end,context(end)); e.pointerUp(end,context(end))
        assertEquals(120.0,e.document.decorations.getValue(item.id).rotation,1e-6)
        assertTrue(e.undo()); assertEquals(item,e.document.decorations[item.id])
    }
    @Test fun mirrorsTransformGeometryAroundCentreAndSurviveHistoryDeletion() {
        val item = Decoration("sofa",DecorationKind.SOFA,center = Vec2(123.0,456.0))
        val e = SketchEditor(SketchDocument(decorations = mapOf(item.id to item)))
        val mirrored = item.copy(mirrorX = true,mirrorY = true)
        DecorationGeometry.lines(item).zip(DecorationGeometry.lines(mirrored)).forEach { (a,b) ->
            assertEquals(item.center.x*2-a.start.x,b.start.x,1e-6)
            assertEquals(item.center.y*2-a.start.y,b.start.y,1e-6)
        }
        assertTrue(e.execute(UpdateDecorationCommand(mirrored)))
        assertFalse(e.execute(UpdateDecorationCommand(mirrored)))
        e.select(Selection.Decoration(item.id))
        assertTrue(e.execute(DeleteDecorationCommand(item.id))); assertNull(e.state.selection)
        assertTrue(e.undo()); assertEquals(mirrored,e.document.decorations[item.id])
        assertTrue(e.undo()); assertEquals(item,e.document.decorations[item.id])
    }
    @Test fun rotatedHitTestingAndScreenSizedRotationHandleMatchGeometry() {
        val item = Decoration("chair",DecorationKind.CHAIR,rotation = 90.0)
        assertTrue(item.contains(item.world(.49,.49)))
        assertFalse(item.contains(item.world(.51,.51)))
        val tree = Decoration("tree",DecorationKind.TREE)
        assertFalse(tree.contains(tree.world(.49,.49)))
        for (scale in listOf(.05,.5,2.0)) {
            assertEquals(30.0,Geometry.distance(item.world(0.0,-.5),DecorationGeometry.rotationHandle(item,scale))*scale,1e-6)
        }
        assertFailsWith<IllegalArgumentException> { item.copy(width = Double.NaN) }
        assertFailsWith<IllegalArgumentException> { item.copy(depth = 0.0) }
        assertFailsWith<IllegalArgumentException> { item.copy(rotation = Double.POSITIVE_INFINITY) }
    }
    @Test fun allSymbolsRoundTripOldProjectsRemainReadableAndExportsContainSymbols() {
        for (kind in DecorationKind.entries) {
            val item = Decoration("fixture",kind,Vec2(10000.123456789,20000.0),rotation = 37.0,mirrorX = true,mirrorY = true)
            val doc = SketchDocument(decorations = mapOf(item.id to item))
            val project = Project(ProjectManifest("p","fixture",0),doc)
            assertEquals(project,ProjectSerializer.decode(ProjectSerializer.encode(project)))
            assertTrue(DecorationGeometry.lines(item).isNotEmpty())
            val bounds = sketchContentBounds(doc)
            item.corners.forEach { assertTrue(it.x >= bounds.min.x && it.x <= bounds.max.x && it.y >= bounds.min.y && it.y <= bounds.max.y) }
            assertTrue(sketchDxf(doc).contains("DECORATIONS"))
        }
        val old = Project(ProjectManifest("old","fixture",0))
        val encoded = ProjectSerializer.encode(old)
        assertFalse(encoded.getValue("sketch.json").contains("decorations"))
        assertEquals(old,ProjectSerializer.decode(encoded))
    }
}
