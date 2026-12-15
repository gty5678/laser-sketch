package com.example.boschlaser.ui

import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

/** Shared compact vertical rhythm for sketch and photo property panels. */
internal val propertyPanelRowSpacing = 4.dp
internal val propertyPanelTightSpacing = 2.dp

/** Property rows stay compact instead of reserving 48 dp of layout height per control. */
@Composable
internal fun CompactPropertyPanel(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp, content = content)
}
