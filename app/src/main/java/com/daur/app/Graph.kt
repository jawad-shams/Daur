package com.daur.app

import android.app.Application
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import com.daur.app.backup.DriveBackup
import com.daur.app.data.Prefs
import com.daur.app.data.Run
import com.daur.app.data.RunStore
import com.daur.app.map.OfflineMaps
import com.daur.app.track.Checkpoint
import com.daur.app.track.RunEngine
import com.daur.app.track.RunService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.maplibre.android.MapLibre
import java.io.File
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** App-wide singletons. */
object Graph {
    lateinit var prefs: Prefs
        private set
    lateinit var store: RunStore
        private set
    private lateinit var app: Context
    // One thread, so "save checkpoint" and "delete checkpoint" always happen in order.
    private val io = CoroutineScope(SupervisorJob() + Executors.newSingleThreadExecutor().asCoroutineDispatcher())
    private val json = Json { ignoreUnknownKeys = true }

    private val checkpointFile get() = File(app.filesDir, "current-run.json.gz")

    fun init(application: Application) {
        app = application
        prefs = Prefs(application)
        store = RunStore(application)
        MapLibre.getInstance(application)
        OfflineMaps.init(application)
        OfflineMaps.setOfflineOnly(prefs.now.offlineOnly)
        RunService.createChannel(application)
        val sm = application.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        RunEngine.setHasCounterSensor(sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null)
        restoreRun()
        DriveBackup.schedule(application)
    }

    /** If the system closed the app during a run, bring the run back. */
    private fun restoreRun() {
        val f = checkpointFile
        if (!f.exists()) return
        try {
            val c = GZIPInputStream(f.inputStream()).use { json.decodeFromString(Checkpoint.serializer(), it.readBytes().decodeToString()) }
            // Ignore very old leftovers (more than 6 hours).
            if (System.currentTimeMillis() - c.savedWall < 6 * 3600_000L) {
                RunEngine.restore(c, prefs.now)
            } else {
                f.delete()
            }
        } catch (e: Exception) {
            f.delete()
        }
    }

    fun saveCheckpoint() {
        val c = RunEngine.checkpoint() ?: return
        val target = checkpointFile
        io.launch {
            try {
                val tmp = File(target.parentFile, target.name + ".tmp")
                GZIPOutputStream(tmp.outputStream()).use { it.write(json.encodeToString(Checkpoint.serializer(), c).toByteArray()) }
                tmp.renameTo(target)
            } catch (_: Exception) {
            }
        }
    }

    fun clearCheckpoint() {
        io.launch { checkpointFile.delete() }
    }

    /** The run just finished, kept in memory so its summary opens before the file is written. */
    var lastFinished: Run? = null
        private set

    /** Ends the current run, saves it, and updates the learned step length. */
    fun finishRun(): Run? {
        val run = RunEngine.finish() ?: return null
        lastFinished = run
        clearCheckpoint()
        store.saveAsync(run)
        DriveBackup.backupSoon(app)
        RunEngine.learnedStepLen()?.let { learned ->
            prefs.update { s ->
                val next = if (s.stepLen > 0.3) s.stepLen * 0.7 + learned * 0.3 else learned
                s.copy(stepLen = next, learnedRuns = s.learnedRuns + 1)
            }
        }
        return run
    }

    fun forgetLastFinished(id: String) {
        if (lastFinished?.id == id) lastFinished = null
    }

    fun discardRun() {
        RunEngine.discard()
        clearCheckpoint()
    }
}

class DaurApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
    }
}
