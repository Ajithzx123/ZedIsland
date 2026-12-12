package com.zedisland.island

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.WindowManager

/**
 * Standard mode host: TYPE_APPLICATION_OVERLAY in a foreground service. Steps aside when the
 * accessibility host (enhanced touch mode) is running, so only one island window exists.
 */
class OverlayService : Service() {

    private var controller: IslandController? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            Log.i(IslandController.TAG, "screen event: ${i.action}")
            if (i.action == Intent.ACTION_SCREEN_ON) controller?.layout()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        running = this
        refreshHost()
        StatusBus.changed()
        registerReceiver(screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    /** Attach our window unless the accessibility host owns the island. */
    fun refreshHost() {
        if (ZedAccessibilityService.running != null) { controller?.detach(); controller = null; return }
        if (controller == null) controller = IslandController(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY).also { it.attach() }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.layout()
    }

    override fun onDestroy() {
        running = null
        StatusBus.changed()
        runCatching { unregisterReceiver(screenReceiver) }
        controller?.detach(); controller = null
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "ZedIsland", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, CHANNEL)
            .setContentTitle("ZedIsland is running")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }

    companion object {
        const val CHANNEL = "island"
        var running: OverlayService? = null
    }
}
