package com.daur.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

object Sys {
    val locationPerms = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    val activityPerm: String? = if (Build.VERSION.SDK_INT >= 29) Manifest.permission.ACTIVITY_RECOGNITION else null
    val notifPerm: String? = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null

    fun has(ctx: Context, perm: String?): Boolean =
        perm == null || ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

    fun hasLocation(ctx: Context) = has(ctx, Manifest.permission.ACCESS_FINE_LOCATION)
    fun hasActivity(ctx: Context) = has(ctx, activityPerm)
    fun hasNotif(ctx: Context) = has(ctx, notifPerm)

    fun ignoringBattery(ctx: Context): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }

    private fun tryStart(ctx: Context, intents: List<Intent>): Boolean {
        for (i in intents) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        return false
    }

    fun appDetails(ctx: Context) {
        tryStart(ctx, listOf(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))))
    }

    @SuppressLint("BatteryLife")
    fun askNoBatteryLimits(ctx: Context) {
        val ok = tryStart(
            ctx, listOf(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName)),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            )
        )
        if (!ok) appDetails(ctx)
    }

    /** HiOS (Tecno/Infinix) keeps its own auto-start list in Phone Master. */
    fun openAutoStart(ctx: Context) {
        val c = listOf(
            ComponentName("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
            ComponentName("com.transsion.phonemaster", "com.cyin.himgr.startupmanager.views.activities.StartupManagerActivity"),
            ComponentName("com.transsion.phonemanager", "com.itel.autostart.AutoStartActivity"),
        ).map { Intent().setComponent(it) }
        if (!tryStart(ctx, c + Intent("com.transsion.phonemaster.action.AUTO_START"))) appDetails(ctx)
    }

    /** Phone Master's app battery settings, or the system app page. */
    fun openPowerManager(ctx: Context) {
        val c = listOf(
            ComponentName("com.transsion.phonemaster", "com.cyin.himgr.powermanager.views.activity.PowerManagerActivity"),
            ComponentName("com.transsion.phonemaster", "com.transsion.powercenter.view.PowerCenterActivity"),
        ).map { Intent().setComponent(it) }
        if (!tryStart(ctx, c)) appDetails(ctx)
    }

    fun openTtsInstall(ctx: Context) {
        if (!tryStart(ctx, listOf(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA), Intent("com.android.settings.TTS_SETTINGS")))) appDetails(ctx)
    }

    fun openBackupSettings(ctx: Context) {
        val ok = tryStart(
            ctx, listOf(
                Intent("android.settings.BACKUP_AND_RESET_SETTINGS"),
                Intent(Settings.ACTION_PRIVACY_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
            )
        )
        if (!ok) appDetails(ctx)
    }

    fun openLocationSettings(ctx: Context) {
        tryStart(ctx, listOf(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
    }

    fun battery(ctx: Context): Int {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return -1
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        return if (level < 0 || scale <= 0) -1 else level * 100 / scale
    }
}

/** A number that goes up every time the screen comes back (to re-check permissions and settings). */
@Composable
fun rememberResumeTick(): Int {
    val owner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return tick
}
