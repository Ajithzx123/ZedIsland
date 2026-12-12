package com.zedisland.island.calib

/** Pure value types (no android.* so they run in JVM unit tests). All px unless named Dp. */
data class IntRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2f
    val centerY get() = (top + bottom) / 2f
    fun short() = "[$left,$top][$right,$bottom]"
}

/**
 * Display configuration fingerprint. Never contains IMEI, serial, Android ID or any
 * persistent hardware identifier: only what is needed to reproduce the geometry.
 */
data class DisplayConfig(
    val manufacturer: String,
    val model: String,
    val device: String,
    val api: Int,
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
    val rotation: Int,          // 0..3 (Surface.ROTATION_*)
    val statusBarPx: Int,
    val cutout: IntRect?,       // top cutout in this rotation, as Android reports it
) {
    val density get() = densityDpi / 160f

    /** Changes when calibration must be revalidated. Rotation is excluded: corrections are portrait-only. */
    fun fingerprint() = listOf(manufacturer.lowercase(), model, device, api, widthPx, heightPx, densityDpi,
        cutout?.short() ?: "none").joinToString("|")
}

/** Where the hole is, relative to the centre of Android's reported cutout rect, in dp. */
data class Correction(val offsetXDp: Float, val offsetYDp: Float, val holeWidthDp: Float?, val holeHeightDp: Float?)

enum class ProfileStatus { EXPERIMENTAL, COMMUNITY_VERIFIED, LAB_VERIFIED }

data class DeviceProfile(
    val profileId: String,
    val manufacturer: String,
    val model: String,
    val device: String?,
    val apiMin: Int,
    val apiMax: Int,
    // Display configuration; null = "any" (then the profile can only match at model level).
    val widthPx: Int?,
    val heightPx: Int?,
    val densityDpi: Int?,
    val cutout: IntRect?,
    val correction: Correction,
    val status: ProfileStatus,
    val sampleCount: Int,
    val disabled: Boolean,
)

data class ProfileCatalog(val version: Int, val profiles: List<DeviceProfile>, val disabledIds: Set<String> = emptySet()) {
    fun active() = profiles.filter { !it.disabled && it.profileId !in disabledIds }

    companion object {
        /** A newer downloaded catalog replaces the bundled one; its kill-switch list always applies. */
        fun merge(bundled: ProfileCatalog, remote: ProfileCatalog?): ProfileCatalog = when {
            remote == null -> bundled
            remote.version > bundled.version -> remote.copy(disabledIds = remote.disabledIds)
            else -> bundled.copy(disabledIds = bundled.disabledIds + remote.disabledIds)
        }
    }
}

/** A saved user calibration, tied to the configuration it was made on. */
data class LocalOverride(val fingerprint: String, val correction: Correction)

enum class Source { LOCAL, PROFILE_EXACT, PROFILE_MODEL, ANDROID, FALLBACK }

enum class Action { START, START_OFFER_CHECK, ASK_CHECK }

data class Resolution(
    val source: Source,
    val correction: Correction?,
    val profileId: String?,
    val action: Action,
    val reason: String,
    val staleLocalOverride: Boolean = false,
)

/** The final hole the island covers, in screen px for the current rotation. */
data class Hole(val cx: Float, val cy: Float, val w: Float, val h: Float)
