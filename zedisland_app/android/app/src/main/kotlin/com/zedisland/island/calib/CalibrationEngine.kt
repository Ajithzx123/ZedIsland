package com.zedisland.island.calib

import kotlin.math.roundToInt

/**
 * Turns Android geometry + an optional correction into the hole the island covers.
 * Corrections are relative to the reported cutout centre and stored in dp, so they survive
 * resolution/density changes:  Δx = x_desired − x_detected,  Δy = y_desired − y_detected.
 */
object CalibrationEngine {

    fun hole(cfg: DisplayConfig, correction: Correction?): Hole {
        val d = cfg.density
        val r = cfg.cutout
        if (r == null) {
            val size = cfg.statusBarPx * 0.5f
            return Hole(cfg.widthPx / 2f + (correction?.offsetXDp ?: 0f) * d,
                cfg.statusBarPx / 2f + (correction?.offsetYDp ?: 0f) * d,
                correction?.holeWidthDp?.times(d) ?: size, correction?.holeHeightDp?.times(d) ?: size)
        }
        // Heuristic size: a punch hole is round, so the smaller side, capped at 60% of the status bar
        // (OEMs pad the rect to the bar height — Realme reports 158x110 for a ~53px hole).
        val auto = minOf(r.width, r.height).toFloat().coerceAtMost(cfg.statusBarPx * 0.6f).coerceAtLeast(5 * d)
        return Hole(
            cx = r.centerX + (correction?.offsetXDp ?: 0f) * d,
            cy = r.centerY + (correction?.offsetYDp ?: 0f) * d,
            w = correction?.holeWidthDp?.times(d) ?: auto,
            h = correction?.holeHeightDp?.times(d) ?: auto,
        )
    }

    /** Inverse: the correction that puts the hole at [desired] on this config. */
    fun correctionFor(cfg: DisplayConfig, desired: Hole): Correction {
        val d = cfg.density
        val ax = cfg.cutout?.centerX ?: (cfg.widthPx / 2f)
        val ay = cfg.cutout?.centerY ?: (cfg.statusBarPx / 2f)
        fun r1(v: Float) = (v * 10).roundToInt() / 10f
        return Correction(r1((desired.cx - ax) / d), r1((desired.cy - ay) / d), r1(desired.w / d), r1(desired.h / d))
    }
}
