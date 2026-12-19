package com.example.boschlaser.shared.storage

import kotlin.test.Test
import kotlin.test.assertEquals

class ProjectArchiveDefaultsTest {
    @Test fun defaultsAreThePortableInterchangeLimits() {
        assertEquals(32L * 1024 * 1024, ProjectArchiveDefaults.METADATA_BYTES)
        assertEquals(128L * 1024 * 1024, ProjectArchiveDefaults.ASSET_BYTES)
        assertEquals(256L * 1024 * 1024, ProjectArchiveDefaults.TOTAL_BYTES)
        assertEquals(4096, ProjectArchiveDefaults.ENTRY_COUNT)
    }
}
