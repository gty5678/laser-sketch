package com.example.boschlaser.ui

import com.example.boschlaser.shared.annotation.AnnotationKind
import com.example.boschlaser.shared.annotation.AnnotationMode

/** Structured notice identity; hosts never compare translated strings to decide precedence. */
enum class AnnotationNoticeKind { NONE, INFO, CREATED, STEP, ERROR, APPLIED }

data class AnnotationNoticeState(
    val kind: AnnotationNoticeKind = AnnotationNoticeKind.NONE,
    val text: String = "",
) {
    val isError get() = kind == AnnotationNoticeKind.ERROR
    val isCreated get() = kind == AnnotationNoticeKind.CREATED
}

/** Entering another tool clears stale "created" feedback without guessing from localized text. */
fun AnnotationNoticeState.afterToolChanged(modeChanged: Boolean): AnnotationNoticeState =
    if (modeChanged && (kind == AnnotationNoticeKind.CREATED || kind == AnnotationNoticeKind.STEP)) {
        AnnotationNoticeState()
    } else this

data class AnnotationChromeStrings(
    val toolLabels: Map<AnnotationMode, String>,
    val toolHints: Map<AnnotationMode, String>,
    val selectionLabels: Map<AnnotationKind, String>,
    val waitingMeasurement: String,
    val anglePoints: (Int) -> String,
    val areaPoints: (Int) -> String,
    val fallbackHint: String,
)

enum class AnnotationUndoAction { NONE, DISCARD_DRAFT, CANCEL_GESTURE, PENDING_POINT, HISTORY }

data class AnnotationChromeInput(
    val mode: AnnotationMode,
    val selectionKind: AnnotationKind? = null,
    val pendingAreaPoints: Int = 0,
    val pendingAnglePoints: Int = 0,
    val dimensionPlacementActive: Boolean = false,
    val waitingForMeasurement: Boolean = false,
    val notice: AnnotationNoticeState = AnnotationNoticeState(),
    val continuousPlacement: Boolean = false,
    val dragActive: Boolean = false,
    val propertyPanelOpen: Boolean = false,
    val propertyDraftDirty: Boolean = false,
    val canUndoDocument: Boolean = false,
    val canRedoDocument: Boolean = false,
    val strings: AnnotationChromeStrings,
)

data class AnnotationChromeProjection(
    val activeTool: AnnotationMode,
    val toolLabel: String,
    val status: String,
    val showContext: Boolean,
    val showPlacement: Boolean,
    val showPropertiesEntry: Boolean,
    val showDeleteSelected: Boolean,
    val showFinish: Boolean,
    val showCancelPlacement: Boolean,
    val showBottomTools: Boolean,
    val showBottomInput: Boolean,
    val canUndo: Boolean,
    val canRedo: Boolean,
    val undoAction: AnnotationUndoAction,
)

private fun AnnotationChromeInput.stepText(): String? = when (mode) {
    AnnotationMode.ANGLE -> pendingAnglePoints.takeIf { it > 0 }?.let(strings.anglePoints)
    AnnotationMode.AREA -> pendingAreaPoints.takeIf { it > 0 }?.let(strings.areaPoints)
    AnnotationMode.DIMENSION -> if (dimensionPlacementActive) strings.toolHints[AnnotationMode.DIMENSION] else null
    else -> null
}

/** Single UI projection shared by Android and iOS; priorities are structural, not text-based. */
fun projectAnnotationChrome(input: AnnotationChromeInput): AnnotationChromeProjection {
    val strings = input.strings
    val step = input.stepText()
    val status = when {
        input.waitingForMeasurement -> strings.waitingMeasurement
        input.notice.isError && input.notice.text.isNotBlank() -> input.notice.text
        step != null -> step
        input.notice.kind != AnnotationNoticeKind.NONE && input.notice.text.isNotBlank() -> input.notice.text
        input.mode == AnnotationMode.MOVE && input.selectionKind != null ->
            strings.selectionLabels[input.selectionKind] ?: strings.fallbackHint
        else -> strings.toolHints[input.mode] ?: strings.fallbackHint
    }
    val inputOpen = input.propertyPanelOpen
    val hasSelection = input.mode == AnnotationMode.MOVE && input.selectionKind != null
    val placement = input.mode != AnnotationMode.MOVE
    val hasPendingDraft = input.pendingAreaPoints > 0 || input.pendingAnglePoints > 0 || input.dimensionPlacementActive
    val draftActive = inputOpen || input.propertyDraftDirty
    val undoAction = when {
        input.dragActive -> AnnotationUndoAction.CANCEL_GESTURE
        draftActive -> AnnotationUndoAction.DISCARD_DRAFT
        hasPendingDraft -> AnnotationUndoAction.PENDING_POINT
        input.canUndoDocument -> AnnotationUndoAction.HISTORY
        else -> AnnotationUndoAction.NONE
    }
    val showContext = !inputOpen && (placement || hasSelection)
    return AnnotationChromeProjection(
        activeTool = input.mode,
        toolLabel = strings.toolLabels[input.mode] ?: input.mode.name,
        status = status,
        showContext = showContext,
        showPlacement = !inputOpen && placement,
        showPropertiesEntry = !inputOpen && hasSelection,
        showDeleteSelected = !inputOpen && hasSelection,
        showFinish = !inputOpen && placement,
        showCancelPlacement = !inputOpen && placement,
        showBottomTools = !inputOpen,
        showBottomInput = inputOpen,
        canUndo = undoAction != AnnotationUndoAction.NONE,
        canRedo = input.canRedoDocument && !input.dragActive && !hasPendingDraft && !draftActive,
        undoAction = undoAction,
    )
}
