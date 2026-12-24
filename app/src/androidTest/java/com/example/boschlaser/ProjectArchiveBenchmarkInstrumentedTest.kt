package com.example.boschlaser

import android.os.Debug
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.boschlaser.platform.AndroidProjectArchive
import com.example.boschlaser.platform.AndroidProjectRepository
import com.example.boschlaser.shared.model.Project
import com.example.boschlaser.shared.model.ProjectAsset
import com.example.boschlaser.shared.model.ProjectManifest
import com.example.boschlaser.shared.storage.ProjectSerializer
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread
import kotlin.math.max

/**
 * Optional synthetic multi-asset archive benchmark. Supply `archiveBenchmark=true` and optional
 * `benchmarkSizesMb=16,64,128,224` instrumentation arguments; skipped in ordinary test runs.
 */
@RunWith(AndroidJUnit4::class)
class ProjectArchiveBenchmarkInstrumentedTest {
    private val args = InstrumentationRegistry.getArguments()

    private class Sampler : Thread() {
        @Volatile var running = true
        @Volatile var peakHeap = 0L
        @Volatile var peakPss = 0L
        override fun run() {
            val info = Debug.MemoryInfo()
            while (running) {
                val runtime = Runtime.getRuntime()
                peakHeap = max(peakHeap, runtime.totalMemory() - runtime.freeMemory())
                Debug.getMemoryInfo(info)
                peakPss = max(peakPss, info.totalPss * 1024L)
                try { Thread.sleep(2) } catch (_: InterruptedException) { break }
            }
        }
    }

    private fun bytes(value: Long): String = String.format(java.util.Locale.US, "%.2f", value / 1048576.0)

    private fun log(json: String) = Log.i("LSK_BENCH", json)

    private fun hashKey(id: String): String = MessageDigest.getInstance("SHA-256")
        .digest(id.toByteArray(Charsets.UTF_8)).joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

    private fun writeFixture(file: File, project: Project, assetBytes: Int) {
        val metadata = ProjectSerializer.encode(project).mapValues { it.value.toByteArray(Charsets.UTF_8) }
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            metadata.forEach { (name, payload) ->
                zip.putNextEntry(ZipEntry(name).apply { time = 0 })
                zip.write(payload)
                zip.closeEntry()
            }
            val chunk = ByteArray(64 * 1024)
            var seed = 17L
            project.assets.keys.forEach { assetId ->
                val asset = project.assets.getValue(assetId)
                zip.putNextEntry(ZipEntry(asset.path).apply { time = 0 })
                var remaining = assetBytes
                while (remaining > 0) {
                    val count = minOf(remaining, chunk.size)
                    for (i in 0 until count) {
                        seed = seed * 6364136223846793005L + 1442695040888963407L
                        chunk[i] = (seed ushr 33).toByte()
                    }
                    zip.write(chunk, 0, count)
                    remaining -= count
                }
                zip.closeEntry()
            }
        }
    }

    private data class Result(val sizeMb: Int, val operation: String, val status: String,
        val elapsedMs: Long, val peakHeap: Long, val peakPss: Long)

    private suspend fun measure(sizeMb: Int, operation: String, block: suspend () -> Unit): Result {
        System.gc()
        Thread.sleep(100)
        val sampler = Sampler()
        var status = "OK"
        var elapsed = 0L
        try {
            sampler.start()
            val start = System.nanoTime()
            block()
            elapsed = (System.nanoTime() - start) / 1_000_000
        } catch (failure: Throwable) {
            status = "REJECTED:${failure.javaClass.simpleName}:${failure.message?.take(60)}"
        } finally {
            sampler.running = false
            sampler.join(1000)
        }
        return Result(sizeMb, operation, status, elapsed, sampler.peakHeap, sampler.peakPss)
    }

    private fun runSize(sizeMb: Int) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.externalCacheDir ?: context.cacheDir, "archive-bench-$sizeMb").apply { deleteRecursively(); mkdirs() }
        val repositoryRoot = File(root, "projects").apply { mkdirs() }
        val projectId = "bench-$sizeMb"
        val assetCount = 4
        val perAsset = sizeMb * 1024 * 1024 / assetCount
        val assets = (0 until assetCount).associate { index ->
            val id = "asset-$index"
            id to ProjectAsset(id, "assets/photo-$index.bin", "image/png", 4096, 4096)
        }
        val project = Project(ProjectManifest(projectId, "Benchmark $sizeMb MiB", 1), assets = assets)
        val rootFile = File(repositoryRoot, "${hashKey(projectId)}.lsk")
        writeFixture(rootFile, project, perAsset)
        val repository = AndroidProjectRepository(repositoryRoot)
        val runtime = Runtime.getRuntime()
        log("{\"event\":\"env\",\"sizeMb\":$sizeMb,\"maxHeap\":${runtime.maxMemory()},\"peakHeapStart\":${runtime.totalMemory() - runtime.freeMemory()},\"archiveBytes\":${rootFile.length()}}")

        val results = mutableListOf<Result>()
        val open = measure(sizeMb, "open") { repository.load(projectId) }
        results += open
        val save = measure(sizeMb, "save") { repository.save(project) }
        results += save
        val exported = File(root, "exported-$sizeMb.lsk")
        val export = measure(sizeMb, "export") {
            FileOutputStream(exported).use { output -> repository.export(projectId, output) }
        }
        results += export
        val importId = "bench-imported-$sizeMb"
        val imported = measure(sizeMb, "import") {
            rootFile.inputStream().use { input -> repository.import(input, importId, 2L) }
        }
        results += imported
        rootFile.delete()
        exported.delete()
        File(repositoryRoot, "${hashKey(importId)}.lsk").delete()
        results.forEach { result ->
            log("{\"sizeMb\":${result.sizeMb},\"operation\":\"${result.operation}\",\"status\":\"${result.status}\"," +
                "\"elapsedMs\":${result.elapsedMs},\"peakHeapMb\":\"${bytes(result.peakHeap)}\",\"peakPssMb\":\"${bytes(result.peakPss)}\"}")
        }
        root.deleteRecursively()
    }

    @Test fun benchmarkArchiveMemory() {
        assumeTrue(args.getString("archiveBenchmark") == "true")
        val sizes = (args.getString("benchmarkSizesMb") ?: "16").split(',').mapNotNull { it.trim().toIntOrNull() }
        for (size in sizes) runSize(size)
    }
}
