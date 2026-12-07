package com.daur.app.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object Fmt {
    /** 5234.0 -> "5.23" */
    fun km(metres: Double): String = String.format(Locale.US, "%.2f", metres / 1000.0)

    /** 5234.0 -> "5.2" */
    fun km1(metres: Double): String = String.format(Locale.US, "%.1f", metres / 1000.0)

    /** Seconds -> "4:05" or "1:02:09". */
    fun clock(totalSec: Long): String {
        val s = if (totalSec < 0) 0 else totalSec
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
        else String.format(Locale.US, "%d:%02d", m, sec)
    }

    fun clockMs(ms: Long): String = clock(ms / 1000)

    /** Seconds per km -> "5:24", or "--:--" when there is no sensible pace. */
    fun pace(secPerKm: Double?): String {
        if (secPerKm == null || secPerKm.isNaN() || secPerKm <= 0 || secPerKm > 3600) return "--:--"
        val s = secPerKm.roundToLong()
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
    }

    fun avgPace(distM: Double, movingSec: Long): Double? =
        if (distM < 50) null else movingSec / (distM / 1000.0)

    /** "28 min" or "1 h 12 min" */
    fun duration(totalSec: Long): String {
        val m = (totalSec / 60.0).roundToInt()
        return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
    }

    fun thousands(n: Int): String = String.format(Locale.US, "%,d", n)

    fun dayLabel(ms: Long): String = SimpleDateFormat("EEE d MMM", Locale.UK).format(Date(ms))
    fun dateTime(ms: Long): String = SimpleDateFormat("EEE d MMM · h:mm a", Locale.UK).format(Date(ms))
    fun time(ms: Long): String = SimpleDateFormat("h:mm a", Locale.UK).format(Date(ms))
    fun fileDate(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

    fun isToday(ms: Long): Boolean {
        val a = Calendar.getInstance().apply { timeInMillis = ms }
        val b = Calendar.getInstance()
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }

    /** "Morning run", "Evening run" from the start time. */
    fun runName(ms: Long): String {
        val h = Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.HOUR_OF_DAY)
        return when (h) {
            in 4..11 -> "Morning run"
            in 12..16 -> "Afternoon run"
            in 17..20 -> "Evening run"
            else -> "Night run"
        }
    }

    /** Speech for a voice cue: "Five kilometres. Time 27 minutes 4 seconds. Pace 5 minutes 25 per kilometre." */
    fun spokenCue(distM: Double, movingSec: Long, paceSec: Double?): String {
        val km = distM / 1000.0
        val kmText = if (km % 1.0 < 0.05 || km % 1.0 > 0.95) {
            val k = km.roundToInt()
            if (k == 1) "1 kilometre" else "$k kilometres"
        } else String.format(Locale.US, "%.1f kilometres", km)
        val h = movingSec / 3600
        val m = (movingSec % 3600) / 60
        val s = movingSec % 60
        val t = buildString {
            if (h > 0) append("$h hour${if (h == 1L) "" else "s"} ")
            append("$m minute${if (m == 1L) "" else "s"}")
            if (h == 0L) append(" $s second${if (s == 1L) "" else "s"}")
        }
        val p = if (paceSec != null && paceSec in 60.0..1800.0) {
            val ps = paceSec.roundToLong()
            ". Pace ${ps / 60} minutes ${ps % 60} per kilometre"
        } else ""
        return "$kmText. Time $t$p."
    }
}
