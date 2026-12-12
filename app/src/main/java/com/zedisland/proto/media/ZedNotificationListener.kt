package com.zedisland.proto.media

import android.service.notification.NotificationListenerService

/**
 * Exists so Android grants notification access, which MediaSessionManager.getActiveSessions
 * requires. Notification previews (NX-035) will be added here; content is processed locally only.
 */
class ZedNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() { connected = true; listeners.forEach { it() } }
    override fun onListenerDisconnected() { connected = false }

    companion object {
        @Volatile var connected = false
        /** MediaSource instances retry when access is granted while the island is running. */
        val listeners = mutableSetOf<() -> Unit>()
    }
}
