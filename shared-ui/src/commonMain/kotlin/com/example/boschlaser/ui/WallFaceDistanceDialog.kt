package com.example.boschlaser.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

enum class DimensionInputError { INVALID_VALUE, GEOMETRY_FAILED }

/** One draft for manual entry, recent values and received measurements; accepted submission closes once. */
class DimensionInputState(initialText: String, val angular: Boolean, initialValue: Double? = null) {
    var text by mutableStateOf(TextFieldValue(initialText, TextRange(0, initialText.length)))
        private set
    var error by mutableStateOf<DimensionInputError?>(null)
        private set
    var closed by mutableStateOf(false)
        private set
    /** Exact business value bound to an unedited/selected draft; cleared only by real text edits. */
    private var exactValue: Double? = initialValue

    fun update(value: TextFieldValue) {
        if (closed) return
        if (value.text != text.text) exactValue = null
        text = value
        error = null
    }

    fun replaceText(raw: String, exact: Double? = null) {
        if (closed) return
        text = TextFieldValue(raw, TextRange(0, raw.length))
        exactValue = exact
        error = null
    }

    /** Returns true once applied; repeated button/IME calls after acceptance are ignored. */
    fun submit(apply: (Double) -> Boolean): Boolean {
        if (closed) return false
        val parsed = exactValue ?: text.text.toDoubleOrNull()
        if (parsed == null || !isDimensionInputInRange(angular, parsed)) {
            error = DimensionInputError.INVALID_VALUE
            return false
        }
        val accepted = apply(parsed)
        if (accepted) {
            closed = true
            error = null
        } else {
            error = DimensionInputError.GEOMETRY_FAILED
        }
        return accepted
    }

    fun dismiss() { closed = true }
}

data class DimensionRecentValue(val id: String, val label: String, val input: String, val valueMm: Double)

data class DimensionInputLabels(
    val title: String,
    val valueLabel: String,
    val unit: String,
    val fixedLabel: String,
    val movingLabel: String,
    val rangeLabel: String? = null,
    val applyLabel: String,
    val cancelLabel: String,
    val recentLabel: String = "",
    val errorInvalid: String,
    val errorGeometry: String,
    val receiveLabel: String = "",
    val cancelWaitLabel: String = "",
    val waitingTargetLabel: String = "",
    val receivedSourceLabel: String = "",
    val waitUnavailableLabel: String = "",
    val waitSaveFailedLabel: String = "",
    val waitInvalidValueLabel: String = "",
    val waitOverflowLabel: String = "",
)

/** Optional explicit "receive next measurement" row; hidden for angles by the panel. */
data class DimensionWaitPanel(
    val waiting: Boolean,
    val enabled: Boolean,
    val buttonLabel: String,
    val statusText: String? = null,
    val hintText: String? = null,
)

/** Compact bottom input panel that temporarily replaces the sketch toolbars while editing a number. */
@Composable
fun DimensionInputPanel(
    state: DimensionInputState,
    labels: DimensionInputLabels,
    fixedText: String,
    movingText: String,
    onApply: (Double) -> Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    recentValues: List<DimensionRecentValue> = emptyList(),
    waitPanel: DimensionWaitPanel? = null,
    onToggleWait: (() -> Unit)? = null,
    onManualEdit: (() -> Unit)? = null,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val windowInfo = LocalWindowInfo.current
    val maxHeight = LocalSketchBottomEditorMaxHeight.current ?: 300.dp
    LaunchedEffect(state, windowInfo.isWindowFocused) {
        if (windowInfo.isWindowFocused) {
            focus.requestFocus()
            keyboard?.show()
        }
    }
    fun submit(): Boolean = state.submit(onApply)
    Surface(modifier.fillMaxWidth().heightIn(max = maxHeight).testTag("dimension-input-panel"),
        color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.text,
                        onValueChange = { state.update(it); onManualEdit?.invoke() },
                        singleLine = true,
                        label = { Text(labels.valueLabel) },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f).focusRequester(focus)
                            .semantics { contentDescription = labels.valueLabel },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                    )
                    Text(labels.unit, style = MaterialTheme.typography.titleMedium)
                }
                Text("${labels.title} · ${labels.fixedLabel}: $fixedText", style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp))
                Text("${labels.movingLabel}: $movingText", style = MaterialTheme.typography.bodySmall)
                labels.rangeLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (!state.angular && recentValues.isNotEmpty()) {
                    Text(labels.recentLabel, style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(top = 4.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        recentValues.forEach { item ->
                            key(item.id) {
                                OutlinedButton(
                                    onClick = { onManualEdit?.invoke(); state.replaceText(item.input, item.valueMm) },
                                    modifier = Modifier.testTag("dimension-recent-${item.id}").semantics {
                                        contentDescription = "${labels.recentLabel} ${item.label}"
                                    },
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                ) { Text(item.label, maxLines = 1, softWrap = false) }
                            }
                        }
                    }
                }
                if (!state.angular && waitPanel != null) {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onToggleWait?.invoke() }, enabled = waitPanel.enabled && onToggleWait != null,
                            modifier = Modifier.testTag("dimension-wait-toggle")) { Text(waitPanel.buttonLabel) }
                        waitPanel.statusText?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f)) }
                    }
                    waitPanel.hintText?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                        color = if (waitPanel.enabled || waitPanel.waiting) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            state.error?.let { error ->
                val message = when (error) {
                    DimensionInputError.INVALID_VALUE -> labels.errorInvalid
                    DimensionInputError.GEOMETRY_FAILED -> labels.errorGeometry
                }
                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp).testTag("dimension-input-error"))
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { state.dismiss(); onDismiss() }) { Text(labels.cancelLabel) }
                Button(onClick = { submit() }, enabled = !state.closed) { Text(labels.applyLabel) }
            }
        }
    }
}
