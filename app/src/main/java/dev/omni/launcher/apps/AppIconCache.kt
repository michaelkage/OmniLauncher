package dev.omni.launcher.apps

import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.util.WeakHashMap

/**
 * Shares decoded launcher icons across list, grid, and dock renderers.
 * Weak drawable keys let icons from a refreshed app catalogue be reclaimed.
 */
object AppIconCache {
    private val bitmaps = WeakHashMap<Drawable, ImageBitmap>()

    @Synchronized
    fun bitmap(drawable: Drawable): ImageBitmap =
        bitmaps[drawable] ?: drawable.toBitmap(96, 96).asImageBitmap().also {
            bitmaps[drawable] = it
        }
}
