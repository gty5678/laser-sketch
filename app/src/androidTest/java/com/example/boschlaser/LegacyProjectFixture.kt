package com.example.boschlaser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertArrayEquals

/**
 * Fixed version-1 files written straight to the legacy directories. Migration tests never use
 * production writers to produce either input or expectation; each snapshot compares original bytes.
 */
object LegacyProjectFixture {
    class Snapshot(val directory: File, private val originals: Map<String, ByteArray>) {
        fun assertUnchanged() {
            originals.forEach { (name, bytes) ->
                assertArrayEquals("Legacy $name must stay byte-identical", bytes, File(directory, name).readBytes())
            }
        }
        fun delete() { check(!directory.exists() || directory.deleteRecursively()) }
    }

    fun sketchJson(
        id: String,
        walls: String = """[{"id":"wall","start":{"x":0,"y":0},"end":{"x":3000,"y":0},"thickness":240,"controlLine":"CENTER","measuredLength":3000,"fill":"BLANK"}]""",
        columns: String = "[]",
        openings: String = """[{"id":"door","type":"DOOR","wallId":"wall","position":0.5,"width":900,"flipped":false,"hingeFlipped":false,"doorStyle":"SINGLE"}]""",
    ): String = """{"version":1,"id":"$id","name":"Legacy sketch fixture","updatedAt":7,"walls":$walls,"columns":$columns,"openings":$openings}"""

    fun annotationJson(id: String): String =
        """{"version":1,"id":"$id","name":"Legacy photo fixture","updatedAt":7,"dimensions":[{"startX":0.25,"startY":0.5,"endX":0.75,"endY":0.5,"label":"Original"}],"texts":[],"angles":[],"areas":[]}"""

    fun writeSketch(context: Context, id: String, metadata: String = sketchJson(id)): Snapshot {
        val directory = File(context.filesDir, "sketch-projects/$id").apply { check(mkdirs()) }
        return writeFiles(directory, mapOf(
            "project.json" to metadata.toByteArray(Charsets.UTF_8),
            "preview.png" to byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10),
        ))
    }

    fun legacyPhoto(): Bitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.rgb(232, 226, 214))
    }

    fun jpeg(bitmap: Bitmap): ByteArray = ByteArrayOutputStream().also {
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 96, it))
    }.toByteArray()

    fun writeAnnotation(context: Context, id: String, bitmap: Bitmap, metadata: String = annotationJson(id)): Snapshot {
        val directory = File(context.filesDir, "annotation-projects/$id").apply { check(mkdirs()) }
        return writeFiles(directory, mapOf(
            "project.json" to metadata.toByteArray(Charsets.UTF_8),
            "photo.jpg" to jpeg(bitmap),
            "preview.png" to byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10),
        ))
    }

    private fun writeFiles(directory: File, files: Map<String, ByteArray>): Snapshot {
        files.forEach { (name, bytes) -> File(directory, name).writeBytes(bytes) }
        return Snapshot(directory, files)
    }
}
