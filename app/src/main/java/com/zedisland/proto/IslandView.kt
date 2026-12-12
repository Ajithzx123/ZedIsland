package com.zedisland.proto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import com.zedisland.proto.media.MediaInfo
import kotlin.math.abs
import kotlin.math.sin

/**
 * Draws the island. All rects are window-local px, set by IslandController each layout:
 *  - [shape]: the black island outline (morphs idle circle → compact pill → expanded card)
 *  - [hole]: where the camera sits (content never draws over it)
 * [compactFraction] 0 = idle circle, 1 = now-playing pill; [expandedFraction] 0..1 = card.
 */
class IslandView(context: Context, private val onTouchUp: (x: Float, y: Float) -> Unit) : View(context) {

    enum class Side { LEFT, CENTER, RIGHT } // where the camera is; the pill extends away from it
    enum class Hit { PREV, PLAY_PAUSE, NEXT, OPEN_APP, OTHER }

    val shape = RectF()
    val hole = RectF()
    var side = Side.CENTER
    var compactFraction = 0f
    var expandedFraction = 0f
    var media: MediaInfo? = null
    var calibrate = false
    var showTouchArea = false

    private val dp = resources.displayMetrics.density
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val touchPaint = Paint().apply { color = 0x3300FF00 }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x40FFFFFF }
    private val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF34C759.toInt() } // equalizer
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 16 * dp; isFakeBoldText = true }
    private val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFAAAAAA.toInt(); textSize = 13 * dp }
    private val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF888888.toInt(); textSize = 11 * dp }
    private val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val placeholderArt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF333333.toInt() }
    private val path = Path()

    // Expanded player layout (computed in onDraw, reused for hit testing).
    private val artRect = RectF(); private val prevC = RectF(); private val playC = RectF(); private val nextC = RectF()
    private val textArea = RectF()

    override fun onDraw(canvas: Canvas) {
        if (showTouchArea) canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), touchPaint)
        val idleish = expandedFraction == 0f && compactFraction == 0f
        // Must match the camera exactly: pure opaque black (red while calibrating).
        bg.color = if (calibrate && idleish) Color.RED else Color.BLACK
        val r = minOf(shape.height() / 2f, 28f * dp)
        canvas.drawRoundRect(shape, r, r, bg)

        val m = media
        if (expandedFraction > 0.6f) {
            val a = ((expandedFraction - 0.6f) / 0.4f).coerceIn(0f, 1f)
            if (m != null) drawPlayer(canvas, m, a) else drawPlaceholder(canvas, a)
        } else if (m != null && compactFraction > 0.6f && expandedFraction < 0.2f) {
            drawCompact(canvas, m, ((compactFraction - 0.6f) / 0.4f).coerceIn(0f, 1f))
        }
    }

    // ---- compact pill: [art] beside the camera, equalizer at the far end ----

    private fun drawCompact(c: Canvas, m: MediaInfo, alpha: Float) {
        val s = shape.height() * 0.62f
        val cy = shape.centerY()
        val pad = 10 * dp
        val artLeft: Float; val barsRight: Float
        when (side) {
            Side.RIGHT -> { artLeft = hole.right + 6 * dp; barsRight = shape.right - pad }
            Side.LEFT -> { artLeft = shape.left + pad; barsRight = hole.left - 6 * dp }
            Side.CENTER -> { artLeft = shape.left + pad; barsRight = shape.right - pad }
        }
        val art = RectF(artLeft, cy - s / 2, artLeft + s, cy + s / 2)
        drawArt(c, m.art, art, 6 * dp, alpha)
        drawEqualizer(c, barsRight, cy, s, m.playing, alpha)
        if (m.playing) postInvalidateOnAnimation() // bars animate only while visible and playing
    }

    private fun drawEqualizer(c: Canvas, right: Float, cy: Float, h: Float, playing: Boolean, alpha: Float) {
        val bw = 3 * dp; val gap = 2.5f * dp
        val t = SystemClock.uptimeMillis() / 1000f
        accent.alpha = (255 * alpha).toInt()
        for (i in 0 until 4) {
            val amp = if (playing) 0.35f + 0.65f * abs(sin(t * (5.5f + i * 1.7f) + i * 1.3f)) else 0.25f
            val bh = h * 0.8f * amp
            val x = right - (4 - i) * (bw + gap) + gap
            c.drawRoundRect(x, cy - bh / 2, x + bw, cy + bh / 2, bw / 2, bw / 2, accent)
        }
    }

    // ---- expanded player ----

    private fun drawPlayer(c: Canvas, m: MediaInfo, a: Float) {
        val alpha = (255 * a).toInt()
        val pad = 18 * dp
        val artS = 64 * dp
        artRect.set(shape.left + pad, shape.top + pad, shape.left + pad + artS, shape.top + pad + artS)
        drawArt(c, m.art, artRect, 12 * dp, a)

        val tx = artRect.right + 14 * dp
        val tw = shape.right - pad - tx
        textArea.set(artRect.left, artRect.top, shape.right - pad, artRect.bottom)
        titlePaint.alpha = alpha; subPaint.alpha = alpha; timePaint.alpha = alpha
        c.drawText(TextUtils.ellipsize(m.title.ifEmpty { "Unknown title" }, titlePaint, tw, TextUtils.TruncateAt.END).toString(),
            tx, artRect.top + 26 * dp, titlePaint)
        c.drawText(TextUtils.ellipsize(m.artist, subPaint, tw, TextUtils.TruncateAt.END).toString(),
            tx, artRect.top + 48 * dp, subPaint)

        // Progress
        val barY = artRect.bottom + 18 * dp
        val bl = shape.left + pad; val br = shape.right - pad
        track.alpha = (0x40 * a).toInt(); white.alpha = alpha
        c.drawRoundRect(bl, barY - 2 * dp, br, barY + 2 * dp, 2 * dp, 2 * dp, track)
        if (m.durationMs > 0) {
            val pos = m.currentPositionMs()
            val px = bl + (br - bl) * (pos.toFloat() / m.durationMs).coerceIn(0f, 1f)
            c.drawRoundRect(bl, barY - 2 * dp, px, barY + 2 * dp, 2 * dp, 2 * dp, white)
            c.drawText(fmt(pos), bl, barY + 18 * dp, timePaint)
            val rem = "-" + fmt(m.durationMs - pos)
            c.drawText(rem, br - timePaint.measureText(rem), barY + 18 * dp, timePaint)
        }

        // Controls
        val cy = shape.bottom - pad - 16 * dp
        val cx = shape.centerX(); val gapX = 72 * dp; val hit = 26 * dp
        prevC.set(cx - gapX - hit, cy - hit, cx - gapX + hit, cy + hit)
        playC.set(cx - hit, cy - hit, cx + hit, cy + hit)
        nextC.set(cx + gapX - hit, cy - hit, cx + gapX + hit, cy + hit)
        drawSkip(c, prevC.centerX(), cy, forward = false)
        if (m.playing) drawPause(c, cx, cy) else drawPlay(c, cx, cy)
        drawSkip(c, nextC.centerX(), cy, forward = true)
        if (m.playing) postInvalidateDelayed(500) // progress ticks while the card is open
    }

    private fun drawPlaceholder(c: Canvas, a: Float) {
        titlePaint.alpha = (255 * a).toInt(); subPaint.alpha = (255 * a).toInt()
        val t1 = "ZedIsland"; val t2 = "Nothing playing · tap to collapse"
        c.drawText(t1, shape.centerX() - titlePaint.measureText(t1) / 2, shape.centerY(), titlePaint)
        c.drawText(t2, shape.centerX() - subPaint.measureText(t2) / 2, shape.centerY() + 22 * dp, subPaint)
    }

    private fun drawArt(c: Canvas, bmp: Bitmap?, dst: RectF, radius: Float, alpha: Float) {
        if (bmp == null || bmp.isRecycled) {
            placeholderArt.alpha = (255 * alpha).toInt()
            c.drawRoundRect(dst, radius, radius, placeholderArt)
            // Simple note glyph
            white.alpha = (200 * alpha).toInt()
            val r = dst.width() * 0.12f
            c.drawCircle(dst.centerX() - r, dst.centerY() + dst.height() * 0.18f, r, white)
            c.drawRect(dst.centerX() - r * 0.2f + r * 0.6f, dst.top + dst.height() * 0.25f, dst.centerX() + r * 0.6f + r * 0.4f, dst.centerY() + dst.height() * 0.18f, white)
            return
        }
        val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val scale = maxOf(dst.width() / bmp.width, dst.height() / bmp.height)
        shader.setLocalMatrix(Matrix().apply {
            setScale(scale, scale)
            postTranslate(dst.centerX() - bmp.width * scale / 2, dst.centerY() - bmp.height * scale / 2)
        })
        artPaint.shader = shader; artPaint.alpha = (255 * alpha).toInt()
        c.drawRoundRect(dst, radius, radius, artPaint)
    }

    private fun drawPlay(c: Canvas, cx: Float, cy: Float) {
        val s = 13 * dp
        path.reset(); path.moveTo(cx - s * 0.7f, cy - s); path.lineTo(cx + s, cy); path.lineTo(cx - s * 0.7f, cy + s); path.close()
        c.drawPath(path, white)
    }

    private fun drawPause(c: Canvas, cx: Float, cy: Float) {
        val h = 13 * dp; val w = 5 * dp; val g = 4 * dp
        c.drawRoundRect(cx - g - w, cy - h, cx - g, cy + h, 2 * dp, 2 * dp, white)
        c.drawRoundRect(cx + g, cy - h, cx + g + w, cy + h, 2 * dp, 2 * dp, white)
    }

    private fun drawSkip(c: Canvas, cx: Float, cy: Float, forward: Boolean) {
        val s = 9 * dp; val dir = if (forward) 1 else -1
        for (k in 0..1) {
            val x0 = cx + dir * (k * s - s)
            path.reset(); path.moveTo(x0, cy - s); path.lineTo(x0 + dir * s, cy); path.lineTo(x0, cy + s); path.close()
            c.drawPath(path, white)
        }
        val bx = cx + dir * s
        c.drawRect(minOf(bx, bx + dir * 2.5f * dp), cy - s, maxOf(bx, bx + dir * 2.5f * dp), cy + s, white)
    }

    private fun fmt(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

    /** Which control a tap on the expanded player hit. */
    fun hitTest(x: Float, y: Float): Hit = when {
        media == null || expandedFraction < 1f -> Hit.OTHER
        prevC.contains(x, y) -> Hit.PREV
        playC.contains(x, y) -> Hit.PLAY_PAUSE
        nextC.contains(x, y) -> Hit.NEXT
        textArea.contains(x, y) -> Hit.OPEN_APP
        else -> Hit.OTHER
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            android.util.Log.i("ZedIsland", "tap at ${event.x},${event.y}")
            performClick(); onTouchUp(event.x, event.y)
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
