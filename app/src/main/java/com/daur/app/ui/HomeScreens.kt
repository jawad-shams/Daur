package com.daur.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daur.app.Graph
import com.daur.app.data.Pt
import com.daur.app.data.RunMeta
import com.daur.app.data.Settings
import com.daur.app.util.Fmt
import com.daur.app.util.Sun
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun dayStart(ms: Long): Long = Calendar.getInstance().apply {
    timeInMillis = ms
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun weekStart(ms: Long): Long = Calendar.getInstance().apply {
    firstDayOfWeek = Calendar.MONDAY
    timeInMillis = dayStart(ms)
    while (get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) add(Calendar.DAY_OF_MONTH, -1)
}.timeInMillis

private fun monthStart(ms: Long): Long = Calendar.getInstance().apply {
    timeInMillis = dayStart(ms)
    set(Calendar.DAY_OF_MONTH, 1)
}.timeInMillis

// ---------------------------------------------------------------- home

@Composable
fun HomeScreen(nav: Nav, s: Settings, night: Boolean, nowMs: Long) {
    val c = Daur.c
    val runs by Graph.store.runs.collectAsStateWithLifecycle()
    val sun = remember(nowMs / 3_600_000, s.lastLat) { Sun.times(nowMs, s.lastLat, s.lastLng) }
    val sunLine = if (night) "Sunrise " + Fmt.time(if (nowMs > sun.setMs) sun.riseMs + 86_400_000L else sun.riseMs) else "Sunset " + Fmt.time(sun.setMs)
    val hour = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
    val greet = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..20 -> "Good evening"
        else -> "Late one tonight?"
    }

    // last 7 days
    val today = dayStart(nowMs)
    val dayNames = listOf("M", "T", "W", "T", "F", "S", "S")
    val bars = (6 downTo 0).map { back ->
        val start = today - back * 86_400_000L
        val km = runs.filter { it.start >= start && it.start < start + 86_400_000L }.sumOf { it.distM } / 1000.0
        val dow = Calendar.getInstance().apply { timeInMillis = start }.get(Calendar.DAY_OF_WEEK)
        val idx = (dow + 5) % 7 // Monday = 0
        Bar(km, if (back == 0) "Today" else dayNames[idx])
    }
    val weekRuns = runs.filter { it.start >= today - 6 * 86_400_000L }
    val weekKm = weekRuns.sumOf { it.distM }
    val weekSec = weekRuns.sumOf { it.movingSec }

    val last = runs.firstOrNull()
    var lastPts by remember { mutableStateOf<List<Pt>>(emptyList()) }
    LaunchedEffect(last?.id) {
        lastPts = if (last == null) emptyList() else Graph.store.load(last.id)?.pts.orEmpty()
    }

    Box(Modifier.fillMaxSize()) {
      Column(Modifier.fillMaxSize()) {
        // sticky header with the theme switch
        Column(Modifier.fillMaxWidth().background(c.bg)) {
            StatusBarScrim(color = c.bg)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("DAUR", style = Type.display(20.sp).copy(letterSpacing = 0.04.em), color = c.ink)
                Spacer(Modifier.weight(1f))
                ThemeSwitch(s.theme) { key ->
                    Graph.prefs.update { it.copy(theme = key) }
                    Toasts.show(
                        when (key) {
                            "auto" -> if (night) "Auto · dark until sunrise" else "Auto · light until sunset, " + Fmt.time(sun.setMs)
                            "light" -> "Always light"
                            else -> "Always dark"
                        }
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(10.dp))
            Text(Fmt.dayLabel(nowMs) + " · " + sunLine, style = Type.small.copy(fontSize = 14.sp), color = c.muted, modifier = Modifier.padding(horizontal = 4.dp))
            Spacer(Modifier.height(4.dp))
            Text(greet, style = Type.title(40.sp), color = c.ink, modifier = Modifier.padding(horizontal = 4.dp))
            Spacer(Modifier.height(20.dp))

            Card {
                Label("Last 7 days")
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(Fmt.km(weekKm), style = Type.display(64.sp), color = c.ink)
                    Spacer(Modifier.width(8.dp))
                    Text("KM", style = Type.label.copy(fontSize = 15.sp), color = c.muted, modifier = Modifier.padding(bottom = 8.dp))
                }
                Text(
                    "${weekRuns.size} ${if (weekRuns.size == 1) "run" else "runs"} · ${Fmt.clock(weekSec)} moving",
                    style = Type.small.copy(fontSize = 14.sp), color = c.muted,
                )
                Spacer(Modifier.height(18.dp))
                Bars(bars, maxHeight = 76.dp, minScale = 6.5)
            }
            Spacer(Modifier.height(12.dp))

            if (last != null) {
                Card(onClick = { nav.go(Screen.Summary(last.id, fresh = false)) }) {
                    Label("Last run")
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(last.name, style = Type.bodyBold.copy(fontSize = 19.sp), color = c.ink, maxLines = 1)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                Fmt.dayLabel(last.start) + " · " + Fmt.pace(Fmt.avgPace(last.distM, last.movingSec)) + " /km",
                                style = Type.small, color = c.muted,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(Fmt.km(last.distM), style = Type.display(40.sp), color = c.ink)
                                Spacer(Modifier.width(6.dp))
                                Text("KM", style = Type.label, color = c.muted, modifier = Modifier.padding(bottom = 5.dp))
                            }
                        }
                        MiniRoute(lastPts, Modifier.size(96.dp))
                    }
                }
            } else {
                Card {
                    Label("First run")
                    Spacer(Modifier.height(8.dp))
                    Text("Tap Start run, wait for the GPS lock, and go. Your runs land here.", style = Type.body, color = c.muted)
                }
            }
            // room for the floating Start button and navigation bar
            Spacer(Modifier.navigationBarsPadding().height(188.dp))
        }
      }

        PrimaryButton(
            "Start run", { nav.go(Screen.Ready) },
            icon = DaurIcons.Play, height = 70.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 92.dp),
        )
        BottomNav(Tab.HOME, { nav.tab(it) }, Modifier.align(Alignment.BottomCenter))
    }
}

