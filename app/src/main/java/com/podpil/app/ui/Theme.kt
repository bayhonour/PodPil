package com.podpil.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF07080C)
val CardTop = Color(0xFF171A23)
val CardBottom = Color(0xFF0F1117)
val Track = Color(0x1AFFFFFF)
val TextHi = Color(0xFFF4F6FA)
val TextDim = Color(0xFF8A90A0)
val TextFaint = Color(0xFF5A6070)

val Mint = Color(0xFF34E0A1)
val Amber = Color(0xFFFFB547)
val Coral = Color(0xFFFF5C6C)
val Sky = Color(0xFF5AC8FA)

fun levelColor(level: Int?, charging: Boolean): Color = when {
    level == null -> TextFaint
    charging -> Mint
    level <= 20 -> Coral
    level <= 40 -> Amber
    else -> Mint
}

@Composable
fun PodPilTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Mint,
            onPrimary = Ink,
            secondary = Sky,
            background = Ink,
            surface = CardBottom,
            onBackground = TextHi,
            onSurface = TextHi,
        ),
        content = content,
    )
}
