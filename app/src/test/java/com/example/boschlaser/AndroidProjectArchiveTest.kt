package com.example.boschlaser

import com.example.boschlaser.platform.*
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.storage.ProjectArchiveDefaults
import com.example.boschlaser.shared.storage.ProjectFormatException
import com.example.boschlaser.shared.storage.ProjectFormatFailure
import com.example.boschlaser.shared.storage.ProjectSerializer
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AndroidProjectArchiveTest {
    private val asset = ProjectAsset("photo", "assets/photo.png", "image/png", 2, 2)
    private val project = Project(ProjectManifest("p", "Fixture", 1), assets = mapOf(asset.id to asset))
    private val bytes = byteArrayOf(0, 1, 2, -1)
    private fun entries() = ProjectSerializer.encode(project).mapValues { it.value.toByteArray(Charsets.UTF_8) } + (asset.path to bytes)
    private fun zip(entries: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { output ->
        ZipOutputStream(output).use { zip -> entries.forEach { (path, bytes) -> zip.putNextEntry(ZipEntry(path)); zip.write(bytes); zip.closeEntry() } }
    }.toByteArray()
    private fun rejected(data: ByteArray, reason: ProjectArchiveFailure, codec: AndroidProjectArchive = AndroidProjectArchive()) {
        try { codec.read(ByteArrayInputStream(data)); fail("Expected archive rejection") }
        catch (failure: ProjectArchiveException) { assertEquals(reason, failure.reason) }
    }
    @Test fun archiveRoundTripPreservesAssetsAndCallerStreamOwnership() {
        var outputClosed = false
        val output = object : ByteArrayOutputStream() { override fun close() { outputClosed = true } }
        AndroidProjectArchive().write(project, mapOf(asset.id to bytes), output)
        assertFalse(outputClosed)
        var inputClosed = false
        val input = object : ByteArrayInputStream(output.toByteArray()) { override fun close() { inputClosed = true } }
        val restored = AndroidProjectArchive().read(input)
        assertFalse(inputClosed)
        assertEquals(project, restored.project)
        assertArrayEquals(bytes, restored.assets.getValue(asset.id))
        restored.assets.getValue(asset.id)[0] = 99
        assertEquals(0, restored.assets.getValue(asset.id)[0].toInt())
    }
    @Test fun missingAndUnlistedAssetsAreRejected() {
        rejected(zip(entries() - asset.path), ProjectArchiveFailure.MISSING_ASSET)
        rejected(zip(entries() + ("assets/other.png" to bytes)), ProjectArchiveFailure.UNKNOWN_ASSET)
        val output = ByteArrayOutputStream()
        try { AndroidProjectArchive().write(project, emptyMap(), output); fail("Missing asset") }
        catch (failure: ProjectArchiveException) { assertEquals(ProjectArchiveFailure.MISSING_ASSET, failure.reason) }
        assertEquals(0, output.size())
    }
    @Test fun traversalAbsoluteAndUnknownPathsCannotBeExtracted() {
        for (path in listOf("assets/../outside", "/absolute", "assets/a:b", "assets/a\\b", "assets//a", "unexpected.json", "assets/"))
            rejected(zip(entries() + (path to bytes)), ProjectArchiveFailure.INVALID_PATH)
    }
    @Test fun duplicateZipEntryNamesAreRejected() {
        val data = zip(entries() + ("assets/other.png" to bytes))
        // Both names have the same encoded size; patch only this artificial fixture's names.
        val patched = String(data, Charsets.ISO_8859_1).replace("assets/other.png", "assets/photo.png").toByteArray(Charsets.ISO_8859_1)
        rejected(patched, ProjectArchiveFailure.DUPLICATE_ENTRY)
    }
    @Test fun conflictingFileDirectoryAssetEntriesAreRejectedInBothOrdersAndSiblingsRoundTrip() {
        val conflicting = listOf(
            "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",
        )
        for (encoded in conflicting) {
            val data = Base64.getDecoder().decode(encoded)
            var failure: ProjectFormatException? = null
            try {
                AndroidProjectArchive().read(ByteArrayInputStream(data))
            } catch (exception: ProjectFormatException) {
                failure = exception
            }
            assertNotNull("Expected conflicting asset paths to be rejected", failure)
            assertEquals(ProjectFormatFailure.INVALID_DATA, failure!!.reason)
        }
        val first = ProjectAsset("a", "assets/photo", "image/jpeg")
        val second = ProjectAsset("b", "assets/photo2/image.jpg", "image/jpeg")
        val siblings = Project(ProjectManifest("siblings", "Siblings", 1), assets = linkedMapOf(first.id to first, second.id to second))
        val output = ByteArrayOutputStream()
        AndroidProjectArchive().write(siblings, mapOf(first.id to byteArrayOf(1), second.id to byteArrayOf(2)), output)
        val restored = AndroidProjectArchive().read(ByteArrayInputStream(output.toByteArray()))
        assertEquals(siblings, restored.project)
        assertArrayEquals(byteArrayOf(1), restored.assets.getValue(first.id))
        assertArrayEquals(byteArrayOf(2), restored.assets.getValue(second.id))
    }
    @Test fun defaultLimitsReadTheSharedInterchangeDefaults() {
        val limits = ProjectArchiveLimits()
        assertEquals(ProjectArchiveDefaults.METADATA_BYTES, limits.metadataBytes)
        assertEquals(ProjectArchiveDefaults.ASSET_BYTES, limits.assetBytes)
        assertEquals(ProjectArchiveDefaults.TOTAL_BYTES, limits.totalBytes)
        assertEquals(ProjectArchiveDefaults.ENTRY_COUNT, limits.entryCount)
    }
    @Test fun metadataAssetsTotalSizeAndEntryCountAreBoundedOnReadAndWrite() {
        val archive = zip(entries())
        for (limits in listOf(ProjectArchiveLimits(metadataBytes = 10), ProjectArchiveLimits(assetBytes = 3), ProjectArchiveLimits(totalBytes = 20), ProjectArchiveLimits(entryCount = 4))) {
            val codec = AndroidProjectArchive(limits)
            rejected(archive, ProjectArchiveFailure.SIZE_LIMIT, codec)
            val output = ByteArrayOutputStream()
            try { codec.write(project, mapOf(asset.id to bytes), output); fail("Size limit") }
            catch (failure: ProjectArchiveException) { assertEquals(ProjectArchiveFailure.SIZE_LIMIT, failure.reason) }
            assertEquals(0, output.size())
        }
    }
    @Test fun invalidUtf8TruncatedAndNonZipInputFailWithoutAProject() {
        rejected(zip(entries() + ("manifest.json" to byteArrayOf(-61, 40))), ProjectArchiveFailure.INVALID_TEXT)
        rejected(byteArrayOf(1, 2, 3), ProjectArchiveFailure.INVALID_ARCHIVE)
        val data = zip(entries())
        rejected(data.copyOf(50), ProjectArchiveFailure.INVALID_ARCHIVE)
    }

    private data class ParityVector(val name: String, val base64: String, val accepted: Boolean)

    // Shared parity fixtures; identical bytes and expectations are used by IosArchiveTest.
    private val parityVectors = listOf(
        ParityVector("stored", "UEsDBBQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAAbWFuaWZlc3QuanNvbnsiZm9ybWF0IjoiTGFzZXJTa2V0Y2giLCJmb3JtYXRWZXJzaW9uIjoxLCJwcm9qZWN0SWQiOiJ6aXBmaXh0dXJlIiwibmFtZSI6Iui3qOW5s+WPsOagt+acrCIsInVwZGF0ZWRBdCI6MSwidW5pdCI6Im1tIiwiYXNzZXRzIjpbXX1QSwMEFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAABza2V0Y2guanNvbnsiZm9ybWF0VmVyc2lvbiI6MSwid2FsbHMiOltdLCJvcGVuaW5ncyI6W10sImNvbHVtbnMiOltdLCJiaW5kaW5ncyI6W119UEsDBBQAAAgAAAAAIQApu0wNAgAAAAIAAAARAAAAbWVhc3VyZW1lbnRzLmpzb25bXVBLAwQUAAAIAAAAACEAKbtMDQIAAAACAAAAEAAAAGFubm90YXRpb25zLmpzb25bXVBLAQIUABQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAAAAAAAAAAAAAAAAAAAABtYW5pZmVzdC5qc29uUEsBAhQAFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAAAAAAAAAAAAAAAArQAAAHNrZXRjaC5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABEAAAAAAAAAAAAAAAAAHQEAAG1lYXN1cmVtZW50cy5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABAAAAAAAAAAAAAAAAAATgEAAGFubm90YXRpb25zLmpzb25QSwUGAAAAAAQABADxAAAAfgEAAAAA", true),
        ParityVector("stored_descriptor", "UEsDBBQACAgAAAAAIQAAAAAAAAAAAAAAAAANAAAAbWFuaWZlc3QuanNvbnsiZm9ybWF0IjoiTGFzZXJTa2V0Y2giLCJmb3JtYXRWZXJzaW9uIjoxLCJwcm9qZWN0SWQiOiJ6aXBmaXh0dXJlIiwibmFtZSI6Iui3qOW5s+WPsOagt+acrCIsInVwZGF0ZWRBdCI6MSwidW5pdCI6Im1tIiwiYXNzZXRzIjpbXX1QSwcIl1gmk4IAAACCAAAAUEsDBBQACAgAAAAAIQAAAAAAAAAAAAAAAAALAAAAc2tldGNoLmpzb257ImZvcm1hdFZlcnNpb24iOjEsIndhbGxzIjpbXSwib3BlbmluZ3MiOltdLCJjb2x1bW5zIjpbXSwiYmluZGluZ3MiOltdfVBLBwhMNys8RwAAAEcAAABQSwMEFAAICAAAAAAhAAAAAAAAAAAAAAAAABEAAABtZWFzdXJlbWVudHMuanNvbltdUEsHCCm7TA0CAAAAAgAAAFBLAwQUAAgIAAAAACEAAAAAAAAAAAAAAAAAEAAAAGFubm90YXRpb25zLmpzb25bXVBLBwgpu0wNAgAAAAIAAABQSwECFAAUAAgIAAAAACEAl1gmk4IAAACCAAAADQAAAAAAAAAAAAAAAAAAAAAAbWFuaWZlc3QuanNvblBLAQIUABQACAgAAAAAIQBMNys8RwAAAEcAAAALAAAAAAAAAAAAAAAAAL0AAABza2V0Y2guanNvblBLAQIUABQACAgAAAAAIQApu0wNAgAAAAIAAAARAAAAAAAAAAAAAAAAAD0BAABtZWFzdXJlbWVudHMuanNvblBLAQIUABQACAgAAAAAIQApu0wNAgAAAAIAAAAQAAAAAAAAAAAAAAAAAH4BAABhbm5vdGF0aW9ucy5qc29uUEsFBgAAAAAEAAQA8QAAAL4BAAAAAA==", true),
        ParityVector("deflated", "UEsDBBQAAAgIAAAAIQCXWCaTdgAAAIIAAAANAAAAbWFuaWZlc3QuanNvbqtWSssvyk0sUbJS8kksTi0Kzk4tSc5Q0oEKh6UWFWfm5ylZGeooFRTlZ6Uml3imANVWZRakZVaUlBalApXmJeamAsVebF/xdOfmp/0bni3Y/mzOGqBEaUFKYklqimMJWH9pXibImtxcoExicXFqSbGSVXRsLQBQSwMEFAAACAgAAAAhAEw3Kzw4AAAARwAAAAsAAABza2V0Y2guanNvbqtWSssvyk0sCUstKs7Mz1OyMtRRKk/MySlWsoqO1VHKL0jNy8xLh/KS83NKc/OgnKTMvBSYVC0AUEsDBBQAAAgIAAAAIQApu0wNBAAAAAIAAAARAAAAbWVhc3VyZW1lbnRzLmpzb26LjgUAUEsDBBQAAAgIAAAAIQApu0wNBAAAAAIAAAAQAAAAYW5ub3RhdGlvbnMuanNvbouOBQBQSwECFAAUAAAICAAAACEAl1gmk3YAAACCAAAADQAAAAAAAAAAAAAAAAAAAAAAbWFuaWZlc3QuanNvblBLAQIUABQAAAgIAAAAIQBMNys8OAAAAEcAAAALAAAAAAAAAAAAAAAAAKEAAABza2V0Y2guanNvblBLAQIUABQAAAgIAAAAIQApu0wNBAAAAAIAAAARAAAAAAAAAAAAAAAAAAIBAABtZWFzdXJlbWVudHMuanNvblBLAQIUABQAAAgIAAAAIQApu0wNBAAAAAIAAAAQAAAAAAAAAAAAAAAAADUBAABhbm5vdGF0aW9ucy5qc29uUEsFBgAAAAAEAAQA8QAAAGcBAAAAAA==", true),
        ParityVector("deflated_descriptor", "UEsDBBQACAgIAAAAIQAAAAAAAAAAAAAAAAANAAAAbWFuaWZlc3QuanNvbqtWSssvyk0sUbJS8kksTi0Kzk4tSc5Q0oEKh6UWFWfm5ylZGeooFRTlZ6Uml3imANVWZRakZVaUlBalApXmJeamAsVebF/xdOfmp/0bni3Y/mzOGqBEaUFKYklqimMJWH9pXibImtxcoExicXFqSbGSVXRsLQBQSwcIl1gmk3YAAACCAAAAUEsDBBQACAgIAAAAIQAAAAAAAAAAAAAAAAALAAAAc2tldGNoLmpzb26rVkrLL8pNLAlLLSrOzM9TsjLUUSpPzMkpVrKKjtVRyi9IzcvMS4fykvNzSnPzoJykzLwUmFQtAFBLBwhMNys8OAAAAEcAAABQSwMEFAAICAgAAAAhAAAAAAAAAAAAAAAAABEAAABtZWFzdXJlbWVudHMuanNvbouOBQBQSwcIKbtMDQQAAAACAAAAUEsDBBQACAgIAAAAIQAAAAAAAAAAAAAAAAAQAAAAYW5ub3RhdGlvbnMuanNvbouOBQBQSwcIKbtMDQQAAAACAAAAUEsBAhQAFAAICAgAAAAhAJdYJpN2AAAAggAAAA0AAAAAAAAAAAAAAAAAAAAAAG1hbmlmZXN0Lmpzb25QSwECFAAUAAgICAAAACEATDcrPDgAAABHAAAACwAAAAAAAAAAAAAAAACxAAAAc2tldGNoLmpzb25QSwECFAAUAAgICAAAACEAKbtMDQQAAAACAAAAEQAAAAAAAAAAAAAAAAAiAQAAbWVhc3VyZW1lbnRzLmpzb25QSwECFAAUAAgICAAAACEAKbtMDQQAAAACAAAAEAAAAAAAAAAAAAAAAABlAQAAYW5ub3RhdGlvbnMuanNvblBLBQYAAAAABAAEAPEAAACnAQAAAAA=", true),
        ParityVector("deflated_existing_fixture", "UEsDBBQACAgIAAAAIQAAAAAAAAAAAAAAAAANAAkAbWFuaWZlc3QuanNvblVUBQABAAAAAKtWSssvyk0sUbJS8kksTi0Kzk4tSc5Q0oEKh6UWFWfm5ylZGeooFRTlZ6Uml3imANVWZRakZVaUlBalApXmJeamAsVebF/xdOfmp/0bni3Y/mzOGqBEaUFKYklqimMJWH9pXibImtxcoExicXFqSbGSVXRsLQBQSwcIl1gmk3YAAACCAAAAUEsDBBQACAgIAAAAIQAAAAAAAAAAAAAAAAALAAkAc2tldGNoLmpzb25VVAUAAQAAAACrVkrLL8pNLAlLLSrOzM9TsjLUUSpPzMkpVrKKjtVRyi9IzcvMS4fykvNzSnPzoJykzLwUmFQtAFBLBwhMNys8OAAAAEcAAABQSwMEFAAICAgAAAAhAAAAAAAAAAAAAAAAABEACQBtZWFzdXJlbWVudHMuanNvblVUBQABAAAAAIuOBQBQSwcIKbtMDQQAAAACAAAAUEsDBBQACAgIAAAAIQAAAAAAAAAAAAAAAAAQAAkAYW5ub3RhdGlvbnMuanNvblVUBQABAAAAAIuOBQBQSwcIKbtMDQQAAAACAAAAUEsBAhQAFAAICAgAAAAhAJdYJpN2AAAAggAAAA0ACQAAAAAAAAAAAAAAAAAAAG1hbmlmZXN0Lmpzb25VVAUAAQAAAABQSwECFAAUAAgICAAAACEATDcrPDgAAABHAAAACwAJAAAAAAAAAAAAAAC6AAAAc2tldGNoLmpzb25VVAUAAQAAAABQSwECFAAUAAgICAAAACEAKbtMDQQAAAACAAAAEQAJAAAAAAAAAAAAAAA0AQAAbWVhc3VyZW1lbnRzLmpzb25VVAUAAQAAAABQSwECFAAUAAgICAAAACEAKbtMDQQAAAACAAAAEAAJAAAAAAAAAAAAAACAAQAAYW5ub3RhdGlvbnMuanNvblVUBQABAAAAAFBLBQYAAAAABAAEABUBAADLAQAAAAA=", true),
        ParityVector("truncated_central", "UEsDBBQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAAbWFuaWZlc3QuanNvbnsiZm9ybWF0IjoiTGFzZXJTa2V0Y2giLCJmb3JtYXRWZXJzaW9uIjoxLCJwcm9qZWN0SWQiOiJ6aXBmaXh0dXJlIiwibmFtZSI6Iui3qOW5s+WPsOagt+acrCIsInVwZGF0ZWRBdCI6MSwidW5pdCI6Im1tIiwiYXNzZXRzIjpbXX1QSwMEFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAABza2V0Y2guanNvbnsiZm9ybWF0VmVyc2lvbiI6MSwid2FsbHMiOltdLCJvcGVuaW5ncyI6W10sImNvbHVtbnMiOltdLCJiaW5kaW5ncyI6W119UEsDBBQAAAgAAAAAIQApu0wNAgAAAAIAAAARAAAAbWVhc3VyZW1lbnRzLmpzb25bXVBLAwQUAAAIAAAAACEAKbtMDQIAAAACAAAAEAAAAGFubm90YXRpb25zLmpzb25bXVBLAQIUABQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAAAAAAAAAAAAAAAAAAAABtYW5pZmVzdC5qc29uUEsBAhQAFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAAAAAAAAAAAAAAAArQAAAHNrZXRjaC5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABEAAAAAAAAAAAAAAAAAHQEAAG1lYXN1cmVtZW50cy5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABAAAAAAAAAAAAAAAAAATgE=", false),
        ParityVector("missing_eocd", "UEsDBBQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAAbWFuaWZlc3QuanNvbnsiZm9ybWF0IjoiTGFzZXJTa2V0Y2giLCJmb3JtYXRWZXJzaW9uIjoxLCJwcm9qZWN0SWQiOiJ6aXBmaXh0dXJlIiwibmFtZSI6Iui3qOW5s+WPsOagt+acrCIsInVwZGF0ZWRBdCI6MSwidW5pdCI6Im1tIiwiYXNzZXRzIjpbXX1QSwMEFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAABza2V0Y2guanNvbnsiZm9ybWF0VmVyc2lvbiI6MSwid2FsbHMiOltdLCJvcGVuaW5ncyI6W10sImNvbHVtbnMiOltdLCJiaW5kaW5ncyI6W119UEsDBBQAAAgAAAAAIQApu0wNAgAAAAIAAAARAAAAbWVhc3VyZW1lbnRzLmpzb25bXVBLAwQUAAAIAAAAACEAKbtMDQIAAAACAAAAEAAAAGFubm90YXRpb25zLmpzb25bXVBLAQIUABQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAAAAAAAAAAAAAAAAAAAABtYW5pZmVzdC5qc29uUEsBAhQAFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAAAAAAAAAAAAAAAArQAAAHNrZXRjaC5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABEAAAAAAAAAAAAAAAAAHQEAAG1lYXN1cmVtZW50cy5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABAAAAAAAAAAAAAAAAAATgEAAGFubm90YXRpb25zLmpzb24=", false),
        ParityVector("crc_error", "UEsDBBQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAAbWFuaWZlc3QuanNvbnsiZm9ybGF0IjoiTGFzZXJTa2V0Y2giLCJmb3JtYXRWZXJzaW9uIjoxLCJwcm9qZWN0SWQiOiJ6aXBmaXh0dXJlIiwibmFtZSI6Iui3qOW5s+WPsOagt+acrCIsInVwZGF0ZWRBdCI6MSwidW5pdCI6Im1tIiwiYXNzZXRzIjpbXX1QSwMEFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAABza2V0Y2guanNvbnsiZm9ybWF0VmVyc2lvbiI6MSwid2FsbHMiOltdLCJvcGVuaW5ncyI6W10sImNvbHVtbnMiOltdLCJiaW5kaW5ncyI6W119UEsDBBQAAAgAAAAAIQApu0wNAgAAAAIAAAARAAAAbWVhc3VyZW1lbnRzLmpzb25bXVBLAwQUAAAIAAAAACEAKbtMDQIAAAACAAAAEAAAAGFubm90YXRpb25zLmpzb25bXVBLAQIUABQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAAAAAAAAAAAAAAAAAAAABtYW5pZmVzdC5qc29uUEsBAhQAFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAAAAAAAAAAAAAAAArQAAAHNrZXRjaC5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABEAAAAAAAAAAAAAAAAAHQEAAG1lYXN1cmVtZW50cy5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABAAAAAAAAAAAAAAAAAATgEAAGFubm90YXRpb25zLmpzb25QSwUGAAAAAAQABADxAAAAfgEAAAAA", false),
        ParityVector("duplicate_path", "UEsDBBQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAAbWFuaWZlc3QuanNvbnsiZm9ybWF0IjoiTGFzZXJTa2V0Y2giLCJmb3JtYXRWZXJzaW9uIjoxLCJwcm9qZWN0SWQiOiJ6aXBmaXh0dXJlIiwibmFtZSI6Iui3qOW5s+WPsOagt+acrCIsInVwZGF0ZWRBdCI6MSwidW5pdCI6Im1tIiwiYXNzZXRzIjpbXX1QSwMEFAAACAAAAAAhAJdYJpOCAAAAggAAAA0AAABtYW5pZmVzdC5qc29ueyJmb3JtYXQiOiJMYXNlclNrZXRjaCIsImZvcm1hdFZlcnNpb24iOjEsInByb2plY3RJZCI6InppcGZpeHR1cmUiLCJuYW1lIjoi6Leo5bmz5Y+w5qC35pysIiwidXBkYXRlZEF0IjoxLCJ1bml0IjoibW0iLCJhc3NldHMiOltdfVBLAwQUAAAIAAAAACEATDcrPEcAAABHAAAACwAAAHNrZXRjaC5qc29ueyJmb3JtYXRWZXJzaW9uIjoxLCJ3YWxscyI6W10sIm9wZW5pbmdzIjpbXSwiY29sdW1ucyI6W10sImJpbmRpbmdzIjpbXX1QSwMEFAAACAAAAAAhACm7TA0CAAAAAgAAABEAAABtZWFzdXJlbWVudHMuanNvbltdUEsDBBQAAAgAAAAAIQApu0wNAgAAAAIAAAAQAAAAYW5ub3RhdGlvbnMuanNvbltdUEsBAhQAFAAACAAAAAAhAJdYJpOCAAAAggAAAA0AAAAAAAAAAAAAAAAAAAAAAG1hbmlmZXN0Lmpzb25QSwECFAAUAAAIAAAAACEAl1gmk4IAAACCAAAADQAAAAAAAAAAAAAAAACtAAAAbWFuaWZlc3QuanNvblBLAQIUABQAAAgAAAAAIQBMNys8RwAAAEcAAAALAAAAAAAAAAAAAAAAAFoBAABza2V0Y2guanNvblBLAQIUABQAAAgAAAAAIQApu0wNAgAAAAIAAAARAAAAAAAAAAAAAAAAAMoBAABtZWFzdXJlbWVudHMuanNvblBLAQIUABQAAAgAAAAAIQApu0wNAgAAAAIAAAAQAAAAAAAAAAAAAAAAAPsBAABhbm5vdGF0aW9ucy5qc29uUEsFBgAAAAAFAAUALAEAACsCAAAAAA==", false),
        ParityVector("path_traversal", "UEsDBBQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAALi4vdW5zYWZlLnR4dHsiZm9ybWF0IjoiTGFzZXJTa2V0Y2giLCJmb3JtYXRWZXJzaW9uIjoxLCJwcm9qZWN0SWQiOiJ6aXBmaXh0dXJlIiwibmFtZSI6Iui3qOW5s+WPsOagt+acrCIsInVwZGF0ZWRBdCI6MSwidW5pdCI6Im1tIiwiYXNzZXRzIjpbXX1QSwMEFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAABza2V0Y2guanNvbnsiZm9ybWF0VmVyc2lvbiI6MSwid2FsbHMiOltdLCJvcGVuaW5ncyI6W10sImNvbHVtbnMiOltdLCJiaW5kaW5ncyI6W119UEsDBBQAAAgAAAAAIQApu0wNAgAAAAIAAAARAAAAbWVhc3VyZW1lbnRzLmpzb25bXVBLAwQUAAAIAAAAACEAKbtMDQIAAAACAAAAEAAAAGFubm90YXRpb25zLmpzb25bXVBLAQIUABQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAAAAAAAAAAAAAAAAAAAAAuLi91bnNhZmUudHh0UEsBAhQAFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAAAAAAAAAAAAAAAArQAAAHNrZXRjaC5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABEAAAAAAAAAAAAAAAAAHQEAAG1lYXN1cmVtZW50cy5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABAAAAAAAAAAAAAAAAAATgEAAGFubm90YXRpb25zLmpzb25QSwUGAAAAAAQABADxAAAAfgEAAAAA", false),
        ParityVector("overlapping_entries", "UEsDBBQAAAgAAAAAIQBoycSCKwAAACsAAAANAAAAbWFuaWZlc3QuanNvblBLAwQUAAAIAAAAACEAQ7+mowIAAAACAAAACwAAAHNrZXRjaC5qc29ue31QSwECFAAUAAAIAAAAACEAaMnEgisAAAArAAAADQAAAAAAAAAAAAAAAAAAAAAAbWFuaWZlc3QuanNvblBLAQIUABQAAAgAAAAAIQBDv6ajAgAAAAIAAAALAAAAAAAAAAAAAAAAACsAAABza2V0Y2guanNvblBLBQYAAAAAAgACAHQAAABWAAAAAAA=", false),
        ParityVector("size_limit", "UEsDBBQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAAbWFuaWZlc3QuanNvbnsiZm9ybWF0IjoiTGFzZXJTa2V0Y2giLCJmb3JtYXRWZXJzaW9uIjoxLCJwcm9qZWN0SWQiOiJ6aXBmaXh0dXJlIiwibmFtZSI6Iui3qOW5s+WPsOagt+acrCIsInVwZGF0ZWRBdCI6MSwidW5pdCI6Im1tIiwiYXNzZXRzIjpbXX1QSwMEFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAABza2V0Y2guanNvbnsiZm9ybWF0VmVyc2lvbiI6MSwid2FsbHMiOltdLCJvcGVuaW5ncyI6W10sImNvbHVtbnMiOltdLCJiaW5kaW5ncyI6W119UEsDBBQAAAgAAAAAIQApu0wNAgAAAAIAAAARAAAAbWVhc3VyZW1lbnRzLmpzb25bXVBLAwQUAAAIAAAAACEAKbtMDQIAAAACAAAAEAAAAGFubm90YXRpb25zLmpzb25bXVBLAQIUABQAAAgAAAAAIQCXWCaTggAAAABaYgINAAAAAAAAAAAAAAAAAAAAAABtYW5pZmVzdC5qc29uUEsBAhQAFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAAAAAAAAAAAAAAAArQAAAHNrZXRjaC5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABEAAAAAAAAAAAAAAAAAHQEAAG1lYXN1cmVtZW50cy5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABAAAAAAAAAAAAAAAAAATgEAAGFubm90YXRpb25zLmpzb25QSwUGAAAAAAQABADxAAAAfgEAAAAA", false),
        ParityVector("invalid_utf8_name", "UEsDBBQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAA/2FuaWZlc3QuanNvbnsiZm9ybWF0IjoiTGFzZXJTa2V0Y2giLCJmb3JtYXRWZXJzaW9uIjoxLCJwcm9qZWN0SWQiOiJ6aXBmaXh0dXJlIiwibmFtZSI6Iui3qOW5s+WPsOagt+acrCIsInVwZGF0ZWRBdCI6MSwidW5pdCI6Im1tIiwiYXNzZXRzIjpbXX1QSwMEFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAABza2V0Y2guanNvbnsiZm9ybWF0VmVyc2lvbiI6MSwid2FsbHMiOltdLCJvcGVuaW5ncyI6W10sImNvbHVtbnMiOltdLCJiaW5kaW5ncyI6W119UEsDBBQAAAgAAAAAIQApu0wNAgAAAAIAAAARAAAAbWVhc3VyZW1lbnRzLmpzb25bXVBLAwQUAAAIAAAAACEAKbtMDQIAAAACAAAAEAAAAGFubm90YXRpb25zLmpzb25bXVBLAQIUABQAAAgAAAAAIQCXWCaTggAAAIIAAAANAAAAAAAAAAAAAAAAAAAAAAD/YW5pZmVzdC5qc29uUEsBAhQAFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAAAAAAAAAAAAAAAArQAAAHNrZXRjaC5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABEAAAAAAAAAAAAAAAAAHQEAAG1lYXN1cmVtZW50cy5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABAAAAAAAAAAAAAAAAAATgEAAGFubm90YXRpb25zLmpzb25QSwUGAAAAAAQABADxAAAAfgEAAAAA", false),
        ParityVector("missing_descriptor", "UEsDBBQACAgAAAAAIQCXWCaTggAAAIIAAAANAAAAbWFuaWZlc3QuanNvbnsiZm9ybWF0IjoiTGFzZXJTa2V0Y2giLCJmb3JtYXRWZXJzaW9uIjoxLCJwcm9qZWN0SWQiOiJ6aXBmaXh0dXJlIiwibmFtZSI6Iui3qOW5s+WPsOagt+acrCIsInVwZGF0ZWRBdCI6MSwidW5pdCI6Im1tIiwiYXNzZXRzIjpbXX1QSwMEFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAABza2V0Y2guanNvbnsiZm9ybWF0VmVyc2lvbiI6MSwid2FsbHMiOltdLCJvcGVuaW5ncyI6W10sImNvbHVtbnMiOltdLCJiaW5kaW5ncyI6W119UEsDBBQAAAgAAAAAIQApu0wNAgAAAAIAAAARAAAAbWVhc3VyZW1lbnRzLmpzb25bXVBLAwQUAAAIAAAAACEAKbtMDQIAAAACAAAAEAAAAGFubm90YXRpb25zLmpzb25bXVBLAQIUABQACAgAAAAAIQCXWCaTggAAAIIAAAANAAAAAAAAAAAAAAAAAAAAAABtYW5pZmVzdC5qc29uUEsBAhQAFAAACAAAAAAhAEw3KzxHAAAARwAAAAsAAAAAAAAAAAAAAAAArQAAAHNrZXRjaC5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABEAAAAAAAAAAAAAAAAAHQEAAG1lYXN1cmVtZW50cy5qc29uUEsBAhQAFAAACAAAAAAhACm7TA0CAAAAAgAAABAAAAAAAAAAAAAAAAAATgEAAGFubm90YXRpb25zLmpzb25QSwUGAAAAAAQABADxAAAAfgEAAAAA", false),
    )

    @Test fun sharedZipParityVectorsMatchAcceptanceAndPreserveValidProjects() {
        val codec = AndroidProjectArchive()
        for (vector in parityVectors) {
            val data = Base64.getDecoder().decode(vector.base64)
            val archive = try {
                codec.read(ByteArrayInputStream(data))
            } catch (failure: ProjectArchiveException) {
                assertFalse("${vector.name} should be accepted but failed with ${failure.reason}", vector.accepted)
                continue
            } catch (failure: Exception) {
                if (vector.accepted) throw failure
                fail("${vector.name} rejected with unexpected ${failure.javaClass.simpleName}")
                continue
            }
            assertTrue("${vector.name} should be rejected", vector.accepted)
            assertEquals("zipfixture", archive.project.manifest.projectId)
            assertEquals("跨平台样本", archive.project.manifest.name)
        }
    }

    @Test fun containerByteLimitIsSymmetricForWritesAndReadsIncludingUncompressibleAssets() {
        val payload = ByteArray(64 * 1024).also { java.util.Random(7).nextBytes(it) }
        val large = Project(ProjectManifest("p", "Fixture", 1), assets = mapOf(asset.id to asset))
        val content = ProjectSerializer.encode(large).values.sumOf { it.toByteArray(Charsets.UTF_8).size } + payload.size
        // Content fits with margin, but ZIP headers and DEFLATE overhead push the container past the limit.
        val strict = AndroidProjectArchive(ProjectArchiveLimits(totalBytes = content + 16L))
        val output = ByteArrayOutputStream()
        try { strict.write(large, mapOf(asset.id to payload), output); fail("Container overhead must be bounded") }
        catch (failure: ProjectArchiveException) { assertEquals(ProjectArchiveFailure.SIZE_LIMIT, failure.reason) }
        assertTrue(output.size().toLong() <= content + 16L)

        // Exact container size accepted by both writer and reader; one byte less rejects.
        val generousOutput = ByteArrayOutputStream()
        AndroidProjectArchive().write(large, mapOf(asset.id to payload), generousOutput)
        val archiveSize = generousOutput.size().toLong()
        val exact = AndroidProjectArchive(ProjectArchiveLimits(totalBytes = archiveSize))
        val exactOutput = ByteArrayOutputStream()
        exact.write(large, mapOf(asset.id to payload), exactOutput)
        assertEquals(archiveSize, exactOutput.size().toLong())
        val restored = exact.read(ByteArrayInputStream(exactOutput.toByteArray()))
        assertEquals(large, restored.project)
        assertArrayEquals(payload, restored.assets.getValue(asset.id))
        rejected(exactOutput.toByteArray(), ProjectArchiveFailure.SIZE_LIMIT,
            AndroidProjectArchive(ProjectArchiveLimits(totalBytes = archiveSize - 1)))
        // One below the exact accepted archive still fails during write.
        val belowOutput = ByteArrayOutputStream()
        try { AndroidProjectArchive(ProjectArchiveLimits(totalBytes = archiveSize - 1))
            .write(large, mapOf(asset.id to payload), belowOutput); fail("Exact boundary must hold for write") }
        catch (failure: ProjectArchiveException) { assertEquals(ProjectArchiveFailure.SIZE_LIMIT, failure.reason) }
    }
}
