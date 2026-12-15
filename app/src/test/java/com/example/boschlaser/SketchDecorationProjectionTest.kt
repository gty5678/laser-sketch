package com.example.boschlaser

import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import org.junit.Assert.*
import org.junit.Test

class SketchDecorationProjectionTest {
    @Test fun localProjectionPreservesAllDecorationTransformsAndPrecision() {
        val items = DecorationKind.entries.map { Decoration(it.name,it,Vec2(.123456789,200.0),rotation = 37.0,mirrorX = true,mirrorY = true) }
        val doc = SketchDocument(decorations = items.associateBy { it.id })
        assertEquals(doc,doc.toSketchState().toDocument())
        val projection = SketchCoreProjection()
        assertEquals(doc,projection.restore(doc.toSketchState()))
        assertEquals(items,projection.state(doc).decorations)
        assertTrue(projection.state(SketchDocument()).decorations.isEmpty())
    }
}
