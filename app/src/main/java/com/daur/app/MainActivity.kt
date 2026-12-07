package com.daur.app

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.daur.app.data.Settings
import com.daur.app.track.RunEngine
import com.daur.app.track.RunService
import com.daur.app.ui.AppRoot

class MainActivity : ComponentActivity() {
    private var hideNav = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        applyWindow(darkBars = false, settings = Graph.prefs.now, keepOn = false)
        setContent { AppRoot(this) }
    }

    override fun onStart() {
        super.onStart()
        // A run restored after the system closed the app needs its tracking service again.
        if (RunEngine.live.value.active) RunService.send(this, RunService.ACTION_ENSURE)
    }

    /** Status bar icon colour, Android buttons, brightness, screen-on and lock-screen behaviour. */
    fun applyWindow(darkBars: Boolean, settings: Settings, keepOn: Boolean) {
        val w = window
        val ctl = WindowInsetsControllerCompat(w, w.decorView)
        ctl.isAppearanceLightStatusBars = !darkBars
        ctl.isAppearanceLightNavigationBars = !darkBars
        hideNav = settings.hideNav
        if (hideNav) {
            ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(WindowInsetsCompat.Type.navigationBars())
        } else {
            ctl.show(WindowInsetsCompat.Type.navigationBars())
        }

        val brightness = if (settings.fullBrightness) 1f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (w.attributes.screenBrightness != brightness) {
            w.attributes = w.attributes.apply { screenBrightness = brightness }
        }
        if (keepOn) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(settings.overLock)
            setTurnScreenOn(settings.overLock)
        } else if (settings.overLock) {
            @Suppress("DEPRECATION")
            w.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // HiOS sometimes brings the buttons back after a dialog; hide them again.
        if (hasFocus && hideNav) {
            WindowInsetsControllerCompat(window, window.decorView).hide(WindowInsetsCompat.Type.navigationBars())
        }
    }
}
