package com.isabellemacdowall.habot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class Pal(
    val bg: Color, val card: Color, val ink: Color, val soft: Color,
    val accent: Color, val onAccent: Color, val band: Color, val line: Color, val alert: Color,
)

/** Moonlight by day. */
val Moonlight = Pal(
    bg = Color(0xFFEEF0FA), card = Color(0xB3FFFFFF), ink = Color(0xFF1B1E3C), soft = Color(0xFF565A82),
    accent = Color(0xFF5B4BC4), onAccent = Color.White, band = Color(0xFFD9DCF2), line = Color(0x335B4BC4), alert = Color(0xFFE2DAF6),
)

/** Midnight sky by night. */
val MidnightSky = Pal(
    bg = Color(0xFF0A0E24), card = Color(0x14FFFFFF), ink = Color(0xFFF1EEFF), soft = Color(0xFFA9ADD6),
    accent = Color(0xFFE8C77A), onAccent = Color(0xFF0A0E24), band = Color(0xFF1E2450), line = Color(0x40E8C77A), alert = Color(0xFF2A1E4A),
)

val LocalPal = staticCompositionLocalOf { Moonlight }

@Composable
fun CelestialTheme(dark: Boolean, content: @Composable () -> Unit) {
    val p = if (dark) MidnightSky else Moonlight
    val scheme = if (dark) darkColorScheme(
        primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.ink,
        surface = p.bg, onSurface = p.ink, surfaceVariant = p.band, onSurfaceVariant = p.soft, outline = p.soft,
        secondaryContainer = p.band, onSecondaryContainer = p.ink,
    ) else lightColorScheme(
        primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.ink,
        surface = p.bg, onSurface = p.ink, surfaceVariant = p.band, onSurfaceVariant = p.soft, outline = p.soft,
        secondaryContainer = p.band, onSecondaryContainer = p.ink,
    )
    MaterialTheme(colorScheme = scheme) { CompositionLocalProvider(LocalPal provides p) { content() } }
}

val Serif = FontFamily.Serif

@Composable
fun Glass(modifier: Modifier = Modifier, pad: androidx.compose.ui.unit.Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(p.card)
            .border(1.dp, p.line, RoundedCornerShape(20.dp))
            .padding(pad),
        content = content,
    )
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = LocalPal.current.soft, fontSize = 14.sp)
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = LocalPal.current.ink, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp)
}

/** A rounded tap target with words: filled for the main action, outlined for the rest. small: for tiles. */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, filled: Boolean = false, enabled: Boolean = true, small: Boolean = false, onClick: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier
            .heightIn(min = if (small) 36.dp else 44.dp)
            .clip(shape)
            .background(if (filled) p.accent else Color.Transparent)
            .border(1.5.dp, if (enabled) p.accent else p.line, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (small) 12.dp else 16.dp, vertical = if (small) 6.dp else 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (filled) p.onAccent else if (enabled) p.ink else p.soft, fontWeight = FontWeight.SemiBold, fontSize = if (small) 13.sp else 15.sp, maxLines = 1)
    }
}

/** One choice among several, as a row of pills. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, label) -> Pill(label, filled = v == selected) { onSelect(v) } }
    }
}

@Composable
fun Dot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.clip(CircleShape).background(color))
}

@Composable
fun SpacedColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
fun RowCenter(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { content() }
}
