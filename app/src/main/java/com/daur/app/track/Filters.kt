package com.daur.app.track

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Great-circle distance in metres. */
fun haversine(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val r = 6_371_008.8
    val dLat = (lat2 - lat1) * PI / 180.0
    val dLng = (lng2 - lng1) * PI / 180.0
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(lat1 * PI / 180.0) * cos(lat2 * PI / 180.0) * sin(dLng / 2) * sin(dLng / 2)
    return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
}

/**
 * A small Kalman filter for GPS positions. Each fix is weighted by its reported accuracy,
 * so a 3 m fix moves the estimate a lot and a 20 m fix barely moves it. This removes most
 * of the zig-zag that inflates distance on a straight road.
 */
class KalmanLatLng {
    private var lat = 0.0
    private var lng = 0.0
    private var variance = -1.0 // metres squared; negative = not started
    private var lastMs = 0L

    fun reset() {
        variance = -1.0
    }

    /** [speedMps] sets how far the runner may have moved since the last fix. */
    fun process(latIn: Double, lngIn: Double, accuracyM: Float, timeMs: Long, speedMps: Float): DoubleArray {
        val acc = max(accuracyM.toDouble(), 1.0)
        if (variance < 0) {
            lat = latIn
            lng = lngIn
            lastMs = timeMs
            variance = acc * acc
        } else {
            val dt = timeMs - lastMs
            if (dt > 0) {
                val q = max(3.0, speedMps.toDouble() * 1.5)
                variance += dt * q * q / 1000.0
                lastMs = timeMs
            }
            val k = variance / (variance + acc * acc)
            lat += k * (latIn - lat)
            lng += k * (lngIn - lng)
            variance *= (1 - k)
        }
        return doubleArrayOf(lat, lng)
    }
}

/**
 * Step detection from the accelerometer, used when the phone has no step counter or the
 * counter stops reporting. Counts peaks in the movement signal, at most one every 0.25 s.
 * Also used as a fast "still moving?" signal for auto-pause.
 */
class AccelStepDetector(private val onStep: (Long) -> Unit) : SensorEventListener {
    private var gravity = 9.81
    private var smooth = 0.0
    private var prev = 0.0
    private var rising = false
    private var lastStepNs = 0L
    private var peakAvg = 4.0

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0].toDouble()
        val y = event.values[1].toDouble()
        val z = event.values[2].toDouble()
        val mag = sqrt(x * x + y * y + z * z)
        gravity = gravity * 0.98 + mag * 0.02
        val dyn = mag - gravity
        smooth = smooth * 0.55 + dyn * 0.45

        val now = event.timestamp
        // Let the threshold relax when nothing has been counted for a while (walking after running).
        if (now - lastStepNs > 1_500_000_000L) peakAvg = max(2.6, peakAvg * 0.995)
        val threshold = max(1.4, peakAvg * 0.42)

        if (smooth > prev) {
            rising = true
        } else if (rising) {
            // prev was a local maximum
            if (prev > threshold && now - lastStepNs > 250_000_000L) {
                lastStepNs = now
                peakAvg = peakAvg * 0.8 + prev * 0.2
                onStep(now)
            }
            rising = false
        }
        prev = smooth
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
