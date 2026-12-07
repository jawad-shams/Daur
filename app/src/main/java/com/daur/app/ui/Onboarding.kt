package com.daur.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daur.app.Graph
import com.daur.app.data.Settings
import com.daur.app.map.OfflineMaps
import com.daur.app.map.PackState
import kotlinx.coroutines.launch
import java.util.Locale

// ---------------------------------------------------------------- shared layout

@Composable
private fun SetupPage(
    step: Int,
    title: String,
    accent: String,
    intro: String,
    onBack: (() -> Unit)?,
    bottom: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Daur.c
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 24.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack, size = 48.dp)
                else Text("DAUR", style = Type.title(22.sp).copy(letterSpacing = 0.08.sp), color = c.ink)
                Spacer(Modifier.weight(1f))
                Text("$step / 5", style = Type.label.copy(fontSize = 13.sp), color = c.muted)
            }
            Spacer(Modifier.height(36.dp))
            Text(
                buildAnnotatedString {
                    append(title)
                    if (accent.isNotEmpty()) {
                        append("\n")
                        withStyle(SpanStyle(color = Orange)) { append(accent) }
                    }
                },
                style = Type.title(46.sp),
                color = c.ink,
            )
            Spacer(Modifier.height(14.dp))
            Text(intro, style = Type.body.copy(fontSize = 17.sp, lineHeight = 24.sp), color = c.muted)
            Spacer(Modifier.height(28.dp))
            content()
            Spacer(Modifier.height(24.dp))
        }
        Column(
            Modifier
                .fillMaxWidth()
                .background(c.bg)
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = bottom,
        )
    }
}

/** One item in a setup list: icon, title, line under it and an action on the right. */
@Composable
fun SetupItem(
    icon: ImageVector,
    title: String,
    sub: String,
    done: Boolean,
    action: String,
    onAction: () -> Unit,
    progress: Float? = null,
) {
    val c = Daur.c
    Card(padding = PaddingValues(16.dp), modifier = Modifier.padding(bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (done) Orange else c.chip),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (done) Icons.Rounded.Check else icon, null, tint = if (done) OnOrange else c.ink, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = Type.bodyBold, color = c.ink)
                Spacer(Modifier.height(2.dp))
                Text(sub, style = Type.small, color = c.muted)
            }
            Spacer(Modifier.width(10.dp))
            if (done) {
                Text("DONE", style = Type.label, color = c.muted)
            } else {
                Box(
                    Modifier
                        .height(42.dp)
                        .clip(CircleShape)
                        .background(c.ink)
                        .clickable(role = Role.Button, onClick = onAction)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(action.uppercase(), style = Type.label.copy(fontSize = 13.sp), color = c.inv)
                }
            }
        }
        if (progress != null && !done) {
            Spacer(Modifier.height(12.dp))
            ProgressLine(progress, Modifier.fillMaxWidth())
        }
    }
}

// ---------------------------------------------------------------- 1. welcome

@Composable
fun WelcomeScreen(nav: Nav) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch { restoreBackup(ctx, uri) }
    }
    SetupPage(
        step = 1,
        title = "Every metre",
        accent = "counts.",
        intro = "Precise distance, pace and steps for your outdoor runs. With signal or without.",
        onBack = null,
        bottom = {
            PrimaryButton("Set up", { nav.go(Screen.Permissions) }, icon = Icons.AutoMirrored.Rounded.ArrowForward)
            TextLink("New phone? Restore my runs from a backup file", { restore.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) })
        },
    ) {
        Box(
            Modifier
                .size(88.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(Orange),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Rounded.DirectionsRun, null, tint = OnOrange, modifier = Modifier.size(48.dp))
        }
    }
}

suspend fun restoreBackup(ctx: Context, uri: Uri) {
    try {
        val input = ctx.contentResolver.openInputStream(uri) ?: return
        val r = input.use { Graph.store.readBackup(it) }
        r.settingsJson?.let { Graph.prefs.restoreFrom(it) }
        Toasts.show(if (r.added == 1) "Restored 1 run" else "Restored ${r.added} runs")
    } catch (e: Exception) {
        Toasts.show("That file is not a Daur backup")
    }
}

// ---------------------------------------------------------------- 2. permissions

