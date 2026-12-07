package com.daur.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daur.app.Graph
import com.daur.app.MainActivity
import com.daur.app.track.RunEngine
import com.daur.app.util.Sun
import kotlinx.coroutines.delay

sealed interface Screen {
    data object Welcome : Screen
    data object Permissions : Screen
    data object Profile : Screen
    data object Battery : Screen
    data object Offline : Screen
    data object Home : Screen
    data object History : Screen
    data object Stats : Screen
    data object Settings : Screen
    data object Maps : Screen
    data object Ready : Screen
    data object Countdown : Screen
    data object Live : Screen
    data class Summary(val id: String, val fresh: Boolean) : Screen
}

class Nav(start: Screen) {
    var stack by mutableStateOf(listOf(start))
        private set
    val top: Screen get() = stack.last()

    fun go(s: Screen) {
        stack = stack + s
    }

    fun back(): Boolean {
        if (stack.size <= 1) return false
        stack = stack.dropLast(1)
        return true
    }

    fun reset(vararg s: Screen) {
        stack = s.toList()
    }

    fun tab(t: Tab) {
        when (t) {
            Tab.HOME -> reset(Screen.Home)
            Tab.HISTORY -> reset(Screen.Home, Screen.History)
            Tab.STATS -> reset(Screen.Home, Screen.Stats)
            Tab.PROFILE -> reset(Screen.Home, Screen.Settings)
        }
    }
}

@Composable
fun AppRoot(activity: MainActivity) {
    val settings by Graph.prefs.state.collectAsStateWithLifecycle()
    val live by RunEngine.live.collectAsStateWithLifecycle()

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            nowMs = System.currentTimeMillis()
        }
    }
    val night = Sun.isNight(nowMs, settings.lastLat, settings.lastLng)
    val dark = when (settings.theme) {
        "dark" -> true
        "light" -> false
        else -> night
    }

    val nav = remember {
        Nav(
            when {
                !settings.onboarded -> Screen.Welcome
                live.active -> Screen.Live
                else -> Screen.Home
            }
        )
    }

    // A run in progress always owns the screen (also after the app was reopened).
    LaunchedEffect(live.active) {
        if (live.active && nav.top != Screen.Live) nav.reset(Screen.Live)
    }
    LaunchedEffect(live.recovered) {
        if (live.recovered) {
            Toasts.show("Run recovered. Tracking again.")
            RunEngine.clearRecovered()
        }
    }

    val top = nav.top
    val keepOn = settings.keepOn && (live.active || top == Screen.Ready || top == Screen.Countdown)
    SideEffect {
        activity.applyWindow(darkBars = dark && top != Screen.Countdown, settings = settings, keepOn = keepOn)
    }

    BackHandler(enabled = top == Screen.Live || top == Screen.Countdown) {
        // Back never ends a run: the app just goes to the background and keeps tracking.
        activity.moveTaskToBack(true)
    }
    BackHandler(enabled = nav.stack.size > 1 && top != Screen.Live && top != Screen.Countdown) {
        if (top == Screen.Ready) RunEngine.cancelWarmup()
        nav.back()
    }

    DaurTheme(dark) {
        val toast by Toasts.text.collectAsStateWithLifecycle()
        Box(
            Modifier
                .fillMaxSize()
                .background(Daur.c.bg)
        ) {
            when (val s = top) {
                Screen.Welcome -> WelcomeScreen(nav)
                Screen.Permissions -> PermissionsScreen(nav)
                Screen.Profile -> ProfileSetupScreen(nav, settings)
                Screen.Battery -> BatteryScreen(nav)
                Screen.Offline -> OfflineSetupScreen(nav, settings)
                Screen.Home -> HomeScreen(nav, settings, night, nowMs)
                Screen.History -> HistoryScreen(nav)
                Screen.Stats -> StatsScreen(nav)
                Screen.Settings -> SettingsScreen(nav, settings, night)
                Screen.Maps -> MapsScreen(nav, settings)
                Screen.Ready -> ReadyScreen(nav, settings, live)
                Screen.Countdown -> CountdownScreen(nav, settings)
                Screen.Live -> LiveScreen(nav, settings, live)
                is Screen.Summary -> SummaryScreen(nav, s.id, s.fresh, settings)
            }
            ToastHost(toast)
        }
    }
}
