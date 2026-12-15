package com.example.boschlaser

import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import org.junit.Assert.*
import org.junit.Test

class SketchStairProjectionTest {
    @Test fun localProjectionPreservesStairParametersAndCoordinates() {
        val stair = Stair("fixture",Vec2(.123456789,200.0),37.0,StairShape.RETURN,StairDirection.DOWN,mirrored = true)
        val doc = SketchDocument(stairs = mapOf(stair.id to stair))
        assertEquals(doc,doc.toSketchState().toDocument())
        val projection = SketchCoreProjection()
        assertEquals(doc,projection.restore(doc.toSketchState()))
        assertEquals(listOf(stair),projection.state(doc).stairs)
        assertTrue(projection.state(SketchDocument()).stairs.isEmpty())
    }
}
