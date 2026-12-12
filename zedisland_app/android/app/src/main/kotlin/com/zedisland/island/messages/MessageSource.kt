package com.zedisland.island.messages

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * Turns posted notifications into message previews, entirely on device. The listener calls
 * [onPosted]; a registered sink (the island) receives the preview. Logs never contain text.
 */
object MessageSource {

    @Volatile var sink: ((MessageInfo) -> Unit)? = null
    private val lastTextByKey = HashMap<String, String>() // de-duplicates re-posts of the same text

    fun onPosted(ctx: Context, listener: NotificationListenerService, sbn: StatusBarNotification) {
        val out = sink ?: return
        val settings = MessageSettings(ctx)
        val n = sbn.notification ?: return
        val ex = n.extras ?: return

        val (title, text) = extract(ex)
        val facts = NotifFacts(
            packageName = sbn.packageName, ownPackage = ctx.packageName,
            ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0 || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0,
            groupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            mediaStyle = ex.getString(Notification.EXTRA_TEMPLATE)?.endsWith("MediaStyle") == true,
            category = n.category,
            importance = importance(listener, sbn),
            secret = n.visibility == Notification.VISIBILITY_SECRET,
            title = title, text = text,
        )
        settings.noteSeen(sbn.packageName) // package names only, so the block list can show known apps
        val verdict = MessageFilter.decide(facts, settings.enabled, settings.blocked)
        if (verdict != MessageFilter.Result.SHOW) {
            Log.i(TAG, "message skipped (${verdict.reason}) pkg=${sbn.packageName}")
            return
        }
        // Same key + same text again (progress-style re-posts, updates): not a new message.
        val sig = "$title\u0000$text"
        if (lastTextByKey[sbn.key] == sig) return
        lastTextByKey[sbn.key] = sig
        if (lastTextByKey.size > 64) lastTextByKey.keys.take(32).forEach { lastTextByKey.remove(it) }

        val pm = ctx.packageManager
        val appName = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString() }.getOrDefault(sbn.packageName)
        val appIcon = runCatching { drawableToBitmap(ctx, pm.getApplicationIcon(sbn.packageName)) }.getOrNull()
        val avatar = runCatching { n.getLargeIcon()?.loadDrawable(ctx)?.let { drawableToBitmap(ctx, it) } }.getOrNull()
        Log.i(TAG, "message preview pkg=${sbn.packageName} avatar=${avatar != null}") // never log text
        out(MessageInfo(sbn.key, sbn.packageName, appName, MessageFilter.oneLine(title), MessageFilter.oneLine(text),
            avatar, appIcon, n.contentIntent, sbn.postTime))
    }

    fun onRemoved(sbn: StatusBarNotification) { lastTextByKey.remove(sbn.key) }

    /** Title and preview text; for chats uses the newest message, prefixing the sender in groups. */
    private fun extract(ex: Bundle): Pair<String, String> {
        val msgs = runCatching {
            @Suppress("DEPRECATION")
            Notification.MessagingStyle.Message.getMessagesFromBundleArray(ex.getParcelableArray(Notification.EXTRA_MESSAGES))
        }.getOrNull().orEmpty()
        val last = msgs.lastOrNull()
        if (last != null && !last.text.isNullOrBlank()) {
            val convo = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            val sender = (if (Build.VERSION.SDK_INT >= 28) last.senderPerson?.name else last.sender)?.toString()
            val title = convo ?: sender ?: ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val text = if (convo != null && sender != null) "$sender: ${last.text}" else last.text.toString()
            return title to text
        }
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        return title to text
    }

    private fun importance(l: NotificationListenerService, sbn: StatusBarNotification): Int = runCatching {
        val r = NotificationListenerService.Ranking()
        if (l.currentRanking.getRanking(sbn.key, r)) r.importance else -1
    }.getOrDefault(-1).let { if (it == NotificationManager.IMPORTANCE_UNSPECIFIED) -1 else it }

    private fun drawableToBitmap(ctx: Context, d: android.graphics.drawable.Drawable): Bitmap {
        val size = (64 * ctx.resources.displayMetrics.density).toInt()
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { b ->
            d.setBounds(0, 0, size, size); d.draw(Canvas(b))
        }
    }

    const val TAG = "ZedIsland"
}