@Composable
fun PermissionsScreen(nav: Nav) {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    var asked by remember { mutableStateOf(0) }
    val key = tick + asked
    val hasLoc = remember(key) { Sys.hasLocation(ctx) }
    val hasAct = remember(key) { Sys.hasActivity(ctx) }
    val hasNotif = remember(key) { Sys.hasNotif(ctx) }

    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { asked++ }
    val oneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { asked++ }
    var locTries by remember { mutableStateOf(0) }

    SetupPage(
        step = 2,
        title = "Allow",
        accent = "access",
        intro = "Three permissions. Your runs never leave this phone unless you back them up.",
        onBack = { nav.back() },
        bottom = {
            PrimaryButton("Continue", { nav.go(Screen.Profile) }, enabled = hasLoc)
            if (!hasLoc) {
                Spacer(Modifier.height(8.dp))
                Text("Allow location first", style = Type.small, color = Daur.c.muted)
            }
        },
    ) {
        SetupItem(Icons.Rounded.LocationOn, "Precise location", "While using the app. GPS distance and map.", hasLoc, "Allow", {
            locTries++
            if (locTries > 2) Sys.appDetails(ctx) else locLauncher.launch(Sys.locationPerms)
        })
        SetupItem(Icons.AutoMirrored.Rounded.DirectionsRun, "Physical activity", "Counts steps and spots when you stop.", hasAct, "Allow", {
            val p = Sys.activityPerm
            if (p != null) oneLauncher.launch(p)
        })
        SetupItem(Icons.Rounded.Notifications, "Notifications", "Run controls in your status bar.", hasNotif, "Allow", {
            val p = Sys.notifPerm
            if (p != null) oneLauncher.launch(p)
        })
    }
}

// ---------------------------------------------------------------- 3. profile

@Composable
fun ProfileSetupScreen(nav: Nav, s: Settings) {
    val c = Daur.c
    SetupPage(
        step = 3,
        title = "About",
        accent = "you",
        intro = "For calories, and a first guess at your step length.",
        onBack = { nav.back() },
        bottom = { PrimaryButton("Continue", { nav.go(Screen.Battery) }) },
    ) {
        Card {
            Label("Weight")
            Spacer(Modifier.height(10.dp))
            Stepper(s.weightKg, "kg", { v -> Graph.prefs.update { it.copy(weightKg = v) } }, 30, 200)
        }
        Spacer(Modifier.height(12.dp))
        Card {
            Label("Height")
            Spacer(Modifier.height(10.dp))
            Stepper(s.heightCm, "cm", { v -> Graph.prefs.update { it.copy(heightCm = v) } }, 120, 220)
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Starting step length: " + String.format(Locale.US, "%.2f", s.stepGuess) + " m. It gets more exact after every run with good GPS.",
            style = Type.body, color = c.muted,
        )
    }
}

// ---------------------------------------------------------------- 4. battery

@Composable
fun BatteryScreen(nav: Nav) {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    val noLimits = remember(tick) { Sys.ignoringBattery(ctx) }
    var autoStart by remember { mutableStateOf(false) }
    var power by remember { mutableStateOf(false) }
    var recents by remember { mutableStateOf(false) }

    SetupPage(
        step = 4,
        title = "Keep it",
        accent = "running",
        intro = "HiOS closes apps in the background to save battery. Turn these on once so a run never stops halfway.",
        onBack = { nav.back() },
        bottom = {
            PrimaryButton("Continue", { nav.go(Screen.Offline) })
            TextLink("Skip for now", { nav.go(Screen.Offline) })
        },
    ) {
        SetupItem(Icons.Rounded.BatteryChargingFull, "No battery limits", "Stops HiOS closing the app mid-run.", noLimits, "Open", {
            Sys.askNoBatteryLimits(ctx)
        })
        SetupItem(Icons.Rounded.Refresh, "Auto-start", "In Phone Master, allow Daur to start by itself.", autoStart, "Open", {
            autoStart = true
            Sys.openAutoStart(ctx)
        })
        SetupItem(Icons.Rounded.Speed, "Power saving", "In Phone Master, set Daur to 'No restrictions'.", power, "Open", {
            power = true
            Sys.openPowerManager(ctx)
        })
        SetupItem(Icons.Rounded.Lock, "Lock in recent apps", "Open recent apps and pull Daur's card down to lock it.", recents, "Got it", {
            recents = true
            Toasts.show("Recent apps, then pull Daur's card down")
        })
    }
}

// ---------------------------------------------------------------- 5. offline

