package com.daur.app.util

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Sunrise and sunset (NOAA approximation), good to a couple of minutes. Works offline. */
object Sun {
    data class Times(val riseMs: Long, val setMs: Long)

    fun times(dayMs: Long, lat: Double, lng: Double): Times {
        val cal = Calendar.getInstance().apply { timeInMillis = dayMs }
        val doy = cal.get(Calendar.DAY_OF_YEAR)
        val g = 2 * PI / 365.0 * (doy - 1)
        val eqTime = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) -
            0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) +
            0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val latR = Math.toRadians(lat)
        val cosHa = (cos(Math.toRadians(90.833)) / (cos(latR) * cos(decl))) - tan(latR) * tan(decl)
        val ha = Math.toDegrees(acos(cosHa.coerceIn(-1.0, 1.0)))
        val riseMinUtc = 720 - 4 * (lng + ha) - eqTime
        val setMinUtc = 720 - 4 * (lng - ha) - eqTime

        val utcMidnight = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
        }.timeInMillis
        return Times(
            riseMs = utcMidnight + (riseMinUtc * 60_000).toLong(),
            setMs = utcMidnight + (setMinUtc * 60_000).toLong()
        )
    }

    fun isNight(nowMs: Long, lat: Double, lng: Double): Boolean {
        val t = times(nowMs, lat, lng)
        return nowMs < t.riseMs || nowMs >= t.setMs
    }
}
