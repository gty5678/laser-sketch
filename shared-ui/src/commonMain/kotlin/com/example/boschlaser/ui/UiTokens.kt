package com.example.boschlaser.ui

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shared visual tokens for interactive chrome; project entity/export colors stay independent. */
object UiTokens {
    val Primary = Color(0xFF007A5C)
    val OnPrimary = Color(0xFFFFFFFF)
    val SelectedContainer = Color(0xFFDFF2EB)
    val OnSelectedContainer = Color(0xFF005A42)
    val Danger = Color(0xFFBE3737)
    val OnDanger = Color(0xFFFFFFFF)
    val Surface = Color(0xFFFFFFFF)
    val OnSurface = Color(0xFF191919)
    val SecondaryText = Color(0xFF5B6360)
    val Neutral = Color(0xFFF1F4F3)
    val Divider = Color(0xFFD8E0DD)
    val CanvasBackground = Color(0xFFFCFDFC)
    val HomeBackground = Color(0xFFF5F7F6)
    val CardBorder = Color(0xFFDCE4E1)
    val CardPlaceholder = Color(0xFFEEF2F1)

    object Spacing {
        val xSmall = 4.dp
        val small = 8.dp
        val medium = 12.dp
        val large = 16.dp
        val xLarge = 24.dp
    }

    object Sizes {
        val touchTarget = 48.dp
        val compactRow = 40.dp
        val corner = 12.dp
        val controlCorner = 10.dp
        val sheetCorner = 16.dp
        val gridGap = 10.dp
        val pagePadding = 16.dp
        val iconSmall = 18.dp
        val iconMedium = 20.dp
        val icon = 24.dp
        val badgeIcon = 14.dp
        val placeholderIcon = 32.dp
        val emptyIcon = 36.dp
    }

    object Type {
        val topBar = 24.sp
        val topBarCompact = 20.sp
        val sectionTitle = 18.sp
        val measurementValue = 26.sp
        val cardTitle = 15.sp
        val cardMeta = 12.sp
        val badge = 12.sp
        val emptyTitle = 18.sp
    }
}

/** Shared light scheme for iOS hosts and common panels; Android maps the same values in resources. */
fun appLightColorScheme() = lightColorScheme(
    primary = UiTokens.Primary, onPrimary = UiTokens.OnPrimary,
    primaryContainer = UiTokens.SelectedContainer, onPrimaryContainer = UiTokens.OnSelectedContainer,
    error = UiTokens.Danger, onError = UiTokens.OnDanger,
    surface = UiTokens.Surface, onSurface = UiTokens.OnSurface,
    onSurfaceVariant = UiTokens.OnSurface, surfaceVariant = UiTokens.Neutral,
    outlineVariant = UiTokens.Divider,
)