@Composable
fun OfflineSetupScreen(nav: Nav, s: Settings) {
    val ctx = LocalContext.current
    val states by OfflineMaps.states.collectAsStateWithLifecycle()
    val voiceOk = rememberVoiceReady()
    var gpsDone by remember { mutableStateOf(false) }
    val tick = rememberResumeTick()
    val hasLoc = remember(tick) { Sys.hasLocation(ctx) }
    val city = OfflineMaps.CITIES.first()
    val pk = states[OfflineMaps.PAKISTAN.id] ?: PackState()
    val lhr = states[city.id] ?: PackState()

    fun finish() {
        Graph.prefs.update { it.copy(onboarded = true) }
        nav.reset(Screen.Home)
    }

    SetupPage(
        step = 5,
        title = "Offline",
        accent = "ready",
        intro = "Download once, ideally on Wi-Fi. The map, voice and fast GPS then work with no signal. Other cities are in Profile › Maps.",
        onBack = { nav.back() },
        bottom = {
            val allDone = pk.done && lhr.done
            val busy = pk.running || pk.queued || lhr.running || lhr.queued
            if (!allDone && !busy) {
                PrimaryButton("Download all", {
                    if (!pk.done) OfflineMaps.download(OfflineMaps.PAKISTAN)
                    if (!lhr.done) OfflineMaps.download(city)
                    if (hasLoc) {
                        refreshGps(ctx)
                        gpsDone = true
                    }
                }, icon = Icons.Rounded.FileDownload)
                TextLink("Later, from Profile", { finish() })
            } else {
                PrimaryButton("Finish setup", { finish() })
                if (busy) TextLink("Downloads carry on in the background", {})
            }
        },
    ) {
        SetupItem(
            Icons.Rounded.Map, OfflineMaps.PAKISTAN.name, packLine(pk, "Main roads and towns · about 15 MB"), pk.done,
            if (pk.running || pk.queued) "…" else "Get", { OfflineMaps.download(OfflineMaps.PAKISTAN) },
            progress = if (pk.running || pk.queued) pk.progress else null,
        )
        SetupItem(
            Icons.Rounded.Map, city.name + " streets", packLine(lhr, "Every street and park · about 25 MB"), lhr.done,
            if (lhr.running || lhr.queued) "…" else "Get", { OfflineMaps.download(city) },
            progress = if (lhr.running || lhr.queued) lhr.progress else null,
        )
        SetupItem(
            Icons.Rounded.RecordVoiceOver, "Voice updates",
            when (voiceOk) {
                true -> "English voice is on this phone, works offline"
                false -> "Install English voice data for offline use"
                null -> "Checking…"
            },
            voiceOk == true, "Get", { Sys.openTtsInstall(ctx) },
        )
        SetupItem(
            Icons.Rounded.GpsFixed, "GPS speed-up data", "Satellite helper data for a faster first fix · under 1 MB",
            gpsDone, "Get", {
                if (hasLoc) {
                    refreshGps(ctx)
                    gpsDone = true
                } else {
                    Toasts.show("Allow location first")
                }
            },
        )
    }
}

fun packLine(st: PackState, idle: String): String = when {
    st.done -> "Downloaded · " + mb(st.bytes)
    st.running -> "Downloading · " + (st.progress * 100).toInt() + "%" + (st.error?.let { " · $it" } ?: "")
    st.queued -> "Waiting to download"
    st.error != null -> "Stopped · " + st.error
    else -> idle
}

fun mb(bytes: Long): String = if (bytes < 1_000_000) "under 1 MB" else "${bytes / 1_000_000} MB"

@SuppressLint("MissingPermission")
fun refreshGps(ctx: Context) {
    try {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "force_time_injection", null)
        lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "force_xtra_injection", null)
        lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "force_psds_injection", null)
    } catch (_: Exception) {
    }
}

/** true when an English voice that works offline is installed, false if not, null while checking. */
@Composable
fun rememberVoiceReady(): Boolean? {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    var ready by remember { mutableStateOf<Boolean?>(null) }
    DisposableEffect(tick) {
        var tts: TextToSpeech? = null
        tts = TextToSpeech(ctx.applicationContext) { status ->
            val t = tts
            ready = if (status != TextToSpeech.SUCCESS || t == null) false else try {
                val voices = t.voices
                voices != null && voices.any { v ->
                    v.locale.language == "en" && !v.isNetworkConnectionRequired &&
                        !v.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
                }
            } catch (e: Exception) {
                t.isLanguageAvailable(Locale.UK) >= TextToSpeech.LANG_AVAILABLE
            }
        }
        onDispose {
            try {
                tts?.shutdown()
            } catch (_: Exception) {
            }
        }
    }
    return ready
}
