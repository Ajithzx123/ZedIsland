package com.zedisland.island

import android.animation.TimeInterpolator
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Damped-spring curve as a TimeInterpolator (no androidx dependency).
 * x(t) = 1 − e^(−ζωt)·(cos ω_d t + ζω/ω_d · sin ω_d t), normalised to settle by t = 1.
 *  - damping 0.72 → ~3% overshoot: a soft "pop" when the island opens
 *  - damping 1.0  → critically damped: fast, no bounce, for closing
 */
class SpringInterpolator(private val damping: Float, private val omega: Float = 11f) : TimeInterpolator {
    override fun getInterpolation(input: Float): Float {
        val t = input.toDouble()
        val z = damping.toDouble(); val w = omega.toDouble()
        val v = if (z >= 1.0) {
            1 - exp(-w * t) * (1 + w * t)
        } else {
            val wd = w * sqrt(1 - z * z)
            1 - exp(-z * w * t) * (cos(wd * t) + (z * w / wd) * sin(wd * t))
        }
        return if (input >= 1f) 1f else v.toFloat()
    }

    companion object {
        val OPEN = SpringInterpolator(Motion.DAMPING_OPEN)
        val CLOSE = SpringInterpolator(Motion.DAMPING_CLOSE, 10f)
        val SETTLE = SpringInterpolator(Motion.DAMPING_SETTLE) // spring back after an aborted drag
    }
}
