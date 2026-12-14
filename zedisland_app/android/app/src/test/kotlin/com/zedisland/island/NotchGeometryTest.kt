package com.zedisland.island

import org.junit.Assert.assertEquals
import org.junit.Test

class NotchGeometryTest {

    private val sw = 1080f
    private val m = 24f

    @Test fun `camera position is read from the cutout centre`() {
        assertEquals(NotchPosition.LEFT, NotchGeometry.position(105f, sw))     // Realme RMX2170
        assertEquals(NotchPosition.CENTER, NotchGeometry.position(539.5f, sw)) // Pixel emulator
        assertEquals(NotchPosition.RIGHT, NotchGeometry.position(975f, sw))
        assertEquals(NotchPosition.CENTER, NotchGeometry.position(sw * 0.45f, sw))
    }

    @Test fun `left camera grows rightwards only`() {
        val small = NotchGeometry.span(NotchPosition.LEFT, 58f, 152f, 300f, sw, m)
        val big = NotchGeometry.span(NotchPosition.LEFT, 58f, 152f, 2000f, sw, m)
        assertEquals(58f, small.left); assertEquals(358f, small.right)
        assertEquals(58f, big.left)                     // left edge never moves
        assertEquals(sw - m, big.right)                 // too wide: narrower, not shifted
    }

    @Test fun `right camera grows leftwards only`() {
        val s = NotchGeometry.span(NotchPosition.RIGHT, 928f, 1022f, 300f, sw, m)
        val big = NotchGeometry.span(NotchPosition.RIGHT, 928f, 1022f, 2000f, sw, m)
        assertEquals(1022f, s.right); assertEquals(722f, s.left)
        assertEquals(1022f, big.right); assertEquals(m, big.left)
    }

    @Test fun `centre camera grows equally on both sides`() {
        val s = NotchGeometry.span(NotchPosition.CENTER, 493.4f, 585.6f, 617f, sw, m)
        assertEquals(539.5f, (s.left + s.right) / 2f, 0.01f)
        assertEquals(617f, s.width, 0.01f)
        // Wider than the screen allows: shrinks symmetrically, the centre stays on the camera.
        val big = NotchGeometry.span(NotchPosition.CENTER, 493.4f, 585.6f, 5000f, sw, m)
        assertEquals(539.5f, (big.left + big.right) / 2f, 0.01f)
        assertEquals(m, big.left, 0.01f)
    }

    @Test fun `never narrower than the cutout`() {
        val s = NotchGeometry.span(NotchPosition.LEFT, 58f, 152f, 10f, sw, m)
        assertEquals(58f, s.left); assertEquals(152f, s.right)
        val c = NotchGeometry.span(NotchPosition.CENTER, 493f, 586f, 0f, sw, m)
        assertEquals(493f, c.left); assertEquals(586f, c.right)
    }

    @Test fun `every state shares the anchor so transitions never shift it`() {
        // Pill, charging, message card and player card for a left camera all start at the cutout edge.
        for (w in listOf(198f, 370f, 945f, 945f)) {
            assertEquals(58f, NotchGeometry.span(NotchPosition.LEFT, 58f, 152f, w, sw, m).left)
            assertEquals(1022f, NotchGeometry.span(NotchPosition.RIGHT, 928f, 1022f, w, sw, m).right)
        }
    }
}
