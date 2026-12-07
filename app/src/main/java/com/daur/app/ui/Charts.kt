package com.daur.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daur.app.data.Pt
import kotlin.math.cos
import kotlin.math.max

data class Bar(val value: Double, val label: String, val sub: String = "", val top: String = "")

/** Simple bar chart built from boxes: the last bar is orange, empty bars are short grey stubs. */
@Composable
fun Bars(bars: List<Bar>, modifier: Modifier = Modifier, maxHeight: Dp = 120.dp, highlightLast: Boolean = true, minScale: Double = 1.0) {
    val c = Daur.c
    val maxV = max(minScale, bars.maxOfOrNull { it.value } ?: 0.0)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        bars.forEachIndexed { i, b ->
            val last = highlightLast && i == bars.size - 1
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (b.top.isNotEmpty()) {
                    Text(b.top, style = Type.small.copy(fontSize = 11.sp, fontWeight = FontWeight.ExtraBold), color = if (b.value > 0) c.ink else c.muted, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                }
                val h = if (b.value > 0) max(10.0, b.value / maxV * maxHeight.value).dp else 6.dp
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(h)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (b.value <= 0) c.card2 else if (last) Orange else c.ink)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    b.label, style = Type.small.copy(fontSize = 12.sp, fontWeight = if (last) FontWeight.Black else FontWeight.Bold),
                    color = if (last) c.ink else c.muted, maxLines = 1, textAlign = TextAlign.Center,
                )
                if (b.sub.isNotEmpty()) Text(b.sub, style = Type.small.copy(fontSize = 11.sp), color = c.muted, maxLines = 1)
            }
        }
    }
}

/** The route drawn as a small shape (home screen "last run" card). */
@Composable
fun MiniRoute(pts: List<Pt>, modifier: Modifier = Modifier, color: Color = Daur.c.ink) {
    Canvas(modifier) {
        if (pts.size < 2) return@Canvas
        var n = -90.0
        var s = 90.0
        var e = -180.0
        var w = 180.0
        for (p in pts) {
            n = max(n, p.la); s = minOf(s, p.la); e = max(e, p.lo); w = minOf(w, p.lo)
        }
        val k = cos(Math.toRadians((n + s) / 2))
        val spanX = max((e - w) * k, 1e-6)
        val spanY = max(n - s, 1e-6)
        val pad = 6.dp.toPx()
        val scale = minOf((size.width - pad * 2) / spanX, (size.height - pad * 2) / spanY)
        val offX = (size.width - spanX * scale) / 2
        val offY = (size.height - spanY * scale) / 2
        fun pos(p: Pt) = Offset((offX + (p.lo - w) * k * scale).toFloat(), (offY + (n - p.la) * scale).toFloat())
        val path = Path()
        var lastSeg = -1
        for (p in pts) {
            val o = pos(p)
            if (p.s != lastSeg) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
            lastSeg = p.s
        }
        drawPath(path, color, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val end = pos(pts.last())
        drawCircle(Orange, radius = 6.dp.toPx(), center = end)
    }
}

/** Thin progress bar (goal on the run screen). */
@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier) {
    val c = Daur.c
    Box(
        modifier
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(c.card2)
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Orange)
        )
    }
}

@Composable
fun LegendDot(color: Color, text: String) {
    val c = Daur.c
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(18.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(text, style = Type.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), color = c.muted)
    }
}
