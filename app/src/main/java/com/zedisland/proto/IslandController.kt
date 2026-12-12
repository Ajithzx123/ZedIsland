package com.zedisland.proto

import android.animation.ValueAnimator
import android.content.Context
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import com.zedisland.proto.calib.Calibration
import com.zedisland.proto.calib.CalibrationStore
import com.zedisland.proto.media.MediaInfo
import com.zedisland.proto.media.MediaSource
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Owns one island window (OverlayController in the spec).
 *
 * Two hosts, same controller:
 *  - TYPE_APPLICATION_OVERLAY (OverlayService). The status bar window sits ABOVE app overlays
 *    and swallows touches inside its height, so the window also covers a transparent touch
 *    strip just below the status bar. Confirmed on Realme RMX2170 / ColorOS; same approach as
 *    Arnav-Dugad/dynamic-island-android.
 *  - TYPE_ACCESSIBILITY_OVERLAY (ZedAccessibilityService). Sits above the status bar, so the
 *    camera itself is tappable. Used by dynamicSpot, smart-edge, ajitpal/dynamic-island-android.
 */
class IslandController(
    private val ctx: Context,
    private val windowType: Int,
) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val store = CalibrationStore(ctx)
    /** Last overlay-validation result, for the Island Health / spike panel. */
    var lastValidation: String = "not run"; private set
    private val d = ctx.resources.displayMetrics.density
    private val needsTouchStrip = windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private var view: IslandView? = null
    private var added = false // true once wm.addView returned; updateViewLayout is valid from then on
    private var lp: WindowManager.LayoutParams? = null
    private var expanded = false
    private var t = 0f // 0 = collapsed, 1 = expanded card
    private var c = 0f // 0 = idle circle over camera, 1 = now-playing pill
    private var animator: ValueAnimator? = null
    private var compactAnimator: ValueAnimator? = null

    private var media: MediaInfo? = null
    private val mediaSource = MediaSource(ctx) { onMedia(it) }
    val mediaStatus get() = mediaSource.status

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> view?.post { layout() } }

    fun attach() {
        if (view != null) return
        val v = IslandView(ctx) { x, y -> onTap(x, y) }
        val p = WindowManager.LayoutParams(
            1, 1, windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "ZedIsland"
        }
        view = v; lp = p
        wm.addView(v, p)
        added = true
        store.sp.registerOnSharedPreferenceChangeListener(prefListener)
        layout()
        mediaSource.start()
    }

    fun detach() {
        mediaSource.stop()
        animator?.cancel(); compactAnimator?.cancel()
        store.sp.unregisterOnSharedPreferenceChangeListener(prefListener)
        view?.let { runCatching { wm.removeView(it) } }
        view = null; lp = null; added = false
    }

    /** Re-measure (rotation, screen on, calibration change). */
    fun layout() = apply()

    private fun onTap(x: Float, y: Float) {
        val v = view ?: return
        if (!expanded) { setExpanded(true); return }
        when (v.hitTest(x, y)) {
            IslandView.Hit.PREV -> mediaSource.previous()
            IslandView.Hit.PLAY_PAUSE -> mediaSource.playPause()
            IslandView.Hit.NEXT -> mediaSource.next()
            IslandView.Hit.OPEN_APP -> { mediaSource.openApp(); setExpanded(false) }
            IslandView.Hit.OTHER -> setExpanded(false)
        }
    }

    private fun setExpanded(e: Boolean) {
        expanded = e
        animator?.cancel()
        animator = ValueAnimator.ofFloat(t, if (e) 1f else 0f).apply {
            duration = if (e) 420 else 280
            interpolator = if (e) OvershootInterpolator(0.8f) else DecelerateInterpolator()
            addUpdateListener { t = it.animatedValue as Float; apply() }
            start()
        }
    }

    /** Media started/changed/stopped: morph between idle circle and now-playing pill. */
    private fun onMedia(m: MediaInfo?) {
        val wasActive = media != null
        media = m
        view?.media = m
        Log.i(TAG, "media: ${m?.let { "${it.title} — ${it.artist} playing=${it.playing} art=${it.art != null} (${it.packageName})" } ?: "none"}")
        if (wasActive != (m != null)) {
            compactAnimator?.cancel()
            compactAnimator = ValueAnimator.ofFloat(c, if (m != null) 1f else 0f).apply {
                duration = 380
                interpolator = if (m != null) OvershootInterpolator(0.6f) else DecelerateInterpolator()
                addUpdateListener { c = it.animatedValue as Float; apply() }
                start()
            }
        } else {
            apply() // card height / content changed
        }
    }

    // ---- geometry ----

    private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f

    private fun apply() {
        val f = t
        val v = view ?: return
        val p = lp ?: return
        val state = Calibration.current(ctx, wm, store)
        val hole = state.hole
        val cfg = state.cfg
        val sw = cfg.widthPx.toFloat()

        // Idle shape: exactly over the camera hole (black on black = invisible).
        val idle = RectF(hole.cx - hole.w / 2, hole.cy - hole.h / 2, hole.cx + hole.w / 2, hole.cy + hole.h / 2)
        val r = hole.h / 2f

        // Now-playing pill: same height as the camera island, grown away from the camera.
        val side = when {
            hole.cx < sw * 0.35f -> IslandView.Side.RIGHT
            hole.cx > sw * 0.65f -> IslandView.Side.LEFT
            else -> IslandView.Side.CENTER
        }
        val ph = maxOf(hole.h, 28 * d)
        val compact = when (side) {
            IslandView.Side.RIGHT -> RectF(idle.left, hole.cy - ph / 2, idle.right + 92 * d, hole.cy + ph / 2)
            IslandView.Side.LEFT -> RectF(idle.left - 92 * d, hole.cy - ph / 2, idle.right, hole.cy + ph / 2)
            IslandView.Side.CENTER -> RectF(idle.left - 56 * d, hole.cy - ph / 2, idle.right + 56 * d, hole.cy + ph / 2)
        }.apply { offset(when { left < 0 -> -left; right > sw -> sw - right; else -> 0f }, 0f) }
        val collapsed = lerpRect(idle, compact, c)

        // Expanded card: as wide as allowed, centred on the camera, clamped on-screen.
        val margin = 8 * d
        val ew = minOf(sw - 2 * margin, 360 * d)
        val eLeft = (hole.cx - ew / 2).coerceIn(margin, sw - margin - ew)
        // Opens below the status bar: nothing draws over it and every tap on it is delivered
        // (in app-overlay mode the status bar owns its strip). Still clears the camera island.
        val eTop = maxOf(cfg.statusBarPx.toFloat(), hole.cy + r) + 6 * d
        val eh = if (media != null) 176 * d else 150 * d
        val exp = RectF(eLeft, eTop, eLeft + ew, eTop + eh)

        val shape = lerpRect(collapsed, exp, f)

        // Touch area while collapsed: the island span (at least 48dp wide); in app-overlay mode it
        // also reaches 24dp below the status bar, because the status bar eats touches above that.
        val touchW = maxOf(collapsed.width(), 48 * d)
        val tLeft = (collapsed.centerX() - touchW / 2).coerceIn(0f, sw - touchW)
        val tBottom = if (needsTouchStrip) maxOf(collapsed.bottom, cfg.statusBarPx.toFloat()) + 24 * d
                      else maxOf(collapsed.bottom, hole.cy + 24 * d)
        val touch = RectF(tLeft, 0f, tLeft + touchW, tBottom)

        val win = RectF(shape).apply { if (f < 1f) union(lerpRect(touch, shape, f)) }
        val w = Rect(win.left.roundToInt(), win.top.roundToInt(), win.right.roundToInt(), win.bottom.roundToInt())

        p.x = w.left; p.y = w.top
        p.width = w.width().coerceAtLeast(1); p.height = w.height().coerceAtLeast(1)
        v.shape.set(shape.left - w.left, shape.top - w.top, shape.right - w.left, shape.bottom - w.top)
        v.hole.set(idle.left - w.left, idle.top - w.top, idle.right - w.left, idle.bottom - w.top)
        v.side = side
        v.compactFraction = c
        v.expandedFraction = f
        v.media = media
        v.calibrate = store.previewing
        v.showTouchArea = store.previewing && f == 0f
        // Not isAttachedToWindow: that is false until the first traversal, which skipped the first layout.
        if (added) wm.updateViewLayout(v, p)
        v.invalidate()
        if ((f == 0f || f == 1f) && (c == 0f || c == 1f)) {
            Log.i(TAG, "layout t=$f c=$c hole=$hole src=${state.resolution.source} ${state.resolution.reason} " +
                "action=${state.resolution.action} window=$w type=${if (needsTouchStrip) "app" else "a11y"}")
            validate(v, w)
        }
    }

    /**
     * Overlay validator: Android may move or resize overlay windows, so after layout compare
     * where the window actually landed with where we asked for it.
     */
    private fun validate(v: IslandView, requested: Rect) {
        v.post {
            if (!v.isAttachedToWindow) return@post
            val loc = IntArray(2); v.getLocationOnScreen(loc)
            val dx = loc[0] - requested.left; val dy = loc[1] - requested.top
            val dw = v.width - requested.width(); val dh = v.height - requested.height()
            lastValidation = if (abs(dx) <= 1 && abs(dy) <= 1 && abs(dw) <= 1 && abs(dh) <= 1) "ok"
                else "MOVED by system: dx=$dx dy=$dy dw=$dw dh=$dh"
            ctx.getSharedPreferences("health", Context.MODE_PRIVATE).edit().putString("validation", lastValidation).apply()
            Log.i(TAG, "validate: $lastValidation (actual ${loc[0]},${loc[1]} ${v.width}x${v.height})")
        }
    }

    private fun lerpRect(a: RectF, b: RectF, f: Float) =
        RectF(lerp(a.left, b.left, f), lerp(a.top, b.top, f), lerp(a.right, b.right, f), lerp(a.bottom, b.bottom, f))

    companion object { const val TAG = "ZedIsland" }
}
