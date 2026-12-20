package com.example.boschlaser.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThumbnailSlotTest {
    @Test fun lateResultFromSlowFirstRequestCannotReplaceNewerResult() {
        val slot = ThumbnailSlot<String>()
        val slow = slot.start()
        val fast = slot.start()
        assertTrue(slot.complete(fast, "photo-B"))
        assertEquals("photo-B", slot.current())
        // Request A finishes late: it must be ignored and B must stay visible.
        assertFalse(slot.complete(slow, "photo-A"))
        assertEquals("photo-B", slot.current())
    }

    @Test fun clearedSlotRejectsPendingResultsAndNewRequestWins() {
        val slot = ThumbnailSlot<String>()
        val first = slot.start()
        slot.clear()
        assertNull(slot.current())
        assertFalse(slot.complete(first, "stale"))
        assertNull(slot.current())
        val next = slot.start()
        assertTrue(slot.complete(next, "fresh"))
        assertEquals("fresh", slot.current())
    }

    @Test fun retryWithSameTokenSequenceStillAcceptsOnlyLatest() {
        val slot = ThumbnailSlot<String>()
        val a = slot.start()
        assertFalse(slot.complete(a + 1, "forged-older-token"))
        assertNull(slot.current())
        assertTrue(slot.complete(a, "ok"))
        assertEquals("ok", slot.current())
    }
}
