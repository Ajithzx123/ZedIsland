package com.zedisland.island.calib

import android.content.Context
import android.os.Build
import android.view.WindowManager

/** Reads the current DisplayConfig from Android. Only display data and public Build model fields. */
object DeviceReader {

    fun read(ctx: Context, wm: WindowManager): DisplayConfig {
        val dm = ctx.resources.displayMetrics
        val w: Int; val h: Int; val rects: List<android.graphics.Rect>
        if (Build.VERSION.SDK_INT >= 30) {
            val m = wm.currentWindowMetrics
            w = m.bounds.width(); h = m.bounds.height()
            rects = m.windowInsets.displayCutout?.boundingRects.orEmpty()
        } else {
            w = dm.widthPixels; h = dm.heightPixels
            rects = if (Build.VERSION.SDK_INT >= 29) @Suppress("DEPRECATION") wm.defaultDisplay.cutout?.boundingRects.orEmpty() else emptyList()
        }
        @Suppress("DEPRECATION") val rotation = wm.defaultDisplay.rotation
        val sb = statusBarHeight(ctx)
        // The top cutout in the current rotation: touches the top edge, not absurdly wide.
        val top = rects.filter { it.top < sb && it.width() in 1 until w / 3 && it.height() in 1..sb * 2 }.minByOrNull { it.top }
        return DisplayConfig(
            manufacturer = Build.MANUFACTURER, model = Build.MODEL, device = Build.DEVICE, api = Build.VERSION.SDK_INT,
            widthPx = w, heightPx = h, densityDpi = dm.densityDpi, rotation = rotation, statusBarPx = sb,
            cutout = top?.let { IntRect(it.left, it.top, it.right, it.bottom) },
        )
    }

    private fun statusBarHeight(ctx: Context): Int {
        val d = ctx.resources.displayMetrics.density
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        val h = if (id > 0) ctx.resources.getDimensionPixelSize(id) else 0
        return if (h in (16 * d).toInt()..(64 * d).toInt()) h else (28 * d).toInt()
    }
}
