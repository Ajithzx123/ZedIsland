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
class IslandView(context: Context, private val onTouch: (MotionEvent) -> Boolean) : View(context) {

    enum class Side { LEFT, CENTER, RIGHT } // where the camera is; the pill extends away from it
    enum class Hit { PREV, PLAY_PAUSE, NEXT, OPEN_APP, OTHER }

    val shape = RectF()
    val hole = RectF()
    var side = Side.CENTER
    var compactFraction = 0f
    /** 0..1 morph into the transient notice pill (charging); [notice] is what it shows. */
    var noticeFraction = 0f
    var notice: IslandController.Notice? = null
    /** Non-null while charging and the persistent ring is enabled: drawn around the camera. */
    var chargeRing: com.zedisland.proto.power.BatteryInfo? = null
    var ringFill = 0f   // 0..1 sweep-in / wind-out progress
    var ringLevel = 0f  // displayed level, animated between battery updates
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

        // Persistent charging ring (the notice draws its own animated ring while it is showing).
        val ringInfo = chargeRing
        if (ringInfo != null && !calibrate && expandedFraction < 0.3f && !(notice != null && noticeFraction > 0.6f)) {
            val fade = (ringFill * 2f).coerceAtMost(1f) * (1f - expandedFraction / 0.3f)
            drawLevelRing(canvas, ringLevel, ringFill, fade)
        }

