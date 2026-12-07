package com.daur.app.track

import android.location.Location
import android.os.SystemClock
import com.daur.app.data.Pt
import com.daur.app.data.Run
import com.daur.app.data.Settings
import com.daur.app.data.Split
import com.daur.app.util.Fmt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

enum class Phase { IDLE, WARMUP, RUNNING, PAUSED }

/** What the screens show. Updated on every GPS fix, step and clock tick. */
data class Live(
    val phase: Phase = Phase.IDLE,
    val accuracy: Float? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val distM: Double = 0.0,
    val movingMs: Long = 0L,
    val steps: Int = 0,
    val paceNow: Double? = null,
    val cadence: Int = 0,
    val autoPaused: Boolean = false,
    val weakGps: Boolean = false,
    val splits: List<Split> = emptyList(),
    val trackVersion: Int = 0,
    val goal: String = "free",
    val startedAt: Long = 0L,
    val recovered: Boolean = false,
    val hasSteps: Boolean = false,
) {
    val active: Boolean get() = phase == Phase.RUNNING || phase == Phase.PAUSED
    val avgPace: Double? get() = Fmt.avgPace(distM, movingMs / 1000)
    val gpsLocked: Boolean get() = accuracy != null && accuracy <= 12f
}

/** Saved every few seconds during a run so a run survives the app being closed by the system. */
@Serializable
data class Checkpoint(
    val phase: String,
    val startWall: Long,
    val savedWall: Long,
    val distM: Double,
    val stepM: Double,
    val movingMs: Long,
    val steps: Int,
    val counterAt: Float,
    val seg: Int,
    val pts: List<Pt>,
    val splits: List<Split>,
    val lastSplitMovingMs: Long,
    val nextCueM: Double,
    val goal: String,
    val goalDone: Boolean,
    val learnM: Double,
    val learnSteps: Int,
)

/**
 * The tracking brain. Everything runs on the main thread (GPS, sensors and the clock tick are
 * all delivered there), so no locking is needed.
 *
 * Distance rules:
 *  - GPS fixes worse than 25 m are ignored.
 *  - Good fixes go through a Kalman filter; distance is counted from an "anchor" point and
 *    only once you have moved further than the noise, so standing still adds nothing.
 *  - Jumps faster than 9 m/s (32 km/h) are thrown away.
 *  - When GPS is weak for 5 s, distance comes from steps x your step length instead.
 *  - Step length is learned from stretches with good GPS.
 */
object RunEngine {
    private const val MAX_ACC = 25f
    private const val WEAK_AFTER_MS = 5_000L
    private const val PACE_WINDOW_MS = 15_000L

    private val _live = MutableStateFlow(Live())
    val live: StateFlow<Live> = _live.asStateFlow()

    /** Set by the service; speaks voice updates. */
    var speak: ((String) -> Unit)? = null

    // settings captured at start
    private var stepLen = 1.08
    private var autoPauseOn = true
    private var weightKg = 70
    private var cueEveryM = 1000.0

    // track
    private var phase = Phase.IDLE
    private val pts = ArrayList<Pt>()
    private var seg = 0
    private val kalman = KalmanLatLng()
    private var fLat = Double.NaN
    private var fLng = Double.NaN
    private var accuracy: Float? = null
    private var anchorLat = Double.NaN
    private var anchorLng = Double.NaN
    private var anchorRt = 0L
    private var stepsAtAnchor = 0
    private var lastGoodFixRt = 0L
    private var lastFixRt = 0L
    private var lastSpeed = 0f
    private var lastStoredT = -100
    private var lastStoredLat = Double.NaN
    private var lastStoredLng = Double.NaN
    private var version = 0

    // totals
    private var distM = 0.0
    private var stepM = 0.0
    private var movingMs = 0L
    private var lastTickRt = 0L
    private var startWall = 0L
    private var recovered = false

    // steps
    private var hasCounterSensor = false
    private var counterBase = -1f
    private var counterLast = -1f
    private var counterChangeRt = 0L
    private var accelSteps = 0
    private var accelAtCounterChange = 0
    private var useAccel = false
    private var stepOffset = 0
    private var pauseExcl = 0
    private var rawAtPause = 0
    private var lastMotionRt = 0L
    private var stepsAtStride = 0
    private var sawSteps = false

