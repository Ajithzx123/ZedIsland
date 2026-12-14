package com.zedisland.island.calib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CalibrationTest {

    private val realme = DisplayConfig("realme", "RMX2170", "RMX2170L1", 31, 1080, 2400, 480, 0, 108, IntRect(-4, 0, 154, 110))
    private val bundled = CatalogJson.parse(File("src/main/assets/calibration_profiles.json").readText())

    private fun profile(id: String, status: ProfileStatus, exact: Boolean, corr: Correction = Correction(1f, 2f, null, null)) =
        DeviceProfile(id, "realme", "RMX2170", if (exact) "RMX2170L1" else null, 29, 36,
            if (exact) 1080 else null, if (exact) 2400 else null, if (exact) 480 else null, null, corr, status, 5, false)

    // ---- engine ----

    @Test fun realmeProfileReproducesRawMeasurement() {
        val res = ProfileResolver.resolve(realme, bundled, null, null)
        val hole = CalibrationEngine.hole(realme, res.correction)
        assertEquals(105f, hole.cx, 1f); assertEquals(73f, hole.cy, 1f)   // raw evidence: (105,73)
        assertEquals(94f, hole.w, 1f); assertEquals(94f, hole.h, 1f)      // raw evidence (ring method): 94 px
    }

    @Test fun correctionRoundTripsAndScalesWithDensity() {
        val desired = Hole(105f, 73f, 53f, 53f)
        val c = CalibrationEngine.correctionFor(realme, desired)
        val back = CalibrationEngine.hole(realme, c)
        assertEquals(desired.cx, back.cx, 0.5f); assertEquals(desired.cy, back.cy, 0.5f)
        // Same physical correction on a 2.75x density config: px offsets scale, dp stay put.
        val lowDensity = realme.copy(densityDpi = 440)
        val moved = CalibrationEngine.hole(lowDensity, c)
        assertEquals(c.offsetXDp * 2.75f, moved.cx - realme.cutout!!.centerX, 0.5f)
    }

    @Test fun paddedRealmeRectHeuristicCapsHoleSize() {
        val hole = CalibrationEngine.hole(realme, null)
        assertEquals(64.8f, hole.w, 0.1f) // min(158,110) capped at 60% of 108
    }

    // ---- resolver priority ----

    @Test fun localOverrideWinsOverProfiles() {
        val local = LocalOverride(realme.fingerprint(), Correction(0f, 0f, 20f, 20f))
        val res = ProfileResolver.resolve(realme, bundled, local, null)
        assertEquals(Source.LOCAL, res.source); assertEquals(Action.START, res.action)
    }

    @Test fun staleLocalOverrideIsIgnoredAndFlagged() {
        val local = LocalOverride("old-fingerprint", Correction(0f, 0f, 20f, 20f))
        val res = ProfileResolver.resolve(realme, bundled, local, null)
        assertEquals(Source.PROFILE_EXACT, res.source); assertTrue(res.staleLocalOverride)
    }

    @Test fun exactProfileBeatsModelProfile() {
        val cat = ProfileCatalog(1, listOf(profile("model", ProfileStatus.LAB_VERIFIED, false), profile("exact", ProfileStatus.LAB_VERIFIED, true)))
        val res = ProfileResolver.resolve(realme, cat, null, null)
        assertEquals("exact", res.profileId); assertEquals(Source.PROFILE_EXACT, res.source)
    }

    @Test fun modelProfileUsedWhenDisplayFieldsUnspecified() {
        val cat = ProfileCatalog(1, listOf(profile("model", ProfileStatus.COMMUNITY_VERIFIED, false)))
        val res = ProfileResolver.resolve(realme.copy(device = "OTHER"), cat, null, null)
        assertEquals(Source.PROFILE_MODEL, res.source)
    }

    @Test fun profileWithMismatchedResolutionIsNotApplied() {
        val p = profile("exact", ProfileStatus.LAB_VERIFIED, true)
        val res = ProfileResolver.resolve(realme.copy(widthPx = 720, heightPx = 1600), ProfileCatalog(1, listOf(p)), null, null)
        assertEquals(Source.ANDROID, res.source)
    }

    @Test fun unknownDeviceFallsBackToAndroidGeometry() {
        val pixel = DisplayConfig("Google", "Pixel 9", "tokay", 36, 1080, 2424, 420, 0, 118, IntRect(505, 30, 575, 100))
        val res = ProfileResolver.resolve(pixel, bundled, null, null)
        assertEquals(Source.ANDROID, res.source)
        assertEquals(Action.START_OFFER_CHECK, res.action) // tight round rect -> start, no forced check
    }

    @Test fun apiOutsideRangeSkipsProfile() {
        val res = ProfileResolver.resolve(realme.copy(api = 37), bundled, null, null)
        assertEquals(Source.ANDROID, res.source)
    }

    // ---- confidence rules ----

    @Test fun experimentalProfileAsksForCheck() =
        assertEquals(Action.ASK_CHECK, ProfileResolver.resolve(realme, bundled, null, null).action)

    @Test fun labVerifiedExactProfileSkipsCheck() {
        val cat = ProfileCatalog(1, listOf(profile("exact", ProfileStatus.LAB_VERIFIED, true)))
        assertEquals(Action.START, ProfileResolver.resolve(realme, cat, null, null).action)
    }

    @Test fun communityVerifiedStartsWithOptionalCheck() {
        val cat = ProfileCatalog(1, listOf(profile("exact", ProfileStatus.COMMUNITY_VERIFIED, true)))
        assertEquals(Action.START_OFFER_CHECK, ProfileResolver.resolve(realme, cat, null, null).action)
    }

    @Test fun paddedAndroidGeometryAsksForCheck() {
        val res = ProfileResolver.resolve(realme, ProfileCatalog(1, emptyList()), null, null)
        assertEquals(Source.ANDROID, res.source); assertEquals(Action.ASK_CHECK, res.action)
    }

    @Test fun acceptanceSuppressesCheckOnlyForTheApprovedPlacement() {
        val key = ProfileResolver.acceptKey(realme, Source.PROFILE_EXACT, "realme_rmx2170_v1")
        assertEquals(Action.START, ProfileResolver.resolve(realme, bundled, null, key).action)
        // Profile killed remotely -> island moves to Android geometry -> must ask again.
        val killed = ProfileCatalog.merge(bundled, ProfileCatalog(1, emptyList(), setOf("realme_rmx2170_v1")))
        assertEquals(Action.ASK_CHECK, ProfileResolver.resolve(realme, killed, null, key).action)
    }

    @Test fun noCutoutAsksForCheck() {
        val res = ProfileResolver.resolve(realme.copy(cutout = null, model = "X"), bundled, null, null)
        assertEquals(Source.FALLBACK, res.source); assertEquals(Action.ASK_CHECK, res.action)
    }

    @Test fun landscapeIgnoresPortraitCorrections() {
        val local = LocalOverride(realme.fingerprint(), Correction(5f, 5f, null, null))
        val res = ProfileResolver.resolve(realme.copy(rotation = 1), bundled, local, null)
        assertEquals(Source.ANDROID, res.source)
    }

    // ---- kill switch / catalog ----

    @Test fun remoteKillSwitchDisablesProfile() {
        val remote = ProfileCatalog(1, emptyList(), setOf("realme_rmx2170_v1"))
        val res = ProfileResolver.resolve(realme, ProfileCatalog.merge(bundled, remote), null, null)
        assertEquals(Source.ANDROID, res.source)
    }

    @Test fun newerRemoteCatalogReplacesBundled() {
        val remote = ProfileCatalog(2, listOf(profile("v2", ProfileStatus.LAB_VERIFIED, true)))
        assertEquals("v2", ProfileResolver.resolve(realme, ProfileCatalog.merge(bundled, remote), null, null).profileId)
    }

    @Test fun fingerprintHasNoPersistentIdentifiersAndIgnoresRotation() {
        assertEquals(realme.fingerprint(), realme.copy(rotation = 1).fingerprint())
        assertFalse(realme.fingerprint() == realme.copy(densityDpi = 440).fingerprint())
        val sub = CatalogJson.submission(realme, Correction(10f, 6f, 17.7f, 17.7f), 1).lowercase()
        listOf("imei", "serial", "android_id", "androidid").forEach { assertFalse(sub.contains(it)) }
    }
}
