package com.example.boschlaser.ui

import androidx.compose.material3.lightColorScheme
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IosWallControlStyleTest {
    @Test fun normalConnectedWallControlsAreDashedWhileSelectedControlsStaySolid() {
        for (density in listOf(1f, 2f, 3f)) {
            val (normal, selected) = iosWallControlStyles(lightColorScheme(), density)
            assertNotNull(normal.pathEffect, "iOS connected-wall controls must use a weak dash")
            assertNull(selected.pathEffect, "Selected wall controls remain solid")
            assertTrue(normal.line != selected.line)
        }
    }
}