    // learning
    private var learnM = 0.0
    private var learnSteps = 0

    // rolling windows
    private val distWin = ArrayDeque<Pair<Long, Double>>()
    private val stepWin = ArrayDeque<Pair<Long, Int>>()

    // splits, cues, auto-pause
    private val splits = ArrayList<Split>()
    private var lastSplitMovingMs = 0L
    private var nextCueM = 0.0
    private var goal = "free"
    private var goalDone = false
    private var autoPaused = false

    private fun rt() = SystemClock.elapsedRealtime()

    // ------------------------------------------------------------------ lifecycle

    fun setHasCounterSensor(has: Boolean) {
        hasCounterSensor = has
    }

    /** Get ready screen: GPS on, nothing recorded yet. */
    fun warmup() {
        if (phase == Phase.IDLE) {
            phase = Phase.WARMUP
            publish()
        }
    }

    fun cancelWarmup() {
        if (phase == Phase.WARMUP) {
            phase = Phase.IDLE
            publish()
        }
    }

    fun start(s: Settings, goalKey: String) {
        val now = rt()
        stepLen = s.stepLenNow
        autoPauseOn = s.autoPause
        weightKg = s.weightKg
        cueEveryM = when (s.cue) {
            "0.5" -> 500.0
            "1" -> 1000.0
            else -> 0.0
        }
        goal = goalKey
        goalDone = false
        phase = Phase.RUNNING
        recovered = false
        pts.clear()
        seg = 0
        distM = 0.0
        stepM = 0.0
        movingMs = 0L
        lastTickRt = now
        startWall = System.currentTimeMillis()
        splits.clear()
        lastSplitMovingMs = 0L
        nextCueM = cueEveryM
        autoPaused = false
        distWin.clear()
        stepWin.clear()
        learnM = 0.0
        learnSteps = 0

        // steps start from zero now
        counterBase = if (counterLast >= 0) counterLast else -1f
        counterChangeRt = now
        accelSteps = 0
        accelAtCounterChange = 0
        useAccel = !hasCounterSensor
        stepOffset = 0
        pauseExcl = 0
        stepsAtStride = 0
        stepsAtAnchor = 0
        sawSteps = false
        lastMotionRt = now

        lastStoredT = -100
        lastStoredLat = Double.NaN
        // Start counting from where you are now, if the fix is fresh.
        if (!fLat.isNaN() && now - lastGoodFixRt < 3000) {
            anchorLat = fLat
            anchorLng = fLng
            anchorRt = now
            storePoint(force = true)
        } else {
            anchorLat = Double.NaN
        }
        publish()
    }

    fun pause() {
        if (phase != Phase.RUNNING) return
        tick()
        phase = Phase.PAUSED
        rawAtPause = rawSteps()
        anchorLat = Double.NaN
        autoPaused = false
        speak?.invoke("Paused.")
        publish()
    }

    fun resume() {
        if (phase != Phase.PAUSED) return
        pauseExcl += rawSteps() - rawAtPause
        phase = Phase.RUNNING
        lastTickRt = rt()
        lastMotionRt = rt()
        seg++
        anchorLat = Double.NaN
        stepsAtStride = steps()
        distWin.clear()
        speak?.invoke("Resumed.")
        publish()
    }

    /** Ends the run and returns it (not yet saved). */
    fun finish(): Run? {
        if (!(phase == Phase.RUNNING || phase == Phase.PAUSED)) return null
        tick()
        val end = System.currentTimeMillis()
        val steps = steps()
        val run = Run(
            id = UUID.randomUUID().toString(),
            start = startWall,
            end = end,
            name = Fmt.runName(startWall),
            distM = distM,
            movingSec = movingMs / 1000,
            elapsedSec = (end - startWall) / 1000,
            steps = steps,
            kcal = (weightKg * distM / 1000.0 * 1.036).roundToInt(),
            splits = splits.toList(),
            pts = pts.toList(),
            stepM = stepM,
            goal = goal,
            stepLen = stepLen,
        )
        reset()
        return run
    }

    /** Learned step length from this run, or null if there was not enough good GPS. */
    fun learnedStepLen(): Double? = lastLearned

    private var lastLearned: Double? = null

    fun discard() {
        reset()
    }

