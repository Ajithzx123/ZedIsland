package com.zedisland.island.calib

import kotlin.math.abs

/**
 * Picks the most specific calibration, in this order:
 *  1. user's local override (same fingerprint)  2. exact display-config profile
 *  3. manufacturer+model profile               4. Android geometry   5. fallback (no cutout)
 * and decides whether the user must confirm alignment (ConfidenceEvaluator rules inline).
 */
object ProfileResolver {

    /** "Looks good" approves one placement: this config + the profile/source that produced it. */
    fun acceptKey(cfg: DisplayConfig, source: Source, profileId: String?) = "${cfg.fingerprint()}#$source:${profileId ?: "-"}"

    fun resolve(cfg: DisplayConfig, catalog: ProfileCatalog, local: LocalOverride?, acceptedKey: String?): Resolution {
        // Corrections are measured in portrait; other rotations use Android geometry only.
        if (cfg.rotation != 0) return android(cfg, acceptedKey, "non-portrait rotation ${cfg.rotation}")

        var stale = false
        if (local != null) {
            if (local.fingerprint == cfg.fingerprint())
                return Resolution(Source.LOCAL, local.correction, null, Action.START, "user calibration")
            stale = true // display config changed since the user calibrated: revalidate
        }

        val candidates = catalog.active().filter {
            it.manufacturer.equals(cfg.manufacturer, true) && it.model.equals(cfg.model, true) &&
                cfg.api in it.apiMin..it.apiMax
        }
        candidates.firstOrNull { isExact(it, cfg) }?.let {
            return fromProfile(Source.PROFILE_EXACT, it, acceptedKey == acceptKey(cfg, Source.PROFILE_EXACT, it.profileId), stale) }
        candidates.firstOrNull { !hasDisplayMismatch(it, cfg) }?.let {
            return fromProfile(Source.PROFILE_MODEL, it, acceptedKey == acceptKey(cfg, Source.PROFILE_MODEL, it.profileId), stale) }

        return android(cfg, acceptedKey, "no profile", stale)
    }

    private fun isExact(p: DeviceProfile, c: DisplayConfig) =
        p.device != null && p.widthPx != null && p.heightPx != null && p.densityDpi != null &&
            p.device.equals(c.device, true) && p.widthPx == c.widthPx && p.heightPx == c.heightPx &&
            p.densityDpi == c.densityDpi && (p.cutout == null || p.cutout == c.cutout)

    /** A model-level profile still must not contradict a display field it does specify. */
    private fun hasDisplayMismatch(p: DeviceProfile, c: DisplayConfig) =
        (p.widthPx != null && p.widthPx != c.widthPx) || (p.heightPx != null && p.heightPx != c.heightPx) ||
            (p.densityDpi != null && p.densityDpi != c.densityDpi) || (p.cutout != null && p.cutout != c.cutout)

    private fun fromProfile(src: Source, p: DeviceProfile, accepted: Boolean, stale: Boolean): Resolution {
        val action = when {
            accepted -> Action.START
            p.status == ProfileStatus.LAB_VERIFIED && src == Source.PROFILE_EXACT -> Action.START
            p.status == ProfileStatus.LAB_VERIFIED || p.status == ProfileStatus.COMMUNITY_VERIFIED -> Action.START_OFFER_CHECK
            else -> Action.ASK_CHECK
        }
        return Resolution(src, p.correction, p.profileId, action, "${p.status.name.lowercase()} profile, ${p.sampleCount} sample(s)", stale)
    }

    private fun android(cfg: DisplayConfig, acceptedKey: String?, why: String, stale: Boolean = false): Resolution {
        val src = if (cfg.cutout == null) Source.FALLBACK else Source.ANDROID
        val accepted = acceptedKey == acceptKey(cfg, src, null)
        val r = cfg.cutout ?: return Resolution(Source.FALLBACK, null, null,
            if (accepted) Action.START else Action.ASK_CHECK, "$why; no cutout reported", stale)
        val tight = looksTight(r, cfg.statusBarPx)
        val action = when { accepted -> Action.START; tight -> Action.START_OFFER_CHECK; else -> Action.ASK_CHECK }
        return Resolution(Source.ANDROID, null, null, action,
            "$why; cutout ${r.short()} ${if (tight) "looks tight" else "looks padded"}", stale)
    }

    /** A hole-punch rect is "tight" when it is roughly square and clearly shorter than the status bar. */
    fun looksTight(r: IntRect, statusBar: Int): Boolean =
        r.width > 0 && r.height > 0 &&
            abs(r.width - r.height) <= maxOf(r.width, r.height) * 0.15f &&
            r.height < statusBar * 0.8f
}
