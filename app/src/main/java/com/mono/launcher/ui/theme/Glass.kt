package com.mono.launcher.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Glass style: translucent panels with a soft sheen and a light-catching rim.
 *
 * Android doesn't let an app read the wallpaper, so panels on Home are tinted rather than
 * blurred. Full-screen layers do get real blur (see MainActivity) on Android 12 and newer.
 */
@Composable
fun Modifier.panel(shape: Shape, solid: Color): Modifier =
    if (Mono.palette.glass) glass(shape) else clip(shape).background(solid)

/** A glass card around a block on Home; the other styles leave Home bare. */
@Composable
fun Modifier.homeCard(): Modifier =
    if (Mono.palette.glass) fillMaxWidth().glass(RoundedCornerShape(26.dp)).padding(horizontal = 16.dp, vertical = 14.dp) else this

/** Background of a full-screen layer. Glass lets the blurred Home glow through. */
@Composable
fun Modifier.screen(): Modifier {
    val color = MaterialTheme.colorScheme.background
    if (!Mono.palette.glass) return background(color)
    // Without blur, text would fight with what's behind it, so stay nearly solid.
    return background(color.copy(alpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.74f else 0.94f))
}

@Composable
private fun Modifier.glass(shape: Shape): Modifier {
    val dark = LocalIsDark.current
    val strength = Mono.palette.glassStrength
    // The base tint keeps text readable; the white sheen on top gives the glass its body.
    val base = if (dark) Color.Black.copy(alpha = 0.12f + 0.38f * strength) else Color.White.copy(alpha = 0.22f + 0.48f * strength)
    val sheen = if (dark) 0.10f + 0.12f * strength else 0.30f
    val rim = if (dark) listOf(0.55f, 0.10f, 0.28f) else listOf(0.95f, 0.35f, 0.70f)
    return clip(shape)
        .background(base)
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = sheen), Color.White.copy(alpha = sheen * 0.35f))))
        .border(1.dp, Brush.linearGradient(rim.map { Color.White.copy(alpha = it) }), shape)
}