    private fun reset() {
        lastLearned = if (learnSteps >= 300 && learnM > 200) (learnM / learnSteps).coerceIn(0.4, 2.0) else null
        phase = Phase.IDLE
        pts.clear()
        splits.clear()
        distM = 0.0
        movingMs = 0
        autoPaused = false
        recovered = false
        anchorLat = Double.NaN
        publish()
    }

    // ------------------------------------------------------------------ inputs

    fun onLocation(loc: Location) {
        val now = rt()
        val acc = if (loc.hasAccuracy()) loc.accuracy else 99f
        accuracy = acc
        lastFixRt = now
        if (acc > MAX_ACC) {
            publish()
            return
        }
        val speed = if (loc.hasSpeed()) loc.speed else 0f
        val t = loc.elapsedRealtimeNanos / 1_000_000L
        val f = kalman.process(loc.latitude, loc.longitude, acc, t, speed)
        fLat = f[0]
        fLng = f[1]
        lastGoodFixRt = now
        lastSpeed = speed

        if (phase == Phase.RUNNING) {
            val steps = steps()
            if (anchorLat.isNaN()) {
                anchorLat = fLat; anchorLng = fLng; anchorRt = now; stepsAtAnchor = steps
            } else {
                val d = haversine(anchorLat, anchorLng, fLat, fLng)
                val dt = max(0.5, (now - anchorRt) / 1000.0)
                val noise = max(2.0, acc * 0.35)
                if (d / dt > 9.0) {
                    // impossible for a runner: a GPS jump. Move the anchor, count nothing.
                    anchorLat = fLat; anchorLng = fLng; anchorRt = now; stepsAtAnchor = steps
                } else if (d >= noise) {
                    if (isMoving(now) && !autoPaused) {
                        distM += d
                        if (sawSteps && acc <= 10f) {
                            learnM += d
                            learnSteps += (steps - stepsAtAnchor).coerceAtLeast(0)
                        }
                    }
                    anchorLat = fLat; anchorLng = fLng; anchorRt = now; stepsAtAnchor = steps
                }
            }
            stepsAtStride = steps
            storePoint(force = false)
            checkMilestones()
        }
        publish()
    }

    fun onStepCounter(value: Float) {
        val now = rt()
        if (counterLast < 0 || value < counterBase) {
            // first reading, or the phone restarted (counter went back to zero)
            if (counterBase < 0 || value < counterBase) counterBase = value
        }
        if (value > counterLast) {
            counterChangeRt = now
            accelAtCounterChange = accelSteps
            if (counterLast >= 0 && phase == Phase.RUNNING) {
                lastMotionRt = now
                sawSteps = true
            }
        }
        counterLast = value
        if (phase == Phase.RUNNING) publish()
    }

    fun onAccelStep() {
        accelSteps++
        if (phase == Phase.RUNNING) {
            lastMotionRt = rt()
            sawSteps = true
        }
    }

    private fun counterSteps(): Int = if (counterBase >= 0 && counterLast >= 0) (counterLast - counterBase).toInt() else 0

    private fun rawSteps(): Int = stepOffset + if (useAccel) accelSteps else counterSteps()

    private fun steps(): Int = (rawSteps() - pauseExcl).coerceAtLeast(0)

    private fun isMoving(now: Long): Boolean {
        val stepsRecent = now - lastMotionRt < 3_000
        val speedRecent = now - lastGoodFixRt < 3_000 && lastSpeed > 1.2f
        return if (sawSteps) stepsRecent || speedRecent else (speedRecent || lastSpeed > 0.8f)
    }

    // ------------------------------------------------------------------ clock

