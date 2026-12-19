package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.ToolType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class SketchPropertyIdentityTest {
    @Test fun identityUsesProjectTypeAndIdWhileRoomsStaySeparate() {
        val wall = Selection.Wall("1")
        val sameWall = sketchPropertyIdentity("project-a", wall, null)
        assertEquals("project-a|wall|1", sameWall)
        assertEquals(sameWall, sketchPropertyIdentity("project-a", Selection.Wall("1"), null))
        assertNotEquals(sameWall, sketchPropertyIdentity("project-b", Selection.Wall("1"), null))
        assertNotEquals(sameWall, sketchPropertyIdentity("project-a", Selection.Column("1"), null))
        assertNotEquals(sameWall, sketchPropertyIdentity("project-a", Selection.Wall("2"), null))
        assertEquals("project-a|room|r1", sketchPropertyIdentity("project-a", null, "r1"))
        assertNotEquals(sketchPropertyIdentity("project-a", null, "r1"), sketchPropertyIdentity("project-a", null, "r2"))
        assertNotEquals(sketchPropertyIdentity("project-a", null, "r1"), sketchPropertyIdentity("project-a", wall, null))
        assertNull(sketchPropertyIdentity("project-a", null, null))
    }

    @Test fun actionMenuIdentityChangesWhenTheTargetOrVertexChanges() {
        val base = EditorState(tool = ToolType.SELECT, selection = Selection.Board("board"))
        val vertex = base.copy(selectedBoardVertex = 1)
        val otherVertex = base.copy(selectedBoardVertex = 2)
        assertNotEquals(sketchActionMenuIdentity("p", base), sketchActionMenuIdentity("p", vertex))
        assertNotEquals(sketchActionMenuIdentity("p", vertex), sketchActionMenuIdentity("p", otherVertex))
        assertNotEquals(sketchActionMenuIdentity("p", vertex), sketchActionMenuIdentity("q", vertex))
        assertEquals(sketchActionMenuIdentity("p", vertex), sketchActionMenuIdentity("p", vertex))
    }
}
