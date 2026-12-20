package com.example.boschlaser.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Compact, state-specific project feedback. It never fakes a project card. */
@Composable
internal fun ProjectEmptyState(
    icon: String,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    actionIcon: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 28.dp).testTag("project-empty-state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DrawingIcon(icon, Modifier.size(UiTokens.Sizes.emptyIcon), tint = UiTokens.SecondaryText)
        Text(
            title,
            modifier = Modifier.testTag("project-empty-title"),
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = UiTokens.Type.emptyTitle,
                fontWeight = FontWeight.SemiBold,
            ),
            color = UiTokens.OnSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = UiTokens.SecondaryText,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            OutlinedButton(
                onClick = onAction,
                modifier = Modifier.heightIn(min = UiTokens.Sizes.touchTarget).testTag("project-empty-action"),
                shape = RoundedCornerShape(UiTokens.Sizes.corner),
                border = BorderStroke(1.dp, UiTokens.Primary),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                if (actionIcon != null) {
                    DrawingIcon(actionIcon, Modifier.size(UiTokens.Sizes.iconSmall))
                    Spacer(Modifier.width(6.dp))
                }
                Text(actionLabel, maxLines = 2, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun ProjectLoadingState(message: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 36.dp).testTag("projects-loading"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp, color = UiTokens.Primary)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = UiTokens.SecondaryText, textAlign = TextAlign.Center)
    }
}

/** Unified placeholder for loading, empty and unreadable project previews. */
@Composable
fun ProjectThumbnailPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().background(UiTokens.CardPlaceholder),
        contentAlignment = Alignment.Center,
    ) {
        DrawingIcon("placeholder", Modifier.size(UiTokens.Sizes.placeholderIcon), tint = UiTokens.SecondaryText)
    }
}
