package com.daur.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Daur's own icon set, drawn on a 24 grid with heavy round strokes (same as the prototype).
 * Use with Material's Icon(): the tint recolours every stroke and fill.
 */
object DaurIcons {
    private class P(val d: String, val fill: Boolean = false)

    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    private fun rect(x: Float, y: Float, w: Float, h: Float, rx: Float) =
        "M${x + rx} ${y}h${w - 2 * rx}a$rx $rx 0 0 1 $rx ${rx}v${h - 2 * rx}a$rx $rx 0 0 1 ${-rx} ${rx}" +
            "h${-(w - 2 * rx)}a$rx $rx 0 0 1 ${-rx} ${-rx}v${-(h - 2 * rx)}a$rx $rx 0 0 1 $rx ${-rx}z"

    private fun icon(name: String, stroke: Float, vararg parts: P): ImageVector {
        val b = ImageVector.Builder(
            name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
        )
        for (p in parts) {
            b.addPath(
                pathData = addPathNodes(p.d),
                fill = if (p.fill) SolidColor(Color.Black) else null,
                stroke = if (p.fill) null else SolidColor(Color.Black),
                strokeLineWidth = stroke,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    private fun s(d: String) = P(d)
    private fun f(d: String) = P(d, fill = true)

    // navigation
    val Home = icon("home", 2.4f, s("M3.5 10.5L12 3.5l8.5 7v10h-17z"), s("M9.5 20.5v-6h5v6"))
    val History = icon("history", 2.4f, s("M9 6h11.5M9 12h11.5M9 18h11.5M4 6h.5M4 12h.5M4 18h.5"))
    val Stats = icon("stats", 2.4f, s("M4 20.5h16.5M7 16.5V11M12 16.5V5.5M17 16.5V8.5"))
    val Profile = icon("profile", 2.4f, s(circle(12f, 8f, 4f)), s("M4.5 20.5a7.5 7.5 0 0 1 15 0"))

    // arrows and marks
    val Back = icon("back", 2.6f, s("M15 5l-7 7 7 7"))
    val Forward = icon("forward", 2.6f, s("M4 12h15M13 6l6 6-6 6"))
    val UpRight = icon("upright", 2.6f, s("M7 17L17 7M8 7h9v9"))
    val Check = icon("check", 3f, s("M4.5 12.5l5 5L19.5 7"))
    val Minus = icon("minus", 2.8f, s("M5 12h14"))
    val Plus = icon("plus", 2.8f, s("M12 5v14M5 12h14"))

    // setup and settings
    val Pin = icon("pin", 2.4f, s("M12 21s7-6.2 7-11.5a7 7 0 0 0-14 0C5 14.8 12 21 12 21z"), s(circle(12f, 9.5f, 2.5f)))
    val Steps = icon(
        "steps", 2.4f,
        s("M8.5 3.5c1.9 0 3 2 3 4.6 0 2.4-1.2 4.4-3 4.4s-3-2-3-4.4c0-2.6 1.1-4.6 3-4.6zM6 15.5h5M15.5 8.5c1.9 0 3 2 3 4.6 0 2.4-1.2 4.4-3 4.4s-3-2-3-4.4c0-2.6 1.1-4.6 3-4.6zM13 20.5h5"),
    )
    val Bell = icon("bell", 2.4f, s("M6 9a6 6 0 0 1 12 0c0 6 2.5 7.5 2.5 7.5h-17S6 15 6 9z"), s("M10 20a2 2 0 0 0 4 0"))
    val Power = icon("power", 2.4f, s("M12 3v8"), s("M6.6 6.6a7.5 7.5 0 1 0 10.8 0"))
    val Battery = icon("battery", 2.4f, s(rect(2.5f, 7f, 17f, 10f, 2.5f)), s("M22 10.5v3M6 10.5v3M9.5 10.5v3"))
    val Lock = icon("lock", 2.4f, s(rect(5f, 10.5f, 14f, 10f, 2.5f)), s("M8.5 10.5V7.5a3.5 3.5 0 0 1 7 0v3"))
    val Layers = icon("layers", 2.4f, s("M12 3l9 5-9 5-9-5 9-5z"), s("M3 13l9 5 9-5"))
    val Map = icon("map", 2.4f, s("M9 4.5L3.5 6.5v13l5.5-2 6 2 5.5-2v-13l-5.5 2-6-2z"), s("M9 4.5v13M15 6.5v13"))
    val Voice = icon("voice", 2.4f, s("M4 9.5v5h3.5L12 18.5v-13L7.5 9.5H4z"), s("M15.5 9a4.2 4.2 0 0 1 0 6M18.5 6.5a8 8 0 0 1 0 11"))
    val Target = icon("target", 2.4f, s(circle(12f, 12f, 7f)), s(circle(12f, 12f, 2.2f)), s("M12 2v3M12 19v3M2 12h3M19 12h3"))
    val Download = icon("download", 2.6f, s("M12 3.5v11M7 10l5 5 5-5M4.5 20h15"))
    val Share = icon("share", 2.4f, s("M12 15V3.5M7.5 8L12 3.5 16.5 8"), s("M5 12.5v7h14v-7"))
    val Trophy = icon(
        "trophy", 2.4f,
        s("M8 4h8v5.5a4 4 0 0 1-8 0V4z"),
        s("M8 6H4.5v1a3.5 3.5 0 0 0 3.5 3.5M16 6h3.5v1a3.5 3.5 0 0 1-3.5 3.5M12 13.5v3.5M8.5 20.5h7M9.5 17h5"),
    )
    val Trash = icon("trash", 2.4f, s("M4.5 7h15M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13"))
    val Cloud = icon(
        "cloud", 2.4f,
        s("M7.5 18.5h9.5a4 4 0 0 0 .5-7.97 6 6 0 0 0-11.6 1.47A3.5 3.5 0 0 0 7.5 18.5z"),
        s("M12 16v-5M9.7 13.2L12 11l2.3 2.2"),
    )
    val Restore = icon("restore", 2.4f, s("M4.5 12a7.5 7.5 0 1 0 2.2-5.3"), s("M4.5 4.5v4h4"), s("M12 8v4.5l3 2"))

    // theme switch
    val ThemeAuto = icon("auto", 2.4f, s(circle(12f, 12f, 8.5f)), f("M12 3.5a8.5 8.5 0 0 1 0 17z"))
    val Sun = icon(
        "sun", 2.4f, s(circle(12f, 12f, 4f)),
        s("M12 2.5v2M12 19.5v2M4.6 4.6l1.4 1.4M18 18l1.4 1.4M2.5 12h2M19.5 12h2M4.6 19.4L6 18M18 6l1.4-1.4"),
    )
    val Moon = icon("moon", 2.4f, s("M20 14.2A8 8 0 0 1 9.8 4 8.2 8.2 0 1 0 20 14.2z"))

    // run controls (solid)
    val Play = icon("play", 0f, f("M7 4.8v14.4c0 .8.9 1.3 1.6.9l11.3-7.2c.6-.4.6-1.3 0-1.7L8.6 4c-.7-.5-1.6 0-1.6.8z"))
    val Pause = icon("pause", 0f, f(rect(6f, 4.5f, 4.2f, 15f, 1.3f)), f(rect(13.8f, 4.5f, 4.2f, 15f, 1.3f)))

    /**
     * The Daur mark in full colour (not for tinting): a running-track "D" with the runner
     * on the bend. Same drawing as the launcher icon.
     */
    val Brand: ImageVector = ImageVector.Builder(
        name = "brand", defaultWidth = 72.dp, defaultHeight = 72.dp, viewportWidth = 72f, viewportHeight = 72f,
    ).apply {
        // tile
        addPath(pathData = addPathNodes(rect(0f, 0f, 72f, 72f, 22f)), fill = SolidColor(Color(0xFFFF5A1F)))
        // track (launcher geometry shifted by -18 so the 72 grid shows the visible area)
        addPath(
            pathData = addPathNodes("M23 19H32A17 17 0 0 1 32 53H23Z"),
            stroke = SolidColor(Color(0xFF0B0B0B)), strokeLineWidth = 9.5f,
            strokeLineJoin = StrokeJoin.Round,
        )
        addPath(
            pathData = addPathNodes(circle(43.375f, 23.367f, 6.6f)),
            fill = SolidColor(Color.White), stroke = SolidColor(Color(0xFF0B0B0B)), strokeLineWidth = 3f,
        )
    }.build()
}
