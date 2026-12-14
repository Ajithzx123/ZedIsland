package com.zedisland.island

import java.util.concurrent.CopyOnWriteArraySet

/** Tiny in-process signal: services call [changed] so the Flutter bridge can push a fresh status. */
object StatusBus {
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    fun add(l: () -> Unit) { listeners += l }
    fun remove(l: () -> Unit) { listeners -= l }
    fun changed() = listeners.forEach { it() }
}
