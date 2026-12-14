package com.zedisland.island

import android.graphics.Bitmap
import android.graphics.Color
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Shared motion and visual spec for the island. Flutter's preview should mirror these values
 * (durations in ms, spring damping ratios, corner radii in dp) so both look the same.
 */
object Motion {
    const val OPEN_MS = 520L
    const val CLOSE_MS = 360L
    const val PILL_IN_MS = 480L
    const val PILL_OUT_MS = 340L
    const val NOTICE_IN_MS = 520L
    const val NOTICE_OUT_MS = 380L

    const val DAMPING_OPEN = 0.72f
    const val DAMPING_CLOSE = 1f
    const val DAMPING_SETTLE = 0.85f

    /** Content appears after this fraction of the morph and scales from [CONTENT_SCALE_FROM] to 1. */
    const val CONTENT_START = 0.6f
    const val CONTENT_SCALE_FROM = 0.9f

    const val RADIUS_COMPACT_DP = 28f
    const val RADIUS_EXPANDED_DP = 36f
    /** Corner extent relative to the radius at full expansion (continuous-curvature corners). */
    const val CORNER_SMOOTHING = 1.25f

    const val PRESS_SCALE = 0.86f

    /** Pill content slides this far (dp) out of the camera when the camera is at the left/right edge. */
    const val REVEAL_SLIDE_DP = 24f
    const val REVEAL_CENTER_SCALE = 0.88f

    /** Cards below the camera are charcoal, not black, so they stay visible on black screens. */
    const val CARD_COLOR = 0xFF1C1C1E.toInt()
    const val CARD_TINT_MIX = 0.14f // how much of the album colour the player card picks up

    /** "Here I am" halo: a Google-coloured ring that sweeps round the camera when the island starts. */
    const val HALO_IN_MS = 450L
    const val HALO_HOLD_MS = 3200L
    const val HALO_OUT_MS = 700L
    const val HALO_ROTATION_MS = 2400f // one full turn
    val HALO_COLORS = intArrayOf(0xFF4285F4.toInt(), 0xFFEA4335.toInt(), 0xFFFBBC05.toInt(), 0xFF34A853.toInt(), 0xFF4285F4.toInt())
    /** Time for the tint to follow a track change. */
    const val TINT_MS = 450L
}

/** Haptic vocabulary, so every gesture feels consistent. Guards API levels (minSdk 26). */
object Haptics {
    fun expand(v: View) = v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    fun collapse(v: View) = v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    fun control(v: View) = v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    fun commit(v: View) = v.performHapticFeedback(
        if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
    )
}

/** Picks a lively accent from album art: the most populated saturated hue, made bright enough for black. */
object AlbumPalette {
    const val DEFAULT = 0xFF34C759.toInt()
    private var lastBitmap: Bitmap? = null
    private var lastColor = DEFAULT

    fun accentOf(bmp: Bitmap?): Int {
        if (bmp == null || bmp.isRecycled) return DEFAULT
        if (bmp === lastBitmap) return lastColor
        val small = runCatching { Bitmap.createScaledBitmap(bmp, 24, 24, true) }.getOrNull() ?: return DEFAULT
        val buckets = 12
        val weight = FloatArray(buckets)
        val sumH = FloatArray(buckets); val sumS = FloatArray(buckets); val sumV = FloatArray(buckets)
        val hsv = FloatArray(3)
        for (y in 0 until 24) for (x in 0 until 24) {
            Color.colorToHSV(small.getPixel(x, y), hsv)
            // Ignore near-grey and near-black pixels; favour saturated, reasonably bright ones.
            if (hsv[1] < 0.25f || hsv[2] < 0.2f) continue
            val w = hsv[1] * hsv[2]
            val b = (hsv[0] / 360f * buckets).toInt().coerceIn(0, buckets - 1)
            weight[b] += w; sumH[b] += hsv[0] * w; sumS[b] += hsv[1] * w; sumV[b] += hsv[2] * w
        }
        if (small !== bmp) small.recycle()
        var best = -1
        for (i in 0 until buckets) if (weight[i] > 0f && (best < 0 || weight[i] > weight[best])) best = i
        val color = if (best < 0) DEFAULT else {
            val w = weight[best]
            Color.HSVToColor(floatArrayOf(sumH[best] / w, (sumS[best] / w).coerceIn(0.55f, 1f), (sumV[best] / w).coerceIn(0.75f, 1f)))
        }
        lastBitmap = bmp; lastColor = color
        return color
    }
}
