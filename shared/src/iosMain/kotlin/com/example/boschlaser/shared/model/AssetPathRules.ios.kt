@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.boschlaser.shared.model

import platform.Foundation.NSString
import platform.Foundation.precomposedStringWithCanonicalMapping

internal actual fun canonicalAssetPathKey(path: String): String =
    (path as NSString).precomposedStringWithCanonicalMapping.lowercase()
