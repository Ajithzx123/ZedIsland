package com.zedisland.island.messages

import android.app.PendingIntent
import android.graphics.Bitmap

/** A message preview held in memory only while it is displayed. Never logged or persisted. */
class MessageInfo(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val avatar: Bitmap?,          // sender photo (large icon), or null
    val appIcon: Bitmap?,
    val openIntent: PendingIntent?,
    val postedAt: Long,
)
