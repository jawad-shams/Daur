package com.daur.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daur.app.Graph
import com.daur.app.data.Run
import com.daur.app.data.Settings
import com.daur.app.map.Geo
import com.daur.app.map.MapBox
import com.daur.app.map.rememberMapCtl
import com.daur.app.util.Fmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SummaryScreen(nav: Nav, id: String, fresh: Boolean, s: Settings) {
    val c = Daur.c
    var run by remember(id) { mutableStateOf(Graph.lastFinished?.takeIf { it.id == id }) }
    var missing by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        if (run == null) {
            val r = Graph.store.load(id)
            if (r == null) missing = true else run = r
        }
    }

    val r = run
    if (r == null) {
        Column(Modifier.fillMaxSize()) {
            Header("Run", onBack = { nav.back() })
            Text(if (missing) "This run could not be opened." else "Opening…", style = Type.body, color = c.muted, modifier = Modifier.padding(24.dp))
        }
        return
    }
    SummaryContent(nav, r, fresh, s) { updated -> run = updated }
}

@Composable
private fun SummaryContent(nav: Nav, r: Run, fresh: Boolean, s: Settings, onChange: (Run) -> Unit) {
    val c = Daur.c
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var name by remember(r.id) { mutableStateOf(r.name) }
    var effort by remember(r.id) { mutableIntStateOf(r.effort) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleted by remember { mutableStateOf(false) }

    fun persist() {
        val clean = name.trim().ifEmpty { Fmt.runName(r.start) }
        if (clean != r.name || effort != r.effort) {
            val next = r.copy(name = clean, effort = effort)
            Graph.store.saveAsync(next)
            onChange(next)
        }
    }

    // Keep name and effort edits when leaving the screen, however you leave it.
    DisposableEffect(r.id) {
        onDispose { if (!deleted) persist() }
    }

    val gpx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) { uri: Uri? ->
        if (uri != null) scope.launch {
            val ok = try {
                ctx.contentResolver.openOutputStream(uri)?.let { Graph.store.writeGpx(r.id, it) } ?: false
            } catch (e: Exception) {
                false
            }
            Toasts.show(if (ok) "GPX saved" else "Could not save the GPX file")
        }
    }

    val map = rememberMapCtl(interactive = false)
    val density = LocalDensity.current
    LaunchedEffect(c.dark) { map.setDark(c.dark) }
    LaunchedEffect(r.id, c.dark) {
        val json = withContext(Dispatchers.Default) { Geo.paceRoute(r.pts, c.inkHex) }
        map.setRoute(json)
        val first = r.pts.firstOrNull()
        val last = r.pts.lastOrNull()
        map.setMarks(
            listOfNotNull(
                first?.let { Geo.Mark(it.la, it.lo, c.inkHex) },
                last?.let { Geo.Mark(it.la, it.lo, Geo.ORANGE) },
            )
        )
        if (r.pts.size >= 2) {
            with(density) { map.fit(r.pts, 28.dp.roundToPx(), 28.dp.roundToPx(), 28.dp.roundToPx(), 28.dp.roundToPx()) }
        } else if (first != null) {
            map.moveTo(first.la, first.lo, 15.0)
        } else {
            map.moveTo(s.lastLat, s.lastLng, 13.0)
        }
    }

    val avg = Fmt.avgPace(r.distM, r.movingSec)
    val cadence = if (r.movingSec > 30) (r.steps / (r.movingSec / 60.0)).roundToInt() else 0
    val best = r.splits.minOfOrNull { it.sec }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Header(
                if (fresh) "Run complete" else r.name,
                onBack = if (fresh) null else ({ nav.back() }),
                sub = Fmt.dateTime(r.start),
            )
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                if (fresh) {
                    Label("Name this run")
                    Spacer(Modifier.height(8.dp))
                    BasicTextField(
                        value = name,
                        onValueChange = { name = it.take(60) },
                        singleLine = true,
                        textStyle = Type.bodyBold.copy(fontSize = 22.sp, color = c.ink),
                        cursorBrush = SolidColor(c.ink),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(c.card)
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                }

                // map
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .border(1.5.dp, c.line, RoundedCornerShape(28.dp))
                ) {
                    MapBox(map, Modifier.fillMaxSize())
                    Text(
                        "© OpenStreetMap · OpenFreeMap",
                        style = Type.small.copy(fontSize = 10.sp),
                        color = c.muted,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(c.sheet.copy(alpha = 0.85f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    LegendDot(Blue, "Faster")
                    LegendDot(c.ink, "Steady")
                    LegendDot(Orange, "Slower")
                }
                Spacer(Modifier.height(20.dp))

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(Fmt.km(r.distM), style = Type.display(96.sp), color = c.ink)
                    Spacer(Modifier.width(8.dp))
                    Text("KM", style = Type.label.copy(fontSize = 16.sp), color = c.muted, modifier = Modifier.padding(bottom = 12.dp))
                }
                Spacer(Modifier.height(10.dp))
                Row {
                    Stat("Time", Fmt.clock(r.movingSec), Modifier.weight(1f), size = 34)
                    Stat("Avg pace", Fmt.pace(avg), Modifier.weight(1f), unit = "/km", size = 34)
                }
                Spacer(Modifier.height(18.dp))
                Card {
                    Row {
                        Stat("Steps", Fmt.thousands(r.steps), Modifier.weight(1f), size = 24)
                        Stat("Cadence", if (cadence > 0) cadence.toString() else "--", Modifier.weight(1f), unit = "spm", size = 24)
                    }
                    Spacer(Modifier.height(16.dp))
                    Row {
                        Stat("Calories", r.kcal.toString(), Modifier.weight(1f), unit = "kcal est.", size = 24)
                        Stat("Best km", best?.let { Fmt.clock(it.toLong()) } ?: "--", Modifier.weight(1f), size = 24)
                    }
                }
                if (r.stepM >= 50) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        String.format(Locale.US, "%.2f km", r.stepM / 1000) + " was counted from your steps where GPS was weak.",
                        style = Type.small, color = c.muted, modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                if (r.elapsedSec - r.movingSec >= 60) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Stopped for " + Fmt.duration(r.elapsedSec - r.movingSec) + " (not counted in your time).",
                        style = Type.small, color = c.muted, modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }

                Spacer(Modifier.height(24.dp))
                Label("Splits · time per km", Modifier.padding(start = 4.dp))
                Spacer(Modifier.height(8.dp))
                if (r.splits.isEmpty()) {
                    Text("Run a full kilometre to see splits.", style = Type.body, color = c.muted, modifier = Modifier.padding(4.dp))
                } else {
                    val slowest = r.splits.maxOf { it.sec }.coerceAtLeast(1)
                    r.splits.forEach { sp ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${sp.km}", style = Type.bodyBold, color = c.muted, modifier = Modifier.width(36.dp))
                            Box(Modifier.weight(1f).height(12.dp)) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(sp.sec.toFloat() / slowest)
                                        .height(12.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (sp.sec == best) Blue else c.ink)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(Fmt.clock(sp.sec.toLong()), style = Type.stat(20.sp), color = c.ink, modifier = Modifier.width(70.dp))
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
                Label("Effort", Modifier.padding(start = 4.dp))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in 1..5) {
                        val on = effort == n
                        Box(
                            Modifier
                                .weight(1f)
                                .height(52.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (on) c.ink else c.chip)
                                .border(1.5.dp, if (on) c.ink else c.line, RoundedCornerShape(16.dp))
                                .clickable(role = Role.RadioButton) { effort = if (effort == n) 0 else n },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(n.toString(), style = Type.stat(22.sp), color = if (on) c.inv else c.ink)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    listOf("Tap a number", "Very easy", "Easy", "Steady", "Hard", "All out")[effort.coerceIn(0, 5)],
                    style = Type.small, color = c.muted, modifier = Modifier.padding(start = 4.dp),
                )

                Spacer(Modifier.height(24.dp))
                SecondaryButton(
                    "Export GPX", { gpx.launch("daur_" + Fmt.fileDate(r.start) + ".gpx") },
                    icon = Icons.Rounded.FileDownload, modifier = Modifier.fillMaxWidth(),
                )
                TextLink("Delete run", { confirmDelete = true }, modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(12.dp))
            }
            if (fresh) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(c.bg)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    PrimaryButton("Save run", {
                        Graph.forgetLastFinished(r.id)
                        nav.reset(Screen.Home)
                        Toasts.show("Run saved")
                    }, icon = Icons.Rounded.Check)
                }
            }
        }

        if (confirmDelete) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f))
                    .clickable { confirmDelete = false },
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
                    Text("Delete\nthis run?", style = Type.title(36.sp), color = c.ink)
                    Spacer(Modifier.height(10.dp))
                    Text(Fmt.km(r.distM) + " km on " + Fmt.dayLabel(r.start) + " will be deleted. This can't be undone.", style = Type.body, color = c.muted)
                    Spacer(Modifier.height(20.dp))
                    PrimaryButton("Keep run", { confirmDelete = false }, height = 64.dp)
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton("Delete", {
                        confirmDelete = false
                        deleted = true
                        Graph.store.delete(r.id)
                        Graph.forgetLastFinished(r.id)
                        nav.reset(Screen.Home)
                        Toasts.show("Run deleted")
                    }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
