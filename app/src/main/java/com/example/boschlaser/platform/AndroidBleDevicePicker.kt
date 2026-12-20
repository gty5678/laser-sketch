package com.example.boschlaser.platform

import android.content.Context
import androidx.appcompat.app.AlertDialog
import com.example.boschlaser.R

/**
 * Android's candidate chooser only reports an index; connection remains with the host.
 * Results are delivered after the dialog window has been dismissed so the host can restore
 * another surface without briefly showing two windows.
 */
internal fun showBleDevicePicker(context: Context, labels: List<String>,
    onDismiss: () -> Unit = {}, onSelected: (Int) -> Unit): AlertDialog {
    var selected = -1
    lateinit var dialog: AlertDialog
    dialog = AlertDialog.Builder(context)
        .setTitle(R.string.device_choose_title)
        .setItems(labels.toTypedArray()) { _, index ->
            if (selected < 0) {
                selected = index
                dialog.dismiss()
            }
        }
        .setNegativeButton(R.string.action_cancel, null)
        .create()
    dialog.setOnDismissListener {
        val index = selected
        if (index in labels.indices) onSelected(index) else onDismiss()
    }
    dialog.show()
    return dialog
}
