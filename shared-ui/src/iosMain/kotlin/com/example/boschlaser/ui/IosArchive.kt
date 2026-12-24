@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.boschlaser.ui

import com.example.boschlaser.shared.model.Project
import com.example.boschlaser.shared.model.ProjectAsset
import com.example.boschlaser.shared.storage.ProjectArchiveDefaults
import com.example.boschlaser.shared.storage.ProjectSerializer
import com.example.boschlaser.shared.storage.Zip32Exception
import com.example.boschlaser.shared.storage.Zip32Limits
import com.example.boschlaser.shared.storage.Zip32Reader
import kotlinx.cinterop.*
import platform.zlib.*

internal data class IosArchive(val project: Project, val assets: Map<String, ByteArray>)

/** ZIP32 interchange. No entry is extracted to a path; bounds are enforced before inflation. */
internal object IosProjectArchive {
    private fun checkPath(name: String) {
        if (name !in ProjectSerializer.entries) ProjectAsset("entry", name, "application/octet-stream")
    }
    private fun crc(bytes: ByteArray): Long = if (bytes.isEmpty()) 0L else bytes.usePinned {
        crc32(0uL, it.addressOf(0).reinterpret(), bytes.size.toUInt()).toLong() and 0xffffffffL
    }
    private class Writer {
        private val chunks = mutableListOf<ByteArray>()
        var size = 0
            private set
        fun bytes(value: ByteArray) { require(size.toLong() + value.size <= ProjectArchiveDefaults.TOTAL_BYTES); chunks += value; size += value.size }
        fun number(value: Long, count: Int) { bytes(ByteArray(count) { (value ushr (it * 8)).toByte() }) }
        fun result(): ByteArray = ByteArray(size).also { out -> var at = 0; chunks.forEach { it.copyInto(out, at); at += it.size } }
    }
    fun write(project: Project, assets: Map<String, ByteArray>): ByteArray {
        require(assets.keys == project.assets.keys)
        val entries = linkedMapOf<String, ByteArray>()
        ProjectSerializer.encode(project).forEach { (name, text) -> entries[name] = text.encodeToByteArray() }
        project.assets.forEach { (id, asset) -> entries[asset.path] = assets.getValue(id) }
        require(entries.size <= ProjectArchiveDefaults.ENTRY_COUNT)
        val out = Writer()
        val central = Writer()
        var total = 0L
        entries.forEach { (name, bytes) ->
            checkPath(name)
            require(bytes.size.toLong() <= if (name in ProjectSerializer.entries) ProjectArchiveDefaults.METADATA_BYTES else ProjectArchiveDefaults.ASSET_BYTES)
            total += bytes.size; require(total <= ProjectArchiveDefaults.TOTAL_BYTES)
            val encodedName = name.encodeToByteArray()
            require(encodedName.size <= 65535)
            val offset = out.size
            val checksum = crc(bytes)
            out.number(0x04034b50, 4); out.number(20, 2); out.number(0x800, 2); out.number(0, 2)
            out.number(0, 2); out.number(0x21, 2); out.number(checksum, 4)
            out.number(bytes.size.toLong(), 4); out.number(bytes.size.toLong(), 4)
            out.number(encodedName.size.toLong(), 2); out.number(0, 2); out.bytes(encodedName); out.bytes(bytes)
            central.number(0x02014b50, 4); central.number(20, 2); central.number(20, 2); central.number(0x800, 2)
            central.number(0, 2); central.number(0, 2); central.number(0x21, 2); central.number(checksum, 4)
            central.number(bytes.size.toLong(), 4); central.number(bytes.size.toLong(), 4)
            central.number(encodedName.size.toLong(), 2); central.number(0, 2); central.number(0, 2)
            central.number(0, 2); central.number(0, 2); central.number(0, 4); central.number(offset.toLong(), 4)
            central.bytes(encodedName)
        }
        val offset = out.size
        out.bytes(central.result())
        out.number(0x06054b50, 4); out.number(0, 2); out.number(0, 2)
        out.number(entries.size.toLong(), 2); out.number(entries.size.toLong(), 2)
        out.number(central.size.toLong(), 4); out.number(offset.toLong(), 4); out.number(0, 2)
        return out.result()
    }
    fun read(data: ByteArray): IosArchive {
        val entries = try {
            Zip32Reader.read(data, Zip32Limits()) { payload, expected -> inflateRaw(payload, expected) }
        } catch (failure: Zip32Exception) {
            error("Invalid ZIP archive: ${failure.reason}")
        }
        val project = ProjectSerializer.decode(entries.filterKeys { it in ProjectSerializer.entries }
            .mapValues { it.value.decodeToString(throwOnInvalidSequence = true) })
        require(entries.keys == ProjectSerializer.entries + project.assets.values.map { it.path })
        return IosArchive(project, project.assets.mapValues { entries.getValue(it.value.path) })
    }
    private fun inflateRaw(input: ByteArray, size: Int): ByteArray? {
        if (input.isEmpty()) return null
        return memScoped {
            val output = ByteArray(size + 1)
            val stream = alloc<z_stream>()
            platform.posix.memset(stream.ptr, 0, sizeOf<z_stream>().toULong())
            if (inflateInit2_(stream.ptr, -15, zlibVersion()?.toKString(), sizeOf<z_stream>().toInt()) != Z_OK) return null
            var valid = false
            try {
                input.usePinned { source -> output.usePinned { target ->
                    stream.next_in = source.addressOf(0).reinterpret(); stream.avail_in = input.size.toUInt()
                    stream.next_out = target.addressOf(0).reinterpret(); stream.avail_out = output.size.toUInt()
                    val result = inflate(stream.ptr, Z_FINISH)
                    valid = result == Z_STREAM_END && stream.total_out.toLong() == size.toLong() && stream.avail_in == 0u
                } }
            } finally { inflateEnd(stream.ptr) }
            if (valid) output.copyOf(size) else null
        }
    }
}
