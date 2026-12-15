package com.example.boschlaser.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.model.Decoration

@Composable
fun DecorationTools(item: Decoration, label: (String) -> String, onChange: (Decoration) -> Unit) {
    var sizeDialog by remember(item.id) { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton({ onChange(item.copy(rotation = (item.rotation+90.0)%360.0)) }) { Text(label("decoration_rotate")) }
        FilterChip(item.mirrorX, { onChange(item.copy(mirrorX = !item.mirrorX)) }, { Text(label("decoration_mirror_x")) })
        FilterChip(item.mirrorY, { onChange(item.copy(mirrorY = !item.mirrorY)) }, { Text(label("decoration_mirror_y")) })
        TextButton({ sizeDialog = true }) { Text(label("decoration_size")) }
    }
    if (sizeDialog) {
        var width by remember { mutableStateOf(item.width.toString()) }
        var depth by remember { mutableStateOf(item.depth.toString()) }
        var angle by remember { mutableStateOf(item.rotation.toString()) }
        var invalid by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { sizeDialog = false }, title = { Text(label("decoration_size")) }, text = {
            Column {
                OutlinedTextField(width, { width = it; invalid = false }, label = { Text(label("decoration_width")) }, singleLine = true, isError = invalid)
                OutlinedTextField(depth, { depth = it; invalid = false }, label = { Text(label("decoration_depth")) }, singleLine = true, isError = invalid)
                OutlinedTextField(angle, { angle = it; invalid = false }, label = { Text(label("decoration_angle")) }, singleLine = true, isError = invalid)
                if (invalid) Text(label("decoration_invalid"),color = MaterialTheme.colorScheme.error)
            }
        }, confirmButton = { TextButton({
            val updated = runCatching {
                item.copy(width = width.toDouble(), depth = depth.toDouble(), rotation = angle.toDouble())
            }.getOrNull()
            invalid = updated == null
            if (updated != null) { onChange(updated); sizeDialog = false }
        }) { Text(label("decoration_apply")) } }, dismissButton = { TextButton({ sizeDialog = false }) { Text(label("decoration_cancel")) } })
    }
}
