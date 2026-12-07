package com.daur.app.track

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.daur.app.Graph
import com.daur.app.MainActivity
import com.daur.app.R
import com.daur.app.util.Fmt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps GPS, step sensors and the run clock going while the screen is off or another app is open.
 * Runs as a foreground service with a notification that has Pause / Resume.
 */
class RunService : LifecycleService() {

    companion object {
        const val ACTION_WARMUP = "com.daur.app.WARMUP"
        const val ACTION_ENSURE = "com.daur.app.ENSURE"
        const val ACTION_PAUSE = "com.daur.app.PAUSE"
        const val ACTION_RESUME = "com.daur.app.RESUME"
        const val ACTION_STOP = "com.daur.app.STOP"
        const val CHANNEL = "run"
        private const val NOTIF_ID = 7

        fun send(context: Context, action: String) {
            val i = Intent(context, RunService::class.java).setAction(action)
            try {
                ContextCompat.startForegroundService(context, i)
            } catch (_: Exception) {
            }
        }

        fun createChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(CHANNEL, context.getString(R.string.channel_run), NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            ch.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            nm.createNotificationChannel(ch)
        }
    }

    private lateinit var lm: LocationManager
    private lateinit var sm: SensorManager
    private var voice: Voice? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var listening = false
    private var ticker: Job? = null
    private var tickCount = 0

    private val locListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            RunEngine.onLocation(location)
            if (location.hasAccuracy() && location.accuracy <= 25f) rememberPlace(location)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    private val counterListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.sensor.type == Sensor.TYPE_STEP_COUNTER) RunEngine.onStepCounter(event.values[0])
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val accelListener = AccelStepDetector { RunEngine.onAccelStep() }

    private var lastPlaceSaved = 0L

    private fun rememberPlace(l: Location) {
        val now = System.currentTimeMillis()
        if (now - lastPlaceSaved < 120_000) return
        lastPlaceSaved = now
        Graph.prefs.update { it.copy(lastLat = l.latitude, lastLng = l.longitude) }
    }

    override fun onCreate() {
        super.onCreate()
        lm = getSystemService(LOCATION_SERVICE) as LocationManager
        sm = getSystemService(SENSOR_SERVICE) as SensorManager
        RunEngine.setHasCounterSensor(sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null)
        voice = Voice(this)
        RunEngine.speak = { text -> voice?.say(text) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (!goForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_WARMUP -> RunEngine.warmup()
            ACTION_PAUSE -> RunEngine.pause()
            ACTION_RESUME -> RunEngine.resume()
            ACTION_STOP -> {
                RunEngine.cancelWarmup()
            }
        }
        if (RunEngine.live.value.phase == Phase.IDLE) {
            shutdown()
            return START_NOT_STICKY
        }
        startListening()
        startTicker()
        return START_STICKY
    }

    private fun goForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type)
        true
    } catch (e: Exception) {
        false
    }

    @SuppressLint("MissingPermission", "WakelockTimeout")
    private fun startListening() {
        if (listening) return
        listening = true
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, locListener, Looper.getMainLooper())
        } catch (_: Exception) {
        }
        // Ask the GPS chip to refresh its satellite helper data (makes the first fix faster).
        try {
            lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "force_time_injection", null)
            lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "force_xtra_injection", null)
            lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "force_psds_injection", null)
        } catch (_: Exception) {
        }
        try {
            sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let {
                sm.registerListener(counterListener, it, SensorManager.SENSOR_DELAY_FASTEST, 0)
            }
        } catch (_: Exception) {
            // no activity permission: the accelerometer counts steps instead
        }
        try {
            sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
                sm.registerListener(accelListener, it, SensorManager.SENSOR_DELAY_GAME)
            }
        } catch (_: Exception) {
        }
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "daur:run").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = lifecycleScope.launch {
            while (isActive) {
                delay(1000)
                RunEngine.tick()
                val live = RunEngine.live.value
                if (live.phase == Phase.IDLE) {
                    Graph.clearCheckpoint()
                    shutdown()
                    break
                }
                tickCount++
                if (tickCount % 2 == 0) updateNotification()
                if (tickCount % 10 == 0 && live.active) Graph.saveCheckpoint()
            }
        }
    }

    private fun updateNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        try {
            nm.notify(NOTIF_ID, buildNotification())
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(): Notification {
        val live = RunEngine.live.value
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory("workout")
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setColor(0xFFFF5A1F.toInt())

        when (live.phase) {
            Phase.RUNNING, Phase.PAUSED -> {
                val paused = live.phase == Phase.PAUSED
                val title = when {
                    paused -> "Paused · " + Fmt.km(live.distM) + " km"
                    live.autoPaused -> "Auto-paused · " + Fmt.km(live.distM) + " km"
                    else -> Fmt.km(live.distM) + " km · " + Fmt.clockMs(live.movingMs)
                }
                val text = "Pace " + Fmt.pace(live.paceNow ?: live.avgPace) + " /km · " +
                    Fmt.thousands(live.steps) + " steps" + if (live.weakGps) " · weak GPS" else ""
                b.setContentTitle(title).setContentText(text)
                val action = if (paused) ACTION_RESUME else ACTION_PAUSE
                val pi = PendingIntent.getService(
                    this, if (paused) 2 else 1,
                    Intent(this, RunService::class.java).setAction(action),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                b.addAction(0, if (paused) "Resume" else "Pause", pi)
            }
            else -> {
                val acc = live.accuracy
                b.setContentTitle("Getting ready")
                    .setContentText(if (acc == null) "Finding GPS…" else "GPS ±" + acc.toInt() + " m")
            }
        }
        return b.build()
    }

    private fun shutdown() {
        ticker?.cancel()
        if (listening) {
            try {
                lm.removeUpdates(locListener)
            } catch (_: Exception) {
            }
            sm.unregisterListener(counterListener)
            sm.unregisterListener(accelListener)
            listening = false
        }
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (listening) {
            try {
                lm.removeUpdates(locListener)
            } catch (_: Exception) {
            }
            sm.unregisterListener(counterListener)
            sm.unregisterListener(accelListener)
            listening = false
        }
        wakeLock?.let { if (it.isHeld) it.release() }
        RunEngine.speak = null
        voice?.shutdown()
        voice = null
        super.onDestroy()
    }
}