    /** Called once a second by the service. */
    fun tick() {
        val now = rt()
        if (phase != Phase.RUNNING) {
            lastTickRt = now
            return
        }

        // Step counter silent while the accelerometer clearly counts steps? Switch to the accelerometer.
        if (!useAccel && accelSteps - accelAtCounterChange > 40 && now - counterChangeRt > 20_000) {
            stepOffset += counterSteps() - accelAtCounterChange
            useAccel = true
        }

        // Auto-pause
        if (autoPauseOn) {
            val sinceMotion = now - lastMotionRt
            val gpsFresh = now - lastGoodFixRt < 3_000
            val still = if (sawSteps) sinceMotion > 5_000 && !(gpsFresh && lastSpeed > 1.2f)
            else gpsFresh && lastSpeed < 0.5f && distWin.size > 3 && windowDist() < 3.0
            if (!autoPaused && still) {
                autoPaused = true
                // The last few seconds were spent standing: take them off the clock.
                val standing = if (sawSteps) (sinceMotion - 1_000).coerceIn(0L, 4_000L) else 0L
                movingMs = max(lastSplitMovingMs, movingMs + (now - lastTickRt) - standing)
                lastTickRt = now
            } else if (autoPaused) {
                val moving = if (sawSteps) sinceMotion < 1_500 || (gpsFresh && lastSpeed > 1.5f) else gpsFresh && lastSpeed > 1.2f
                if (moving) {
                    autoPaused = false
                    anchorLat = Double.NaN
                }
            }
        } else {
            autoPaused = false
        }

        if (!autoPaused) movingMs += now - lastTickRt
        lastTickRt = now

        // Weak GPS: count distance from steps.
        val weak = now - lastGoodFixRt > WEAK_AFTER_MS
        val steps = steps()
        if (weak) {
            anchorLat = Double.NaN
            val ds = steps - stepsAtStride
            if (ds > 0 && !autoPaused) {
                val add = ds * stepLen
                distM += add
                stepM += add
            }
            stepsAtStride = steps
        }

        // rolling windows
        if (!autoPaused) {
            distWin.addLast(movingMs to distM)
            while (distWin.isNotEmpty() && movingMs - distWin.first().first > PACE_WINDOW_MS) distWin.removeFirst()
        }
        stepWin.addLast(now to steps)
        while (stepWin.isNotEmpty() && now - stepWin.first().first > PACE_WINDOW_MS) stepWin.removeFirst()

        checkMilestones()
        publish()
    }

    private fun windowDist(): Double = if (distWin.size < 2) 0.0 else distWin.last().second - distWin.first().second

    private fun paceNow(): Double? {
        if (autoPaused || distWin.size < 4) return null
        val dt = (distWin.last().first - distWin.first().first) / 1000.0
        val dd = distWin.last().second - distWin.first().second
        if (dd < 12.0 || dt < 3.0) return null
        return dt / (dd / 1000.0)
    }

    private fun cadence(): Int {
        if (autoPaused || stepWin.size < 4) return 0
        val dt = (stepWin.last().first - stepWin.first().first) / 1000.0
        val ds = stepWin.last().second - stepWin.first().second
        if (dt < 3.0) return 0
        return (ds / dt * 60.0).roundToInt()
    }

    private fun checkMilestones() {
        // splits
        while (distM >= (splits.size + 1) * 1000.0) {
            val sec = ((movingMs - lastSplitMovingMs) / 1000).toInt()
            splits.add(Split(km = splits.size + 1, sec = sec))
            lastSplitMovingMs = movingMs
        }
        // voice updates
        if (cueEveryM > 0 && distM >= nextCueM) {
            val pace = splits.lastOrNull()?.sec?.toDouble() ?: Fmt.avgPace(distM, movingMs / 1000)
            speak?.invoke(Fmt.spokenCue(nextCueM, movingMs / 1000, pace))
            while (nextCueM <= distM) nextCueM += cueEveryM
        }
        // goal
        if (!goalDone) {
            val hit = when (goal) {
                "5k" -> distM >= 5000
                "10k" -> distM >= 10000
                "30m" -> movingMs >= 30 * 60_000L
                else -> false
            }
            if (hit) {
                goalDone = true
                speak?.invoke("Goal reached. Well done.")
            }
        }
    }

    private fun storePoint(force: Boolean) {
        if (fLat.isNaN()) return
        val t = ((System.currentTimeMillis() - startWall) / 1000).toInt()
        val moved = if (lastStoredLat.isNaN()) 999.0 else haversine(lastStoredLat, lastStoredLng, fLat, fLng)
        val newSeg = pts.isEmpty() || pts.last().s != seg
        if (force || newSeg || moved >= 4.0 || (t - lastStoredT >= 5 && moved >= 1.0)) {
            pts.add(Pt(t = t, la = round6(fLat), lo = round6(fLng), v = (lastSpeed * 10).roundToInt() / 10f, s = seg))
            lastStoredT = t
            lastStoredLat = fLat
            lastStoredLng = fLng
            version++
        }
    }

