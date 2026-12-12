package com.zedisland.island.calib

import android.content.Context
import android.content.SharedPreferences
import java.io.File

/**
 * Local calibration state (moves to DataStore in M1):
 *  - local override (highest priority, tied to a fingerprint)
 *  - accepted fingerprint ("Looks good" was tapped on this config)
 *  - draft (live preview while the Adjust screen is open)
 *  - cached remote catalog file (kill switch / newer profiles; download arrives with Firebase in M4)
 */
class CalibrationStore(private val ctx: Context) {
    val sp: SharedPreferences = ctx.getSharedPreferences("calibration", Context.MODE_PRIVATE)

    var local: LocalOverride?
        get() = sp.getString("local_fp", null)?.let { LocalOverride(it, readCorr("local_")!!) }
        set(v) = sp.edit().apply {
            if (v == null) remove("local_fp").removeCorr("local_") else putString("local_fp", v.fingerprint).putCorr("local_", v.correction)
        }.apply()

    /** ProfileResolver.acceptKey of the placement the user approved with "Looks good". */
    var acceptedKey: String?
        get() = sp.getString("accepted_key", null)
        set(v) = sp.edit().putString("accepted_key", v).apply()

    /** Non-null while the Adjust screen is open: the overlay previews this instead of the resolver. */
    var draft: Correction?
        get() = if (sp.getBoolean("draft_on", false)) readCorr("draft_") else null
        set(v) = sp.edit().apply {
            if (v == null) putBoolean("draft_on", false).removeCorr("draft_") else putBoolean("draft_on", true).putCorr("draft_", v)
        }.apply()

    /** Red preview while the alignment check or Adjust screen is visible. */
    var previewing: Boolean
        get() = sp.getBoolean("previewing", false)
        set(v) = sp.edit().putBoolean("previewing", v).apply()

    fun catalog(): ProfileCatalog {
        val bundled = CatalogJson.parse(ctx.assets.open("calibration_profiles.json").bufferedReader().readText())
        val remote = File(ctx.filesDir, "remote_profiles.json").takeIf { it.exists() }
            ?.let { runCatching { CatalogJson.parse(it.readText()) }.getOrNull() }
        return ProfileCatalog.merge(bundled, remote)
    }

    private fun readCorr(p: String): Correction? {
        if (!sp.contains(p + "x")) return null
        fun opt(k: String) = if (sp.contains(p + k)) sp.getFloat(p + k, 0f) else null
        return Correction(sp.getFloat(p + "x", 0f), sp.getFloat(p + "y", 0f), opt("w"), opt("h"))
    }
    private fun SharedPreferences.Editor.putCorr(p: String, c: Correction) = apply {
        putFloat(p + "x", c.offsetXDp); putFloat(p + "y", c.offsetYDp)
        c.holeWidthDp?.let { putFloat(p + "w", it) } ?: remove(p + "w")
        c.holeHeightDp?.let { putFloat(p + "h", it) } ?: remove(p + "h")
    }
    private fun SharedPreferences.Editor.removeCorr(p: String) = apply { listOf("x", "y", "w", "h").forEach { remove(p + it) } }
}

/** One call that runs the whole pipeline: read config → resolve profile → compute hole. */
object Calibration {
    data class State(val cfg: DisplayConfig, val resolution: Resolution, val hole: Hole, val catalogVersion: Int)

    fun current(ctx: Context, wm: android.view.WindowManager, store: CalibrationStore = CalibrationStore(ctx)): State {
        val cfg = DeviceReader.read(ctx, wm)
        val catalog = store.catalog()
        val res = ProfileResolver.resolve(cfg, catalog, store.local, store.acceptedKey)
        val corr = store.draft ?: res.correction
        return State(cfg, res, CalibrationEngine.hole(cfg, corr), catalog.version)
    }
}
