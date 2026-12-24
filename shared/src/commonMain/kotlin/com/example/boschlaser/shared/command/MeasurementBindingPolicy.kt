package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.model.MeasurementBinding
import com.example.boschlaser.shared.model.MeasurementProperty
import com.example.boschlaser.shared.model.SketchDocument

/**
 * Explicit measurement-binding effect of a sketch command. Bindings are part of the edit
 * transaction, never inferred later from geometry snapshots. Commands that change the meaning of
 * an existing entity identity (for example splitting a wall) override [bindingsAfter]; every
 * command also drops bindings whose target entity or compatible type no longer exists.
 */
interface BindingTransitionCommand {
    fun transitionBindings(bindings: List<MeasurementBinding>, after: SketchDocument): List<MeasurementBinding>
}

object MeasurementBindingPolicy {
    /**
     * A whole-wall length measurement cannot silently become the retained segment's length after
     * a split; the invalidated binding stays recoverable through undo history in the editor.
     */
    fun after(command: SketchCommand, bindings: List<MeasurementBinding>, after: SketchDocument): List<MeasurementBinding> {
        val transition = command as? BindingTransitionCommand
        val effect = transition?.transitionBindings(bindings, after) ?: bindings
        return effect.filter { it.hasTargetIn(after) }
    }
}
