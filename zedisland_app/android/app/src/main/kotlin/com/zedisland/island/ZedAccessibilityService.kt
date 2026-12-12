package com.zedisland.island

import android.accessibilityservice.AccessibilityService
import android.content.res.Configuration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/**
 * Enhanced touch mode host: TYPE_ACCESSIBILITY_OVERLAY draws above the status bar, so the island
 * is tappable right on the camera. Reads NO window content (canRetrieveWindowContent=false).
 * Play: non-accessibility-tool use needs a prominent disclosure + Play Console declaration.
 */
class ZedAccessibilityService : AccessibilityService() {

    private var controller: IslandController? = null

    override fun onServiceConnected() {
        running = this
        StatusBus.changed()
        OverlayService.running?.refreshHost() // standard host steps aside
        controller = IslandController(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY).also { it.attach() }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.layout()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        controller?.detach(); controller = null
        running = null
        StatusBus.changed()
        OverlayService.running?.refreshHost() // fall back to standard host
        super.onDestroy()
    }

    companion object { var running: ZedAccessibilityService? = null }
}
