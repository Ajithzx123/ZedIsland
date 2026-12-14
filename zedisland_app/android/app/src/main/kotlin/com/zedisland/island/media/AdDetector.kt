package com.zedisland.island.media

/**
 * Heuristic ad detection from what a player publishes in its media session. Android has no
 * "this is an ad" flag, so we combine signals, strongest first. Pure Kotlin for unit tests.
 * Rules are tuned per player from logged real-world sessions (see "media signals" in logcat).
 */
object AdDetector {

    data class Signals(
        val packageName: String,
        val title: String,
        val artist: String,
        val album: String,
        val mediaId: String,
        val durationMs: Long,
        val canSeek: Boolean,
        val canSkipNext: Boolean,
    )

    data class Verdict(val isAd: Boolean, val reason: String?)

    private val textMarker = Regex("""(?i)\b(advertisement|sponsored)\b|^ads?$|^ad\s*[·•:|\-]""")

    fun detect(s: Signals): Verdict {
        // 1. Explicit text: "Advertisement", "Sponsored", title/artist "Ad", "Ad · …"
        listOf("title" to s.title, "artist" to s.artist, "album" to s.album).forEach { (k, v) ->
            if (textMarker.containsMatchIn(v.trim())) return Verdict(true, "$k says ad: \"${v.take(40)}\"")
        }
        // 2. Media id marks it (Spotify uses spotify:ad:…)
        if (s.mediaId.contains(":ad:", true) || s.mediaId.startsWith("ad:", true))
            return Verdict(true, "media id ${s.mediaId.take(40)}")
        // 3. YouTube family. Measured on a Realme, YouTube app, 2026-12-13 (25+ videos, 3 ads):
        //    during an ad the session keeps the VIDEO's title, swaps in the ad's duration
        //    (37 s, 172 s, …) and drops ACTION_SEEK_TO. Every normal video allowed seeking.
        //    Live streams also disallow seeking but publish no duration, so require one.
        if (s.packageName.startsWith("com.google.android.youtube") || s.packageName == "com.google.android.apps.youtube.music") {
            if (!s.canSeek && s.durationMs > 0) return Verdict(true, "youtube: seeking disabled, ${s.durationMs / 1000}s")
        }
        return Verdict(false, null)
    }
}