// ---------------------------------------------------------------- history

@Composable
fun HistoryScreen(nav: Nav) {
    val c = Daur.c
    val runs by Graph.store.runs.collectAsStateWithLifecycle()
    val total = runs.sumOf { it.distM }
    val totalSec = runs.sumOf { it.movingSec }
    val todayList = runs.filter { Fmt.isToday(it.start) }
    val earlier = runs.filter { !Fmt.isToday(it.start) }

    Box(Modifier.fillMaxSize()) {
      Column(Modifier.fillMaxSize()) {
        Header("History", sub = "${runs.size} ${if (runs.size == 1) "run" else "runs"}")
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = NavSpace + 16.dp)) {
            item {
                Card {
                    Label("All runs")
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(Fmt.km(total), style = Type.display(56.sp), color = c.ink)
                        Spacer(Modifier.width(8.dp))
                        Text("KM", style = Type.label.copy(fontSize = 15.sp), color = c.muted, modifier = Modifier.padding(bottom = 7.dp))
                    }
                    Text(Fmt.clock(totalSec) + " moving in total", style = Type.small.copy(fontSize = 14.sp), color = c.muted)
                }
                Spacer(Modifier.height(18.dp))
            }
            if (runs.isEmpty()) {
                item {
                    Text("No runs yet. Your first one lands here.", style = Type.body, color = c.muted, modifier = Modifier.padding(8.dp))
                }
            }
            if (todayList.isNotEmpty()) {
                item { Label("Today", Modifier.padding(start = 4.dp, bottom = 6.dp)) }
                items(todayList, key = { it.id }) { r -> RunRow(r) { nav.go(Screen.Summary(r.id, fresh = false)) } }
                item { Spacer(Modifier.height(14.dp)) }
            }
            if (earlier.isNotEmpty()) {
                item { Label("Earlier", Modifier.padding(start = 4.dp, bottom = 6.dp)) }
                items(earlier, key = { it.id }) { r -> RunRow(r) { nav.go(Screen.Summary(r.id, fresh = false)) } }
            }
            item { Spacer(Modifier.navigationBarsPadding()) }
        }
      }
        BottomNav(Tab.HISTORY, { nav.tab(it) }, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun RunRow(r: RunMeta, onClick: () -> Unit) {
    val c = Daur.c
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(r.name, style = Type.bodyBold, color = c.ink, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                Text(Fmt.dateTime(r.start), style = Type.small, color = c.muted, maxLines = 1)
                Text(
                    Fmt.clock(r.movingSec) + " · " + Fmt.pace(Fmt.avgPace(r.distM, r.movingSec)) + " /km",
                    style = Type.small, color = c.muted, maxLines = 1,
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(Fmt.km(r.distM), style = Type.stat(30.sp), color = c.ink)
                Spacer(Modifier.width(4.dp))
                Text("KM", style = Type.label, color = c.muted, modifier = Modifier.padding(bottom = 3.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
    }
}

// ---------------------------------------------------------------- stats

@Composable
fun StatsScreen(nav: Nav) {
    val c = Daur.c
    val runs by Graph.store.runs.collectAsStateWithLifecycle()
    var mode by remember { mutableStateOf("weeks") }
    val now = System.currentTimeMillis()

    val bars: List<Bar> = if (mode == "weeks") {
        val thisWeek = weekStart(now)
        val dayFmt = SimpleDateFormat("d", Locale.UK)
        val monFmt = SimpleDateFormat("MMM", Locale.UK)
        (7 downTo 0).map { back ->
            val start = Calendar.getInstance().apply { timeInMillis = thisWeek; add(Calendar.WEEK_OF_YEAR, -back) }.timeInMillis
            val end = Calendar.getInstance().apply { timeInMillis = start; add(Calendar.WEEK_OF_YEAR, 1) }.timeInMillis
            val km = runs.filter { it.start in start until end }.sumOf { it.distM } / 1000.0
            Bar(km, dayFmt.format(Date(start)), monFmt.format(Date(start)), top = if (km > 0) kmShort(km) else "")
        }
    } else {
        val thisMonth = monthStart(now)
        val monFmt = SimpleDateFormat("MMM", Locale.UK)
        (5 downTo 0).map { back ->
            val start = Calendar.getInstance().apply { timeInMillis = thisMonth; add(Calendar.MONTH, -back) }.timeInMillis
            val end = Calendar.getInstance().apply { timeInMillis = start; add(Calendar.MONTH, 1) }.timeInMillis
            val km = runs.filter { it.start in start until end }.sumOf { it.distM } / 1000.0
            Bar(km, monFmt.format(Date(start)), top = if (km > 0) kmShort(km) else "")
        }
    }
    val total = bars.sumOf { it.value }

    // streak: weeks in a row with at least one run
    var streak = 0
    run {
        var ws = weekStart(now)
        var first = true
        while (true) {
            val we = Calendar.getInstance().apply { timeInMillis = ws; add(Calendar.WEEK_OF_YEAR, 1) }.timeInMillis
            val any = runs.any { it.start in ws until we }
            if (any) streak++ else if (!first) break
            first = false
            ws = Calendar.getInstance().apply { timeInMillis = ws; add(Calendar.WEEK_OF_YEAR, -1) }.timeInMillis
            if (streak > 520) break
        }
    }

    val f1 = runs.filter { it.bestKmSec != null }.minByOrNull { it.bestKmSec!! }
    val f5 = runs.filter { it.fiveKSec != null }.minByOrNull { it.fiveKSec!! }
    val lg = runs.maxByOrNull { it.distM }
    val ms = runs.maxByOrNull { it.steps }
    fun sub(r: RunMeta?) = if (r == null) "No runs yet" else r.name + " · " + Fmt.dayLabel(r.start)

    Box(Modifier.fillMaxSize()) {
      Column(Modifier.fillMaxSize()) {
        Header("Stats") {
            Segmented(listOf("weeks" to "Weeks", "months" to "Months"), mode, { mode = it }, height = 42.dp)
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Card {
                Label(if (mode == "weeks") "Last 8 weeks" else "Last 6 months")
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(String.format(Locale.US, "%.1f", total), style = Type.display(56.sp), color = c.ink)
                    Spacer(Modifier.width(8.dp))
                    Text("KM", style = Type.label.copy(fontSize = 15.sp), color = c.muted, modifier = Modifier.padding(bottom = 7.dp))
                }
                Text(
                    String.format(Locale.US, "%.1f", total / bars.size) + " km a " + (if (mode == "weeks") "week" else "month") + " on average",
                    style = Type.small.copy(fontSize = 14.sp), color = c.muted,
                )
                Spacer(Modifier.height(18.dp))
                Bars(bars, maxHeight = 136.dp)
            }
            Spacer(Modifier.height(12.dp))
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Label("Streak")
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (streak == 0) "Run this week to start one" else "$streak ${if (streak == 1) "week" else "weeks"} in a row",
                            style = Type.bodyBold, color = c.ink,
                        )
                    }
                    Text(streak.toString(), style = Type.display(48.sp), color = if (streak > 0) Orange else c.muted)
                }
            }
            Spacer(Modifier.height(20.dp))
            Label("Records", Modifier.padding(start = 4.dp, bottom = 6.dp))
            RecordRow("Fastest 1K", f1?.bestKmSec?.let { Fmt.clock(it.toLong()) } ?: "--", sub(f1))
            RecordRow("Fastest 5K", f5?.fiveKSec?.let { Fmt.clock(it.toLong()) } ?: "--", if (f5 == null) "Run 5 km to set it" else sub(f5))
            RecordRow("Longest run", lg?.let { Fmt.km(it.distM) + " km" } ?: "--", sub(lg))
            RecordRow("Most steps", ms?.let { Fmt.thousands(it.steps) } ?: "--", sub(ms), divider = false)
            Spacer(Modifier.navigationBarsPadding().height(NavSpace))
        }
      }
        BottomNav(Tab.STATS, { nav.tab(it) }, Modifier.align(Alignment.BottomCenter))
    }
}

private fun kmShort(km: Double): String = if (km >= 10) String.format(Locale.US, "%.0f", km) else String.format(Locale.US, "%.1f", km)

@Composable
private fun RecordRow(title: String, value: String, sub: String, divider: Boolean = true) {
    val c = Daur.c
    SettingRow(title, sub, divider = divider) {
        Text(value, style = Type.stat(24.sp), color = c.ink)
    }
    if (!divider) Spacer(Modifier.height(4.dp))
}
