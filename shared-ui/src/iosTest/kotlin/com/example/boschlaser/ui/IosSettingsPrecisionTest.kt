package com.example.boschlaser.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IosSettingsPrecisionTest {
    @Test fun unchangedExactGridAndZoomAreNotRewrittenWhenOnlyLightingChanges() {
        val gridText = editableNumberText(250.25)
        val zoomText = editableNumberText(3.25)
        assertEquals("250.25", gridText)
        assertEquals("3.25", zoomText)
        val unchanged = iosLocalSettingsUpdate(gridText, zoomText, true, true,
            gridText, zoomText, true, true)
        assertNull(unchanged.grid)
        assertNull(unchanged.zoom)
        assertNull(unchanged.automatic)
        assertNull(unchanged.annotationsVisible)
        val changedGrid = iosLocalSettingsUpdate(gridText, zoomText, true, true,
            "250.5", zoomText, true, true)
        assertEquals(250.5, changedGrid.grid)
        assertNull(changedGrid.zoom)
        val changedVisibility = iosLocalSettingsUpdate(gridText, zoomText, true, true,
            gridText, zoomText, true, false)
        assertEquals(false, changedVisibility.annotationsVisible)
        assertNull(changedVisibility.grid)
    }
}