        val m = media
        if (expandedFraction > 0.6f) {
            val a = ((expandedFraction - 0.6f) / 0.4f).coerceIn(0f, 1f)
            if (m != null) drawPlayer(canvas, m, a) else drawPlaceholder(canvas, a)
        } else if (notice != null && noticeFraction > 0.6f && expandedFraction < 0.2f) {
            drawNotice(canvas, notice!!, ((noticeFraction - 0.6f) / 0.4f).coerceIn(0f, 1f))
        } else if (m != null && compactFraction > 0.6f && expandedFraction < 0.2f && noticeFraction < 0.2f) {
            drawCompact(canvas, m, ((compactFraction - 0.6f) / 0.4f).coerceIn(0f, 1f))
        }
    }

    // ---- compact pill: [camera] time ... equalizer (or AD badge), laid out away from the camera ----

    private val clockPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 14 * dp; isFakeBoldText = true }
    private val adPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 10.5f * dp; isFakeBoldText = true }
    private val adBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC107.toInt() }

    /**
     * Playback time for the pill: music counts up (time played), ads count down (time left),
     * live streams (no duration) say LIVE.
     */
    private fun playbackText(m: MediaInfo): String {
        val pos = m.currentPositionMs()
        return when {
            m.durationMs <= 0 -> if (m.isAd) "" else "LIVE"
            m.isAd -> fmt(m.durationMs - pos)
            else -> fmt(pos)
        }
    }

    private fun drawCompact(c: Canvas, m: MediaInfo, alpha: Float) {
        val s = shape.height() * 0.62f
        val cy = shape.centerY()
        val pad = 12 * dp
        val time = playbackText(m)
        clockPaint.alpha = (255 * alpha).toInt()
        val baseline = cy - (clockPaint.descent() + clockPaint.ascent()) / 2
        val indicatorRight: Float
        when (side) {
            Side.RIGHT -> {
                c.drawText(time, hole.right + 8 * dp, baseline, clockPaint)
                indicatorRight = shape.right - pad
            }
            Side.LEFT -> {
                c.drawText(time, hole.left - 8 * dp - clockPaint.measureText(time), baseline, clockPaint)
                indicatorRight = shape.left + pad + 24 * dp
            }
            Side.CENTER -> {
                c.drawText(time, shape.left + pad, baseline, clockPaint)
                indicatorRight = shape.right - pad
            }
        }
        if (m.isAd) {
            drawAdBadge(c, indicatorRight, cy, alpha)
            if (m.playing) postInvalidateDelayed(1000 - m.currentPositionMs() % 1000) // tick on the second
        } else {
            drawEqualizer(c, indicatorRight, cy, s, m.playing, alpha)
            if (m.playing) postInvalidateOnAnimation() // bars animate (and time updates) only while visible and playing
        }
    }

    // ---- charging notice: level ring around the camera, bolt + label, percentage ----

    private val ringTrack = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x33FFFFFF }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val pctPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15 * dp; isFakeBoldText = true }
    private val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringRect = RectF()

    private fun drawNotice(c: Canvas, n: IslandController.Notice, alpha: Float) {
        n.message?.let { drawMessage(c, it, alpha); return }
        val battery = n.battery ?: return
        val a = (255 * alpha).toInt()
        val level = battery.levelPct.coerceIn(0, 100)
        val color = levelColor(level)
        // Ring fills from empty to the level with a spring over ~0.9 s, then drawing stops.
        val elapsed = (SystemClock.uptimeMillis() - n.startedAt) / 900f
        drawLevelRing(c, level.toFloat(), SpringInterpolator.SETTLE.getInterpolation(elapsed.coerceIn(0f, 1f)), alpha)

        // Label and percentage on the side away from the camera.
        val cy = shape.centerY()
        val label = if (n.kind == com.zedisland.proto.power.BatterySource.Event.FULLY_CHARGED) "Fully charged" else "Charging"
        val pct = "$level%"
        clockPaint.alpha = a
        pctPaint.color = color; pctPaint.alpha = a
        val baseline = cy - (clockPaint.descent() + clockPaint.ascent()) / 2
        val pad = 12 * dp
        val boltW = 9 * dp
        val labelStart: Float; val pctRight: Float
        when (side) {
            Side.LEFT -> { pctRight = hole.left - 8 * dp; labelStart = shape.left + pad }
            Side.RIGHT -> { labelStart = hole.right + 8 * dp; pctRight = shape.right - pad }
            Side.CENTER -> { labelStart = shape.left + pad; pctRight = shape.right - pad }
        }
        drawBolt(c, labelStart, cy, boltW, color, a)
        if (side != Side.LEFT) c.drawText(label, labelStart + boltW + 5 * dp, baseline, clockPaint)
        c.drawText(pct, pctRight - pctPaint.measureText(pct), cy - (pctPaint.descent() + pctPaint.ascent()) / 2, pctPaint)
        if (elapsed < 1f) postInvalidateOnAnimation()
    }

    // ---- message preview: [avatar + app badge]  Title / one-line text, beside (or below) the camera ----

    private val msgTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 14 * dp; isFakeBoldText = true }
    private val msgText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB0B0B5.toInt(); textSize = 13 * dp }
    private val badgeRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val rect = RectF()

    private fun drawMessage(c: Canvas, m: com.zedisland.proto.messages.MessageInfo, alpha: Float) {
        val a = (255 * alpha).toInt()
        val pad = 14 * dp
        val avatarS = 36 * dp
        // Content row: beside the camera when it sits at a side, below it when it is centred.
        val rowLeft: Float; val rowRight: Float; val cy: Float
        when (side) {
            Side.RIGHT -> { rowLeft = hole.right + 10 * dp; rowRight = shape.right - pad; cy = shape.centerY() }
            Side.LEFT -> { rowLeft = shape.left + pad; rowRight = hole.left - 10 * dp; cy = shape.centerY() }
            Side.CENTER -> { rowLeft = shape.left + pad; rowRight = shape.right - pad; cy = (hole.bottom + shape.bottom) / 2f }
        }
        // Avatar: sender photo with a small app badge, or just the app icon.
        rect.set(rowLeft, cy - avatarS / 2, rowLeft + avatarS, cy + avatarS / 2)
        if (m.avatar != null) {
            drawArt(c, m.avatar, rect, avatarS / 2, alpha)
            val bs = 16 * dp
            val bx = rect.right - bs * 0.75f; val by = rect.bottom - bs * 0.75f
            c.drawCircle(bx + bs / 2, by + bs / 2, bs / 2 + 1.5f * dp, badgeRing.apply { this.alpha = a })
            drawArt(c, m.appIcon, RectF(bx, by, bx + bs, by + bs), bs / 2, alpha)
        } else drawArt(c, m.appIcon, rect, 9 * dp, alpha)

        val tx = rect.right + 10 * dp
        val tw = (rowRight - tx).coerceAtLeast(0f)
        msgTitle.alpha = a; msgText.alpha = a
        val title = m.title.ifBlank { m.appName }
        c.drawText(TextUtils.ellipsize(title, msgTitle, tw, TextUtils.TruncateAt.END).toString(), tx, cy - 3 * dp, msgTitle)
        val body = m.text.ifBlank { m.appName }
        c.drawText(TextUtils.ellipsize(body, msgText, tw, TextUtils.TruncateAt.END).toString(), tx, cy + 15 * dp, msgText)
    }

    private fun levelColor(level: Int) = if (level < 20) 0xFFFF453A.toInt() else 0xFF30D158.toInt()

    /** Battery level as a ring just inside the island's camera circle. [fill] 0..1 animates the sweep. */
    private fun drawLevelRing(c: Canvas, levelPct: Float, fill: Float, alpha: Float) {
        val level = levelPct.coerceIn(0f, 100f)
        val stroke = 2.5f * dp
        val r = minOf(hole.width(), hole.height()) / 2f - stroke
        ringRect.set(hole.centerX() - r, hole.centerY() - r, hole.centerX() + r, hole.centerY() + r)
        ringTrack.strokeWidth = stroke; ringTrack.alpha = (0x33 * alpha).toInt()
        ring.strokeWidth = stroke; ring.color = levelColor(level.toInt()); ring.alpha = (255 * alpha).toInt()
        c.drawArc(ringRect, 0f, 360f, false, ringTrack)
        c.drawArc(ringRect, -90f, 360f * level / 100f * fill, false, ring)
    }

    private fun drawBolt(c: Canvas, left: Float, cy: Float, w: Float, color: Int, a: Int) {
        val h = w * 1.6f; val top = cy - h / 2
        path.reset()
        path.moveTo(left + w * 0.62f, top)
        path.lineTo(left, top + h * 0.56f)
        path.lineTo(left + w * 0.45f, top + h * 0.56f)
        path.lineTo(left + w * 0.35f, top + h)
        path.lineTo(left + w, top + h * 0.42f)
        path.lineTo(left + w * 0.55f, top + h * 0.42f)
        path.close()
        boltPaint.color = color; boltPaint.alpha = a
        c.drawPath(path, boltPaint)
    }

    /** Yellow "AD" chip, right-aligned at [right]. */
    private fun drawAdBadge(c: Canvas, right: Float, cy: Float, alpha: Float): Float {
        val label = "AD"
        val w = adPaint.measureText(label) + 10 * dp; val h = 16 * dp
        adBg.alpha = (255 * alpha).toInt(); adPaint.alpha = (255 * alpha).toInt()
        c.drawRoundRect(right - w, cy - h / 2, right, cy + h / 2, 4 * dp, 4 * dp, adBg)
        c.drawText(label, right - w + 5 * dp, cy - (adPaint.descent() + adPaint.ascent()) / 2, adPaint)
        return w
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
        var titleX = tx
        if (m.isAd) {
            val titleMid = artRect.top + 26 * dp + (titlePaint.ascent() + titlePaint.descent()) / 2
            val bw = adPaint.measureText("AD") + 10 * dp
            drawAdBadge(c, tx + bw, titleMid, a)
            titleX = tx + bw + 8 * dp
        }
        // During YouTube ads the session still carries the upcoming video's title: label it as such.
        val title = if (m.isAd) "Advertisement" else m.title.ifEmpty { "Unknown title" }
        val sub = if (m.isAd) (if (m.title.isNotEmpty()) "Up next: ${m.title}" else "") else m.artist
        c.drawText(TextUtils.ellipsize(title, titlePaint, tw - (titleX - tx), TextUtils.TruncateAt.END).toString(),
            titleX, artRect.top + 26 * dp, titlePaint)
        c.drawText(TextUtils.ellipsize(sub, subPaint, tw, TextUtils.TruncateAt.END).toString(),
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

    /** All gestures (tap, drag, outside touch) are interpreted by IslandController. */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
        return onTouch(event)
    }

    override fun performClick(): Boolean = super.performClick()
}
