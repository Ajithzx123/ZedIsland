package com.zedisland.island

/** Where the camera cutout sits across the top of the screen. */
enum class NotchPosition { LEFT, CENTER, RIGHT }

/**
 * Notch-anchored geometry: every island state (pill, charging, message, player card) gets its
 * horizontal span from here, so the island always grows out of the camera cutout:
 *  - LEFT camera:   the left edge stays on the cutout's left edge; the island grows rightwards only.
 *  - CENTER camera: the centre stays on the cutout's centre; both edges move out equally.
 *  - RIGHT camera:  the right edge stays on the cutout's right edge; the island grows leftwards only.
 *
 * When a shape would not fit on screen it gets narrower; it is never shifted sideways, because a
 * shift moves the anchor and makes the island look like it comes from somewhere other than the camera.
 * Pure Kotlin (no Android types) so it can be unit-tested.
 */
object NotchGeometry {

    /** Initial thresholds (fraction of screen width); the cutout's real position is the input. */
    const val LEFT_LIMIT = 0.40f
    const val RIGHT_LIMIT = 0.60f

    fun position(cutoutCenterX: Float, screenWidth: Float): NotchPosition {
        val ratio = cutoutCenterX / screenWidth
        return when {
            ratio < LEFT_LIMIT -> NotchPosition.LEFT
            ratio > RIGHT_LIMIT -> NotchPosition.RIGHT
            else -> NotchPosition.CENTER
        }
    }

    /** Left and right edge of a shape [width] px wide grown from the cutout [cutLeft]..[cutRight]. */
    data class Span(val left: Float, val right: Float) {
        val width get() = right - left
    }

    /**
     * Span for a shape of the wanted [width], anchored to the cutout and kept [margin] px inside the
     * screen. Never narrower than the cutout itself, so the camera is always covered.
     */
    fun span(position: NotchPosition, cutLeft: Float, cutRight: Float, width: Float, screenWidth: Float, margin: Float): Span {
        val cutW = cutRight - cutLeft
        val w = maxOf(width, cutW)
        return when (position) {
            NotchPosition.LEFT -> {
                val right = minOf(cutLeft + w, screenWidth - margin)
                Span(cutLeft, maxOf(right, cutRight))
            }
            NotchPosition.RIGHT -> {
                val left = maxOf(cutRight - w, margin)
                Span(minOf(left, cutLeft), cutRight)
            }
            NotchPosition.CENTER -> {
                val cx = (cutLeft + cutRight) / 2f
                val room = minOf(cx - margin, screenWidth - margin - cx)
                val half = maxOf(minOf(w / 2f, room), cutW / 2f)
                Span(cx - half, cx + half)
            }
        }
    }
}
