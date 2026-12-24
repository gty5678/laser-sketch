package com.example.boschlaser.shared.storage

import com.example.boschlaser.shared.model.ProjectAsset

enum class Zip32Failure { INVALID_ARCHIVE, INVALID_PATH, DUPLICATE_ENTRY, SIZE_LIMIT }
class Zip32Exception(val reason: Zip32Failure) : Exception(reason.name)

data class Zip32Limits(
    val metadataBytes: Long = ProjectArchiveDefaults.METADATA_BYTES,
    val assetBytes: Long = ProjectArchiveDefaults.ASSET_BYTES,
    val totalBytes: Long = ProjectArchiveDefaults.TOTAL_BYTES,
    val entryCount: Int = ProjectArchiveDefaults.ENTRY_COUNT,
    /** Optional in-memory working-set budget: container + one decompressed entry. */
    val workingBytes: Long = Long.MAX_VALUE,
) {
    init { require(metadataBytes > 0 && assetBytes > 0 && totalBytes > 0 && entryCount > 0 && workingBytes > 0) }
}

/**
 * Shared ZIP32 acceptance rules for both platforms: EOCD and central directory are authoritative,
 * local headers must agree, CRC/declared/uncompressed sizes must match, and payload ranges may not
 * overlap. Legal data descriptors and UTF-8 entry names are supported. Decompression is supplied by
 * the caller; STORED entries need no platform code. No entry is ever written to the filesystem.
 */
object Zip32Reader {
    private data class PendingEntry(
        val name: String,
        val localOffset: Long,
        val occupiedEnd: Long,
        val dataStart: Int,
        val method: Int,
        val crc: Long,
        val compressed: Long,
        val uncompressed: Long,
    )

