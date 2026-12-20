package com.example.boschlaser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Shared photo editor page: the canvas always fills the page and chrome overlays it, matching
 * the sketch layout. Top command bar (48 dp), optional bottom context, mutually exclusive bottom
 * property editor (replaces the 56 dp tool bar) and the fixed bottom tool bar.
 */
@Composable
fun AnnotationScreen(
    background: Color,
    topBar: @Composable () -> Unit,
    canvas: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    contextBar: (@Composable () -> Unit)? = null,
    properties: (@Composable () -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {},
    bottomInput: (@Composable () -> Unit)? = null,
) {
    Box(modifier.fillMaxSize().background(background)) {
        Box(Modifier.fillMaxSize()) { canvas() }
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().consumeSketchOverlayPointer()) { topBar() }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                if (bottomInput != null) {
                    Box(Modifier.fillMaxWidth().consumeSketchOverlayPointer()) { bottomInput() }
                } else {
                    if (properties != null) {
                        Box(Modifier.fillMaxWidth().consumeSketchOverlayPointer()) { properties() }
                    }
                    if (contextBar != null) {
                        Box(Modifier.fillMaxWidth().consumeSketchOverlayPointer()) { contextBar() }
                    }
                    Box(Modifier.fillMaxWidth().height(56.dp).consumeSketchOverlayPointer()) { bottomBar() }
                }
            }
        }
    }
}
