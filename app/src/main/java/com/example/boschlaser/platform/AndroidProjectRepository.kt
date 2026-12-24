package com.example.boschlaser.platform

import com.example.boschlaser.shared.model.Project
import com.example.boschlaser.shared.model.ProjectInfo
import com.example.boschlaser.shared.storage.ProjectCatalogEntry
import com.example.boschlaser.shared.storage.ProjectCatalogScan
import com.example.boschlaser.shared.storage.ProjectRepository
import com.example.boschlaser.shared.storage.toCatalogEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.FilterInputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Dedicated internal directory only. Legacy project directories are never modified here. */
class AndroidProjectRepository(directory: File,
    private val archive: AndroidProjectArchive = AndroidProjectArchive()) : ProjectRepository {
    private val root = directory.canonicalFile
    private val mutex = Mutex()

    override suspend fun save(project: Project) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val file = projectFile(project.manifest.projectId)
            if (file.isFile) {
                val existing = archive.readMetadata(file)
                if (project.assets == existing.assets) {
                    writeFromExisting(project, file)
                    return@withContext
                }
            }
            val existing = read(project.manifest.projectId)
            val retained = existing?.ownedAssets().orEmpty().filterKeys { it in project.assets }
            write(project, retained)
        }
    }
    suspend fun save(project: Project, assets: Map<String, ByteArray>) = mutex.withLock {
        withContext(Dispatchers.IO) { write(project, assets) }
    }
    /** Migration is idempotent and cannot overwrite later edits to an already migrated project. */
    suspend fun saveIfAbsent(project: Project, assets: Map<String, ByteArray>): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (projectFile(project.manifest.projectId).exists() || migrationFile(project.manifest.projectId).exists()) false
            else { write(project, assets); markMigrated(project.manifest.projectId); true }
        }
    }
    suspend fun wasMigrated(id: String): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (migrationFile(id).isFile) true
            else if (projectFile(id).isFile) { read(id); markMigrated(id); true }
            else false
        }
    }
    override suspend fun load(id: String): Project? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val file = projectFile(id)
            if (!file.isFile) null else archive.readProject(file).also { check(it.manifest.projectId == id) }
        }
    }
    suspend fun loadAsset(id: String, assetId: String): ByteArray? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val file = projectFile(id)
            if (!file.isFile) null else archive.readAsset(file, assetId)
        }
    }
    override suspend fun list(): List<ProjectInfo> = listCatalog().map { it.info }
        .sortedWith(compareByDescending<ProjectInfo> { it.updatedAt }.thenBy { it.id })

    override suspend fun listCatalog(): List<ProjectCatalogEntry> = scanCatalog().entries

    /** One corrupt archive never hides valid projects; directory-level IO failures still throw. */
    override suspend fun scanCatalog(): ProjectCatalogScan = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!root.exists()) return@withContext ProjectCatalogScan(emptyList())
            val files = root.listFiles() ?: throw IOException("Project directory is not readable: $root")
            var failed = 0
            val entries = files.asSequence()
                .filter { it.isFile && it.extension == "lsk" }
                .mapNotNull { file ->
                    try {
                        readLocalMetadata(file).toCatalogEntry()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        failed++
                        null
                    }
                }.toList()
            ProjectCatalogScan(entries, failed)
        }
    }

    internal suspend fun loadSketchPreview(id: String) = mutex.withLock {
        withContext(Dispatchers.IO) {
            projectFile(id).takeIf { it.isFile }?.let { readLocalMetadata(it).sketch }
        }
    }

    internal suspend fun loadPhotoPreview(id: String, assetId: String) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val file = projectFile(id)
            if (!file.isFile) return@withContext null
            val (project, bytes) = archive.readPhotoPreview(file, assetId) ?: return@withContext null
            check(project.manifest.projectId == id)
            project.annotations.getValue(assetId) to bytes
        }
    }

    private fun readLocalMetadata(file: File) = archive.readMetadata(file).also {
        check(file == projectFile(it.manifest.projectId))
    }
    override suspend fun delete(id: String) = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (projectFile(id).exists() && (id.startsWith("sketch-") || id.startsWith("annotation-"))) markMigrated(id)
            Files.deleteIfExists(projectFile(id).toPath())
            Unit
        }
    }
    suspend fun import(input: InputStream, copyId: String? = null, updatedAt: Long? = null): Project = mutex.withLock {
        withContext(Dispatchers.IO) {
            check(root.isDirectory || root.mkdirs())
            val sourceFile = File.createTempFile("import-src-", ".tmp", root)
            val temporary = File.createTempFile("project-", ".tmp", root)
            try {
                copyBounded(input, sourceFile, archive.containerLimit)
                val incoming = archive.readProject(sourceFile)
                val project = if (copyId == null) incoming else incoming.projectCopyForTest(copyId, updatedAt)
                check(!projectFile(project.manifest.projectId).exists()) { "Project already exists" }
                ZipFile(sourceFile).use { zip ->
                    val entries = zip.entries().asSequence().associateBy { it.name }
                    FileOutputStream(temporary).use { output ->
                        archive.writeStreaming(project, output) { asset ->
                            val entry = entries[asset.path] ?: throw ProjectArchiveException(ProjectArchiveFailure.MISSING_ASSET)
                            VerifiedAssetStream(zip.getInputStream(entry), entry.size, entry.crc)
                        }
                        output.fd.sync()
                    }
                }
                Files.move(temporary.toPath(), projectFile(project.manifest.projectId).toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                project
            } finally {
                Files.deleteIfExists(sourceFile.toPath())
                Files.deleteIfExists(temporary.toPath())
            }
        }
    }
    suspend fun export(id: String, output: OutputStream) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val file = projectFile(id)
            if (!file.isFile) throw NoSuchElementException()
            val project = archive.readMetadata(file)
            ZipFile(file).use { zip ->
                val entries = zip.entries().asSequence().associateBy { it.name }
                archive.writeStreaming(project, output) { asset ->
                    val entry = entries[asset.path] ?: throw ProjectArchiveException(ProjectArchiveFailure.MISSING_ASSET)
                    VerifiedAssetStream(zip.getInputStream(entry), entry.size, entry.crc)
                }
            }
        }
    }
    private fun Project.projectCopyForTest(copyId: String, updatedAt: Long?): Project = copy(
        manifest = manifest.copy(projectId = copyId, updatedAt = updatedAt ?: manifest.updatedAt))
    private fun writeFromExisting(project: Project, file: File) {
        check(root.isDirectory || root.mkdirs())
        val temporary = File.createTempFile("project-", ".tmp", root)
        try {
            ZipFile(file).use { zip ->
                val entries = zip.entries().asSequence().associateBy { it.name }
                FileOutputStream(temporary).use { output ->
                    archive.writeStreaming(project, output) { asset ->
                        val entry = entries[asset.path] ?: throw ProjectArchiveException(ProjectArchiveFailure.MISSING_ASSET)
                        VerifiedAssetStream(zip.getInputStream(entry), entry.size, entry.crc)
                    }
                    output.fd.sync()
                }
            }
            Files.move(temporary.toPath(), projectFile(project.manifest.projectId).toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { Files.deleteIfExists(temporary.toPath()) }
    }
    private fun copyBounded(input: InputStream, destination: File, limit: Long) {
        FileOutputStream(destination).use { output ->
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > limit) throw ProjectArchiveException(ProjectArchiveFailure.SIZE_LIMIT)
                output.write(buffer, 0, count)
            }
            output.fd.sync()
        }
    }
    private class VerifiedAssetStream(source: InputStream, private val expectedSize: Long,
        private val expectedCrc: Long) : FilterInputStream(source) {
        private val crc = CRC32()
        private var count = 0L
        private var verified = false
        private fun accept(bytes: ByteArray, offset: Int, length: Int) {
            count += length
            if (count > expectedSize) throw ProjectArchiveException(ProjectArchiveFailure.INVALID_ARCHIVE)
            crc.update(bytes, offset, length)
        }
        private fun finish() {
            if (verified) return
            if (count != expectedSize || crc.value != expectedCrc) {
                throw ProjectArchiveException(ProjectArchiveFailure.INVALID_ARCHIVE)
            }
            verified = true
        }
        override fun read(): Int = try {
            val value = super.read()
            if (value < 0) finish() else {
                val single = byteArrayOf(value.toByte())
                accept(single, 0, 1)
            }
            value
        } catch (failure: IOException) { throw ProjectArchiveException(ProjectArchiveFailure.INVALID_ARCHIVE) }
        override fun read(bytes: ByteArray, offset: Int, length: Int): Int = try {
            val read = super.read(bytes, offset, length)
            if (read < 0) finish() else accept(bytes, offset, read)
            read
        } catch (failure: IOException) { throw ProjectArchiveException(ProjectArchiveFailure.INVALID_ARCHIVE) }
    }
    private fun read(id: String): ProjectArchive? {
        val file = projectFile(id)
        if (!file.isFile) return null
        return file.inputStream().use { archive.read(it) }.also { check(it.project.manifest.projectId == id) }
    }
    private fun write(project: Project, assets: Map<String, ByteArray>) {
        check(root.isDirectory || root.mkdirs())
        val target = projectFile(project.manifest.projectId)
        val temporary = File.createTempFile("project-", ".tmp", root)
        try {
            FileOutputStream(temporary).use { output ->
                archive.write(project, assets, output)
                output.fd.sync()
            }
            // Fail without replacing the prior project if the filesystem cannot commit atomically.
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { Files.deleteIfExists(temporary.toPath()) }
    }
    private fun projectFile(id: String) = File(root, "${fileKey(id)}.lsk")
    private fun migrationFile(id: String) = File(root, "${fileKey(id)}.migrated")
    private fun markMigrated(id: String) {
        val target = migrationFile(id)
        if (target.isFile) return
        val temporary = File.createTempFile("migration-", ".tmp", root)
        try {
            FileOutputStream(temporary).use { output -> output.write(1); output.fd.sync() }
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { Files.deleteIfExists(temporary.toPath()) }
    }
    private fun fileKey(id: String): String {
        require(id.isNotBlank())
        return MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
            .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    }
}
