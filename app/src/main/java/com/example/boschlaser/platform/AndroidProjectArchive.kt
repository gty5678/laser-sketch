package com.example.boschlaser.platform

import com.example.boschlaser.shared.model.Project
import com.example.boschlaser.shared.model.ProjectAsset
import com.example.boschlaser.shared.storage.ProjectArchiveDefaults
import com.example.boschlaser.shared.storage.ProjectSerializer
import com.example.boschlaser.shared.storage.Zip32Exception
import com.example.boschlaser.shared.storage.Zip32Failure
import com.example.boschlaser.shared.storage.Zip32Limits
import com.example.boschlaser.shared.storage.Zip32Reader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.zip.CRC32
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

enum class ProjectArchiveFailure { INVALID_ARCHIVE, INVALID_PATH, DUPLICATE_ENTRY, MISSING_ASSET, UNKNOWN_ASSET, SIZE_LIMIT, INVALID_TEXT }
class ProjectArchiveException(val reason: ProjectArchiveFailure) : Exception(reason.name)

data class ProjectArchiveLimits(
    val metadataBytes: Long = ProjectArchiveDefaults.METADATA_BYTES,
    val assetBytes: Long = ProjectArchiveDefaults.ASSET_BYTES,
    val totalBytes: Long = ProjectArchiveDefaults.TOTAL_BYTES,
    val entryCount: Int = ProjectArchiveDefaults.ENTRY_COUNT,
) {
    init { require(metadataBytes > 0 && assetBytes > 0 && totalBytes > 0 && entryCount > 0) }
}

/** Photos are opaque bytes. ZIP entries are never extracted to filesystem paths. */
class ProjectArchive internal constructor(project: Project, assets: Map<String, ByteArray>, copyOnRead: Boolean) {
    val project = project
    private val contents = if (copyOnRead) assets.mapValues { it.value.copyOf() } else assets.toMap()
    /** Defensive copies for external callers; the repository uses [ownedAssets] inside its transaction. */
    val assets: Map<String, ByteArray> get() = contents.mapValues { it.value.copyOf() }
    internal fun ownedAssets(): Map<String, ByteArray> = contents
    init { require(assets.keys == project.assets.keys) }
}

