package com.zedisland.island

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
import com.zedisland.island.calib.Calibration
import com.zedisland.island.calib.CalibrationStore
import com.zedisland.island.media.MediaInfo
import com.zedisland.island.media.MediaSource
import com.zedisland.island.messages.MessageInfo
import com.zedisland.island.messages.MessageSource
import com.zedisland.island.power.BatteryInfo
import com.zedisland.island.power.BatterySource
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
    /**
     * Two windows: [view] draws the island in a window that never moves or resizes and ignores
     * touches (so it cannot block the apps below); [touchView] is an invisible window over the island
     * that takes the touches and is resized freely. Resizing the drawing window made Android show a
     * stretched old frame (the island jumped) and stall the first frame (the animation popped).
     */
    private var touchView: android.view.View? = null
    private var touchLp: WindowManager.LayoutParams? = null
    private var added = false // true once wm.addView returned; updateViewLayout is valid from then on
    private var lp: WindowManager.LayoutParams? = null
    private var expanded = false
    private var t = 0f // 0 = collapsed, 1 = expanded card
    private var c = 0f // 0 = idle circle over camera, 1 = now-playing pill
    private var animator: ValueAnimator? = null
    private var haloAnimator: ValueAnimator? = null
    /** True from just before a morph starts until it ends: the window stays at its widest size. */
    private var windowHold = false
    private var compactAnimator: ValueAnimator? = null

    // Transient notices (charging): shown over the idle circle / music pill for a few seconds.
    /** One transient notice: either a charging event or a message preview. */
    data class Notice(val kind: BatterySource.Event?, val battery: BatteryInfo?, val message: MessageInfo?, val startedAt: Long)
    private var k = 0f // 0 = no notice, 1 = notice pill fully shown
    private var notice: Notice? = null
    private var noticeAnimator: ValueAnimator? = null
    private val hideNoticeRunnable = Runnable { hideNotice() }
    private val batterySource = BatterySource(ctx, onState = { onBattery(it) }, onEvent = { ev, info -> showNotice(ev, info) })

    // Persistent charging ring around the camera (setting + long-press to hide until next plug-in).
    private val settings = IslandSettings(ctx)
    private var battery: BatteryInfo? = null
    private var ringHidden = false
    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> view?.post { apply() } }

    // Ring animation: sweeps in from empty when it appears, winds back out when it hides,
    // and glides between levels. Runs only during those transitions.
    private var ringShown = false          // current target
    private var ringFill = 0f              // 0 = hidden, 1 = fully swept in
    private var ringLevel = 0f             // displayed level (animated)
    private var ringInfo: BatteryInfo? = null // last info, kept while the ring winds out after unplug
    private var ringAnimator: ValueAnimator? = null
    private var levelAnimator: ValueAnimator? = null

    // Long-press
    private var longPressed = false
    private val longPress = Runnable {
        longPressed = true
        onLongPress()
    }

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
        val v = IslandView(ctx) { false }
        // Drawing window: pinned at the screen's top-left, so its pixels ARE screen pixels; sized once
        // per layout (rotation), never during an animation; never touchable.
        val p = WindowManager.LayoutParams(
            1, 1, windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0; y = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "ZedIsland"
        }
        // Touch window: invisible, follows the island's current extent.
        val tv = object : android.view.View(ctx) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
                return onTouch(event)
            }
            override fun performClick(): Boolean = super.performClick()
        }
        val tp = WindowManager.LayoutParams(
            1, 1, windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, // tap outside closes the player
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "ZedIsland touch"
        }
        view = v; lp = p; touchView = tv; touchLp = tp
        wm.addView(v, p)
        wm.addView(tv, tp)
        added = true
        store.sp.registerOnSharedPreferenceChangeListener(prefListener)
        layout()
        mediaSource.start()
        settings.sp.registerOnSharedPreferenceChangeListener(settingsListener)
        batterySource.start()
        MessageSource.sink = { m -> view?.post { showMessage(m) } }
        playHalo()

    }

    fun detach() {
        mediaSource.stop()
        batterySource.stop()
        MessageSource.sink = null
        settings.sp.unregisterOnSharedPreferenceChangeListener(settingsListener)
        view?.removeCallbacks(longPress)
        ringAnimator?.cancel(); levelAnimator?.cancel()
        haloAnimator?.cancel()
        noticeAnimator?.cancel(); view?.removeCallbacks(hideNoticeRunnable)
        animator?.cancel(); compactAnimator?.cancel()
        view?.removeCallbacks(autoCollapse)
        store.sp.unregisterOnSharedPreferenceChangeListener(prefListener)
        view?.let { runCatching { wm.removeView(it) } }
        touchView?.let { runCatching { wm.removeView(it) } }
        view = null; lp = null; touchView = null; touchLp = null; added = false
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
        // A visible notice: a tap on a message opens its app; any other tap or any swipe dismisses it.
        if (notice != null && !expanded) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY }
                MotionEvent.ACTION_UP -> {
                    val moved = kotlin.math.abs(e.rawX - downX) > slop || kotlin.math.abs(e.rawY - downY) > slop
                    val msg = notice?.message
                    if (msg != null && !moved) { Log.i(TAG, "message tapped: open app"); openMessage(msg) }
                    else Log.i(TAG, "notice dismissed by ${if (moved) "swipe" else "tap"}")
                    hideNotice()
                }
            }
            return true
        }
        // Raw coordinates: the window resizes while dragging, so window-local ones would jump.
        val dx = e.rawX - downX; val dy = e.rawY - downY
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX; downY = e.rawY; drag = Drag.NONE
                longPressed = false
                if (!expanded) v.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                v.pressedHit = if (expanded) v.hitTest(e.rawX, e.rawY) else IslandView.Hit.OTHER
                velocity?.recycle(); velocity = VelocityTracker.obtain().also { it.addMovement(e) }
                v.removeCallbacks(autoCollapse)
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(e)
                if (longPressed) return true
                if (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop) v.removeCallbacks(longPress)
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
                v.removeCallbacks(longPress)
                v.pressedHit = IslandView.Hit.OTHER
                if (longPressed) { longPressed = false; drag = Drag.NONE; velocity?.recycle(); velocity = null; return true }
                velocity?.addMovement(e); velocity?.computeCurrentVelocity(1000)
                val vx = velocity?.xVelocity ?: 0f; val vy = velocity?.yVelocity ?: 0f
                velocity?.recycle(); velocity = null
                val cancelled = e.actionMasked == MotionEvent.ACTION_CANCEL
                when (drag) {
                    Drag.NONE -> if (!cancelled) onTap(e.rawX, e.rawY)
                    Drag.COLLAPSE -> setExpanded(cancelled.not() && !(t < 0.75f || vy < -flingMin), settle = true)
                    Drag.HIDE_PILL -> {
                        val fling = kotlin.math.abs(vx) > flingMin || vy < -flingMin
                        if (!cancelled && (c < 0.6f || fling)) { pillHidden = true; Haptics.commit(v); Log.i(TAG, "pill hidden by swipe") }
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
            IslandView.Hit.PREV -> { Haptics.control(v); mediaSource.previous() }
            IslandView.Hit.PLAY_PAUSE -> { Haptics.control(v); mediaSource.playPause() }
            IslandView.Hit.NEXT -> { Haptics.control(v); mediaSource.next() }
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
        if (changed) view?.let { if (e) Haptics.expand(it) else Haptics.collapse(it) }
        expanded = e
        animator?.cancel()
        val run = {
            animator = ValueAnimator.ofFloat(t, if (e) 1f else 0f).apply {
                duration = if (e) Motion.OPEN_MS else Motion.CLOSE_MS
                interpolator = when {
                    settle && !changed -> SpringInterpolator.SETTLE
                    e -> SpringInterpolator.OPEN
                    else -> SpringInterpolator.CLOSE
                }
                addUpdateListener { t = it.animatedValue as Float; apply() }
                addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { releaseWindow() } })
                start()
            }
        }
        if (e && t == 0f) prepareWindow(run) else run()
        if (e) scheduleAutoCollapse() else view?.removeCallbacks(autoCollapse)
    }

    /** First start only: the Google-coloured ring fades in round the camera, turns for a few seconds, then fades out. */
    private fun playHalo() {
        if (settings.haloIntroSeen) return
        settings.haloIntroSeen = true
        haloAnimator?.cancel()
        haloAnimator = ValueAnimator.ofFloat(0f, 1f, 1f, 0f).apply {
            duration = Motion.HALO_IN_MS + Motion.HALO_HOLD_MS + Motion.HALO_OUT_MS
            val inEnd = Motion.HALO_IN_MS.toFloat() / duration
            val outStart = (Motion.HALO_IN_MS + Motion.HALO_HOLD_MS).toFloat() / duration
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener {
                val p = it.animatedFraction
                val h = when { p < inEnd -> p / inEnd; p > outStart -> 1f - (p - outStart) / (1f - outStart); else -> 1f }
                view?.halo = h; view?.invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { view?.halo = 0f; view?.invalidate() }
            })
            start()
        }
    }

    private fun onBattery(info: BatteryInfo) {
        val wasPlugged = battery?.plugged == true
        battery = info
        if (info.plugged && !wasPlugged) ringHidden = false // a hidden ring comes back on the next plug-in
        apply()
    }

    /** Ring shown around the camera while charging, unless turned off or hidden by long-press. */
    private fun chargeRing(): BatteryInfo? =
        battery?.takeIf { it.plugged && !ringHidden && settings.chargingRing == IslandSettings.ChargingRing.ALWAYS }

    /** Starts the show/hide or level animation when the wanted ring state changes. */
    private fun updateRing() {
        val want = chargeRing()
        if (want != null) {
            if (ringInfo == null) ringLevel = want.levelPct.toFloat()
            else if (want.levelPct.toFloat() != ringLevel && levelAnimator?.isRunning != true) {
                levelAnimator?.cancel()
                levelAnimator = ValueAnimator.ofFloat(ringLevel, want.levelPct.toFloat()).apply {
                    duration = 600; interpolator = SpringInterpolator.SETTLE
                    addUpdateListener { ringLevel = it.animatedValue as Float; view?.invalidate(); pushRing() }
                    start()
                }
            }
            ringInfo = want
        }
        val show = want != null
        if (show == ringShown) return
        ringShown = show
        if (show) ringLevel = want!!.levelPct.toFloat()
        ringAnimator?.cancel()
        ringAnimator = ValueAnimator.ofFloat(ringFill, if (show) 1f else 0f).apply {
            duration = if (show) 900 else 450
            interpolator = if (show) SpringInterpolator.SETTLE else SpringInterpolator.CLOSE
            addUpdateListener { ringFill = it.animatedValue as Float; pushRing(); view?.invalidate() }
            start()
        }
        Log.i(TAG, "charging ring: ${if (show) "sweep in" else "wind out"}")
    }

    private fun pushRing() {
        val v = view ?: return
        v.chargeRing = if (ringFill > 0f) ringInfo else null
        v.ringFill = ringFill
        v.ringLevel = ringLevel
    }

    private fun onLongPress() {
        val v = view ?: return
        if (battery?.plugged == true && settings.chargingRing == IslandSettings.ChargingRing.ALWAYS) {
            ringHidden = !ringHidden
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            Log.i(TAG, "long-press: charging ring ${if (ringHidden) "hidden until next plug-in" else "shown"}")
            apply()
        } else {
            Log.i(TAG, "long-press: nothing to toggle")
        }
    }

    private fun showNotice(kind: BatterySource.Event, info: BatteryInfo) {
        if (expanded || view == null) return // don't interrupt the open player
        if (settings.chargingRing == IslandSettings.ChargingRing.OFF) return
        if (notice?.message != null) return // a message being read is not replaced by a charging event
        notice = Notice(kind, info, null, android.os.SystemClock.uptimeMillis())
        view?.notice = notice
        animateNotice(1f)
        view?.removeCallbacks(hideNoticeRunnable)
        view?.postDelayed(hideNoticeRunnable, NOTICE_MS)
    }

    /** New message: shown for a few seconds; a newer one replaces it; never interrupts the open player. */
    private fun showMessage(m: MessageInfo) {
        if (expanded || view == null) return
        Log.i(TAG, "message notice shown pkg=${m.packageName}")
        notice = Notice(null, null, m, android.os.SystemClock.uptimeMillis())
        view?.notice = notice
        if (k < 1f) animateNotice(1f) else apply()
        view?.removeCallbacks(hideNoticeRunnable)
        view?.postDelayed(hideNoticeRunnable, MESSAGE_MS)
    }

    private fun openMessage(m: MessageInfo) {
        val pi = m.openIntent ?: ctx.packageManager.getLaunchIntentForPackage(m.packageName)?.let {
            android.app.PendingIntent.getActivity(ctx, 0, it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK), android.app.PendingIntent.FLAG_IMMUTABLE)
        } ?: return
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                val o = android.app.ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                pi.send(ctx, 0, null, null, null, null, o.toBundle())
            } else pi.send()
        }.onFailure { Log.w(TAG, "open message failed: ${it.javaClass.simpleName}") }
    }

    private fun hideNotice() {
        view?.removeCallbacks(hideNoticeRunnable)
        if (notice == null) return
        animateNotice(0f) { notice = null; view?.notice = null; apply() }
    }

    private fun animateNotice(target: Float, end: (() -> Unit)? = null) {
        noticeAnimator?.cancel()
        val run = {
            noticeAnimator = ValueAnimator.ofFloat(k, target).apply {
                duration = if (target == 1f) Motion.NOTICE_IN_MS else Motion.NOTICE_OUT_MS
                interpolator = if (target == 1f) SpringInterpolator.OPEN else SpringInterpolator.CLOSE
                addUpdateListener { k = it.animatedValue as Float; apply() }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(a: android.animation.Animator) { cancelled = true }
                    override fun onAnimationEnd(a: android.animation.Animator) {
                        if (!cancelled) { end?.invoke(); releaseWindow() }
                    }
                })
                start()
            }
        }
        if (target == 1f && k == 0f) prepareWindow(run) else run()
    }

    /** Widens the touch window for the whole morph (so touches land during it), then runs [start]. */
    private fun prepareWindow(start: () -> Unit) {
        if (view == null) return
        // The drawing window never resizes, so nothing to wait for: widen the touch window and go.
        windowHold = true
        apply()
        start()
    }

    private fun releaseWindow() {
        val running = animator?.isRunning == true || compactAnimator?.isRunning == true || noticeAnimator?.isRunning == true
        if (!running && windowHold) { windowHold = false; apply() }
    }

    private fun showPill() = media != null && !pillHidden

    private fun animatePill() {
        val target = if (showPill()) 1f else 0f
        if (c == target) { apply(); return }
        compactAnimator?.cancel()
        val run = {
            compactAnimator = ValueAnimator.ofFloat(c, target).apply {
                duration = if (target == 1f) Motion.PILL_IN_MS else Motion.PILL_OUT_MS
                interpolator = if (target == 1f) SpringInterpolator.OPEN else SpringInterpolator.CLOSE
                addUpdateListener { c = it.animatedValue as Float; apply() }
                addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { releaseWindow() } })
                start()
            }
        }
        if (target == 1f && c == 0f) prepareWindow(run) else run()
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

        // Notch-anchored geometry: every state below gets its horizontal span from the SAME anchor
        // (cutout left edge / centre / right edge), so the island always grows out of the camera and
        // no state ever shifts sideways. See NotchGeometry.
        val notch = NotchGeometry.position(hole.cx, sw)
        val side = when (notch) { // which way the content runs: away from the camera
            NotchPosition.LEFT -> IslandView.Side.RIGHT
            NotchPosition.RIGHT -> IslandView.Side.LEFT
            NotchPosition.CENTER -> IslandView.Side.CENTER
        }
        val pillMargin = 4 * d
        val cardMargin = 8 * d
        fun anchored(width: Float, top: Float, bottom: Float, margin: Float): RectF {
            val span = NotchGeometry.span(notch, idle.left, idle.right, width, sw, margin)
            return RectF(span.left, top, span.right, bottom)
        }
        val ph = maxOf(hole.h, 28 * d)
        val pillTop = hole.cy - ph / 2; val pillBottom = hole.cy + ph / 2
        // Pill grows to hold the playback time plus the equalizer / AD badge; a centred pill needs room on both sides.
        val compact = anchored(hole.w + (if (notch == NotchPosition.CENTER) 120 else 104) * d, pillTop, pillBottom, pillMargin)
        // Charging notice: wider, same anchor.
        val noticeRect = anchored(hole.w + (if (notch == NotchPosition.CENTER) 200 else 172) * d, pillTop, pillBottom, pillMargin)
        // Below the status bar: nothing draws over it and every tap on it is delivered. Still clears the camera.
        val cardTop = maxOf(cfg.statusBarPx.toFloat(), hole.cy + r) + 6 * d
        val cardW = minOf(sw - 2 * cardMargin, 360 * d)
        // Message preview card: same anchor, so it unrolls from the camera side.
        val msgNotice = notice?.message
        val shownNoticeRect = if (msgNotice != null) anchored(cardW, cardTop, cardTop + 68 * d, cardMargin) else noticeRect
        val collapsed = lerpRect(lerpRect(idle, compact, c), shownNoticeRect, k)

        // Expanded player card: same anchor again.
        val eh = if (media != null) 176 * d else 150 * d
        val exp = anchored(cardW, cardTop, cardTop + eh, cardMargin)

        val shape = lerpRect(collapsed, exp, f)

        // Touch area while collapsed: the island span (at least 48dp wide); in app-overlay mode it
        // also reaches 24dp below the status bar, because the status bar eats touches above that.
        val touchW = maxOf(collapsed.width(), 48 * d)
        val tLeft = (collapsed.centerX() - touchW / 2).coerceIn(0f, sw - touchW)
        val tBottom = if (needsTouchStrip) maxOf(collapsed.bottom, cfg.statusBarPx.toFloat()) + 24 * d
                      else maxOf(collapsed.bottom, hole.cy + 24 * d)
        val touch = RectF(tLeft, 0f, tLeft + touchW, tBottom)

        // While anything is morphing the window stays one fixed size that fits every shape involved:
        // resizing an overlay window on each frame makes it lag behind the drawing (the pill jumps or
        // drifts). It snaps to the tight size once, when the animation is over.
        val morphing = windowHold || (f > 0f && f < 1f) || (c > 0f && c < 1f) || (k > 0f && k < 1f)
        val win = if (morphing) RectF(idle).apply {
            if (media != null || c > 0f) union(compact)
            if (notice != null || k > 0f) union(shownNoticeRect.takeIf { msgNotice != null } ?: noticeRect)
            if (f > 0f || expanded) union(exp)
            union(touch)
        } else RectF(shape).apply { if (f < 1f) union(touch) }
        val w = Rect(win.left.roundToInt(), win.top.roundToInt(), win.right.roundToInt(), win.bottom.roundToInt())

        // Touch window follows the island; it draws nothing, so its resize lag is invisible.
        val tp = touchLp
        var touchChanged = false
        if (tp != null) {
            val tw = w.width().coerceAtLeast(1); val th = w.height().coerceAtLeast(1)
            touchChanged = tp.x != w.left || tp.y != w.top || tp.width != tw || tp.height != th
            tp.x = w.left; tp.y = w.top; tp.width = tw; tp.height = th
        }
        // Drawing window: full width, tall enough for the biggest card; only changes on rotation.
        val drawH = (cardTop + 176 * d + 16 * d).roundToInt()
        val drawW = cfg.widthPx
        val windowChanged = p.width != drawW || p.height != drawH || p.x != 0 || p.y != 0
        p.x = 0; p.y = 0; p.width = drawW; p.height = drawH
        // The drawing window sits at the screen origin, so screen pixels are its pixels.
        v.shape.set(shape)
        v.hole.set(idle)
        v.touchRect.set(win)
        v.side = side
        v.compactFraction = c
        v.noticeFraction = k
        updateRing(); pushRing()
        v.expandedFraction = f
        v.media = media
        v.calibrate = store.previewing
        v.showTouchArea = store.previewing && f == 0f
        // Not isAttachedToWindow: that is false until the first traversal, which skipped the first layout.
        // Only when it really changed: a relayout request per frame floods the window manager and the
        // window then trails the animation by hundreds of milliseconds.
        if (added && windowChanged) wm.updateViewLayout(v, p)
        if (added && touchChanged) touchView?.let { tv -> touchLp?.let { wm.updateViewLayout(tv, it) } }

        v.invalidate()
        if ((f == 0f || f == 1f) && (c == 0f || c == 1f) && (k == 0f || k == 1f)) {
            Log.i(TAG, "layout t=$f c=$c k=$k hole=$hole src=${state.resolution.source} ${state.resolution.reason} " +
                "action=${state.resolution.action} window=$w type=${if (needsTouchStrip) "app" else "a11y"}")
            validate(v, Rect(0, 0, p.width, p.height))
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
        const val NOTICE_MS = 3500L
        const val MESSAGE_MS = 5000L
    }
}
