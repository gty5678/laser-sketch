package com.example.boschlaser.ui

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProjectThumbnailCropTest {
    private val cardWidth = 400f
    private val cardHeight = 300f

    @Test fun portraitAndLandscapePhotosKeepUniformScaleInsideFourByThreeCard() {
        val photos = listOf(
            1f / 2f to (100f to 200f),
            2f / 1f to (200f to 100f),
            9f / 16f to (90f to 160f),
            1f to (100f to 100f),
            4f / 3f to (400f to 300f),
            3f / 4f to (300f to 400f),
        )
        for ((_, size) in photos) {
            val (width, height) = size
            val crop = assertNotNull(thumbnailCoverCrop(width, height, cardWidth, cardHeight), "photo $size")
            assertTrue(crop.left >= 0f && crop.top >= 0f, "crop starts inside photo $size")
            assertTrue(crop.left + crop.width <= width + 0.001f, "crop fits width $size")
            assertTrue(crop.top + crop.height <= height + 0.001f, "crop fits height $size")
            // Equal scale on both axes: a circle in the photo stays a circle in the card.
            val scaleX = cardWidth / crop.width
            val scaleY = cardHeight / crop.height
            assertTrue(abs(scaleX - scaleY) <= 0.01f * maxOf(scaleX, scaleY),
                "uniform scale for $size: x=$scaleX y=$scaleY")
            // Centered crop keeps the subject in the middle of the card.
            assertTrue(abs((crop.left + crop.width / 2f) - width / 2f) <= 0.001f, "centered horizontally $size")
            assertTrue(abs((crop.top + crop.height / 2f) - height / 2f) <= 0.001f, "centered vertically $size")
        }
    }

    @Test fun portraitPhotoCropsTopAndBottomAndWidePhotoCropsSides() {
        val portrait = assertNotNull(thumbnailCoverCrop(100f, 200f, 400f, 300f))
        assertTrue(portrait.width == 100f && portrait.height < 200f)
        assertTrue(portrait.left == 0f && portrait.top > 0f)

        val landscape = assertNotNull(thumbnailCoverCrop(200f, 100f, 400f, 300f))
        assertTrue(landscape.height == 100f && landscape.width < 200f)
        assertTrue(landscape.top == 0f && landscape.left > 0f)
    }

    @Test fun invalidDimensionsNeverProduceNegativeCrop() {
        val invalid = listOf(
            floatArrayOf(0f, 200f, 400f, 300f), floatArrayOf(100f, 0f, 400f, 300f),
            floatArrayOf(100f, 200f, 0f, 300f), floatArrayOf(100f, 200f, 400f, 0f),
            floatArrayOf(Float.NaN, 200f, 400f, 300f), floatArrayOf(100f, Float.POSITIVE_INFINITY, 400f, 300f),
            floatArrayOf(-100f, 200f, 400f, 300f),
        )
        for ((w, h, vw, vh) in invalid) {
            assertNull(thumbnailCoverCrop(w, h, vw, vh), "$w x $h in $vw x $vh")
        }
    }
}
