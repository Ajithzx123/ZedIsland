package com.zedisland.island.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdDetectorTest {
    private fun s(title: String = "Song", artist: String = "Artist", album: String = "", id: String = "",
                  dur: Long = 200_000, seek: Boolean = true, next: Boolean = true, pkg: String = "com.spotify.music") =
        AdDetector.Signals(pkg, title, artist, album, id, dur, seek, next)

    @Test fun normalSongIsNotAnAd() = assertFalse(AdDetector.detect(s()).isAd)
    @Test fun advertisementTitle() = assertTrue(AdDetector.detect(s(title = "Advertisement")).isAd)
    @Test fun sponsoredArtist() = assertTrue(AdDetector.detect(s(artist = "Sponsored")).isAd)
    @Test fun bareAdTitle() = assertTrue(AdDetector.detect(s(title = "Ad")).isAd)
    @Test fun adPrefix() = assertTrue(AdDetector.detect(s(title = "Ad · 0:15")).isAd)
    @Test fun spotifyAdId() = assertTrue(AdDetector.detect(s(id = "spotify:ad:000000012c603a6600000020316a17a1")).isAd)
    @Test fun wordsContainingAdAreNotAds() {
        assertFalse(AdDetector.detect(s(title = "Adele - Hello")).isAd)
        assertFalse(AdDetector.detect(s(title = "Bad Guy")).isAd)
        assertFalse(AdDetector.detect(s(title = "Made in India", artist = "Adnan Sami")).isAd)
    }
    @Test fun youtubeShortUnseekableIsAd() =
        assertTrue(AdDetector.detect(s(pkg = "com.google.android.youtube", dur = 15_000, seek = false)).isAd)
    @Test fun youtubeSeekableShortIsNotAd() =
        assertFalse(AdDetector.detect(s(pkg = "com.google.android.youtube", dur = 15_000, seek = true)).isAd)
    @Test fun youtubeLiveStreamIsNotAd() = // live: no duration, no seeking
        assertFalse(AdDetector.detect(s(pkg = "com.google.android.youtube", dur = 0, seek = false)).isAd)
    // Real captures (YouTube app, Realme RMX2170): seek flag is the separating signal.
    @Test fun youtubeLongAdCaptured() = // "Po's Funniest Fights…" mid-roll: 172 s, actions 0x20b7
        assertTrue(AdDetector.detect(s(pkg = "com.google.android.youtube", title = "Po's Funniest Fights & Training Scenes",
            dur = 172_000, seek = false)).isAd)
    @Test fun youtubePreRollCaptured() = // "Shararat…" pre-roll: 37 s, actions 0x20a7
        assertTrue(AdDetector.detect(s(pkg = "com.google.android.youtube", dur = 37_000, seek = false)).isAd)
    @Test fun youtubeShortVideoCapturedIsNotAd() = // "LISA: Always Lalisa": 80 s, seekable, actions 0x21a7
        assertFalse(AdDetector.detect(s(pkg = "com.google.android.youtube", dur = 80_000, seek = true)).isAd)
    @Test fun youtubeLongVideoCapturedIsNotAd() = // 1575 s video, actions 0x21b7
        assertFalse(AdDetector.detect(s(pkg = "com.google.android.youtube", dur = 1_575_000, seek = true)).isAd)

    @Test fun otherAppUnseekableShortIsNotAd() =
        assertFalse(AdDetector.detect(s(dur = 15_000, seek = false)).isAd)
}
