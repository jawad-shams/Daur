package com.daur.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- buttons

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 68.dp,
    enabled: Boolean = true,
    color: Color = Orange,
    textColor: Color = OnOrange,
) {
    val c = Daur.c
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(if (enabled) color else c.card2)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (enabled) textColor else c.muted
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(12.dp))
        }
        Text(text.uppercase(), style = Type.button.copy(fontSize = if (height >= 70.dp) 21.sp else 18.sp), color = fg, maxLines = 1)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 60.dp,
) {
    val c = Daur.c
    Row(
        modifier = modifier
            .height(height)
            .clip(CircleShape)
            .background(c.chip)
            .border(1.5.dp, c.line, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = c.ink, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text.uppercase(), style = Type.button.copy(fontSize = 16.sp), color = c.ink, maxLines = 1)
    }
}

@Composable
fun TextLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Daur.c.muted) {
    Text(
        text,
        style = Type.body.copy(fontSize = 15.sp),
        color = color,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    )
}

/** Press and hold for [holdMs] to confirm (finish a run, unlock the screen). */
@Composable
fun HoldButton(
    text: String,
    holdingText: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    strong: Boolean = false,
    holdMs: Int = 1200,
    height: Dp = 64.dp,
) {
    val c = Daur.c
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var holding by remember { mutableStateOf(false) }
    val done by rememberUpdatedState(onDone)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(if (strong) c.ink else c.chip)
            .then(if (strong) Modifier else Modifier.border(1.5.dp, c.line, CircleShape))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    holding = true
                    val job = scope.launch {
                        progress.snapTo(0f)
                        progress.animateTo(1f, tween(holdMs, easing = LinearEasing))
                        holding = false
                        done()
                    }
                    tryAwaitRelease()
                    if (job.isActive) {
                        job.cancel()
                        holding = false
                        scope.launch { progress.animateTo(0f, tween(200)) }
                    }
                })
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.value)
                .background(Orange)
        )
        Text(
            (if (holding) holdingText else text).uppercase(),
            style = Type.button.copy(fontSize = 17.sp),
            color = if (strong) (if (progress.value > 0.5f) OnOrange else c.inv) else c.ink,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun RoundIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    bg: Color = Daur.c.chip,
    fg: Color = Daur.c.ink,
    bordered: Boolean = true,
) {
    val c = Daur.c
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .then(if (bordered) Modifier.border(1.5.dp, c.line, CircleShape) else Modifier)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = fg, modifier = Modifier.size(size * 0.46f))
    }
}

// ---------------------------------------------------------------- surfaces

@Composable
fun Card(
    modifier: Modifier = Modifier,
    color: Color = Daur.c.card,
    padding: PaddingValues = PaddingValues(20.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(color)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = Daur.c.muted) {
    Text(text.uppercase(), style = Type.label, color = color, modifier = modifier, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Pill(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text.uppercase(), style = Type.label, color = fg, maxLines = 1)
    }
}

/** Big number with a small unit and label above. */
@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier, unit: String? = null, size: Int = 30) {
    val c = Daur.c
    Column(modifier) {
        Label(label)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = Type.stat(size.sp), color = c.ink, maxLines = 1)
            if (unit != null) {
                Spacer(Modifier.width(5.dp))
                Text(unit, style = Type.small.copy(fontSize = 14.sp), color = c.muted, modifier = Modifier.padding(bottom = 3.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- inputs

@Composable
fun Toggle(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val c = Daur.c
    val x by animateDpAsState(if (checked) 26.dp else 4.dp, label = "knob")
    Box(
        modifier
            .size(width = 58.dp, height = 34.dp)
            .clip(CircleShape)
            .background(if (checked) Orange else c.card2)
            .clickable(role = Role.Switch) { onChange(!checked) },
    ) {
        Box(
            Modifier
                .offset(x = x, y = 4.dp)
                .size(26.dp)
                .clip(CircleShape)
                .background(if (checked) OnOrange else c.chip)
        )
    }
}

/** A row of choices in a pill (Auto / Light / Dark, Weeks / Months, 0.5 km / 1 km / Off). */
@Composable
fun Segmented(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    fill: Boolean = false,
) {
    val c = Daur.c
    Row(
        modifier
            .height(height)
            .clip(CircleShape)
            .background(c.card)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { (key, text) ->
            val on = key == selected
            Box(
                (if (fill) Modifier.weight(1f) else Modifier)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(if (on) c.ink else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(key) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text, style = Type.label.copy(fontSize = 13.sp, letterSpacing = 0.04.sp), color = if (on) c.inv else c.muted, maxLines = 1)
            }
        }
    }
}

/** Number with − and + buttons (weight, height). */
@Composable
fun Stepper(value: Int, unit: String, onChange: (Int) -> Unit, min: Int, max: Int, modifier: Modifier = Modifier) {
    val c = Daur.c
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        StepBtn("−") { onChange((value - 1).coerceAtLeast(min)) }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
            Text(value.toString(), style = Type.stat(44.sp), color = c.ink)
            Spacer(Modifier.width(6.dp))
            Text(unit, style = Type.bodyBold, color = c.muted, modifier = Modifier.padding(bottom = 6.dp))
        }
        StepBtn("+") { onChange((value + 1).coerceAtMost(max)) }
    }
}

@Composable
private fun StepBtn(sign: String, onClick: () -> Unit) {
    val c = Daur.c
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(c.chip)
            .border(1.5.dp, c.line, CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(sign, style = Type.stat(28.sp), color = c.ink)
    }
}

/** A settings row: title, optional line under it, and something on the right. */
@Composable
fun SettingRow(
    title: String,
    sub: String? = null,
    onClick: (() -> Unit)? = null,
    divider: Boolean = true,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = Daur.c
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = Type.bodyBold, color = c.ink)
                if (sub != null) {
                    Spacer(Modifier.height(3.dp))
                    Text(sub, style = Type.small, color = c.muted)
                }
            }
            Spacer(Modifier.width(12.dp))
            trailing()
        }
        if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
    }
}

