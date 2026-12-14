package com.zedisland.island.media

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

data class MediaInfo(
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val playing: Boolean,
    val positionMs: Long,
    val positionUpdatedAt: Long, // SystemClock.elapsedRealtime base
    val speed: Float,
    val durationMs: Long,
    val packageName: String,
    val isAd: Boolean = false,
    val adReason: String? = null,
) {
    fun currentPositionMs(): Long {
        if (!playing) return positionMs
        val p = positionMs + ((SystemClock.elapsedRealtime() - positionUpdatedAt) * speed).toLong()
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p
    }
}

/**
 * Event-driven media source (no polling): active-session changes + MediaController callbacks.
 * Picks the playing session, otherwise the most recent paused one.
 */
class MediaSource(private val ctx: Context, private val onChange: (MediaInfo?) -> Unit) {

    private val msm = ctx.getSystemService(MediaSessionManager::class.java)
    private val component = ComponentName(ctx, ZedNotificationListener::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var controller: MediaController? = null
    /** Every active session is watched, so a stopped session that starts playing is noticed. */
    private val watched = mutableMapOf<android.media.session.MediaSession.Token, MediaController>()
    private var started = false
    private var lastSignals: String? = null
    var status = "not started"; private set

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list -> pick(list.orEmpty()) }
    private val retry: () -> Unit = { main.post { if (!started) start() } }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) { refreshPick() }
        override fun onPlaybackStateChanged(state: PlaybackState?) { refreshPick() }
        override fun onSessionDestroyed() { refreshPick() }
    }

    /** Returns false when notification access is missing (it retries once access is granted). */
    fun start(): Boolean {
        ZedNotificationListener.listeners += retry
        return try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, component, main)
            started = true; status = "listening"
            pick(msm.getActiveSessions(component))
            true
        } catch (e: SecurityException) {
            status = "needs notification access"; Log.i(TAG, "media: $status"); false
        }
    }

    fun stop() {
        ZedNotificationListener.listeners -= retry
        if (started) runCatching { msm.removeOnActiveSessionsChangedListener(sessionsListener) }
        watched.values.forEach { it.unregisterCallback(callback) }; watched.clear()
        controller = null; started = false
    }

    private fun refreshPick() = runCatching { pick(msm.getActiveSessions(component)) }.onFailure { emit() }

    private fun pick(list: List<MediaController>) {
        // Keep exactly one callback per live session.
        val tokens = list.map { it.sessionToken }.toSet()
        watched.keys.filter { it !in tokens }.forEach { watched.remove(it)?.unregisterCallback(callback) }
        list.filter { it.sessionToken !in watched }.forEach { it.registerCallback(callback, main); watched[it.sessionToken] = it }

        val best = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list.firstOrNull { it.packageName == controller?.packageName && it.metadata != null }
            ?: list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED && it.metadata != null }
        controller = best
        emit()
    }

    private fun emit() {
        val c = controller
        val md = c?.metadata
        val st = c?.playbackState
        val usable = md != null && st != null && st.state != PlaybackState.STATE_NONE &&
            st.state != PlaybackState.STATE_STOPPED && st.state != PlaybackState.STATE_ERROR
        if (!usable) { onChange(null); return }
        val title = md!!.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
        // YouTube and some players send no bitmap: fall back to the player app's icon.
        val art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: appIcon(c.packageName)
        val duration = md.getLong(MediaMetadata.METADATA_KEY_DURATION)
        val signals = AdDetector.Signals(
            packageName = c.packageName, title = title, artist = artist,
            album = md.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "",
            mediaId = md.getString(MediaMetadata.METADATA_KEY_MEDIA_ID) ?: "",
            durationMs = duration,
            canSeek = st!!.actions and PlaybackState.ACTION_SEEK_TO != 0L,
            canSkipNext = st.actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L,
        )
        val verdict = AdDetector.detect(signals)
        // Raw signals are logged on change so ad rules can be tuned per player from real sessions.
        val sig = "$signals state=${st.state} actions=0x${st.actions.toString(16)} keys=${md.keySet().sorted()}"
        if (sig != lastSignals) { lastSignals = sig; Log.i(TAG, "media signals: $sig -> ad=${verdict.isAd} ${verdict.reason ?: ""}") }
        onChange(MediaInfo(title, artist, art, st.state == PlaybackState.STATE_PLAYING, st.position,
            st.lastPositionUpdateTime, st.playbackSpeed.takeIf { it > 0f } ?: 1f,
            duration, c.packageName, verdict.isAd, verdict.reason))
    }

    private val iconCache = mutableMapOf<String, Bitmap?>()
    private fun appIcon(pkg: String): Bitmap? = iconCache.getOrPut(pkg) {
        runCatching {
            val dr = ctx.packageManager.getApplicationIcon(pkg)
            val size = (96 * ctx.resources.displayMetrics.density).toInt()
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { b ->
                val cv = android.graphics.Canvas(b)
                cv.drawColor(0xFF222222.toInt())
                val inset = size / 8
                dr.setBounds(inset, inset, size - inset, size - inset); dr.draw(cv)
            }
        }.getOrNull()
    }

    fun playPause() {
        val c = controller ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
    }
    fun next() = controller?.transportControls?.skipToNext()
    fun previous() = controller?.transportControls?.skipToPrevious()

    /** Opens the playing app (tap on art/title). */
    fun openApp() {
        val pi = controller?.sessionActivity ?: ctx.packageManager.getLaunchIntentForPackage(controller?.packageName ?: return)
            ?.let { android.app.PendingIntent.getActivity(ctx, 0, it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK), android.app.PendingIntent.FLAG_IMMUTABLE) }
            ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                val opts = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                pi.send(ctx, 0, null, null, null, null, opts.toBundle())
            } else pi.send()
        }.onFailure { Log.w(TAG, "open app failed: $it") }
    }

    companion object { const val TAG = "ZedIsland" }
}
