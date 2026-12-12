package com.zedisland.island.calib

import android.content.Context
import android.view.WindowManager

/**
 * One alignment session. The UI (Flutter) only sends intents; the real island window previews
 * the draft live: while [begin] is active it draws the red calibration circle and the touch area.
 * Corrections are stored as dp relative to the cutout centre (see CalibrationEngine).
 */
class CalibrationSession(private val ctx: Context) {

    private val store = CalibrationStore(ctx)
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density get() = ctx.resources.displayMetrics.density

    fun begin() { store.draft = null; store.previewing = true }

    /** Leaves the session; an unsaved draft is discarded. */
    fun end() { store.previewing = false; store.draft = null }

    fun state() = Calibration.current(ctx, wm, store)

    val adjusting get() = store.draft != null

    /** Starts editing from wherever the island currently is. */
    fun startAdjust() {
        if (store.draft == null) { val s = state(); store.draft = CalibrationEngine.correctionFor(s.cfg, s.hole) }
    }

    /** Moves/resizes by physical pixels (so one tap is exactly 1 px on any density). */
    fun nudgePx(dxPx: Float, dyPx: Float, dwPx: Float, dhPx: Float) {
        startAdjust()
        val c = store.draft ?: return
        val d = density
        val w = (c.holeWidthDp ?: 0f) + dwPx / d
        val h = (c.holeHeightDp ?: 0f) + dhPx / d
        store.draft = Correction(c.offsetXDp + dxPx / d, c.offsetYDp + dyPx / d, w.coerceAtLeast(4f), h.coerceAtLeast(4f))
    }

    /**
     * Back to the best automatic placement: the device profile when one matches, otherwise what
     * Android reports. The user's own saved adjustment is deliberately ignored.
     */
    fun reset() {
        val cfg = state().cfg
        val auto = ProfileResolver.resolve(cfg, store.catalog(), null, null).correction
        store.draft = CalibrationEngine.correctionFor(cfg, CalibrationEngine.hole(cfg, auto))
    }

    /** "Even ring: looks good": approves the placement the user is looking at. */
    fun accept() {
        val s = state()
        if (store.draft != null) { save(); return }
        store.acceptedKey = ProfileResolver.acceptKey(s.cfg, s.resolution.source, s.resolution.profileId)
    }

    /** Saves the draft as the user's own calibration; returns the anonymous, opt-in sharing payload. */
    fun save(): String? {
        val s = state()
        val c = store.draft ?: return null
        store.local = LocalOverride(s.cfg.fingerprint(), c)
        store.draft = null
        return CatalogJson.submission(s.cfg, c, s.catalogVersion)
    }

    /** Plain map for the Flutter bridge (px for geometry; nothing identifying). */
    fun snapshot(): Map<String, Any?> {
        val s = state()
        return mapOf(
            "source" to s.resolution.source.name,
            "action" to s.resolution.action.name,
            "reason" to s.resolution.reason,
            "adjusting" to adjusting,
            "holeCenterX" to s.hole.cx, "holeCenterY" to s.hole.cy,
            "holeWidth" to s.hole.w, "holeHeight" to s.hole.h,
            "screenWidth" to s.cfg.widthPx, "screenHeight" to s.cfg.heightPx,
            "density" to density,
            "cutout" to (s.cfg.cutout?.short() ?: "none"),
            "device" to "${s.cfg.manufacturer} ${s.cfg.model}",
        )
    }
}
