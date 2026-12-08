package com.daur.app.data

import kotlinx.serialization.Serializable

/**
 * One stored track point.
 * t  = seconds since the run started (wall clock), la/lo = position, v = speed in m/s,
 * s  = segment number (a new segment starts after every pause, so the map leaves a gap).
 */
@Serializable
data class Pt(val t: Int, val la: Double, val lo: Double, val v: Float = 0f, val s: Int = 0)

/** Time for one full kilometre. */
@Serializable
data class Split(val km: Int, val sec: Int)

@Serializable
data class Run(
    val id: String,
    val start: Long,
    val end: Long,
    val name: String,
    val distM: Double,
    val movingSec: Long,
    val elapsedSec: Long,
    val steps: Int,
    val kcal: Int,
    val splits: List<Split> = emptyList(),
    val pts: List<Pt> = emptyList(),
    val effort: Int = 0,
    /** Metres counted from steps while GPS was weak. */
    val stepM: Double = 0.0,
    val goal: String = "free",
    /** Step length used for this run, in metres. */
    val stepLen: Double = 0.0,
) {
    fun meta(): RunMeta = RunMeta(
        id = id, start = start, end = end, name = name, distM = distM, movingSec = movingSec,
        steps = steps, kcal = kcal, effort = effort,
        bestKmSec = splits.minOfOrNull { it.sec },
        fiveKSec = if (splits.size >= 5) splits.take(5).sumOf { it.sec } else null,
    )
}

/** Everything a list or a chart needs, without the track. Kept in runs/index.json. */
@Serializable
data class RunMeta(
    val id: String,
    val start: Long,
    val end: Long,
    val name: String,
    val distM: Double,
    val movingSec: Long,
    val steps: Int,
    val kcal: Int,
    val effort: Int = 0,
    val bestKmSec: Int? = null,
    val fiveKSec: Int? = null,
)

@Serializable
data class Settings(
    val onboarded: Boolean = false,
    /** "auto" follows sunrise and sunset, or "light" / "dark". */
    val theme: String = "auto",
    val hideNav: Boolean = true,
    val weightKg: Int = 70,
    val heightCm: Int = 172,
    /** Learned step length in metres; 0 until the first good run. */
    val stepLen: Double = 0.0,
    val learnedRuns: Int = 0,
    val autoPause: Boolean = true,
    /** Voice updates: "0.5", "1" (km) or "off". */
    val cue: String = "1",
    val fullBrightness: Boolean = true,
    val overLock: Boolean = true,
    val keepOn: Boolean = true,
    val offlineOnly: Boolean = false,
    /** "free", "5k", "10k" or "30m". */
    val goal: String = "free",
    val lastLat: Double = 31.5204,
    val lastLng: Double = 74.3587,
    val lastBackupMs: Long = 0,
    /** Google account used for Drive backups; empty when signed out. */
    val driveEmail: String = "",
    val driveLastMs: Long = 0,
    /** Last Drive problem in plain words; empty when the last backup worked. */
    val driveStatus: String = "",
) {
    /** The step length to use now: learned if we have it, otherwise a guess from height. */
    val stepLenNow: Double get() = if (stepLen > 0.3) stepLen else stepGuess
    val stepGuess: Double get() = heightCm * 0.0063
}
