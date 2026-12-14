package com.zedisland.island.power

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.util.Log

data class BatteryInfo(val levelPct: Int, val plugged: Boolean, val full: Boolean)

/**
 * Event-driven battery source (sticky ACTION_BATTERY_CHANGED; no polling).
 * Emits only the moments the island cares about: plugged in, and reached full while plugged.
 */
class BatterySource(
    private val ctx: Context,
    private val onState: (BatteryInfo) -> Unit, // every level / plug change (deduplicated)
    private val onEvent: (Event, BatteryInfo) -> Unit,
) {

    enum class Event { PLUGGED_IN, FULLY_CHARGED }

    private var last: BatteryInfo? = null
    private var announcedFull = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = handle(i)
    }

    fun start() {
        // The sticky intent gives the current state without announcing it (no event on island start).
        ctx.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let {
            last = parse(it); announcedFull = last!!.full; onState(last!!)
        }
    }

    fun stop() = runCatching { ctx.unregisterReceiver(receiver) }

    private fun parse(i: Intent): BatteryInfo {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level < 0) 0 else level * 100 / scale
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return BatteryInfo(pct, plugged, plugged && (status == BatteryManager.BATTERY_STATUS_FULL || pct >= 100))
    }

    private fun handle(i: Intent) {
        val now = parse(i)
        val prev = last
        last = now
        if (now != prev) onState(now) // ACTION_BATTERY_CHANGED also fires for temperature/voltage
        if (prev == null) return
        if (now.plugged && !prev.plugged) {
            Log.i(TAG, "battery: plugged in at ${now.levelPct}%")
            announcedFull = now.full
            onEvent(Event.PLUGGED_IN, now)
        } else if (now.full && !announcedFull) {
            announcedFull = true
            Log.i(TAG, "battery: fully charged")
            onEvent(Event.FULLY_CHARGED, now)
        }
        if (!now.plugged) announcedFull = false
    }

    companion object { const val TAG = "ZedIsland" }
}
