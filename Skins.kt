package com.pametnidom

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val Warn = Color(0xFFF5A524)

data class Skin(
    val id: String,
    val name: String,
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val fg: Color,
    val muted: Color,
    val line: Color,
    val accent: Color,
    val accentInk: Color,
    val time: Color,
    val radius: Dp,
    val font: FontFamily = FontFamily.Default,
    val glass: Boolean = false,
    val scanlines: Boolean = false,
    val swatch: Color,
) {
    val shape: Shape get() = if (radius == 0.dp) RectangleShape else RoundedCornerShape(radius)
    val pill: Shape get() = if (radius == 0.dp) RectangleShape else RoundedCornerShape(50)
}

val SKINS = listOf(
    Skin(
        id = "ponoc", name = "Ponoć", dark = true,
        bg = Color(0xFF0E1318), surface = Color(0xFF161D25), surface2 = Color(0xFF1E2731),
        fg = Color(0xFFE9EEF3), muted = Color(0xFF92A0AE), line = Color(0xFF26313C),
        accent = Color(0xFF5FD0BF), accentInk = Color(0xFF06211D), time = Color(0xFFE9EEF3),
        radius = 18.dp, swatch = Color(0xFF5FD0BF),
    ),
    Skin(
        id = "dan", name = "Dan", dark = false,
        bg = Color(0xFFEEF1EE), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFE4EAE6),
        fg = Color(0xFF16201B), muted = Color(0xFF5D6B63), line = Color(0xFFD3DBD5),
        accent = Color(0xFF17805E), accentInk = Color(0xFFFFFFFF), time = Color(0xFF16201B),
        radius = 16.dp, swatch = Color(0xFF17805E),
    ),
    Skin(
        id = "neon", name = "Neon", dark = true,
        bg = Color(0xFF07060F), surface = Color(0xFF100D20), surface2 = Color(0xFF1B1637),
        fg = Color(0xFFF3EEFF), muted = Color(0xFFA197CC), line = Color(0xFF2F2760),
        accent = Color(0xFFFF3FD8), accentInk = Color(0xFF14001B), time = Color(0xFF19F0FF),
        radius = 8.dp, swatch = Color(0xFFFF3FD8),
    ),
    Skin(
        id = "papir", name = "Papir", dark = false,
        bg = Color(0xFFFFFFFF), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFEFEFEF),
        fg = Color(0xFF111111), muted = Color(0xFF545454), line = Color(0xFF111111),
        accent = Color(0xFF111111), accentInk = Color(0xFFFFFFFF), time = Color(0xFF111111),
        radius = 0.dp, swatch = Color(0xFF111111),
    ),
    Skin(
        id = "retro", name = "Retro", dark = true,
        bg = Color(0xFF090803), surface = Color(0xFF110E04), surface2 = Color(0xFF1D1807),
        fg = Color(0xFFFFB000), muted = Color(0xFFB88000), line = Color(0xFF5C4100),
        accent = Color(0xFFFFB000), accentInk = Color(0xFF090803), time = Color(0xFFFFB000),
        radius = 0.dp, font = FontFamily.Monospace, scanlines = true, swatch = Color(0xFFFFB000),
    ),
    Skin(
        id = "glossy", name = "Glossy", dark = true,
        bg = Color(0xFF150D36), surface = Color(0x1FFFFFFF), surface2 = Color(0x33FFFFFF),
        fg = Color(0xFFFFFFFF), muted = Color(0xFFD3CBF5), line = Color(0x4DFFFFFF),
        accent = Color(0xFF7CF2FF), accentInk = Color(0xFF06203A), time = Color(0xFFFFFFFF),
        radius = 22.dp, glass = true, swatch = Color(0xFF9B6BFF),
    ),
)

val LocalSkin = compositionLocalOf { SKINS[0] }

/** Pozadina ekrana za pojedinu temu (Glossy ima šarene sjajne mrlje, Retro ima scanline linije). */
fun Modifier.skinBackground(sk: Skin): Modifier = this.drawBehind {
    drawRect(sk.bg)
    if (sk.glass) {
        val m = size.maxDimension
        drawRect(
            Brush.radialGradient(
                listOf(Color(0xBF7A3CFF), Color.Transparent),
                center = Offset(size.width * 0.12f, size.height * 0.08f), radius = m * 0.6f,
            ),
        )
        drawRect(
            Brush.radialGradient(
                listOf(Color(0x9900B3FF), Color.Transparent),
                center = Offset(size.width * 0.9f, size.height * 0.28f), radius = m * 0.5f,
            ),
        )
        drawRect(
            Brush.radialGradient(
                listOf(Color(0x8CFF4FA3), Color.Transparent),
                center = Offset(size.width * 0.35f, size.height), radius = m * 0.6f,
            ),
        )
    }
    if (sk.scanlines) {
        var y = 0f
        while (y < size.height) {
            drawLine(Color(0x47000000), Offset(0f, y), Offset(size.width, y), 1f)
            y += 3f
        }
    }
}

/** Kartica: pozadina, rub, kod Glossy teme i sjaj. */
@Composable
fun Modifier.card(on: Boolean = false, alert: Boolean = false): Modifier {
    val sk = LocalSkin.current
    val shape = sk.shape
    val bg = when {
        on && sk.glass -> sk.accent.copy(alpha = 0.24f)
        on -> lerp(sk.surface, sk.accent, 0.14f)
        else -> sk.surface
    }
    var m = this.clip(shape).background(bg)
    if (sk.glass) {
        m = m.background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent)))
    }
    val borderColor = when {
        alert -> Warn
        on -> sk.accent.copy(alpha = 0.55f)
        else -> sk.line
    }
    return m.border(1.dp, borderColor, shape)
}
