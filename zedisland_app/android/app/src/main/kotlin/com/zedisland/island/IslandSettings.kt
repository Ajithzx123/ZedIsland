package com.zedisland.island

import android.content.Context
import android.content.SharedPreferences

/** User preferences for island behaviour (moves to DataStore/ConfigStore in M1). */
class IslandSettings(ctx: Context) {
    val sp: SharedPreferences = ctx.getSharedPreferences("island_settings", Context.MODE_PRIVATE)

    enum class ChargingRing(val label: String) {
        ALWAYS("Always while charging"), PLUG_IN("Only when plugging in"), OFF("Off")
    }

    var chargingRing: ChargingRing
        get() = runCatching { ChargingRing.valueOf(sp.getString("charging_ring", null) ?: "ALWAYS") }.getOrDefault(ChargingRing.ALWAYS)
        set(v) = sp.edit().putString("charging_ring", v.name).apply()

    fun cycleChargingRing() { chargingRing = ChargingRing.values()[(chargingRing.ordinal + 1) % ChargingRing.values().size] }
}
