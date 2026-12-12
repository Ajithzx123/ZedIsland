package com.zedisland.proto

import android.animation.ValueAnimator
import android.content.Context
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.WindowManager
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
    /** User swiped the pill away: hidden until playback stops or pauses and plays again. */
    private var pillHidden = false
    private var lastPlaying = false

    // Cached calibration (reading it re-parses the catalog): refreshed by layout(), reused per frame.
    private var cached: Calibration.State? = null

    // Gesture state
    // No pull-down-to-open: a downward swipe from the top edge is the system's notification-shade
    // gesture and the system cancels our touch stream (verified on ColorOS).
    private enum class Drag { NONE, COLLAPSE, HIDE_PILL }
    private var drag = Drag.NONE
    private var downX = 0f; private var downY = 0f
    private var velocity: VelocityTracker? = null
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val flingMin = 900 * ctx.resources.displayMetrics.density / 2.75f // px/s
    private val autoCollapse = Runnable { if (expanded && drag == Drag.NONE) setExpanded(false) }
    private val mediaSource = MediaSource(ctx) { onMedia(it) }
    val mediaStatus get() = mediaSource.status

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> view?.post { layout() } }

    fun attach() {
        if (view != null) return
        val v = IslandView(ctx) { e -> onTouch(e) }
        val p = WindowManager.LayoutParams(
            1, 1, windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or // tap outside closes the player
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
        view?.removeCallbacks(autoCollapse)
        store.sp.unregisterOnSharedPreferenceChangeListener(prefListener)
        view?.let { runCatching { wm.removeView(it) } }
        view = null; lp = null; added = false
    }

    /** Re-measure (rotation, screen on, calibration change). */
    fun layout() { cached = null; apply() }

    // ---- gestures ----

    private fun onTouch(e: MotionEvent): Boolean {
        val v = view ?: return false
        if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            if (expanded && drag == Drag.NONE) { Log.i(TAG, "outside touch: collapse"); setExpanded(false) }
            return true
        }
        // Raw coordinates: the window resizes while dragging, so window-local ones would jump.
        val dx = e.rawX - downX; val dy = e.rawY - downY
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX; downY = e.rawY; drag = Drag.NONE
                velocity?.recycle(); velocity = VelocityTracker.obtain().also { it.addMovement(e) }
                v.removeCallbacks(autoCollapse)
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(e)
                if (drag == Drag.NONE && (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop)) {
                    val horizontal = kotlin.math.abs(dx) > kotlin.math.abs(dy)
                    drag = when {
                        expanded && !horizontal && dy < 0 -> Drag.COLLAPSE
                        !expanded && showPill() && (horizontal || dy < 0) -> Drag.HIDE_PILL
                        else -> Drag.NONE
                    }
                    if (drag != Drag.NONE) { animator?.cancel(); compactAnimator?.cancel(); Log.i(TAG, "drag: $drag") }
                }
                when (drag) {
                    // Card follows the finger up; pulling down past the top is resisted (rubber band).
                    Drag.COLLAPSE -> { t = (1f + dy / (180 * d)).coerceIn(0f, 1f + 0.03f); apply() }
                    Drag.HIDE_PILL -> {
                        val dist = if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) kotlin.math.abs(dx) else -dy
                        c = (1f - dist / (90 * d)).coerceIn(0f, 1f); apply()
                    }
                    Drag.NONE -> Unit
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocity?.addMovement(e); velocity?.computeCurrentVelocity(1000)
                val vx = velocity?.xVelocity ?: 0f; val vy = velocity?.yVelocity ?: 0f
                velocity?.recycle(); velocity = null
                val cancelled = e.actionMasked == MotionEvent.ACTION_CANCEL
                when (drag) {
                    Drag.NONE -> if (!cancelled) onTap(e.x, e.y)
                    Drag.COLLAPSE -> setExpanded(cancelled.not() && !(t < 0.75f || vy < -flingMin), settle = true)
                    Drag.HIDE_PILL -> {
                        val fling = kotlin.math.abs(vx) > flingMin || vy < -flingMin
                        if (!cancelled && (c < 0.6f || fling)) { pillHidden = true; Log.i(TAG, "pill hidden by swipe") }
                        animatePill()
                    }
                }
                drag = Drag.NONE
                if (expanded) scheduleAutoCollapse()
            }
        }
        return true
    }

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

    private fun scheduleAutoCollapse() {
        view?.removeCallbacks(autoCollapse)
        view?.postDelayed(autoCollapse, AUTO_COLLAPSE_MS)
    }

    private fun setExpanded(e: Boolean, settle: Boolean = false) {
        val changed = expanded != e
        expanded = e
        animator?.cancel()
        animator = ValueAnimator.ofFloat(t, if (e) 1f else 0f).apply {
            duration = if (e) 520 else 360
            interpolator = when {
                settle && !changed -> SpringInterpolator.SETTLE
                e -> SpringInterpolator.OPEN
                else -> SpringInterpolator.CLOSE
            }
            addUpdateListener { t = it.animatedValue as Float; apply() }
            start()
        }
        if (e) scheduleAutoCollapse() else view?.removeCallbacks(autoCollapse)
    }

    private fun showPill() = media != null && !pillHidden

    private fun animatePill() {
        val target = if (showPill()) 1f else 0f
        if (c == target) { apply(); return }
        compactAnimator?.cancel()
        compactAnimator = ValueAnimator.ofFloat(c, target).apply {
            duration = if (target == 1f) 480 else 340
            interpolator = if (target == 1f) SpringInterpolator.OPEN else SpringInterpolator.CLOSE
            addUpdateListener { c = it.animatedValue as Float; apply() }
            start()
        }
    }

    /** Media started/changed/stopped: morph between idle circle and now-playing pill. */
    private fun onMedia(m: MediaInfo?) {
        // A swiped-away pill comes back when playback stops, or pauses and plays again.
        if (m == null || (m.playing && !lastPlaying)) pillHidden = false
        lastPlaying = m?.playing == true
        media = m
        view?.media = m
        Log.i(TAG, "media: ${m?.let { "${it.title} — ${it.artist} playing=${it.playing} ad=${it.isAd} art=${it.art != null} (${it.packageName})" } ?: "none"} pillHidden=$pillHidden")
        if (drag == Drag.NONE) animatePill()
    }

    // ---- geometry ----

    private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f

    private fun apply() {
        val f = t
        val v = view ?: return
        val p = lp ?: return
        val state = cached ?: Calibration.current(ctx, wm, store).also { cached = it }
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
            // Only the equalizer is shown, so the pill grows just enough to hold it.
            // Room for the playback time (counts up for music, down for ads) plus the equalizer / AD badge.
            IslandView.Side.RIGHT -> RectF(idle.left, hole.cy - ph / 2, idle.right + 104 * d, hole.cy + ph / 2)
            IslandView.Side.LEFT -> RectF(idle.left - 104 * d, hole.cy - ph / 2, idle.right, hole.cy + ph / 2)
            IslandView.Side.CENTER -> RectF(idle.left - 60 * d, hole.cy - ph / 2, idle.right + 60 * d, hole.cy + ph / 2)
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

    companion object {
        const val TAG = "ZedIsland"
        const val AUTO_COLLAPSE_MS = 6000L
    }
}
