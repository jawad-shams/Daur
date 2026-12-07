@file:OptIn(ExperimentalTextApi::class)

package com.daur.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.daur.app.R

val Orange = Color(0xFFFF5A1F)
val Blue = Color(0xFF2747FF)
val OnOrange = Color(0xFF0B0B0B)

/** Neutral-heavy palette with two vivid accents, as in the prototype. */
@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color,
    val ink: Color,
    val inv: Color,
    val muted: Color,
    val line: Color,
    val card: Color,
    val card2: Color,
    val chip: Color,
    val sheet: Color,
    val bar: Color,
    val toast: Color,
) {
    val inkHex: String get() = if (dark) "#FFFFFF" else "#0B0B0B"
}

val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFFFFFFF),
    ink = Color(0xFF0B0B0B),
    inv = Color(0xFFFFFFFF),
    muted = Color(0xFF5E5E5A),
    line = Color(0xFFE6E6E2),
    card = Color(0xFFF2F2EF),
    card2 = Color(0xFFE5E5E1),
    chip = Color(0xFFFFFFFF),
    sheet = Color(0xFFFFFFFF),
    bar = Color(0xD9FFFFFF),
    toast = Color(0xFF0B0B0B),
)

val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF0A0A0A),
    ink = Color(0xFFFFFFFF),
    inv = Color(0xFF0A0A0A),
    muted = Color(0xFFA3A3A0),
    line = Color(0xFF2A2A2A),
    card = Color(0xFF171717),
    card2 = Color(0xFF2E2E2E),
    chip = Color(0xFF232323),
    sheet = Color(0xFF141414),
    bar = Color(0xD90A0A0A),
    toast = Color(0xFFFFFFFF),
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

object Daur {
    val c: Palette
        @Composable get() = LocalPalette.current
}

@Composable
fun DaurTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPalette provides if (dark) DarkPalette else LightPalette, content = content)
}

// ---------------------------------------------------------------- type

private fun archivo(weight: Int, width: Float) = Font(
    resId = R.font.archivo,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
)

/** Archivo at normal width, for text. */
val Archivo = FontFamily(
    archivo(400, 100f),
    archivo(500, 100f),
    archivo(600, 100f),
    archivo(700, 102f),
    archivo(800, 108f),
    archivo(900, 112f),
)

/** Archivo stretched wide and heavy, for big numbers and buttons. */
val ArchivoWide = FontFamily(
    archivo(800, 116f),
    archivo(900, 122f),
)

object Type {
    fun display(size: TextUnit) = TextStyle(
        fontFamily = ArchivoWide, fontWeight = FontWeight.Black, fontSize = size,
        lineHeight = size * 0.92f, letterSpacing = (-0.03).em,
    )

    fun title(size: TextUnit = 34.sp) = TextStyle(
        fontFamily = Archivo, fontWeight = FontWeight.Black, fontSize = size,
        lineHeight = size * 1.0f, letterSpacing = (-0.02).em,
    )

    val button = TextStyle(
        fontFamily = ArchivoWide, fontWeight = FontWeight.Black, fontSize = 18.sp, letterSpacing = 0.04.em,
    )

    val label = TextStyle(
        fontFamily = Archivo, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, letterSpacing = 0.12.em,
    )

    val body = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp)
    val bodyBold = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, lineHeight = 22.sp)
    val small = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 17.sp)
    fun stat(size: TextUnit = 30.sp) = TextStyle(
        fontFamily = ArchivoWide, fontWeight = FontWeight.Black, fontSize = size,
        lineHeight = size * 1.0f, letterSpacing = (-0.02).em,
    )
}
