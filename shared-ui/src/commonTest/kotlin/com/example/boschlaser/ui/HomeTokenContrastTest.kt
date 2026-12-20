package com.example.boschlaser.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertTrue

class HomeTokenContrastTest {
    private fun channel(value: Int): Double {
        val srgb = value / 255.0
        return if (srgb <= 0.03928) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double {
        val argb = color.toArgb()
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    private fun contrast(foreground: Color, background: Color): Double {
        val first = luminance(foreground)
        val second = luminance(background)
        return (maxOf(first, second) + 0.05) / (minOf(first, second) + 0.05)
    }

    @Test fun homeTextAndActionTokensMeetNormalTextContrast() {
        val pairs = listOf(
            "primary on surface" to (UiTokens.Primary to UiTokens.Surface),
            "onPrimary on primary" to (UiTokens.OnPrimary to UiTokens.Primary),
            "onSurface on surface" to (UiTokens.OnSurface to UiTokens.Surface),
            "onSurface on home background" to (UiTokens.OnSurface to UiTokens.HomeBackground),
            "secondary text on surface" to (UiTokens.SecondaryText to UiTokens.Surface),
            "secondary text on card placeholder" to (UiTokens.SecondaryText to UiTokens.CardPlaceholder),
            "secondary text on neutral" to (UiTokens.SecondaryText to UiTokens.Neutral),
            "onSelectedContainer on selectedContainer" to (UiTokens.OnSelectedContainer to UiTokens.SelectedContainer),
            "danger on surface" to (UiTokens.Danger to UiTokens.Surface),
        )
        for ((name, colors) in pairs) {
            val ratio = contrast(colors.first, colors.second)
            assertTrue(ratio >= 4.5, "$name contrast was $ratio")
        }
    }
}