    private fun round6(v: Double) = Math.round(v * 1e6) / 1e6

    /** A copy of the route so far, for the map. */
    fun route(): List<Pt> = pts.toList()

    private fun publish() {
        val now = rt()
        _live.value = Live(
            phase = phase,
            accuracy = if (now - lastFixRt < 10_000) accuracy else null,
            lat = if (fLat.isNaN()) null else fLat,
            lng = if (fLng.isNaN()) null else fLng,
            distM = distM,
            movingMs = movingMs,
            steps = if (phase == Phase.RUNNING || phase == Phase.PAUSED) steps() else 0,
            paceNow = if (phase == Phase.RUNNING) paceNow() else null,
            cadence = if (phase == Phase.RUNNING) cadence() else 0,
            autoPaused = autoPaused,
            weakGps = (phase == Phase.RUNNING || phase == Phase.WARMUP) && now - lastGoodFixRt > WEAK_AFTER_MS,
            splits = splits.toList(),
            trackVersion = version,
            goal = goal,
            startedAt = startWall,
            recovered = recovered,
            hasSteps = sawSteps,
        )
    }

    // ------------------------------------------------------------------ checkpoint

    fun checkpoint(): Checkpoint? {
        if (!(phase == Phase.RUNNING || phase == Phase.PAUSED)) return null
        return Checkpoint(
            phase = if (phase == Phase.RUNNING && !autoPaused) "running" else "paused",
            startWall = startWall,
            savedWall = System.currentTimeMillis(),
            distM = distM,
            stepM = stepM,
            movingMs = movingMs,
            steps = steps(),
            counterAt = counterLast,
            seg = seg,
            pts = pts.toList(),
            splits = splits.toList(),
            lastSplitMovingMs = lastSplitMovingMs,
            nextCueM = nextCueM,
            goal = goal,
            goalDone = goalDone,
            learnM = learnM,
            learnSteps = learnSteps,
        )
    }

    /**
     * Brings a run back after the system closed the app. A run that was moving carries on
     * (the time away counts, up to 10 minutes); otherwise it comes back paused.
     */
    fun restore(c: Checkpoint, s: Settings) {
        if (phase == Phase.RUNNING || phase == Phase.PAUSED) return
        val now = rt()
        stepLen = s.stepLenNow
        autoPauseOn = s.autoPause
        weightKg = s.weightKg
        cueEveryM = when (s.cue) {
            "0.5" -> 500.0
            "1" -> 1000.0
            else -> 0.0
        }
        startWall = c.startWall
        distM = c.distM
        stepM = c.stepM
        // Closed and reopened quickly (the usual case): you were still running, so the time counts.
        // After a long gap, come back paused and let you decide.
        val gap = (System.currentTimeMillis() - c.savedWall).coerceAtLeast(0L)
        val carryOn = c.phase == "running" && gap <= 10 * 60_000L
        movingMs = c.movingMs + if (carryOn) gap else 0L
        pts.clear()
        pts.addAll(c.pts)
        seg = c.seg + 1
        splits.clear()
        splits.addAll(c.splits)
        lastSplitMovingMs = c.lastSplitMovingMs
        nextCueM = c.nextCueM
        goal = c.goal
        goalDone = c.goalDone
        learnM = c.learnM
        learnSteps = c.learnSteps

        // Steps carry on; if the phone did not restart, steps taken while closed are added too.
        stepOffset = c.steps
        pauseExcl = 0
        useAccel = !hasCounterSensor
        accelSteps = 0
        accelAtCounterChange = 0
        counterBase = if (c.counterAt >= 0) c.counterAt else -1f
        counterLast = -1f
        counterChangeRt = now
        stepsAtStride = c.steps
        sawSteps = c.steps > 0
        lastMotionRt = now

        anchorLat = Double.NaN
        lastStoredLat = Double.NaN
        lastStoredT = -100
        lastTickRt = now
        distWin.clear()
        stepWin.clear()
        autoPaused = false
        recovered = true
        version++
        phase = if (carryOn) Phase.RUNNING else Phase.PAUSED
        if (phase == Phase.PAUSED) rawAtPause = rawSteps()
        publish()
    }

    fun clearRecovered() {
        if (recovered) {
            recovered = false
            publish()
        }
    }
}
