package com.daur.app.ui

import android.content.Context
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daur.app.Graph
import com.daur.app.data.Settings
import com.daur.app.map.Geo
import com.daur.app.map.MapBox
import com.daur.app.map.rememberMapCtl
import com.daur.app.track.Live
import com.daur.app.track.Phase
import com.daur.app.track.RunEngine
import com.daur.app.track.RunService
import com.daur.app.util.Fmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------- shared bits

@Composable
fun MapChip(text: String, modifier: Modifier = Modifier, dot: Color? = null) {
    val c = Daur.c
    Row(
        modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(c.sheet)
            .border(1.5.dp, c.line, CircleShape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = Type.label.copy(fontSize = 13.sp, letterSpacing = 0.04.sp), color = c.ink, maxLines = 1)
    }
}

@Composable
private fun Banner(title: String, text: String, bg: Color, fg: Color) {
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title.uppercase(), style = Type.label.copy(fontSize = 13.sp), color = fg)
        Spacer(Modifier.width(10.dp))
        Text(text, style = Type.small.copy(fontSize = 14.sp), color = fg, maxLines = 1)
    }
}

@Composable
private fun Sheet(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = Daur.c
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
            .background(c.sheet)
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp)
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).width(44.dp).height(5.dp).clip(CircleShape).background(c.card2))
        Spacer(Modifier.height(14.dp))
        content()
    }
}

private fun mapLabel(s: Settings, short: Boolean) = when {
    s.offlineOnly -> if (short) "Offline" else "Offline map"
    else -> if (short) "OSM" else "OpenStreetMap"
}

private fun gpsOn(ctx: Context): Boolean = try {
    (ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager).isProviderEnabled(LocationManager.GPS_PROVIDER)
} catch (e: Exception) {
    true
}

// ---------------------------------------------------------------- get ready

