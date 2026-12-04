package com.luni.mediacenter

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

data class Palette(
    val name: String, val bg: Color, val panel: Color, val panelHi: Color,
    val accent: Color, val muted: Color, val border: Color, val warn: Color, val light: Boolean = false
)

val PALETTES = listOf(
    Palette("TERMINAL", Color(0xFF070B09), Color(0xFF0F1813), Color(0xFF15231B), Color(0xFF70F0A0), Color(0xFF8BAA96), Color(0xFF244634), Color(0xFFFFB86B)),
    Palette("AMBER", Color(0xFF0B0904), Color(0xFF17120A), Color(0xFF241C0E), Color(0xFFFFB000), Color(0xFFB09560), Color(0xFF4A3A14), Color(0xFFFF7A59)),
    Palette("CYBER", Color(0xFF08060F), Color(0xFF120D22), Color(0xFF1C1535), Color(0xFF4DF0FF), Color(0xFF9A8CC4), Color(0xFF3A2A6B), Color(0xFFFF6AD5)),
    Palette("OCEAN", Color(0xFF050B12), Color(0xFF0B1722), Color(0xFF11263A), Color(0xFF6CC4FF), Color(0xFF8FA9BF), Color(0xFF1F4466), Color(0xFFFFB86B)),
    Palette("ROSE", Color(0xFF0F070B), Color(0xFF1B0D14), Color(0xFF29121E), Color(0xFFFF7AB2), Color(0xFFC493A9), Color(0xFF5A2640), Color(0xFFFFC857)),
    Palette("OLED", Color(0xFF000000), Color(0xFF0A0A0A), Color(0xFF151515), Color(0xFFE8E8E8), Color(0xFF8A8A8A), Color(0xFF2A2A2A), Color(0xFFFFB86B)),
    Palette("PAPER", Color(0xFFF4F1EA), Color(0xFFFFFFFF), Color(0xFFE8E3D8), Color(0xFF1B6B45), Color(0xFF6B6B63), Color(0xFFCFC8B8), Color(0xFFB45309), light = true)
)

/** The active palette. Reading it inside a composable makes the UI follow theme changes live. */
object Theme {
    var p by mutableStateOf(PALETTES[0])
    fun apply(name: String) { p = PALETTES.firstOrNull { it.name == name } ?: PALETTES[0] }
}

internal val Bg: Color get() = Theme.p.bg
internal val Panel: Color get() = Theme.p.panel
internal val PanelHi: Color get() = Theme.p.panelHi
internal val Green: Color get() = Theme.p.accent
internal val Muted: Color get() = Theme.p.muted
internal val Border: Color get() = Theme.p.border
internal val Warn: Color get() = Theme.p.warn
