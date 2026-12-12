package com.zedisland.island

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.zedisland.island.calib.Calibration
import com.zedisland.island.calib.CalibrationEngine
import com.zedisland.island.calib.CalibrationStore
import com.zedisland.island.calib.CatalogJson
import com.zedisland.island.calib.Correction
import com.zedisland.island.calib.LocalOverride
import com.zedisland.island.calib.ProfileResolver

/**
 * "Let's position your island": the live overlay turns red, the user answers Looks good / Adjust.
 * Adjust edits a draft correction (cutout-centre-relative dp) that the real overlay previews live.
 */
class CalibrationActivity : Activity() {

    private lateinit var store: CalibrationStore
    private lateinit var wm: WindowManager
    private lateinit var info: TextView
    private lateinit var adjustPanel: LinearLayout
    private var saved = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = CalibrationStore(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        info = TextView(this).apply { textSize = 13f }

        fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f(); refresh() } }
        fun row(vararg b: Button) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            b.forEach { addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)) }
        }
        // One step = 1 physical px by default (precise), 3 px when "Bigger steps" is on.
        val px = 1f / resources.displayMetrics.density
        var step = px
        lateinit var stepBtn: Button
        stepBtn = btn("Steps: precise (1 px)") {
            step = if (step == px) 3 * px else px
            stepBtn.text = if (step == px) "Steps: precise (1 px)" else "Steps: bigger (3 px)"
        }
        val fine = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = android.view.View.GONE
            addView(TextView(context).apply { text = "Only if your camera is not round:"; textSize = 13f })
            addView(row(btn("Width −") { nudge(dw = -step) }, btn("Width +") { nudge(dw = step) }))
            addView(row(btn("Height −") { nudge(dh = -step) }, btn("Height +") { nudge(dh = step) }))
        }
        adjustPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = android.view.View.GONE
            addView(TextView(context).apply {
                textSize = 15f
                text = "\n1. Move the red circle until your camera sits in its centre.\n" +
                    "2. Tap Bigger until red shows on every side of the camera.\n" +
                    "3. Tap Smaller until the red ring is as thin as possible, but still visible all the way around.\n" +
                    "\nNo red at all? The circle is hidden inside the camera: tap Bigger.\n" +
                    "Red only on one side? Move it towards the other side."
            })
            addView(TextView(context).apply { text = "\nMove"; textSize = 14f })
            addView(row(btn("←") { nudge(dx = -step) }, btn("→") { nudge(dx = step) },
                        btn("↑") { nudge(dy = -step) }, btn("↓") { nudge(dy = step) }))
            addView(TextView(context).apply { text = "Size"; textSize = 14f })
            addView(row(btn("Smaller") { nudge(dw = -step, dh = -step) }, btn("Bigger") { nudge(dw = step, dh = step) }))
            addView(row(btn("Reset to detected") { resetDraft() }, btn("Save") { save() }))
            addView(stepBtn)
            addView(btn("Camera not round? Width / height") {
                fine.visibility = if (fine.visibility == android.view.View.GONE) android.view.View.VISIBLE else android.view.View.GONE
            })
            addView(fine)
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 320, 40, 40) // keep clear of the island
            addView(TextView(context).apply { text = "Let's position your island"; textSize = 22f })
            addView(TextView(context).apply {
                text = "Look at your camera. You should see a thin red ring all the way around it, " +
                    "the same thickness on every side.\n\nIf you see no red, red on only one side, or a thick ring, tap Adjust."
                textSize = 15f
            })
            addView(row(btn("Even ring: looks good") { looksGood() }, btn("Adjust") { startAdjust() }))
            addView(adjustPanel)
            addView(info)
        }
        setContentView(ScrollView(this).apply { addView(col) })
    }

    override fun onStart() { super.onStart(); store.previewing = true; refresh() }

    override fun onStop() {
        super.onStop()
        store.previewing = false
        if (!saved) store.draft = null
    }

    private fun state() = Calibration.current(this, wm, store)

    private fun looksGood() {
        val s = state()
        if (store.draft != null) { save(); return }
        store.acceptedKey = ProfileResolver.acceptKey(s.cfg, s.resolution.source, s.resolution.profileId)
        saved = true; finish()
    }

    private fun startAdjust() {
        adjustPanel.visibility = android.view.View.VISIBLE
        if (store.draft == null) { val s = state(); store.draft = CalibrationEngine.correctionFor(s.cfg, s.hole) }
    }

    private fun resetDraft() {
        val s = state()
        store.draft = CalibrationEngine.correctionFor(s.cfg, CalibrationEngine.hole(s.cfg, null))
    }

    private fun nudge(dx: Float = 0f, dy: Float = 0f, dw: Float = 0f, dh: Float = 0f) {
        val c = store.draft ?: return
        val w = (c.holeWidthDp ?: 0f) + dw; val h = (c.holeHeightDp ?: 0f) + dh
        store.draft = Correction(c.offsetXDp + dx, c.offsetYDp + dy, w.coerceAtLeast(4f), h.coerceAtLeast(4f))
    }

    private fun save() {
        val s = state()
        val c = store.draft ?: return
        store.local = LocalOverride(s.cfg.fingerprint(), c)
        store.draft = null; saved = true
        // Opt-in community sharing: payload is built locally and shown; nothing is sent (backend is M4+).
        AlertDialog.Builder(this)
            .setTitle("Help improve ZedIsland? (optional)")
            .setMessage("Share this adjustment anonymously so phones like yours line up automatically.\n\n" +
                "Shared: model, Android version, screen size, density, cutout geometry, your offsets. " +
                "No IMEI, serial, account or notification content.\n\n" + CatalogJson.submission(s.cfg, c, s.catalogVersion))
            .setPositiveButton("Share (not sent in spike)") { _, _ ->
                android.util.Log.i("ZedIsland", "calibration submission (opt-in, NOT sent):\n" + CatalogJson.submission(s.cfg, c, s.catalogVersion))
                finish()
            }
            .setNegativeButton("No thanks") { _, _ -> finish() }
            .setCancelable(false).show()
    }

    private fun refresh() {
        val s = state()
        info.text = "\nSource: ${s.resolution.source} (${s.resolution.reason})\n" +
            "Decision: ${s.resolution.action}${if (s.resolution.staleLocalOverride) " · saved calibration is stale" else ""}\n" +
            "Hole: centre ${"%.0f".format(s.hole.cx)},${"%.0f".format(s.hole.cy)} px · ${"%.0f".format(s.hole.w)}×${"%.0f".format(s.hole.h)} px\n" +
            "Draft: ${store.draft ?: "—"}\nDevice: ${s.cfg.manufacturer} ${s.cfg.model} (${s.cfg.device}) API ${s.cfg.api}, " +
            "${s.cfg.widthPx}×${s.cfg.heightPx} @${s.cfg.densityDpi}dpi, cutout ${s.cfg.cutout?.short() ?: "none"}"
    }
}
