package com.zedisland.island.calib

import android.content.Context
import android.os.Build
import android.view.WindowManager

/** Reads the current DisplayConfig from Android. Only display data and public Build model fields. */
object DeviceReader {

    fun read(ctx: Context, wm: WindowManager): DisplayConfig {
        val dm = ctx.resources.displayMetrics
        val w: Int; val h: Int; val cutout: android.view.DisplayCutout?
        if (Build.VERSION.SDK_INT >= 30) {
            val m = wm.currentWindowMetrics
            w = m.bounds.width(); h = m.bounds.height()
            cutout = m.windowInsets.displayCutout
        } else {
            w = dm.widthPixels; h = dm.heightPixels
            cutout = if (Build.VERSION.SDK_INT >= 29) @Suppress("DEPRECATION") wm.defaultDisplay.cutout else null
        }
        val rects = cutout?.boundingRects.orEmpty()
        @Suppress("DEPRECATION") val rotation = wm.defaultDisplay.rotation
        val sb = statusBarHeight(ctx)
        // The top cutout in the current rotation: touches the top edge, not absurdly wide.
        val top = rects.filter { it.top < sb && it.width() in 1 until w / 3 && it.height() in 1..sb * 2 }.minByOrNull { it.top }
        return DisplayConfig(
            manufacturer = Build.MANUFACTURER, model = Build.MODEL, device = Build.DEVICE, api = Build.VERSION.SDK_INT,
            widthPx = w, heightPx = h, densityDpi = dm.densityDpi, rotation = rotation, statusBarPx = sb,
            cutout = top?.let { tightBounds(cutout, it) },
        )
    }

    /**
     * The bounding rect is often padded (e.g. 110x142 around an 84 px camera), which puts the island's
     * centre in the wrong place. From API 31 the exact cutout outline is available: use its bounds when
     * it sits inside the bounding rect.
     */
    private fun tightBounds(cutout: android.view.DisplayCutout?, box: android.graphics.Rect): IntRect {
        if (Build.VERSION.SDK_INT >= 31 && cutout != null) {
            val path = cutout.cutoutPath
            if (path != null) {
                val b = android.graphics.RectF(); path.computeBounds(b, true)
                val r = android.graphics.Rect(); b.roundOut(r)
                val slack = 2
                if (r.width() > 0 && r.height() > 0 && r.left >= box.left - slack && r.right <= box.right + slack &&
                    r.top >= box.top - slack && r.bottom <= box.bottom + slack) {
                    return IntRect(r.left, r.top, r.right, r.bottom)
                }
            }
        }
        return IntRect(box.left, box.top, box.right, box.bottom)
    }

    private fun statusBarHeight(ctx: Context): Int {
        val d = ctx.resources.displayMetrics.density
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        val h = if (id > 0) ctx.resources.getDimensionPixelSize(id) else 0
        return if (h in (16 * d).toInt()..(64 * d).toInt()) h else (28 * d).toInt()
    }
}
