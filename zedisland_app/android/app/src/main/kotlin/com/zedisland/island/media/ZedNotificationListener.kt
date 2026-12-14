package com.zedisland.island.media

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.zedisland.island.messages.MessageSource

/**
 * Grants notification access (needed for MediaSessionManager.getActiveSessions) and feeds message
 * previews. Content is processed locally and never stored or uploaded.
 */
class ZedNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() { connected = true; listeners.forEach { it() }; com.zedisland.island.StatusBus.changed() }
    override fun onListenerDisconnected() { connected = false; com.zedisland.island.StatusBus.changed() }

    override fun onNotificationPosted(sbn: StatusBarNotification) { MessageSource.onPosted(applicationContext, this, sbn) }
    override fun onNotificationRemoved(sbn: StatusBarNotification) { MessageSource.onRemoved(sbn) }

    companion object {
        @Volatile var connected = false
        /** MediaSource instances retry when access is granted while the island is running. */
        val listeners = mutableSetOf<() -> Unit>()
    }
}
