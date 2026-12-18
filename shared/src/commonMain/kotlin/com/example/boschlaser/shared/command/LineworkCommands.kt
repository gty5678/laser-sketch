package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.LineStyle
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.SketchLine

data class AddLineCommand(val line: SketchLine) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? =
        if (line.id in document.lines) null else document.copy(lines = document.lines + (line.id to line))
}

/** Line style is an explicit visual property, independent of the line's semantic purpose. */
data class UpdateLineStyleCommand(val id: String, val lineStyle: LineStyle) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? {
        val existing = document.lines[id] ?: return null
        if (existing.lineStyle == lineStyle) return null
        return document.copy(lines = document.lines + (id to existing.copy(lineStyle = lineStyle)))
    }
}

/** Ceiling projection height in millimetres; null returns to the 3000 mm default. */
data class UpdateLineHeightCommand(val id: String, val heightMm: Double?) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? {
        val existing = document.lines[id] ?: return null
        if (existing.purpose != LinePurpose.CEILING_PROJECTION) return null
        if (heightMm != null && !SketchLine.validHeight(heightMm)) return null
        if (existing.heightMm == heightMm) return null
        return document.copy(lines = document.lines + (id to existing.copy(heightMm = heightMm)))
    }
}

/** Explicit purpose conversion. Default style follows the new purpose; plan lines carry no height. */
data class ConvertLinePurposeCommand(val id: String, val purpose: LinePurpose) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? {
        val existing = document.lines[id] ?: return null
        if (existing.purpose == purpose) return null
        return document.copy(lines = document.lines + (id to existing.withPurpose(purpose)))
    }
}

data class TranslateLineCommand(val id: String, val delta: Vec2) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? {
        val existing = document.lines[id] ?: return null
        if (delta.x == 0.0 && delta.y == 0.0) return null
        val moved = existing.translated(delta)
        if (!SketchLine.valid(moved.vertices, moved.closed)) return null
        return document.copy(lines = document.lines + (id to moved))
    }
}

/** Geometry-only edit; purpose, style, shape and height changes use their own explicit commands. */
data class UpdateLineGeometryCommand(val id: String, val vertices: List<Vec2>, val closed: Boolean) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? {
        val existing = document.lines[id] ?: return null
        val updated = existing.withGeometry(vertices, closed) ?: return null
        if (updated == existing) return null
        return document.copy(lines = document.lines + (id to updated))
    }
}

/** Explicit ceiling outline conversion; keeps vertices materialised per [LineShape] rules. */
data class UpdateLineShapeCommand(val id: String, val shape: LineShape) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? {
        val existing = document.lines[id] ?: return null
        if (existing.purpose != LinePurpose.CEILING_PROJECTION) return null
        val updated = existing.withShape(shape) ?: return null
        if (updated == existing) return null
        return document.copy(lines = document.lines + (id to updated))
    }
}

data class DeleteLineCommand(val id: String) : SketchCommand {
    override fun apply(document: SketchDocument): SketchDocument? =
        if (id !in document.lines) null else document.copy(lines = document.lines - id)
}
