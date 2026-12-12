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
    private var t = 0f // 0 = idle over camera, 1 = expanded
    private var animator: ValueAnimator? = null

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> view?.post { layout() } }

    fun attach() {
        if (view != null) return
        val v = IslandView(ctx) { toggle() }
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
    }

    fun detach() {
        animator?.cancel()
        store.sp.unregisterOnSharedPreferenceChangeListener(prefListener)
        view?.let { runCatching { wm.removeView(it) } }
        view = null; lp = null; added = false
    }

    /** Re-measure (rotation, screen on, calibration change). */
    fun layout() = apply(t)

    private fun toggle() {
        expanded = !expanded
        val from = t; val to = if (expanded) 1f else 0f
        animator?.cancel()
        animator = ValueAnimator.ofFloat(from, to).apply {
            duration = if (expanded) 420 else 280
            interpolator = if (expanded) OvershootInterpolator(0.8f) else DecelerateInterpolator()
            addUpdateListener { apply(it.animatedValue as Float) }
            start()
        }
    }

    // ---- geometry ----

    private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f

    private fun apply(f: Float) {
        t = f
        val v = view ?: return
        val p = lp ?: return
        val state = Calibration.current(ctx, wm, store)
        val hole = state.hole
        val cfg = state.cfg

        // Idle shape: exactly over the camera hole (black on black = invisible).
        val idle = RectF(hole.cx - hole.w / 2, hole.cy - hole.h / 2, hole.cx + hole.w / 2, hole.cy + hole.h / 2)
        val r = hole.h / 2f

        // Expanded card: as wide as allowed, centred on the camera, clamped on-screen.
        val margin = 8 * d
        val ew = minOf(cfg.widthPx - 2 * margin, 360 * d)
        val eLeft = (hole.cx - ew / 2).coerceIn(margin, cfg.widthPx - margin - ew)
        // Opens below the status bar: nothing draws over it and every tap on it is delivered
        // (in app-overlay mode the status bar owns its strip). Still clears the camera island.
        val eTop = maxOf(cfg.statusBarPx.toFloat(), hole.cy + r) + 6 * d
        val exp = RectF(eLeft, eTop, eLeft + ew, eTop + 150 * d)

        val shape = RectF(lerp(idle.left, exp.left, f), lerp(idle.top, exp.top, f),
                          lerp(idle.right, exp.right, f), lerp(idle.bottom, exp.bottom, f))

        // Touch area while idle: at least 48dp wide around the camera; in app-overlay mode it also
        // reaches 24dp below the status bar, because the status bar eats touches above that.
        val touchW = maxOf(hole.w, 48 * d)
        val tLeft = (hole.cx - touchW / 2).coerceIn(0f, cfg.widthPx - touchW)
        val tBottom = if (needsTouchStrip) maxOf(idle.bottom, cfg.statusBarPx.toFloat()) + 24 * d
                      else maxOf(idle.bottom, hole.cy + 24 * d)
        val touch = RectF(tLeft, minOf(idle.top, 0f).coerceAtLeast(0f), tLeft + touchW, tBottom)

        val win = RectF(shape).apply { if (f < 1f) union(lerpRect(touch, shape, f)) }
        val w = Rect(win.left.roundToInt(), win.top.roundToInt(), win.right.roundToInt(), win.bottom.roundToInt())

        p.x = w.left; p.y = w.top
        p.width = w.width().coerceAtLeast(1); p.height = w.height().coerceAtLeast(1)
        v.shape.set(shape.left - w.left, shape.top - w.top, shape.right - w.left, shape.bottom - w.top)
        v.expandedFraction = f
        v.calibrate = store.previewing
        v.showTouchArea = store.previewing && f == 0f
        // Not isAttachedToWindow: that is false until the first traversal, which skipped the first layout.
        if (added) wm.updateViewLayout(v, p)
        v.invalidate()
        if (f == 0f || f == 1f) {
            Log.i(TAG, "layout t=$f hole=$hole src=${state.resolution.source} ${state.resolution.reason} " +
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
