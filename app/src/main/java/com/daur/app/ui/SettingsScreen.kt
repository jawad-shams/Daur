package com.daur.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daur.app.BuildConfig
import com.daur.app.Graph
import com.daur.app.data.Settings
import com.daur.app.map.OfflineMaps
import com.daur.app.map.Pack
import com.daur.app.map.PackState
import com.daur.app.util.Fmt
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Spacer(Modifier.height(22.dp))
    Label(title, Modifier.padding(start = 4.dp, bottom = 4.dp))
    Card(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 4.dp), content = content)
}

@Composable
fun SmallActionButton(text: String, onClick: () -> Unit, strong: Boolean = true) {
    val c = Daur.c
    Box(
        Modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(if (strong) c.ink else c.chip)
            .then(if (strong) Modifier else Modifier.border(1.5.dp, c.line, CircleShape))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text.uppercase(), style = Type.label.copy(fontSize = 12.sp), color = if (strong) c.inv else c.ink, maxLines = 1)
    }
}

@Composable
fun SettingsScreen(nav: Nav, s: Settings, night: Boolean) {
    val c = Daur.c
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val states by OfflineMaps.states.collectAsStateWithLifecycle()
    val runs by Graph.store.runs.collectAsStateWithLifecycle()
    val tick = rememberResumeTick()
    val noLimits = remember(tick) { Sys.ignoringBattery(ctx) }
    val downloaded = states.values.count { it.done }
    val downloading = states.values.any { it.running || it.queued }

    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) scope.launch {
            try {
                val out = ctx.contentResolver.openOutputStream(uri) ?: throw IllegalStateException()
                val n = out.use { Graph.store.writeBackup(it, Graph.prefs.toJson()) }
                Graph.prefs.update { it.copy(lastBackupMs = System.currentTimeMillis()) }
                Toasts.show("Backup saved · $n ${if (n == 1) "run" else "runs"}")
            } catch (e: Exception) {
                Toasts.show("Could not save the backup")
            }
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch { restoreBackup(ctx, uri) }
    }
    val gpxAll = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) scope.launch {
            try {
                val out = ctx.contentResolver.openOutputStream(uri) ?: throw IllegalStateException()
                val n = out.use { Graph.store.writeAllGpx(it) }
                Toasts.show("Exported $n GPX ${if (n == 1) "file" else "files"}")
            } catch (e: Exception) {
                Toasts.show("Could not export")
            }
        }
    }

    fun set(block: (Settings) -> Settings) = Graph.prefs.update(block)

    Box(Modifier.fillMaxSize()) {
      Column(Modifier.fillMaxSize()) {
        Header("Profile")
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            Section("Appearance") {
                SettingRow(
                    "Theme",
                    when (s.theme) {
                        "auto" -> if (night) "Follows the sun · dark now" else "Follows the sun · light now"
                        "light" -> "Always light"
                        else -> "Always dark"
                    },
                ) {
                    Segmented(listOf("auto" to "Auto", "light" to "Light", "dark" to "Dark"), s.theme, { k -> set { it.copy(theme = k) } }, height = 40.dp)
                }
                SettingRow("Hide Android buttons", "Swipe up from the bottom edge to show them", divider = false) {
                    Toggle(s.hideNav, { v -> set { it.copy(hideNav = v) } })
                }
            }

            Section("During a run") {
                SettingRow("Auto-pause", "Stops the clock at signals") {
                    Toggle(s.autoPause, { v -> set { it.copy(autoPause = v) } })
                }
                SettingRow("Voice updates", "Spoken distance, time and pace") {
                    Segmented(listOf("0.5" to "0.5 km", "1" to "1 km", "off" to "Off"), s.cue, { k -> set { it.copy(cue = k) } }, height = 40.dp)
                }
                SettingRow("Full brightness", "Always 100% while the app is open") {
                    Toggle(s.fullBrightness, { v -> set { it.copy(fullBrightness = v) } })
                }
                SettingRow("Skip the lock screen", "Power button only turns the screen off; press it again and your run is there") {
                    Toggle(s.overLock, { v -> set { it.copy(overLock = v) } })
                }
                SettingRow("Keep screen on", "No auto-timeout mid-run", divider = false) {
                    Toggle(s.keepOn, { v -> set { it.copy(keepOn = v) } })
                }
            }

            Section("Body") {
                SettingRow("Weight", "For calories") {
                    MiniStepper(s.weightKg.toString() + " kg", { set { it.copy(weightKg = (it.weightKg - 1).coerceAtLeast(30)) } }, { set { it.copy(weightKg = (it.weightKg + 1).coerceAtMost(200)) } })
                }
                SettingRow("Height", "For the first step-length guess") {
                    MiniStepper(s.heightCm.toString() + " cm", { set { it.copy(heightCm = (it.heightCm - 1).coerceAtLeast(120)) } }, { set { it.copy(heightCm = (it.heightCm + 1).coerceAtMost(220)) } })
                }
                SettingRow(
                    "Step length",
                    if (s.learnedRuns > 0) "Learned from ${s.learnedRuns} ${if (s.learnedRuns == 1) "run" else "runs"} with good GPS"
                    else "A guess from your height until your first run",
                    divider = false,
                ) {
                    Text(String.format(Locale.US, "%.2f m", s.stepLenNow), style = Type.stat(20.sp), color = c.ink)
                }
            }

            Section("Map") {
                SettingRow("Online map", "OpenStreetMap via OpenFreeMap · all of Pakistan with signal") {}
                SettingRow(
                    "Offline maps",
                    when {
                        downloading -> "Downloading…"
                        downloaded == 0 -> "Nothing downloaded yet"
                        else -> "$downloaded ${if (downloaded == 1) "area" else "areas"} on this phone"
                    },
                    onClick = { nav.go(Screen.Maps) },
                ) { SmallActionButton("Manage", { nav.go(Screen.Maps) }) }
                SettingRow("Use offline map only", "Saves mobile data; areas you have not downloaded stay blank", divider = false) {
                    Toggle(s.offlineOnly, { v ->
                        set { it.copy(offlineOnly = v) }
                        OfflineMaps.setOfflineOnly(v)
                    })
                }
            }

            Section("Phone") {
                SettingRow("No battery limits", if (noLimits) "On · HiOS will not stop a run" else "Off · HiOS may close the app mid-run") {
                    if (!noLimits) SmallActionButton("Fix", { Sys.askNoBatteryLimits(ctx) }) else Text("ON", style = Type.label, color = c.muted)
                }
                SettingRow("Auto-start", "Phone Master › Auto-start › allow Daur", divider = false) {
                    SmallActionButton("Open", { Sys.openAutoStart(ctx) }, strong = false)
                }
            }

            Section("Backup") {
                DriveBackupRows(s)
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                SettingRow(
                    "Backup file",
                    (if (s.lastBackupMs > 0) "Last saved " + Fmt.dayLabel(s.lastBackupMs) else "Not saved yet") +
                        " · one zip with every run, to keep anywhere",
                    divider = false,
                ) {}
                Row(Modifier.padding(bottom = 14.dp)) {
                    SmallActionButton("Save file", { saveBackup.launch("daur-backup-" + Fmt.fileDate(System.currentTimeMillis()) + ".zip") }, strong = false)
                    Spacer(Modifier.width(8.dp))
                    SmallActionButton("Restore file", { restore.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }, strong = false)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                SettingRow("Export runs as GPX", "${runs.size} ${if (runs.size == 1) "run" else "runs"} · opens in Strava, Garmin and others", divider = false) {
                    SmallActionButton("Export", { gpxAll.launch("daur-gpx-" + Fmt.fileDate(System.currentTimeMillis()) + ".zip") }, strong = false)
                }
            }

            Section("About") {
                SettingRow("Replay first-launch setup", null, onClick = {
                    set { it.copy(onboarded = false) }
                    nav.reset(Screen.Welcome)
                }) {}
                SettingRow(
                    "Daur " + BuildConfig.VERSION_NAME,
                    "Map data © OpenStreetMap contributors. Map tiles by OpenFreeMap, © OpenMapTiles. Archivo typeface under the SIL Open Font License.",
                    divider = false,
                ) {}
            }
            Spacer(Modifier.navigationBarsPadding().height(NavSpace + 8.dp))
        }
      }
        BottomNav(Tab.PROFILE, { nav.tab(it) }, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun MiniStepper(text: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    val c = Daur.c
    Row(verticalAlignment = Alignment.CenterVertically) {
        SmallActionButton("−", onMinus, strong = false)
        Text(text, style = Type.bodyBold, color = c.ink, modifier = Modifier.padding(horizontal = 10.dp))
        SmallActionButton("+", onPlus, strong = false)
    }
}

// ---------------------------------------------------------------- offline maps

@Composable
fun MapsScreen(nav: Nav, s: Settings) {
    val c = Daur.c
    val states by OfflineMaps.states.collectAsStateWithLifecycle()
    val here = remember(s.lastLat, s.lastLng) { OfflineMaps.aroundMe(s.lastLat, s.lastLng) }
    val total = states.values.sumOf { it.bytes }

    Column(Modifier.fillMaxSize()) {
        Header("Offline maps", onBack = { nav.back() }, sub = if (total > 0) mb(total) + " on this phone" else null)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Text(
                "Download on Wi-Fi. With a download, the map works with no signal at all. Without one, the map still loads anywhere in Pakistan when you have data, and keeps what you have seen.",
                style = Type.body, color = c.muted, modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(16.dp))
            Label("Country", Modifier.padding(start = 4.dp, bottom = 6.dp))
            PackRow(OfflineMaps.PAKISTAN, states[OfflineMaps.PAKISTAN.id], "Main roads and towns · about 15 MB")
            Spacer(Modifier.height(16.dp))
            Label("Where you run", Modifier.padding(start = 4.dp, bottom = 6.dp))
            PackRow(here, states[here.id], "Around " + String.format(Locale.US, "%.3f, %.3f", s.lastLat, s.lastLng) + " · about 10 MB")
            Spacer(Modifier.height(16.dp))
            Label("Cities · full street detail", Modifier.padding(start = 4.dp, bottom = 6.dp))
            OfflineMaps.CITIES.forEach { p -> PackRow(p, states[p.id], "Every street and park") }
        }
    }
}

@Composable
private fun PackRow(p: Pack, st: PackState?, idle: String) {
    val c = Daur.c
    val state = st ?: PackState()
    Card(padding = androidx.compose.foundation.layout.PaddingValues(16.dp), modifier = Modifier.padding(bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.name, style = Type.bodyBold, color = c.ink)
                Spacer(Modifier.height(2.dp))
                Text(packLine(state, idle), style = Type.small, color = c.muted)
            }
            Spacer(Modifier.width(10.dp))
            when {
                state.running || state.queued -> Text((state.progress * 100).toInt().toString() + "%", style = Type.stat(18.sp), color = c.ink)
                state.done -> SmallActionButton("Delete", { OfflineMaps.delete(p) }, strong = false)
                else -> SmallActionButton("Download", { OfflineMaps.download(p) })
            }
        }
        if (state.running || state.queued) {
            Spacer(Modifier.height(10.dp))
            ProgressLine(state.progress, Modifier.fillMaxWidth())
        }
    }
}
