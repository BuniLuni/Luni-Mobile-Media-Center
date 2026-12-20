package com.luni.vr

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

object C {
    val Bg1 = Color(0xFF1B1636)
    val Bg2 = Color(0xFF0D0A1B)
    val Glass = Color(0x14FFFFFF)
    val GlassHi = Color(0x26FFFFFF)
    val Accent = Color(0xFFB9A7FF)
    val Peach = Color(0xFFFFC8A2)
    val Text = Color(0xFFF2EEFF)
    val Muted = Color(0xFFA89FC4)
}

@Composable
fun LuniTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Accent, onPrimary = C.Bg1,
            surface = C.Bg1, onSurface = C.Text,
            background = C.Bg2, onBackground = C.Text
        ),
        content = content
    )
}

/** Click target built for a laser pointer: grows and gets an outline on hover/focus. */
@Composable
fun Modifier.vr(shape: Shape = RoundedCornerShape(24.dp), onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val focused by src.collectIsFocusedAsState()
    val active = hovered || focused
    val s by animateFloatAsState(if (active) 1.04f else 1f, label = "vrScale")
    return this
        .scale(s)
        .clip(shape)
        .border(if (active) 2.dp else 0.dp, if (active) C.Accent else Color.Transparent, shape)
        .hoverable(src)
        .clickable(interactionSource = src, indication = null, onClick = onClick)
}
