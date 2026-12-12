package com.zedisland.proto

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/** Draws the island shape at [shape] (window-local px). The rest of the window is a transparent touch area. */
class IslandView(context: Context, private val onTap: () -> Unit) : View(context) {

    val shape = RectF()
    var expandedFraction = 0f
    var calibrate = false
    var showTouchArea = false

    private val density = resources.displayMetrics.density
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val touchPaint = Paint().apply { color = 0x3300FF00; style = Paint.Style.FILL }
    private val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 16f * density; textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }
    private val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFAAAAAA.toInt(); textSize = 12f * density; textAlign = Paint.Align.CENTER
    }

    override fun onDraw(canvas: Canvas) {
        if (showTouchArea) canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), touchPaint)
        // Must match the camera exactly: pure opaque black (red while calibrating).
        bg.color = if (calibrate && expandedFraction == 0f) Color.RED else Color.BLACK
        val r = minOf(shape.height() / 2f, 28f * density)
        canvas.drawRoundRect(shape, r, r, bg)
        if (expandedFraction > 0.6f) {
            val a = (255 * ((expandedFraction - 0.6f) / 0.4f)).toInt().coerceIn(0, 255)
            title.alpha = a; sub.alpha = a
            canvas.drawText("ZedIsland", shape.centerX(), shape.centerY(), title)
            canvas.drawText("Tap to collapse", shape.centerX(), shape.centerY() + 22f * density, sub)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            android.util.Log.i("ZedIsland", "tap at ${event.x},${event.y}")
            performClick(); onTap()
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
