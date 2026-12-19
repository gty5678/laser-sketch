package com.example.boschlaser.shared.storage

/** Default interchange limits for .lsk ZIP containers; platforms keep their own container and error types. */
object ProjectArchiveDefaults {
    const val METADATA_BYTES: Long = 32L * 1024 * 1024
    const val ASSET_BYTES: Long = 128L * 1024 * 1024
    const val TOTAL_BYTES: Long = 256L * 1024 * 1024
    const val ENTRY_COUNT: Int = 4096
}
