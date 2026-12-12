package com.zedisland.island.messages

import android.content.Context

/** Message preview preferences (moves to DataStore in M1). Holds package names only, never content. */
class MessageSettings(ctx: Context) {
    private val sp = ctx.getSharedPreferences("message_settings", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = sp.getBoolean("enabled", true)
        set(v) = sp.edit().putBoolean("enabled", v).apply()

    val blocked: Set<String> get() = sp.getStringSet("blocked", emptySet()) ?: emptySet()
    fun setBlocked(pkg: String, block: Boolean) {
        val s = blocked.toMutableSet(); if (block) s += pkg else s -= pkg
        sp.edit().putStringSet("blocked", s).apply()
    }

    /** Apps that have posted a notification, so the block list can offer them. */
    val seen: Set<String> get() = sp.getStringSet("seen", emptySet()) ?: emptySet()
    fun noteSeen(pkg: String) {
        if (pkg in seen) return
        sp.edit().putStringSet("seen", seen + pkg).apply()
    }
}
