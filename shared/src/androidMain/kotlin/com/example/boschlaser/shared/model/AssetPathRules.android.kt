package com.example.boschlaser.shared.model

import java.text.Normalizer

internal actual fun canonicalAssetPathKey(path: String): String =
    Normalizer.normalize(path, Normalizer.Form.NFC).lowercase()
