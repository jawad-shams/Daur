package com.daur.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Runs are stored one file each, as gzipped JSON in files/runs/<id>.json.gz, plus a small
 * index (files/runs/index.json) so lists and charts never read the tracks.
 */
class RunStore(context: Context) {
    private val dir = File(context.filesDir, "runs").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    // One background thread, so saves happen in the order they were asked for.
    private val scope = CoroutineScope(SupervisorJob() + Executors.newSingleThreadExecutor().asCoroutineDispatcher())

    private val _runs = MutableStateFlow<List<RunMeta>>(emptyList())

    /** Newest first. */
    val runs: StateFlow<List<RunMeta>> = _runs.asStateFlow()

    init {
        scope.launch { loadIndex() }
    }

    private fun runFile(id: String) = File(dir, "$id.json.gz")

    @Synchronized
    private fun loadIndex() {
        val files = dir.listFiles { f -> f.name.endsWith(".json.gz") }?.toList().orEmpty()
        val fromIndex = try {
            if (indexFile.exists()) json.decodeFromString(ListSerializer(RunMeta.serializer()), indexFile.readText()) else null
        } catch (e: Exception) {
            null
        }
        val list = if (fromIndex != null && fromIndex.size == files.size &&
            fromIndex.all { runFile(it.id).exists() }
        ) {
            fromIndex
        } else {
            // Index missing or out of step (e.g. after a restore): rebuild it from the run files.
            files.mapNotNull { f -> readRun(f)?.meta() }.also { writeIndex(it) }
        }
        _runs.value = list.sortedByDescending { it.start }
    }

    private fun writeIndex(list: List<RunMeta>) {
        atomicWrite(indexFile) { out ->
            out.write(json.encodeToString(ListSerializer(RunMeta.serializer()), list).toByteArray())
        }
    }

    private fun readRun(f: File): Run? = try {
        GZIPInputStream(f.inputStream().buffered()).use { ins ->
            json.decodeFromString(Run.serializer(), ins.readBytes().decodeToString())
        }
    } catch (e: Exception) {
        null
    }

    private fun atomicWrite(target: File, write: (OutputStream) -> Unit) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.outputStream().use { write(it) }
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    /** Saves (or replaces) a run. Blocking; call from a background thread or use [saveAsync]. */
    @Synchronized
    fun save(run: Run) {
        atomicWrite(runFile(run.id)) { out ->
            GZIPOutputStream(out).use { gz -> gz.write(json.encodeToString(Run.serializer(), run).toByteArray()) }
        }
        val list = (_runs.value.filter { it.id != run.id } + run.meta()).sortedByDescending { it.start }
        writeIndex(list)
        _runs.value = list
    }

    fun saveAsync(run: Run) {
        scope.launch { save(run) }
    }

    suspend fun load(id: String): Run? = withContext(Dispatchers.IO) { readRun(runFile(id)) }

    fun update(id: String, block: (Run) -> Run) {
        scope.launch {
            val r = readRun(runFile(id)) ?: return@launch
            save(block(r))
        }
    }

    fun delete(id: String) {
        scope.launch {
            synchronized(this@RunStore) {
                runFile(id).delete()
                val list = _runs.value.filter { it.id != id }
                writeIndex(list)
                _runs.value = list
            }
        }
    }

    // ---------------------------------------------------------------- backup file

    /** Writes every run plus settings into one zip. Returns the number of runs written. */
    suspend fun writeBackup(out: OutputStream, settingsJson: String): Int = withContext(Dispatchers.IO) {
        var n = 0
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("daur-backup.txt"))
            zip.write("Daur running app backup. Restore it from Profile > Backup > Restore.\n".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("settings.json"))
            zip.write(settingsJson.toByteArray())
            zip.closeEntry()
            dir.listFiles { f -> f.name.endsWith(".json.gz") }?.forEach { f ->
                zip.putNextEntry(ZipEntry("runs/" + f.name))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                n++
            }
        }
        n
    }

    data class RestoreResult(val added: Int, val settingsJson: String?)

    /** Adds runs from a backup zip (runs already on the phone are kept). */
    suspend fun readBackup(input: InputStream): RestoreResult = withContext(Dispatchers.IO) {
        var added = 0
        var settings: String? = null
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name
                when {
                    name == "settings.json" -> settings = zip.readBytes().decodeToString()
                    name.startsWith("runs/") && name.endsWith(".json.gz") && !name.contains("..") -> {
                        val target = File(dir, name.removePrefix("runs/"))
                        if (target.parentFile == dir && !target.exists()) {
                            val bytes = zip.readBytes()
                            val tmp = File(dir, target.name + ".tmp")
                            tmp.writeBytes(bytes)
                            if (readRun(tmp) != null) {
                                tmp.renameTo(target)
                                added++
                            } else {
                                tmp.delete()
                            }
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        synchronized(this@RunStore) {
            indexFile.delete()
            loadIndex()
        }
        RestoreResult(added, settings)
    }

    // ---------------------------------------------------------------- GPX

    fun gpx(run: Run): String {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"Daur\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        sb.append("  <metadata><time>").append(iso.format(Date(run.start))).append("</time></metadata>\n")
        sb.append("  <trk>\n    <name>").append(escape(run.name)).append("</name>\n    <type>running</type>\n")
        val bySeg = run.pts.groupBy { it.s }
        for (seg in bySeg.keys.sorted()) {
            sb.append("    <trkseg>\n")
            for (p in bySeg.getValue(seg)) {
                sb.append("      <trkpt lat=\"").append(String.format(Locale.US, "%.7f", p.la))
                    .append("\" lon=\"").append(String.format(Locale.US, "%.7f", p.lo)).append("\"><time>")
                    .append(iso.format(Date(run.start + p.t * 1000L))).append("</time></trkpt>\n")
            }
            sb.append("    </trkseg>\n")
        }
        sb.append("  </trk>\n</gpx>\n")
        return sb.toString()
    }

    suspend fun writeGpx(id: String, out: OutputStream): Boolean = withContext(Dispatchers.IO) {
        val r = readRun(runFile(id)) ?: return@withContext false
        out.use { it.write(gpx(r).toByteArray()) }
        true
    }

    /** All runs as GPX files in one zip. */
    suspend fun writeAllGpx(out: OutputStream): Int = withContext(Dispatchers.IO) {
        var n = 0
        val day = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US)
        ZipOutputStream(out.buffered()).use { zip ->
            for (m in _runs.value) {
                val r = readRun(runFile(m.id)) ?: continue
                zip.putNextEntry(ZipEntry("daur_" + day.format(Date(r.start)) + ".gpx"))
                zip.write(gpx(r).toByteArray())
                zip.closeEntry()
                n++
            }
        }
        n
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