@Composable
fun ReadyScreen(nav: Nav, s: Settings, live: Live) {
    val ctx = LocalContext.current
    val c = Daur.c
    val tick = rememberResumeTick()
    var asked by remember { mutableIntStateOf(0) }
    val hasLoc = remember(tick, asked) { Sys.hasLocation(ctx) }
    val gps = remember(tick) { gpsOn(ctx) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { asked++ }

    LaunchedEffect(hasLoc) {
        if (hasLoc) RunService.send(ctx, RunService.ACTION_WARMUP)
    }

    val map = rememberMapCtl()
    var following by remember { mutableStateOf(true) }
    var centred by remember { mutableStateOf(false) }
    DisposableEffect(map) {
        map.onUserMove = { following = false }
        onDispose { }
    }
    LaunchedEffect(c.dark) { map.setDark(c.dark) }
    LaunchedEffect(Unit) { map.moveTo(s.lastLat, s.lastLng, 15.0) }
    LaunchedEffect(live.lat, live.lng, live.accuracy) {
        val lat = live.lat
        val lng = live.lng
        map.setMe(lat, lng, live.accuracy ?: 0f, Geo.BLUE)
        if (lat != null && lng != null && following) {
            if (!centred) {
                map.followZoom(lat, lng, 16.5)
                centred = true
            } else {
                map.follow(lat, lng)
            }
        }
    }
    var waited by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            waited++
        }
    }

    fun leave() {
        RunEngine.cancelWarmup()
        nav.back()
    }

    Box(Modifier.fillMaxSize()) {
        MapBox(map, Modifier.fillMaxSize())

        Column(Modifier.fillMaxWidth()) {
            StatusBarScrim()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", { leave() }, bg = c.sheet)
                Spacer(Modifier.width(12.dp))
                Text("Get ready", style = Type.title(24.sp), color = c.ink, modifier = Modifier.weight(1f))
                MapChip(mapLabel(s, short = false))
            }
        }

        Column(Modifier.align(Alignment.BottomCenter)) {
            if (!following && live.lat != null) {
                RoundIconButton(
                    Icons.Rounded.MyLocation, "Centre on me", {
                        following = true
                        val la = live.lat
                        val lo = live.lng
                        if (la != null && lo != null) map.followZoom(la, lo, 16.5)
                    },
                    bg = c.sheet, modifier = Modifier.align(Alignment.End).padding(end = 16.dp, bottom = 12.dp),
                )
            }
            Sheet {
                when {
                    !hasLoc -> {
                        Text("Location is off for Daur", style = Type.title(24.sp), color = c.ink)
                        Spacer(Modifier.height(6.dp))
                        Text("GPS is how distance, pace and the map work.", style = Type.body, color = c.muted)
                        Spacer(Modifier.height(16.dp))
                        PrimaryButton("Allow location", { permLauncher.launch(Sys.locationPerms) })
                    }
                    !gps -> {
                        Text("Turn on location", style = Type.title(24.sp), color = c.ink)
                        Spacer(Modifier.height(6.dp))
                        Text("Location is switched off in your phone's quick settings.", style = Type.body, color = c.muted)
                        Spacer(Modifier.height(16.dp))
                        PrimaryButton("Open settings", { Sys.openLocationSettings(ctx) })
                    }
                    else -> ReadySheet(nav, s, live, waited)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ReadySheet(nav: Nav, s: Settings, live: Live, waited: Int) {
    val c = Daur.c
    val acc = live.accuracy
    val locked = live.gpsLocked
    val level = when {
        acc == null -> 0
        acc <= 5 -> 4
        acc <= 12 -> 3
        acc <= 25 -> 2
        else -> 1
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (i in 1..4) {
                Box(
                    Modifier
                        .width(7.dp)
                        .height((8 + i * 6).dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (level >= i) (if (locked) c.ink else Orange) else c.card2)
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when {
                    locked -> "GPS locked · ${acc!!.toInt()} m"
                    acc != null -> "Finding GPS · ${acc.toInt()} m"
                    else -> "Finding GPS…"
                },
                style = Type.bodyBold.copy(fontSize = 19.sp), color = c.ink,
            )
            Text(
                if (locked) "Accurate enough to start" else "Stand still in the open, away from tall buildings",
                style = Type.small, color = c.muted,
            )
        }
    }
    Spacer(Modifier.height(18.dp))
    Label("Goal")
    Spacer(Modifier.height(8.dp))
    Segmented(
        listOf("free" to "Free", "5k" to "5 km", "10k" to "10 km", "30m" to "30 min"), s.goal,
        { g -> Graph.prefs.update { it.copy(goal = g) } },
        modifier = Modifier.fillMaxWidth(), height = 48.dp, fill = true,
    )
    Spacer(Modifier.height(6.dp))
    SettingRow(
        "Voice updates",
        when (s.cue) {
            "0.5" -> "Every 0.5 km, works offline"
            "1" -> "Every km, works offline"
            else -> "Off"
        },
        divider = false,
    ) {
        Toggle(s.cue != "off", { on -> Graph.prefs.update { it.copy(cue = if (on) "1" else "off") } })
    }
    Spacer(Modifier.height(6.dp))
    if (locked) {
        PrimaryButton("Start", { nav.go(Screen.Countdown) }, icon = Icons.Rounded.PlayArrow, height = 72.dp)
    } else {
        PrimaryButton("Waiting for GPS", {}, enabled = false, height = 72.dp)
        if (waited >= 15) {
            TextLink("Start anyway · the first metres may be off", { nav.go(Screen.Countdown) }, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

// ---------------------------------------------------------------- countdown

@Composable
fun CountdownScreen(nav: Nav, s: Settings) {
    val ctx = LocalContext.current
    var n by remember { mutableIntStateOf(3) }
    var started by remember { mutableStateOf(false) }

    fun go() {
        if (started) return
        started = true
        RunService.send(ctx, RunService.ACTION_ENSURE)
        val now = Graph.prefs.now
        RunEngine.start(now, now.goal)
        RunEngine.speak?.invoke("Go.")
        nav.reset(Screen.Live)
    }

    LaunchedEffect(Unit) {
        RunEngine.speak?.invoke("3")
        while (n > 1) {
            delay(1000)
            n--
            RunEngine.speak?.invoke(n.toString())
        }
        delay(1000)
        go()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Orange)
            .clickable(role = Role.Button, onClickLabel = "Start now") { go() },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (s.goal == "free") "Free run" else "Goal · " + goalName(s.goal),
                style = Type.label.copy(fontSize = 15.sp), color = OnOrange,
            )
            Text(n.toString(), style = Type.display(240.sp), color = OnOrange)
            Text("Phone in pocket. Tap to skip.", style = Type.bodyBold, color = OnOrange)
        }
    }
}

private fun goalName(g: String) = when (g) {
    "5k" -> "5 km"
    "10k" -> "10 km"
    "30m" -> "30 min"
    else -> "Free"
}

// ---------------------------------------------------------------- the run

@Composable
fun LiveScreen(nav: Nav, s: Settings, live: Live) {
    val ctx = LocalContext.current
    val c = Daur.c
    val density = LocalDensity.current
    val map = rememberMapCtl()
    var following by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val paused = live.phase == Phase.PAUSED

    DisposableEffect(map) {
        map.onUserMove = { following = false }
        onDispose { }
    }
    LaunchedEffect(c.dark) { map.setDark(c.dark) }
    LaunchedEffect(Unit) {
        val la = live.lat
        val lo = live.lng
        if (la != null && lo != null) map.moveTo(la, lo, 16.5) else map.moveTo(s.lastLat, s.lastLng, 16.0)
    }
    LaunchedEffect(live.trackVersion, c.dark) {
        val pts = RunEngine.route()
        val json = withContext(Dispatchers.Default) { Geo.route(pts, c.inkHex) }
        map.setRoute(json)
    }
    LaunchedEffect(live.lat, live.lng) {
        val la = live.lat
        val lo = live.lng
        map.setMe(la, lo, 0f, Geo.ORANGE)
        if (la != null && lo != null && following && !paused) map.follow(la, lo)
    }
    LaunchedEffect(paused) {
        if (paused) {
            locked = false
            val pts = RunEngine.route()
            if (pts.size >= 2) {
                with(density) {
                    map.fit(pts, 40.dp.roundToPx(), 150.dp.roundToPx(), 40.dp.roundToPx(), 380.dp.roundToPx(), animate = true)
                }
            }
        } else {
            following = true
        }
    }
    // The run was ended somewhere else (should not happen, but never leave a dead screen).
    LaunchedEffect(live.phase) {
        if (live.phase == Phase.IDLE || live.phase == Phase.WARMUP) nav.reset(Screen.Home)
    }

    var battery by remember { mutableIntStateOf(Sys.battery(ctx)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            battery = Sys.battery(ctx)
        }
    }

    fun finish() {
        val run = Graph.finishRun()
        if (run != null) nav.reset(Screen.Home, Screen.Summary(run.id, fresh = true)) else nav.reset(Screen.Home)
    }

    Box(Modifier.fillMaxSize()) {
        MapBox(map, Modifier.fillMaxSize())

        // top: chips and banners
        Column(Modifier.fillMaxWidth()) {
            StatusBarScrim()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val acc = live.accuracy
                MapChip(
                    when {
                        live.weakGps || acc == null -> "Weak GPS"
                        else -> "GPS ${acc.toInt()} m"
                    },
                    dot = if (live.weakGps || acc == null) Orange else Blue,
                )
                if (battery >= 0) MapChip("$battery%")
                MapChip(mapLabel(s, short = true))
                Spacer(Modifier.weight(1f))
                if (!paused) RoundIconButton(Icons.Rounded.Lock, "Lock screen", { locked = true }, bg = c.sheet)
            }
            if (!paused && live.autoPaused) Banner("Auto-paused", "Resumes when you move", Orange, OnOrange)
            else if (!paused && live.weakGps) Banner("Weak GPS", if (live.hasSteps) "Counting from your steps" else "Distance waits for GPS", Blue, Color.White)
        }

        Column(Modifier.align(Alignment.BottomCenter)) {
            if (!following && !paused) {
                RoundIconButton(
                    Icons.Rounded.MyLocation, "Centre on me", {
                        following = true
                        val la = live.lat
                        val lo = live.lng
                        if (la != null && lo != null) map.followZoom(la, lo, 16.5)
                    },
                    bg = c.sheet, modifier = Modifier.align(Alignment.End).padding(end = 16.dp, bottom = 12.dp),
                )
            }
            Sheet {
                if (paused) PausedSheet(live, onResume = { RunEngine.resume() }, onFinish = { finish() }, onDiscard = { confirmDiscard = true })
                else RunningSheet(live)
            }
        }

        if (locked && !paused) LockedOverlay(live) { locked = false }
        if (confirmDiscard) {
            DiscardDialog(
                live,
                onKeep = { confirmDiscard = false },
                onDiscard = {
                    confirmDiscard = false
                    Graph.discardRun()
                    nav.reset(Screen.Home)
                    Toasts.show("Run discarded")
                },
            )
        }
    }
}

@Composable
private fun ColumnScope.RunningSheet(live: Live) {
    val c = Daur.c
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label("Distance · km")
            Text(Fmt.km(live.distM), style = Type.display(92.sp), color = c.ink, maxLines = 1)
        }
        Box(
            Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(Orange)
                .clickable(role = Role.Button, onClickLabel = "Pause run") { RunEngine.pause() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Pause, contentDescription = "Pause run", tint = OnOrange, modifier = Modifier.size(40.dp))
        }
    }
    Spacer(Modifier.height(14.dp))
    Row {
        Stat("Time", Fmt.clockMs(live.movingMs), Modifier.weight(1f), size = 40)
        Stat("Pace now", Fmt.pace(live.paceNow), Modifier.weight(1f), unit = "/km", size = 40)
    }
    val goal = live.goal
    if (goal != "free") {
        val (fraction, text) = when (goal) {
            "5k" -> (live.distM / 5000.0).toFloat() to Fmt.km(live.distM) + " / 5 km"
            "10k" -> (live.distM / 10000.0).toFloat() to Fmt.km(live.distM) + " / 10 km"
            else -> (live.movingMs / 1_800_000.0).toFloat() to Fmt.clockMs(live.movingMs) + " / 30:00"
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressLine(fraction, Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Text(if (fraction >= 1f) "Goal reached" else text, style = Type.small.copy(fontSize = 13.sp), color = c.muted)
        }
    }
    Spacer(Modifier.height(14.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
    Spacer(Modifier.height(14.dp))
    Row {
        Stat("Avg pace", Fmt.pace(live.avgPace), Modifier.weight(1f), unit = "/km", size = 24)
        Stat("Steps", Fmt.thousands(live.steps), Modifier.weight(1f), size = 24)
        Stat("Cadence", if (live.cadence > 0) live.cadence.toString() else "--", Modifier.weight(1f), unit = "spm", size = 24)
    }
}

@Composable
private fun ColumnScope.PausedSheet(live: Live, onResume: () -> Unit, onFinish: () -> Unit, onDiscard: () -> Unit) {
    val c = Daur.c
    Row(verticalAlignment = Alignment.CenterVertically) {
        Pill("Paused", Orange, OnOrange)
        Spacer(Modifier.width(10.dp))
        Text("GPS stays locked", style = Type.small, color = c.muted)
    }
    Spacer(Modifier.height(16.dp))
    Row {
        Stat("Time", Fmt.clockMs(live.movingMs), Modifier.weight(1f), size = 28)
        Stat("Distance", Fmt.km(live.distM), Modifier.weight(1f), unit = "km", size = 28)
        Stat("Avg pace", Fmt.pace(live.avgPace), Modifier.weight(1f), unit = "/km", size = 28)
    }
    Spacer(Modifier.height(18.dp))
    PrimaryButton("Resume", onResume, icon = Icons.Rounded.PlayArrow)
    Spacer(Modifier.height(10.dp))
    HoldButton("Hold to finish", "Keep holding…", onFinish)
    TextLink("Discard run", onDiscard, modifier = Modifier.align(Alignment.CenterHorizontally))
}

@Composable
private fun LockedOverlay(live: Live, onUnlock: () -> Unit) {
    val c = Daur.c
    Box(
        Modifier
            .fillMaxSize()
            .background(c.bg.copy(alpha = 0.95f))
            .pointerInput(Unit) { detectTapGestures { } }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
    ) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Lock, null, tint = c.ink, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(10.dp))
            Text("Locked", style = Type.title(34.sp), color = c.ink)
            Spacer(Modifier.height(6.dp))
            Text(
                "Taps are ignored. Tracking and voice updates keep going.",
                style = Type.body, color = c.muted, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(30.dp))
            Text(Fmt.km(live.distM), style = Type.display(110.sp), color = c.ink)
            Text("KM · " + Fmt.clockMs(live.movingMs), style = Type.label.copy(fontSize = 15.sp), color = c.muted)
        }
        HoldButton("Hold to unlock", "Keep holding…", onUnlock, strong = true, holdMs = 900, height = 68.dp, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun DiscardDialog(live: Live, onKeep: () -> Unit, onDiscard: () -> Unit) {
    val c = Daur.c
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .pointerInput(Unit) { detectTapGestures { onKeep() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(24.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(c.sheet)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(24.dp)
        ) {
            Text("Discard\nthis run?", style = Type.title(36.sp), color = c.ink)
            Spacer(Modifier.height(10.dp))
            Text(
                Fmt.km(live.distM) + " km and " + Fmt.clockMs(live.movingMs) + " will be deleted. This can't be undone.",
                style = Type.body, color = c.muted,
            )
            Spacer(Modifier.height(20.dp))
            PrimaryButton("Keep run", onKeep, height = 64.dp)
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Discard", onDiscard, modifier = Modifier.fillMaxWidth(), height = 60.dp)
        }
    }
}