    fun read(data: ByteArray, limits: Zip32Limits = Zip32Limits(),
        inflate: (ByteArray, Int) -> ByteArray?): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        inspect(data, limits, { payload, offset, length, expected ->
            inflate(if (offset == 0 && length == payload.size) payload else payload.copyOfRange(offset, offset + length), expected)
        }) { name, bytes -> entries[name] = bytes }
        return entries
    }

    /**
     * Validates the container and decompresses one entry at a time, passing each owned payload to
     * [consume] without retaining all assets. [inflateRange] receives the compressed slice in place.
     */
    fun inspect(data: ByteArray, limits: Zip32Limits = Zip32Limits(),
        inflateRange: (ByteArray, Int, Int, Int) -> ByteArray?,
        consume: (String, ByteArray) -> Unit) {
        val pending = parse(data, limits)
        for (entry in pending) {
            if (data.size.toLong() + entry.uncompressed > limits.workingBytes) fail(Zip32Failure.SIZE_LIMIT)
            val bytes = when (entry.method) {
                0 -> {
                    if (entry.compressed != entry.uncompressed) fail(Zip32Failure.INVALID_ARCHIVE)
                    data.copyOfRange(entry.dataStart, entry.dataStart + entry.compressed.toInt())
                }
                else -> {
                    if (entry.uncompressed > Int.MAX_VALUE) fail(Zip32Failure.SIZE_LIMIT)
                    inflateRange(data, entry.dataStart, entry.compressed.toInt(), entry.uncompressed.toInt())
                        ?: fail(Zip32Failure.INVALID_ARCHIVE)
                }
            }
            if (bytes.size.toLong() != entry.uncompressed || crc32(bytes) != entry.crc) fail(Zip32Failure.INVALID_ARCHIVE)
            consume(entry.name, bytes)
        }
    }
    private fun parse(data: ByteArray, limits: Zip32Limits): List<PendingEntry> {
        val size = data.size.toLong()
        if (size < 22L) fail(Zip32Failure.INVALID_ARCHIVE)
        if (size > limits.totalBytes) fail(Zip32Failure.SIZE_LIMIT)
        val eocd = findEndOfCentralDirectory(data)
        val disk = u16(data, eocd + 4)
        val directoryDisk = u16(data, eocd + 6)
        val diskEntries = u16(data, eocd + 8)
        val count = u16(data, eocd + 10)
        if (disk != 0 || directoryDisk != 0 || diskEntries != count) fail(Zip32Failure.INVALID_ARCHIVE)
        if (count <= 0) fail(Zip32Failure.INVALID_ARCHIVE)
        if (count > limits.entryCount) fail(Zip32Failure.SIZE_LIMIT)
        val directorySize = u32(data, eocd + 12)
        val directoryOffset = u32(data, eocd + 16)
        if (directoryOffset + directorySize != eocd.toLong()) fail(Zip32Failure.INVALID_ARCHIVE)
        if (directoryOffset > data.size.toLong()) fail(Zip32Failure.INVALID_ARCHIVE)
        val directoryEnd = eocd.toLong()
        var at = directoryOffset
        var total = 0L
        val pending = ArrayList<PendingEntry>(count)
        val names = HashSet<String>(count)
        repeat(count) {
            if (at + 46 > directoryEnd) fail(Zip32Failure.INVALID_ARCHIVE)
            if (u32(data, at.toInt()) != 0x02014b50L) fail(Zip32Failure.INVALID_ARCHIVE)
            val flags = u16(data, at.toInt() + 8)
            val method = u16(data, at.toInt() + 10)
            if ((flags and 0x0808.inv()) != 0 || method !in listOf(0, 8)) fail(Zip32Failure.INVALID_ARCHIVE)
            val crc = u32(data, at.toInt() + 16)
            val compressed = u32(data, at.toInt() + 20)
            val uncompressed = u32(data, at.toInt() + 24)
            val nameLength = u16(data, at.toInt() + 28)
            val extraLength = u16(data, at.toInt() + 30)
            val commentLength = u16(data, at.toInt() + 32)
            val diskStart = u16(data, at.toInt() + 34)
            if (diskStart != 0) fail(Zip32Failure.INVALID_ARCHIVE)
            val localOffset = u32(data, at.toInt() + 42)
            val nameStart = at + 46
            val next = nameStart + nameLength + extraLength + commentLength
            if (next > directoryEnd || nameLength <= 0) fail(Zip32Failure.INVALID_ARCHIVE)
            val name = decodeUtf8(data, nameStart.toInt(), (nameStart + nameLength).toInt())
            validateEntryName(name)
            if (!names.add(name)) fail(Zip32Failure.DUPLICATE_ENTRY)
            val limit = if (name in ProjectSerializer.entries) limits.metadataBytes else limits.assetBytes
            if (uncompressed > limit) fail(Zip32Failure.SIZE_LIMIT)
            total += uncompressed
            if (total > limits.totalBytes) fail(Zip32Failure.SIZE_LIMIT)

            if (localOffset + 30 > directoryOffset) fail(Zip32Failure.INVALID_ARCHIVE)
            val local = localOffset.toInt()
            if (u32(data, local) != 0x04034b50L) fail(Zip32Failure.INVALID_ARCHIVE)
            val localFlags = u16(data, local + 6)
            val localMethod = u16(data, local + 8)
            if (localFlags != flags || localMethod != method) fail(Zip32Failure.INVALID_ARCHIVE)
            val localCrc = u32(data, local + 14)
            val localCompressed = u32(data, local + 18)
            val localUncompressed = u32(data, local + 22)
            val localNameLength = u16(data, local + 26)
            val localExtraLength = u16(data, local + 28)
            val localNameStart = localOffset + 30
            val dataStartLong = localNameStart + localNameLength + localExtraLength
            if (dataStartLong > directoryOffset) fail(Zip32Failure.INVALID_ARCHIVE)
            val localName = decodeUtf8(data, localNameStart.toInt(), (localNameStart + localNameLength).toInt())
            if (localName != name) fail(Zip32Failure.INVALID_ARCHIVE)
            val dataEnd = dataStartLong + compressed
            if (dataEnd > directoryOffset) fail(Zip32Failure.INVALID_ARCHIVE)
            if ((flags and 0x8) == 0) {
                if (localCrc != crc || localCompressed != compressed || localUncompressed != uncompressed) {
                    fail(Zip32Failure.INVALID_ARCHIVE)
                }
            } else {
                val zero = localCrc == 0L && localCompressed == 0L && localUncompressed == 0L
                val matching = localCrc == crc && localCompressed == compressed && localUncompressed == uncompressed
                if (!zero && !matching) fail(Zip32Failure.INVALID_ARCHIVE)
            }
            var occupiedEnd = dataEnd
            if ((flags and 0x8) != 0) {
                fun descriptorMatches(length: Int, valueAt: Long): Boolean {
                    if (valueAt + length > directoryOffset) return false
                    val base = if (length == 16) valueAt + 4 else valueAt
                    if (base + 12 > directoryOffset) return false
                    return u32(data, base.toInt()) == crc &&
                        u32(data, (base + 4).toInt()) == compressed &&
                        u32(data, (base + 8).toInt()) == uncompressed
                }
                val signature = dataEnd + 4 <= directoryOffset && u32(data, dataEnd.toInt()) == 0x08074b50L
                occupiedEnd = when {
                    signature && descriptorMatches(16, dataEnd) -> dataEnd + 16
                    descriptorMatches(12, dataEnd) -> dataEnd + 12
                    else -> fail(Zip32Failure.INVALID_ARCHIVE)
                }
            }
            if (occupiedEnd > directoryOffset) fail(Zip32Failure.INVALID_ARCHIVE)
            pending += PendingEntry(name, localOffset, occupiedEnd, dataStartLong.toInt(), method, crc, compressed, uncompressed)
            at = next
        }
        if (at != directoryEnd) fail(Zip32Failure.INVALID_ARCHIVE)
        val ordered = pending.sortedBy { it.localOffset }
        for (index in 1 until ordered.size) {
            if (ordered[index].localOffset < ordered[index - 1].occupiedEnd) fail(Zip32Failure.INVALID_ARCHIVE)
        }
        return pending
    }

    private fun findEndOfCentralDirectory(data: ByteArray): Int {
        val lowest = maxOf(0, data.size - 22 - 65535)
        for (at in data.size - 22 downTo lowest) {
            if (u32(data, at) != 0x06054b50L) continue
            if (at + 22 + u16(data, at + 20) == data.size) return at
        }
        fail(Zip32Failure.INVALID_ARCHIVE)
    }

    private fun validateEntryName(name: String) {
        if (name in ProjectSerializer.entries) return
        try {
            ProjectAsset("entry", name, "application/octet-stream")
        } catch (_: IllegalArgumentException) {
            fail(Zip32Failure.INVALID_PATH)
        }
    }

    private fun decodeUtf8(data: ByteArray, start: Int, end: Int): String =
        try { data.decodeToString(start, end, throwOnInvalidSequence = true) }
        catch (_: Exception) { fail(Zip32Failure.INVALID_ARCHIVE) }

    private fun u16(data: ByteArray, at: Int): Int {
        if (at < 0 || at.toLong() + 2 > data.size.toLong()) fail(Zip32Failure.INVALID_ARCHIVE)
        return (data[at].toInt() and 0xff) or ((data[at + 1].toInt() and 0xff) shl 8)
    }

    private fun u32(data: ByteArray, at: Int): Long {
        if (at < 0 || at.toLong() + 4 > data.size.toLong()) fail(Zip32Failure.INVALID_ARCHIVE)
        return (data[at].toLong() and 0xff) or
            ((data[at + 1].toLong() and 0xff) shl 8) or
            ((data[at + 2].toLong() and 0xff) shl 16) or
            ((data[at + 3].toLong() and 0xff) shl 24)
    }

    private val crcTable = IntArray(256) { index ->
        var value = index
        repeat(8) { value = if ((value and 1) != 0) (value ushr 1) xor 0xEDB88320.toInt() else value ushr 1 }
        value
    }

    private fun crc32(bytes: ByteArray): Long {
        var crc = 0xFFFFFFFF.toInt()
        for (byte in bytes) crc = crcTable[(crc xor (byte.toInt() and 0xff)) and 0xff] xor (crc ushr 8)
        return crc.inv().toLong() and 0xffffffffL
    }

    private fun fail(reason: Zip32Failure): Nothing = throw Zip32Exception(reason)
}