/** Caller owns its streams. Container and metadata failures carry no user content. */
class AndroidProjectArchive(private val limits: ProjectArchiveLimits = ProjectArchiveLimits()) {
    internal val containerLimit: Long get() = limits.totalBytes
    fun write(project: Project, assets: Map<String, ByteArray>, output: OutputStream) {
        validateAssets(project, assets.keys)
        val entries = linkedMapOf<String, ByteArray>()
        ProjectSerializer.encode(project).forEach { (path, text) -> entries[path] = text.toByteArray(Charsets.UTF_8) }
        project.assets.values.forEach { entries[it.path] = assets.getValue(it.id) }
        validateSizes(entries)
        val bounded = boundedOutput(output)
        ZipOutputStream(bounded).use { zip ->
            entries.forEach { (path, bytes) ->
                zip.putNextEntry(ZipEntry(path).apply { time = 0 })
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    /**
     * Streams assets from [openAsset] so large imports/saves/exports keep one bounded copy or none.
     * Content and container limits are enforced while writing; caller closes [output] and owns
     * atomic commit/cleanup. Failed imports/saves must delete their temporary file.
     */
    internal fun writeStreaming(project: Project, output: OutputStream, openAsset: (ProjectAsset) -> InputStream) {
        val metadata = linkedMapOf<String, ByteArray>()
        ProjectSerializer.encode(project).forEach { (path, text) -> metadata[path] = text.toByteArray(Charsets.UTF_8) }
        if (metadata.size + project.assets.size > limits.entryCount) fail(ProjectArchiveFailure.SIZE_LIMIT)
        var total = 0L
        for ((path, bytes) in metadata) {
            if (bytes.size > limits.metadataBytes) fail(ProjectArchiveFailure.SIZE_LIMIT)
            total += bytes.size
            if (total > limits.totalBytes) fail(ProjectArchiveFailure.SIZE_LIMIT)
        }
        val bounded = boundedOutput(output)
        ZipOutputStream(bounded).use { zip ->
            metadata.forEach { (path, bytes) ->
                zip.putNextEntry(ZipEntry(path).apply { time = 0 })
                zip.write(bytes)
                zip.closeEntry()
            }
            val buffer = ByteArray(8192)
            for (asset in project.assets.values) {
                zip.putNextEntry(ZipEntry(asset.path).apply { time = 0 })
                openAsset(asset).use { input ->
                    var assetRead = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        assetRead += count
                        total += count
                        if (assetRead > limits.assetBytes || total > limits.totalBytes) fail(ProjectArchiveFailure.SIZE_LIMIT)
                        zip.write(buffer, 0, count)
                    }
                }
                zip.closeEntry()
            }
        }
    }

    fun read(input: InputStream): ProjectArchive {
        val data = readBounded(input, limits.totalBytes)
        val entries = linkedMapOf<String, ByteArray>()
        zipCall { Zip32Reader.inspect(data, inspectLimits(), ::inflateRawSlice) { name, bytes -> entries[name] = bytes } }
        if (entries.isEmpty()) fail(ProjectArchiveFailure.INVALID_ARCHIVE)
        val metadata = entries.filterKeys { it in ProjectSerializer.entries }.mapValues { decodeText(it.value) }
        val project = ProjectSerializer.decode(metadata)
        val assetEntries = entries.filterKeys { it !in ProjectSerializer.entries }
        validateAssetPaths(project, assetEntries.keys)
        return ProjectArchive(project, project.assets.mapValues { assetEntries.getValue(it.value.path) }, false)
    }

    /**
     * Validates every entry and CRC while retaining metadata only; assets are decompressed one at a
     * time and discarded so opening/saving large projects does not retain all photo bytes.
     */
    internal fun readProject(file: File): Project = file.inputStream().use { readProject(it) }
    internal fun readProject(input: InputStream): Project {
        val data = readBounded(input, limits.totalBytes)
        return decodeProject(data)
    }
    private fun decodeProject(data: ByteArray): Project {
        val metadata = mutableMapOf<String, String>()
        val assetNames = mutableSetOf<String>()
        zipCall {
            Zip32Reader.inspect(data, inspectLimits(), ::inflateRawSlice) { name, bytes ->
                if (name in ProjectSerializer.entries) metadata[name] = decodeText(bytes) else assetNames += name
            }
        }
        val project = ProjectSerializer.decode(metadata)
        validateAssetPaths(project, assetNames)
        return project
    }

    /** Reads and validates only one requested asset from an existing archive. */
    internal fun readAsset(file: File, assetId: String): ByteArray? = ZipFile(file).use { zip ->
        val project = readMetadata(zip)
        if (assetId !in project.assets) return@use null
        val entry = zip.getEntry(project.assets.getValue(assetId).path) ?: return@use null
        readEntry(zip, entry)
    }

    internal fun readMetadata(file: File): Project = ZipFile(file).use { readMetadata(it) }

    internal fun readPhotoPreview(file: File, id: String): Pair<Project, ByteArray>? = ZipFile(file).use { zip ->
        val project = readMetadata(zip)
        if (id !in project.annotations) return@use null
        val entry = zip.getEntry(project.assets.getValue(id).path)
        project to readEntry(zip, entry)
    }

    private fun readMetadata(zip: ZipFile): Project {
        if (zip.size() > limits.entryCount) fail(ProjectArchiveFailure.SIZE_LIMIT)
        val names = mutableSetOf<String>()
        val metadata = mutableMapOf<String, String>()
        var total = 0L
        for (entry in zip.entries()) {
            validatePath(entry.name)
            if (entry.isDirectory) fail(ProjectArchiveFailure.INVALID_PATH)
            if (!names.add(entry.name)) fail(ProjectArchiveFailure.DUPLICATE_ENTRY)
            val limit = if (entry.name in ProjectSerializer.entries) limits.metadataBytes else limits.assetBytes
            if (entry.size < 0) fail(ProjectArchiveFailure.INVALID_ARCHIVE)
            if (entry.size > limit || entry.size > limits.totalBytes - total) fail(ProjectArchiveFailure.SIZE_LIMIT)
            total += entry.size
            if (entry.name in ProjectSerializer.entries) metadata[entry.name] = decodeText(readEntry(zip, entry))
        }
        val project = ProjectSerializer.decode(metadata)
        validateAssetPaths(project, names - ProjectSerializer.entries)
        return project
    }

    private fun readEntry(zip: ZipFile, entry: ZipEntry): ByteArray {
        val output = ByteArrayOutputStream()
        val crc = CRC32()
        zip.getInputStream(entry).use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size().toLong() + count > entry.size) fail(ProjectArchiveFailure.INVALID_ARCHIVE)
                output.write(buffer, 0, count)
                crc.update(buffer, 0, count)
            }
        }
        if (output.size().toLong() != entry.size || crc.value != entry.crc) fail(ProjectArchiveFailure.INVALID_ARCHIVE)
        return output.toByteArray()
    }

    private fun boundedOutput(output: OutputStream): OutputStream = object : FilterOutputStream(output) {
        private var written = 0L
        private fun account(length: Int) {
            if (length <= 0) return
            if (written + length > limits.totalBytes) fail(ProjectArchiveFailure.SIZE_LIMIT)
            written += length
        }
        override fun write(value: Int) { account(1); out.write(value) }
        override fun write(bytes: ByteArray, offset: Int, length: Int) { account(length); out.write(bytes, offset, length) }
        override fun close() { flush() }
    }

    private fun readBounded(input: InputStream, limit: Long): ByteArray {
        val memoryBudget = workingBudget()
        if (input is FileInputStream) {
            val size = input.channel.size()
            if (size > limit || size > Int.MAX_VALUE || size > memoryBudget) fail(ProjectArchiveFailure.SIZE_LIMIT)
            val bytes = ByteArray(size.toInt())
            var offset = 0
            while (offset < bytes.size) {
                val count = input.read(bytes, offset, bytes.size - offset)
                if (count < 0) return bytes.copyOf(offset)
                offset += count
            }
            if (input.read() != -1) fail(ProjectArchiveFailure.SIZE_LIMIT)
            return bytes
        }
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > limit || total > memoryBudget) fail(ProjectArchiveFailure.SIZE_LIMIT)
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun workingBudget(): Long {
        val maxHeap = Runtime.getRuntime().maxMemory()
        return if (maxHeap > 0) maxHeap / 10L * 9L else Long.MAX_VALUE
    }
    private fun inspectLimits(): Zip32Limits =
        Zip32Limits(limits.metadataBytes, limits.assetBytes, limits.totalBytes, limits.entryCount, workingBudget())

    private inline fun <T> zipCall(block: () -> T): T = try {
        block()
    } catch (failure: Zip32Exception) {
        fail(when (failure.reason) {
            Zip32Failure.INVALID_ARCHIVE -> ProjectArchiveFailure.INVALID_ARCHIVE
            Zip32Failure.INVALID_PATH -> ProjectArchiveFailure.INVALID_PATH
            Zip32Failure.DUPLICATE_ENTRY -> ProjectArchiveFailure.DUPLICATE_ENTRY
            Zip32Failure.SIZE_LIMIT -> ProjectArchiveFailure.SIZE_LIMIT
        })
    }

    private fun inflateRawSlice(payload: ByteArray, offset: Int, length: Int, expected: Int): ByteArray? {
        val inflater = Inflater(true)
        try {
            inflater.setInput(payload, offset, length)
            val output = ByteArray(expected)
            var written = 0
            while (!inflater.finished()) {
                val remaining = output.size - written
                if (remaining > 0) {
                    val count = inflater.inflate(output, written, remaining)
                    if (count > 0) written += count
                    else if (!inflater.finished()) return null
                } else {
                    if (inflater.inflate(ByteArray(1)) > 0) return null
                    if (!inflater.finished()) return null
                }
            }
            if (written != expected || inflater.bytesRead != length.toLong()) return null
            return output
        } catch (_: DataFormatException) {
            return null
        } finally {
            inflater.end()
        }
    }

    private fun validateAssetPaths(project: Project, paths: Set<String>) {
        val expected = project.assets.values.map { it.path }.toSet()
        if (!paths.containsAll(expected)) fail(ProjectArchiveFailure.MISSING_ASSET)
        if (paths != expected) fail(ProjectArchiveFailure.UNKNOWN_ASSET)
    }

    private fun validatePath(path: String) {
        if (path in ProjectSerializer.entries) return
        try { ProjectAsset("entry", path, "application/octet-stream") }
        catch (_: IllegalArgumentException) { fail(ProjectArchiveFailure.INVALID_PATH) }
    }
    private fun validateAssets(project: Project, ids: Set<String>) {
        if (!ids.containsAll(project.assets.keys)) fail(ProjectArchiveFailure.MISSING_ASSET)
        if (ids != project.assets.keys) fail(ProjectArchiveFailure.UNKNOWN_ASSET)
    }
    private fun validateSizes(entries: Map<String, ByteArray>) {
        if (entries.size > limits.entryCount) fail(ProjectArchiveFailure.SIZE_LIMIT)
        var total = 0L
        for ((path, bytes) in entries) {
            val limit = if (path in ProjectSerializer.entries) limits.metadataBytes else limits.assetBytes
            total += bytes.size
            if (bytes.size > limit || total > limits.totalBytes) fail(ProjectArchiveFailure.SIZE_LIMIT)
        }
    }
    private fun decodeText(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: java.nio.charset.CharacterCodingException) { fail(ProjectArchiveFailure.INVALID_TEXT) }
    private fun fail(reason: ProjectArchiveFailure): Nothing = throw ProjectArchiveException(reason)
}
