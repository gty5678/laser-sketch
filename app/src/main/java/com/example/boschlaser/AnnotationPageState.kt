package com.example.boschlaser

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.boschlaser.shared.annotation.Annotation
import com.example.boschlaser.shared.annotation.AnnotationDocument
import com.example.boschlaser.shared.measurement.MeasurementAcquisitionOutcome
import com.example.boschlaser.ui.AnnotationDraftApplyResult
import com.example.boschlaser.ui.AnnotationDraftBinding
import com.example.boschlaser.ui.AnnotationMeasurementWaitState
import com.example.boschlaser.ui.AnnotationMeasurementWaitUpdate
import com.example.boschlaser.ui.AnnotationPropertyDraft
import com.example.boschlaser.ui.AnnotationPropertyUnits
import com.example.boschlaser.ui.AnnotationRecentMeasurement
import com.example.boschlaser.ui.applyAnnotationPropertyDraft
import com.example.boschlaser.ui.cancelAnnotationMeasurementWait
import com.example.boschlaser.ui.onAnnotationMeasurementOutcome
import com.example.boschlaser.ui.onAnnotationMeasurementOverflow
import com.example.boschlaser.ui.startAnnotationMeasurementWait
import com.example.boschlaser.ui.newAnnotationDraft

/** Presentation projection only. The editor remains the owner of selection and document history. */
internal class AnnotationPageState(private val distanceUnits: List<String>, private val areaUnits: List<String>) {
    val units = AnnotationPropertyUnits(distanceUnits, areaUnits)
    var mode by mutableStateOf(AnnotationMode.MOVE)
    var continuousPlacement by mutableStateOf(false)
    var pageSession by mutableStateOf(1L)
        private set
    var propertyDraft by mutableStateOf<AnnotationPropertyDraft?>(null)
        private set
    var propertiesOpen by mutableStateOf(false)
        private set
    var measurementWait by mutableStateOf(AnnotationMeasurementWaitState())
        private set
    var measurementError by mutableStateOf<String?>(null)
    var recentMeasurements by mutableStateOf<List<AnnotationRecentMeasurement>>(emptyList())
        private set

    val waitingForMeasurement get() = measurementWait.waiting

    fun resetSession() {
        pageSession += 1
        closeProperties()
    }

    fun openProperties(annotation: Annotation) {
        cancelMeasurementWait()
        measurementError = null
        propertyDraft = newAnnotationDraft(annotation, AnnotationDraftBinding(annotation.id, pageSession), units)
        propertiesOpen = true
    }

    fun updateDraft(updated: AnnotationPropertyDraft) {
        val current = propertyDraft ?: return
        if (updated.binding != current.binding || updated.original != current.original) return
        propertyDraft = updated
    }

    fun closeProperties() {
        cancelMeasurementWait()
        measurementError = null
        propertiesOpen = false
        propertyDraft = null
    }

    /** Discards an unconfirmed property draft; returns true when something was active. */
    fun discardDraft(): Boolean {
        if (!propertiesOpen && propertyDraft == null) return false
        closeProperties()
        return true
    }

    fun applyDraft(document: AnnotationDocument, selectedAnnotationId: String?, apply: (AnnotationPropertyDraft, Long) -> AnnotationDraftApplyResult): AnnotationDraftApplyResult? {
        val draft = propertyDraft ?: return null
        // Verify the stable original before asking the editor to publish one command.
        val current = document.annotations[draft.annotationId] ?: return AnnotationDraftApplyResult.REJECTED
        if (current != draft.original || selectedAnnotationId != draft.annotationId ||
            draft.binding.pageSession != pageSession) return AnnotationDraftApplyResult.REJECTED
        val result = apply(draft, pageSession)
        if (result != AnnotationDraftApplyResult.REJECTED) closeProperties()
        return result
    }

    fun updateRecentMeasurements(values: List<AnnotationRecentMeasurement>) {
        recentMeasurements = values.take(3)
    }

    fun startMeasurementWait(key: com.example.boschlaser.ui.AnnotationMeasurementKey?, knownIds: Collection<String>,
        overflowCount: Long = 0L) {
        measurementWait = startAnnotationMeasurementWait(key, knownIds, overflowCount)
        measurementError = if (measurementWait.waiting) null else measurementError
    }

    fun cancelMeasurementWait() {
        measurementWait = cancelAnnotationMeasurementWait(measurementWait)
        measurementError = null
    }

    fun fillDraftWithMeasurement(valueMm: Double, displayText: String): Boolean {
        val draft = propertyDraft ?: return false
        if (draft.original !is com.example.boschlaser.shared.annotation.DimensionAnnotation) return false
        propertyDraft = draft.withMeasurement(valueMm, displayText)
        return true
    }

    fun onMeasurementOverflow(overflowCount: Long): AnnotationMeasurementWaitUpdate {
        val update = onAnnotationMeasurementOverflow(measurementWait, overflowCount)
        measurementWait = update.state
        return update
    }

    fun onMeasurementOutcome(outcome: MeasurementAcquisitionOutcome, overflowCount: Long): AnnotationMeasurementWaitUpdate {
        val overflow = onAnnotationMeasurementOverflow(measurementWait, overflowCount)
        if (overflow.error != null && measurementWait.waiting) {
            measurementWait = overflow.state
            return overflow
        }
        val update = onAnnotationMeasurementOutcome(measurementWait, outcome)
        measurementWait = update.state
        return update
    }

    fun completePlacement(mode: AnnotationMode): Boolean {
        if (continuousPlacement || this.mode != mode) return false
        this.mode = AnnotationMode.MOVE
        return true
    }

    // Kept for direct document-level editing compatibility; production UI uses drafts.
    fun updateColor(color: Int, commit: (Int) -> Boolean) = commit(color)
    fun updateTextSize(size: Int, commit: (Int) -> Boolean) = commit(size)
    fun updateTextBackground(enabled: Boolean, commit: (Boolean) -> Boolean) = commit(enabled)
    fun updateThickness(thickness: Int, commit: (Int) -> Boolean) = commit(thickness)
}
