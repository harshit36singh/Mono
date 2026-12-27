package com.mono.launcher.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mono.launcher.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Blurred copy of the wallpaper for glass cards on Home; null when Mono can't know the wallpaper. */
val LocalFrost = staticCompositionLocalOf<ImageBitmap?> { null }

/** The system's id for the current Home wallpaper; it changes whenever any app sets a new one. */
fun homeWallpaperSystemId(context: Context): Int =
    runCatching { WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.getOrDefault(-1)

/**
 * Android doesn't let an app read the wallpaper, but a bundled one set from Mono is known.
 * The system id tells us whether it is still the one on screen.
 */
@Composable
fun rememberFrost(settings: Settings, enabled: Boolean): ImageBitmap? {
    val context = LocalContext.current
    val view = LocalView.current
    var systemId by remember { mutableIntStateOf(homeWallpaperSystemId(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { systemId = homeWallpaperSystemId(context) }
    LaunchedEffect(settings.homeWallpaperSystemId) { systemId = homeWallpaperSystemId(context) }

    val wallpaper = settings.homeWallpaperId
        ?.takeIf { enabled && systemId > 0 && systemId == settings.homeWallpaperSystemId }
        ?.let(WallpaperCatalog::byId)
    val frost by produceState<ImageBitmap?>(null, wallpaper) {
        value = wallpaper?.let { withContext(Dispatchers.Default) { runCatching { blurred(context, it.thumbRes) }.getOrNull() } }
    }
    // Centre the wallpaper, so the blurred copy lines up and matches the preview.
    LaunchedEffect(wallpaper) {
        if (wallpaper != null) view.windowToken?.let { token ->
            runCatching { WallpaperManager.getInstance(context).setWallpaperOffsets(token, 0.5f, 0.5f) }
        }
    }
    return frost
}

private fun blurred(context: Context, res: Int): ImageBitmap {
    val thumb = BitmapFactory.decodeResource(context.resources, res)
    val w = thumb.width / 2
    val h = thumb.height / 2
    val small = Bitmap.createScaledBitmap(thumb, w, h, true)
    val px = IntArray(w * h)
    small.getPixels(px, 0, w, 0, 0, w, h)
    repeat(3) { boxBlur(px, w, h, radius = 4) }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** One in-place box blur pass; three of them look like a Gaussian. Edges repeat; alpha becomes opaque. */
internal fun boxBlur(px: IntArray, w: Int, h: Int, radius: Int) {
    fun pass(count: Int, length: Int, index: (Int, Int) -> Int) {
        val line = IntArray(length)
        val size = radius * 2 + 1
        for (n in 0 until count) {
            for (i in 0 until length) line[i] = px[index(n, i)]
            var r = 0
            var g = 0
            var b = 0
            fun add(at: Int, sign: Int) {
                val c = line[at.coerceIn(0, length - 1)]
                r += sign * (c shr 16 and 0xFF)
                g += sign * (c shr 8 and 0xFF)
                b += sign * (c and 0xFF)
            }
            for (i in -radius..radius) add(i, 1)
            for (i in 0 until length) {
                px[index(n, i)] = (0xFF shl 24) or (r / size shl 16) or (g / size shl 8) or (b / size)
                add(i + radius + 1, 1)
                add(i - radius, -1)
            }
        }
    }
    pass(h, w) { row, i -> row * w + i }
    pass(w, h) { col, i -> i * w + col }
}

/** Where a centre-cropped image lands on screen. */
internal data class CropFit(val left: Float, val top: Float, val width: Float, val height: Float)

internal fun centerCrop(imageW: Int, imageH: Int, screenW: Int, screenH: Int): CropFit {
    val scale = maxOf(screenW / imageW.toFloat(), screenH / imageH.toFloat())
    val w = imageW * scale
    val h = imageH * scale
    return CropFit((screenW - w) / 2, (screenH - h) / 2, w, h)
}
