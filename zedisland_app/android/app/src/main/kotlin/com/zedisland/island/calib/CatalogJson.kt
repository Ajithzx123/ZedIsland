package com.zedisland.island.calib

import org.json.JSONArray
import org.json.JSONObject

object CatalogJson {

    fun parse(text: String): ProfileCatalog {
        val o = JSONObject(text)
        val arr = o.optJSONArray("profiles") ?: JSONArray()
        val profiles = (0 until arr.length()).map { i -> profile(arr.getJSONObject(i)) }
        val dis = o.optJSONArray("disabledProfileIds")
        return ProfileCatalog(o.getInt("catalogVersion"), profiles,
            dis?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet())
    }

    private fun profile(p: JSONObject): DeviceProfile {
        val disp = p.optJSONObject("display")
        val c = p.getJSONObject("correction")
        return DeviceProfile(
            profileId = p.getString("profileId"),
            manufacturer = p.getString("manufacturer"),
            model = p.getString("model"),
            device = p.optString("device").ifEmpty { null },
            apiMin = p.optJSONArray("androidApiRange")?.getInt(0) ?: 26,
            apiMax = p.optJSONArray("androidApiRange")?.getInt(1) ?: 99,
            widthPx = disp?.optIntOrNull("widthPx"),
            heightPx = disp?.optIntOrNull("heightPx"),
            densityDpi = disp?.optIntOrNull("densityDpi"),
            cutout = disp?.optJSONArray("cutoutRect")?.let { IntRect(it.getInt(0), it.getInt(1), it.getInt(2), it.getInt(3)) },
            correction = Correction(
                c.getDouble("offsetXDp").toFloat(), c.getDouble("offsetYDp").toFloat(),
                c.optDoubleOrNull("holeWidthDp")?.toFloat(), c.optDoubleOrNull("holeHeightDp")?.toFloat()),
            status = ProfileStatus.valueOf(p.getString("confidence").uppercase()),
            sampleCount = p.optInt("sampleCount", 1),
            disabled = p.optBoolean("disabled", false),
        )
    }

    /** Anonymous calibration submission payload (opt-in; built locally, not sent in the spike). */
    fun submission(cfg: DisplayConfig, corr: Correction, catalogVersion: Int): String = JSONObject().apply {
        put("manufacturer", cfg.manufacturer); put("model", cfg.model); put("device", cfg.device)
        put("androidApi", cfg.api); put("widthPx", cfg.widthPx); put("heightPx", cfg.heightPx)
        put("densityDpi", cfg.densityDpi); put("statusBarPx", cfg.statusBarPx)
        cfg.cutout?.let { put("cutoutRect", JSONArray(listOf(it.left, it.top, it.right, it.bottom))) }
        put("correction", JSONObject().apply {
            put("coordinateSpace", "cutout_center_relative_dp")
            put("offsetXDp", r1(corr.offsetXDp)); put("offsetYDp", r1(corr.offsetYDp))
            corr.holeWidthDp?.let { put("holeWidthDp", r1(it)) }; corr.holeHeightDp?.let { put("holeHeightDp", r1(it)) }
        })
        put("catalogVersion", catalogVersion)
    }.toString(2)

    private fun r1(v: Float) = Math.round(v * 10.0) / 10.0
    private fun JSONObject.optIntOrNull(k: String) = if (has(k) && !isNull(k)) getInt(k) else null
    private fun JSONObject.optDoubleOrNull(k: String) = if (has(k) && !isNull(k)) getDouble(k) else null
}
