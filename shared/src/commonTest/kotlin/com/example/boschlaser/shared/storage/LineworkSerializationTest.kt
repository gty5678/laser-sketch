package com.example.boschlaser.shared.storage

import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.export.sketchDxf
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.sketchContentBounds
import com.example.boschlaser.shared.model.*
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LineworkSerializationTest {
    private fun emptyFiles() = linkedMapOf(
        "manifest.json" to """{"format":"LaserSketch","formatVersion":1,"projectId":"p","name":"Fixture","updatedAt":42,"unit":"mm","assets":[]}""",
        "sketch.json" to """{"formatVersion":1,"walls":[],"openings":[],"columns":[],"bindings":[]}""",
        "measurements.json" to "[]", "annotations.json" to "[]",
    )

    private fun fixture(): Project {
        val plan = SketchLine("plan", listOf(Vec2(0.123456789, -40.5), Vec2(3000.25, -40.5)),
            lineStyle = LineStyle.DASH_DOT)
        val ceiling = SketchLine("ceiling", listOf(Vec2(100.0, 100.0), Vec2(400.0, 100.0),
            Vec2(400.0, 3100.0), Vec2(100.0, 3100.0)), closed = true, purpose = LinePurpose.CEILING_PROJECTION,
            heightMm = 2450.0)
        val solidCeiling = SketchLine("solid", listOf(Vec2(0.0, 0.0), Vec2(500.0, 500.0)),
            purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.SOLID)
        return Project(ProjectManifest("project", "Linework fixture", 42L),
            SketchDocument(lines = linkedMapOf(plan.id to plan, ceiling.id to ceiling, solidCeiling.id to solidCeiling)))
    }

    private fun rejected(sketchJson: String) {
        val failure = assertFailsWith<ProjectFormatException> {
            ProjectSerializer.decode(emptyFiles().apply { this["sketch.json"] = sketchJson })
        }
        assertEquals(ProjectFormatFailure.INVALID_DATA, failure.reason)
    }

    @Test fun t12T17RoundTripPreservesPurposeStylesGeometryHeightPropertyAndOrder() {
        val project = fixture()
        val files = ProjectSerializer.encode(project)
        val sketch = files.getValue("sketch.json")
        assertContains(sketch, "\"lines\"")
        assertFalse(sketch.contains("\"heights\""))
        assertContains(sketch, "\"purpose\":\"CEILING_PROJECTION\"")
        assertContains(sketch, "\"lineStyle\":\"DASH_DOT\"")
        assertContains(sketch, "\"heightMm\":2450.0")
        val restored = ProjectSerializer.decode(files)
        assertEquals(project, restored)
        assertEquals(files, ProjectSerializer.encode(restored))
        assertEquals(listOf("plan", "ceiling", "solid"), restored.sketch.lines.keys.toList())
        assertEquals(Vec2(0.123456789, -40.5), restored.sketch.lines.getValue("plan").vertices.first())
        assertEquals(LineStyle.SOLID, restored.sketch.lines.getValue("solid").lineStyle)
        assertEquals(2450.0, restored.sketch.lines.getValue("ceiling").heightMm)
        assertNull(restored.sketch.lines.getValue("solid").heightMm)
        assertEquals(3000.0, restored.sketch.lines.getValue("solid").ceilingHeightMm)

        // View-only annotation visibility does not alter the saved document.
        val editor = SketchEditor(project.sketch)
        editor.annotationsVisible = false
        val saved = ProjectSerializer.decode(ProjectSerializer.encode(
            Project(project.manifest, editor.document, project.measurements, project.annotations, project.assets, project.bindings)))
        assertEquals(project.sketch, saved.sketch)
    }

    @Test fun t13LegacyProjectsWithoutNewFieldsReadAsPlainPlanAndStayUnchanged() {
        val legacy = emptyFiles().apply {
            this["sketch.json"] = """{"formatVersion":1,
                "walls":[{"id":"wall","start":[0,0],"end":[6000,0],"thickness":240,"alignment":"CENTER"}],
                "openings":[],"columns":[],"bindings":[],
                "notes":[{"id":"n","text":"Old note","anchor":[100,200]}],
                "boards":[{"id":"b","fill":"WHITE","shape":"POLYGON","vertices":[[0,0],[1000,0],[1000,1000]]}]}"""
        }
        val project = ProjectSerializer.decode(legacy)
        assertTrue(project.sketch.lines.isEmpty())
        assertEquals(1, project.sketch.walls.size)
        assertEquals(1, project.sketch.notes.size)
        assertEquals(1, project.sketch.boards.size)
        val reencoded = ProjectSerializer.encode(project)
        assertFalse(reencoded.getValue("sketch.json").contains("\"lines\""))
        assertEquals(project, ProjectSerializer.decode(reencoded))
    }

    @Test fun invalidLineWireDataIsRejectedWithoutSilentLoss() {
        val base = """{"formatVersion":1,"walls":[],"openings":[],"columns":[],"bindings":[]"""
        val validLine = """{"id":"l","vertices":[[0,0],[1000,0]],"closed":false,"purpose":"PLAN","lineStyle":"SOLID"}"""
        val validCeiling = """{"id":"c","vertices":[[0,0],[1000,0],[1000,500]],"closed":true,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED","heightMm":2500}"""
        // Valid minimal fixture confirms the schema shape first.
        val ok = ProjectSerializer.decode(emptyFiles().apply {
            this["sketch.json"] = base + ",\"lines\":[" + validLine + "," + validCeiling + "]}"
        })
        assertEquals(2, ok.sketch.lines.size)
        assertEquals(2500.0, ok.sketch.lines.getValue("c").heightMm)

        for (lines in listOf(
            "[$validLine,$validLine]", // duplicate id
            """[{"id":"l","vertices":[[0,0]],"closed":false,"purpose":"PLAN","lineStyle":"SOLID"}]""",
            """[{"id":"l","vertices":[[0,0],[0,0]],"closed":false,"purpose":"PLAN","lineStyle":"SOLID"}]""",
            """[{"id":"l","vertices":[[0,0],[1,0]],"closed":true,"purpose":"PLAN","lineStyle":"SOLID"}]""",
            """[{"id":"l","vertices":[[0,0],[1000,0]],"closed":false,"purpose":"UNKNOWN","lineStyle":"SOLID"}]""",
            """[{"id":"l","vertices":[[0,0],[1000,0]],"closed":false,"purpose":"PLAN","lineStyle":"DOTTED"}]""",
            """[{"id":"l","vertices":[[0,0],[1000,0]],"closed":false,"purpose":"PLAN","lineStyle":"SOLID","extra":1}]""",
            """[{"id":"l","vertices":[[0,0],[1000,0]],"closed":"false","purpose":"PLAN","lineStyle":"SOLID"}]""",
            // Height is a ceiling-projection property only and must stay in its valid range.
            """[{"id":"l","vertices":[[0,0],[1000,0]],"closed":false,"purpose":"PLAN","lineStyle":"SOLID","heightMm":3000}]""",
            """[{"id":"l","vertices":[[0,0],[1000,0]],"closed":false,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED","heightMm":0}]""",
            """[{"id":"l","vertices":[[0,0],[1000,0]],"closed":false,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED","heightMm":-5}]""",
            """[{"id":"l","vertices":[[0,0],[1000,0]],"closed":false,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED","heightMm":100001}]""",
            """[{"id":"l","vertices":[[0,0],[1000,0]],"closed":false,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED","heightMm":"3000"}]""",
        )) {
            rejected(base + ",\"lines\":" + lines + "}")
        rejected(base + ",\"heights\":[]}")
        // Old height-annotation collections are no longer part of the format.
        rejected(base + ",\"lines\":[" + validLine + "],\"heights\":[]}")
    }
    }

    @Test fun t15DxfKeepsCeilingLayerLinetypesWithoutHeightText() {
        val project = fixture()
        val dxf = sketchDxf(project.sketch)
        assertContains(dxf, "8\nLINES\n6\nDASHDOT\n")
        assertContains(dxf, "8\nCEILING\n6\nDASHED\n")
        assertContains(dxf, "8\nCEILING\n6\nCONTINUOUS\n")
        assertContains(dxf, "2\nDASHED\n")
        assertContains(dxf, "2\nDASHDOT\n")
        // Ceiling height is a shadow property, so export never adds height labels or a height layer.
        assertFalse(dxf.contains("CEILING_HEIGHTS"))
        assertFalse(dxf.contains("2450"))
        // Ceiling projection is never silently merged into the wall layer.
        assertFalse(dxf.contains("8\nWALLS\n6\nDASHED"))
        val withoutCeiling = sketchDxf(project.sketch, includeCeiling = false)
        assertFalse(withoutCeiling.contains("8\nCEILING\n"))
        assertTrue(withoutCeiling.contains("8\nLINES\n"))
    }

    @Test fun contentBoundsIncludeLineworkOnly() {
        val line = SketchLine("line", listOf(Vec2(1000.0, 2000.0), Vec2(3000.0, 4000.0)),
            purpose = LinePurpose.CEILING_PROJECTION, heightMm = 2450.0)
        val document = SketchDocument(lines = mapOf(line.id to line))
        val bounds = sketchContentBounds(document)
        assertEquals(Vec2(200.0, 1200.0), bounds.min)
        assertEquals(Vec2(3800.0, 4800.0), bounds.max)
        val editor = SketchEditor(document)
        editor.annotationsVisible = false
        editor.select(Selection.Line(line.id))
        assertEquals(Selection.Line(line.id), editor.state.selection)
        assertEquals(document, editor.document)
    }

    @Test fun shapedLinesRoundTripAndLegacyProjectsInferTheirOutlineShape() {
        val rectangle = SketchLine("rect", listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0),
            Vec2(1000.0, 500.0), Vec2(0.0, 500.0)), closed = true,
            purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.DASHED,
            heightMm = 2600.0, shape = LineShape.RECTANGLE)
        val circle = SketchLine("circle", SketchLine.circle(Vec2(500.0, 500.0), 200.0), closed = true,
            purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.DASHED, shape = LineShape.CIRCLE)
        val polygon = SketchLine("poly", listOf(Vec2(0.0, 0.0), Vec2(400.0, 0.0), Vec2(200.0, 300.0)), closed = true,
            purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.DASHED, shape = LineShape.POLYGON)
        val project = Project(ProjectManifest("project", "Shaped fixture", 7L), SketchDocument(
            lines = linkedMapOf(rectangle.id to rectangle, circle.id to circle, polygon.id to polygon)))
        val files = ProjectSerializer.encode(project)
        val sketch = files.getValue("sketch.json")
        assertContains(sketch, "\"shape\":\"RECTANGLE\"")
        assertContains(sketch, "\"shape\":\"CIRCLE\"")
        assertContains(sketch, "\"shape\":\"POLYGON\"")
        assertEquals(project, ProjectSerializer.decode(files))

        // Older files without shape keep working and infer from their existing geometry.
        val points = SketchLine.circle(Vec2(500.0, 500.0), 200.0).joinToString(",") { "[${it.x},${it.y}]" }
        val legacy = ProjectSerializer.decode(emptyFiles().apply {
            this["sketch.json"] = """{"formatVersion":1,"walls":[],"openings":[],"columns":[],"bindings":[],"lines":[
                {"id":"r","vertices":[[0,0],[1000,0],[1000,500],[0,500]],"closed":true,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED"},
                {"id":"d","vertices":[[0,1000],[1000,0],[2000,1000],[1000,2000]],"closed":true,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED"},
                {"id":"c","vertices":[$points],"closed":true,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED"},
                {"id":"o","vertices":[[0,0],[1000,0],[1000,500],[0,500]],"closed":false,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED"}
            ]}"""
        }).sketch.lines
        assertEquals(LineShape.RECTANGLE, legacy.getValue("r").shape)
        assertEquals(LineShape.POLYGON, legacy.getValue("d").shape)
        assertEquals(LineShape.CIRCLE, legacy.getValue("c").shape)
        assertEquals(SketchLine.CIRCLE_SAMPLES, legacy.getValue("c").vertices.size)
        assertEquals(LineShape.POLYGON, legacy.getValue("o").shape)
        val roundTrip = ProjectSerializer.decode(ProjectSerializer.encode(
            Project(ProjectManifest("project", "Legacy fixture", 7L), SketchDocument(lines = legacy))))
        assertEquals(legacy, roundTrip.sketch.lines)
    }

    @Test fun invalidLineShapesAreRejectedWithoutChangingOtherLines() {
        val base = """{"formatVersion":1,"walls":[],"openings":[],"columns":[],"bindings":[]"""
        val square = """[[0,0],[1000,0],[1000,1000],[0,1000]]"""
        val triangle = """[[0,0],[1000,0],[500,800]]"""
        val diamond = """[[0,1000],[1000,0],[2000,1000],[1000,2000]]"""
        val linePoints = (0 until 64).joinToString(",") { "[${it * 10.0},0]" }
        for (line in listOf(
            """{"id":"l","vertices":$triangle,"closed":true,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED","shape":"OVAL"}""",
            """{"id":"l","vertices":$triangle,"closed":true,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED","shape":1}""",
            """{"id":"l","vertices":$triangle,"closed":true,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED","shape":["CIRCLE"]}""",
            """{"id":"l","vertices":$triangle,"closed":true,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED","shape":"RECTANGLE"}""",
            """{"id":"l","vertices":$diamond,"closed":true,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED","shape":"RECTANGLE"}""",
            """{"id":"l","vertices":$square,"closed":false,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED","shape":"RECTANGLE"}""",
            """{"id":"l","vertices":$square,"closed":true,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED","shape":"CIRCLE"}""",
            """{"id":"l","vertices":[$linePoints],"closed":true,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED","shape":"CIRCLE"}""",
        )) {
            rejected(base + ",\"lines\":[" + line + "]}")
        }
        // Unknown shape is rejected even on non-ceiling lines; objects outside lines stay intact.
        val valid = """{"id":"ok","vertices":[[0,0],[1000,0]],"closed":false,"purpose":"PLAN","lineStyle":"SOLID","shape":"POLYGON"}"""
        val decoded = ProjectSerializer.decode(emptyFiles().apply {
            this["sketch.json"] = base + ",\"lines\":[" + valid + "]}"
        })
        assertEquals(LineShape.POLYGON, decoded.sketch.lines.getValue("ok").shape)
    }
}
