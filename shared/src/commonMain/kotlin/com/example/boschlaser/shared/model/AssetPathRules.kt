package com.example.boschlaser.shared.model

/** Canonical comparison key used by every platform for filesystem-safe asset entry names. */
internal expect fun canonicalAssetPathKey(path: String): String

/**
 * Shared path rules for asset entries. Both platforms reject the same complete path set before any
 * file is written, so a project accepted on one platform cannot collide as a file/directory on the
 * other (case-insensitive and Unicode-normalization-insensitive filesystems such as iOS APFS).
 */
object AssetPathRules {
    /**
     * Returns the first pair of paths that would refer to the same filesystem location, either as a
     * duplicate name or because one path is a directory prefix of the other. Unrelated sibling names
     * such as `assets/photo` and `assets/photo2` remain valid.
     */
    fun firstConflict(paths: Collection<String>): Pair<String, String>? {
        val byKey = linkedMapOf<String, String>()
        for (path in paths) {
            val key = canonicalAssetPathKey(path)
            byKey[key]?.let { previous -> return previous to path }
            byKey[key] = path
        }
        for ((key, path) in byKey) {
            var separator = key.indexOf('/')
            while (separator > 0) {
                byKey[key.substring(0, separator)]?.let { parent -> return parent to path }
                separator = key.indexOf('/', separator + 1)
            }
        }
        return null
    }
}
