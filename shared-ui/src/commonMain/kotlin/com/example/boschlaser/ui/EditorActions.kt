package com.example.boschlaser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Visibility comes from the editor host; actions never mutate a second document. */
@Composable
fun EditorActions(
    showDelete: Boolean,
    showConfirm: Boolean,
    undoLabel: String,
    deleteLabel: String,
    confirmLabel: String,
    onUndo: () -> Unit,
    onDelete: () -> Unit,
    onConfirm: () -> Unit,
    undoIcon: @Composable () -> Unit,
    deleteIcon: @Composable () -> Unit,
    confirmIcon: @Composable () -> Unit,
    deleteInObjectMenu: Boolean = false,
    objectMenuLabel: String = "",
    objectMenuIdentity: Any? = null,
    moreIcon: @Composable () -> Unit = {},
    onDeleteForTarget: ((Any?) -> Unit)? = null,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var menuTarget by remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(objectMenuIdentity) {
        menuExpanded = false
        menuTarget = null
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FloatingActionButton(onClick = onUndo, shape = CircleShape,
            modifier = Modifier.size(56.dp).semantics { contentDescription = undoLabel },
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary, content = undoIcon)
        if (showDelete) {
            if (deleteInObjectMenu) {
                Box {
                    FloatingActionButton(onClick = {
                        menuTarget = objectMenuIdentity
                        menuExpanded = true
                    }, shape = CircleShape,
                        modifier = Modifier.size(56.dp).semantics { contentDescription = objectMenuLabel },
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary, content = moreIcon)
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = {
                        menuExpanded = false
                        menuTarget = null
                    }) {
                        DropdownMenuItem(text = { Text(deleteLabel) }, onClick = {
                            val opened = menuTarget
                            menuExpanded = false
                            menuTarget = null
                            if (opened != null && opened == objectMenuIdentity) {
                                if (onDeleteForTarget != null) onDeleteForTarget(opened) else onDelete()
                            }
                        })
                    }
                }
            } else {
                FloatingActionButton(onClick = onDelete, shape = CircleShape,
                    modifier = Modifier.size(56.dp).semantics { contentDescription = deleteLabel },
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError, content = deleteIcon)
            }
        }
        if (showConfirm) {
            FloatingActionButton(onClick = onConfirm, shape = CircleShape,
                modifier = Modifier.size(56.dp).semantics { contentDescription = confirmLabel },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary, content = confirmIcon)
        }
        if (!showDelete && !showConfirm) {
            Spacer(Modifier.size(56.dp))
        }
    }
}
