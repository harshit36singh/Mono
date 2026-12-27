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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.mono.launcher.wallpaper.LocalFrost
import com.mono.launcher.wallpaper.centerCrop
import kotlin.math.roundToInt

/**
 * Glass style: translucent panels with a soft sheen and a light-catching rim.
 *
 * Panels on Home are frosted when the wallpaper was set from Mono (see Frost.kt), and only
 * tinted otherwise, because Android doesn't let an app read the wallpaper. Full-screen layers
 * blur the wallpaper itself (see MainActivity) on Android 12 and newer.
 */
@Composable
fun Modifier.panel(shape: Shape, solid: Color): Modifier =
    if (Mono.palette.glass) glass(shape) else clip(shape).background(solid)

/** A glass card around a block on Home; the other styles leave Home bare. */
@Composable
fun Modifier.homeCard(): Modifier =
    if (Mono.palette.glass) fillMaxWidth().glass(RoundedCornerShape(26.dp)).padding(horizontal = 16.dp, vertical = 14.dp) else this

/** Background of a full-screen layer. Glass lets the blurred wallpaper glow through. */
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
        .frost(dark, strength)
        .background(base)
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = sheen), Color.White.copy(alpha = sheen * 0.35f))))
        .border(1.dp, Brush.linearGradient(rim.map { Color.White.copy(alpha = it) }), shape)
}

/** Draws the part of the blurred wallpaper that lies behind this panel. */
@Composable
private fun Modifier.frost(dark: Boolean, strength: Float): Modifier {
    val image = LocalFrost.current ?: return this
    var origin by remember { mutableStateOf(Offset.Zero) }
    var screen by remember { mutableStateOf(IntSize.Zero) }
    // Home's own scrim is covered by the frost, so the image is dimmed to match.
    val scrim = if (dark) Color.Black.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.35f)
    val alpha = (strength * 2f).coerceIn(0f, 1f)
    return onGloballyPositioned {
        origin = it.positionInRoot()
        screen = it.findRootCoordinates().size
    }.drawBehind {
        if (screen == IntSize.Zero || alpha == 0f) return@drawBehind
        val fit = centerCrop(image.width, image.height, screen.width, screen.height)
        drawImage(
            image,
            dstOffset = IntOffset((fit.left - origin.x).roundToInt(), (fit.top - origin.y).roundToInt()),
            dstSize = IntSize(fit.width.roundToInt(), fit.height.roundToInt()),
            alpha = alpha,
        )
        drawRect(scrim, alpha = alpha)
    }
}
