package com.example.boschlaser.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProjectGridPolicyTest {
    @Test fun commonPhoneAndTabletWidthsUseReadableColumnCounts() {
        assertEquals(1, ProjectGridPolicy.columns(320f, 1f))
        assertEquals(2, ProjectGridPolicy.columns(360f, 1f))
        assertEquals(2, ProjectGridPolicy.columns(390f, 1f))
        assertEquals(3, ProjectGridPolicy.columns(600f, 1f))
        assertEquals(4, ProjectGridPolicy.columns(840f, 1f))
        assertEquals(5, ProjectGridPolicy.columns(1024f, 1f))
        assertEquals(5, ProjectGridPolicy.columns(1600f, 1f))
    }

    @Test fun largeFontScaleReducesColumnsInsteadOfSqueezingCards() {
        assertEquals(1, ProjectGridPolicy.columns(360f, 1.3f))
        assertEquals(1, ProjectGridPolicy.columns(390f, 1.5f))
        assertEquals(2, ProjectGridPolicy.columns(600f, 1.3f))
        assertEquals(3, ProjectGridPolicy.columns(840f, 1.3f))
        assertEquals(1, ProjectGridPolicy.columns(360f, 2f))
        assertEquals(2, ProjectGridPolicy.columns(840f, 2f))
        assertEquals(4, ProjectGridPolicy.columns(840f, Float.NaN))
        assertEquals(4, ProjectGridPolicy.columns(840f, 0.5f))
    }

    @Test fun ultraNarrowOrInvalidWidthsStaySingleColumnWithPositiveWidth() {
        for (width in listOf(-100f, 0f, 1f, 100f, 200f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertEquals(1, ProjectGridPolicy.columns(width, 1f), "width=$width")
            val cardWidth = ProjectGridPolicy.cardWidthDp(width, 1f)
            assertTrue(cardWidth.isFinite() && cardWidth > 0f, "width=$width card=$cardWidth")
        }
    }

    @Test fun cardWidthFillsColumnsGapsAndPagePadding() {
        for ((width, expectedColumns) in listOf(320f to 1, 360f to 2, 390f to 2, 600f to 3, 840f to 4, 1024f to 5)) {
            val columns = ProjectGridPolicy.columns(width, 1f)
            assertEquals(expectedColumns, columns)
            val content = width - ProjectGridPolicy.PagePaddingDp * 2f
            val expectedCard = (content - ProjectGridPolicy.GapDp * (columns - 1)) / columns
            assertEquals(expectedCard, ProjectGridPolicy.cardWidthDp(width, 1f), 0.001f)
            assertTrue(ProjectGridPolicy.cardWidthDp(width, 1f) >= ProjectGridPolicy.MinCardWidthDp,
                "width=$width card should stay readable")
        }
    }

    @Test fun rowCountHandlesZeroAndLargeCatalogs() {
        assertEquals(0, ProjectGridPolicy.rowCount(0, 2))
        assertEquals(0, ProjectGridPolicy.rowCount(-4, 3))
        assertEquals(1, ProjectGridPolicy.rowCount(1, 4))
        assertEquals(7, ProjectGridPolicy.rowCount(14, 2))
        assertEquals(25, ProjectGridPolicy.rowCount(100, 4))
        assertEquals(200, ProjectGridPolicy.rowCount(1000, 5))
    }
}