// ---------------------------------------------------------------- bars

/** Translucent strip under the Android status bar so its icons stay readable over any content. */
@Composable
fun StatusBarScrim(modifier: Modifier = Modifier, color: Color = Daur.c.bar) {
    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .background(color)
    )
}

/** Sticky screen header: optional back button, big title, something on the right. */
@Composable
fun Header(
    title: String,
    onBack: (() -> Unit)? = null,
    sub: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = Daur.c
    Column(
        Modifier
            .fillMaxWidth()
            .background(c.bg)
    ) {
        StatusBarScrim(color = c.bg)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                RoundIconButton(DaurIcons.Back, "Back", onBack, size = 48.dp)
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = Type.title(if (onBack != null) 28.sp else 36.sp), color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (sub != null) Text(sub, style = Type.small, color = c.muted, maxLines = 1)
            }
            trailing()
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
    }
}

enum class Tab { HOME, HISTORY, STATS, PROFILE }

/** Room the floating navigation bar takes at the bottom of a tab screen (12 + 70 + 12). */
val NavSpace = 94.dp

/**
 * Floating navigation bar, as in the design: four equal tabs, each an icon over a small
 * uppercase label; the current tab is a filled ink pill. Place it at the bottom of a Box,
 * on top of the screen's content.
 */
@Composable
fun BottomNav(current: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val c = Daur.c
    val items = listOf(
        Triple(Tab.HOME, DaurIcons.Home, "Home"),
        Triple(Tab.HISTORY, DaurIcons.History, "History"),
        Triple(Tab.STATS, DaurIcons.Stats, "Stats"),
        Triple(Tab.PROFILE, DaurIcons.Profile, "Profile"),
    )
    val shape = RoundedCornerShape(32.dp)
    Row(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
            .height(70.dp)
            .clip(shape)
            .background(c.sheet)
            .border(1.dp, c.line, shape)
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEach { (tab, icon, text) ->
            val on = tab == current
            val fg = if (on) c.inv else c.muted
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(27.dp))
                    .background(if (on) c.ink else Color.Transparent)
                    .clickable(role = Role.Tab, onClickLabel = text) { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            ) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
                Text(
                    text.uppercase(),
                    style = Type.label.copy(fontSize = 10.sp, letterSpacing = 0.08.em),
                    color = fg,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Auto / light / dark as three icon buttons in a capsule (home header). */
@Composable
fun ThemeSwitch(selected: String, onSelect: (String) -> Unit) {
    val c = Daur.c
    val items = listOf(
        Triple("auto", DaurIcons.ThemeAuto, "Auto, follows sunrise and sunset"),
        Triple("light", DaurIcons.Sun, "Always light"),
        Triple("dark", DaurIcons.Moon, "Always dark"),
    )
    Row(
        Modifier
            .clip(CircleShape)
            .background(c.chip)
            .border(1.dp, c.line, CircleShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items.forEach { (key, icon, label) ->
            val on = key == selected
            Box(
                Modifier
                    .size(width = 46.dp, height = 44.dp)
                    .clip(CircleShape)
                    .background(if (on) c.ink else Color.Transparent)
                    .clickable(role = Role.RadioButton, onClickLabel = label) { onSelect(key) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = label, tint = if (on) c.inv else c.muted, modifier = Modifier.size(22.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- toast

object Toasts {
    private val _text = MutableStateFlow<String?>(null)
    val text = _text.asStateFlow()
    private var n = 0
    fun show(t: String) {
        n++
        _text.value = "$n\u0000$t"
    }

    fun clear() {
        _text.value = null
    }
}

@Composable
fun BoxScope.ToastHost(raw: String?) {
    var shown by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(raw) {
        if (raw != null) {
            shown = raw.substringAfter('\u0000')
            delay(2600)
            shown = null
            Toasts.clear()
        }
    }
    AnimatedVisibility(
        visible = shown != null,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = 100.dp, start = 24.dp, end = 24.dp),
    ) {
        val c = Daur.c
        Text(
            shown ?: "",
            style = Type.body.copy(fontSize = 15.sp),
            color = c.inv,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(c.toast)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        )
    }
}
