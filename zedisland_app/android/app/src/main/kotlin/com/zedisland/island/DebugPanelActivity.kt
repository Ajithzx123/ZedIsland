package com.zedisland.island

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.view.WindowManager
import com.zedisland.island.calib.Action
import com.zedisland.island.calib.Calibration
import com.zedisland.island.calib.CalibrationStore
import com.zedisland.island.messages.MessageSettings

/** Spike control panel: permissions, start/stop, and camera-hole calibration. */
class DebugPanelActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { textSize = 14f }
        fun btn(text: String, onClick: () -> Unit) = Button(this).apply { this.text = text; setOnClickListener { onClick(); refresh() } }
        fun row(vararg b: Button) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            b.forEach { addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)) }
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 140, 40, 40)
            addView(TextView(context).apply { text = "ZedIsland — spike"; textSize = 22f })
            addView(status)
            addView(btn("Grant overlay permission") { requestOverlay() })
            addView(row(btn("Start island") { startIsland() },
                        btn("Stop") { stopService(Intent(this@DebugPanelActivity, OverlayService::class.java)) }))
            addView(btn("Music: grant notification access") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) })
            addView(btn("Enhanced touch (accessibility) settings") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
            addView(btn("Charging ring: ${IslandSettings(this@DebugPanelActivity).chargingRing.label}") {}.also { b ->
                b.setOnClickListener {
                    val st = IslandSettings(this@DebugPanelActivity); st.cycleChargingRing()
                    b.text = "Charging ring: ${st.chargingRing.label}"
                }
            })
            addView(btn("Message previews: ${if (MessageSettings(this@DebugPanelActivity).enabled) "On" else "Off"}") {}.also { b ->
                b.setOnClickListener {
                    val st = MessageSettings(this@DebugPanelActivity); st.enabled = !st.enabled
                    b.text = "Message previews: ${if (st.enabled) "On" else "Off"}"
                }
            })
            addView(btn("Message previews: choose apps") { startActivity(Intent(this@DebugPanelActivity, AppFilterActivity::class.java)) })
            addView(btn("Check alignment") { startActivity(Intent(this@DebugPanelActivity, CalibrationActivity::class.java)) })
            addView(btn("Clear my calibration") { CalibrationStore(this@DebugPanelActivity).apply { local = null; acceptedKey = null } })
            addView(row(btn("Test kill switch: disable Realme profile") { writeRemote(true) },
                        btn("Remove remote catalog") { writeRemote(false) }))
        }
        setContentView(ScrollView(this).apply { addView(col) })
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        val mode = when {
            ZedAccessibilityService.running != null -> "enhanced (accessibility overlay — tap the camera)"
            OverlayService.running != null -> "standard (app overlay — tap just below the camera)"
            else -> "stopped"
        }
        status.text = "Overlay permission: ${if (Settings.canDrawOverlays(this)) "GRANTED" else "NOT GRANTED"}\n" +
            "Mode: $mode\nNotification access (music): ${if (hasNotificationAccess()) "GRANTED" else "NOT GRANTED"}\n" + calibrationSummary()
    }

    private fun hasNotificationAccess(): Boolean =
        (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains(packageName)

    private fun calibrationSummary(): String {
        val st = Calibration.current(this, getSystemService(WINDOW_SERVICE) as WindowManager)
        val v = getSharedPreferences("health", MODE_PRIVATE).getString("validation", "not run")
        return "Calibration: ${st.resolution.source} → ${st.resolution.action}\n${st.resolution.reason}\n" +
            "Overlay validation: $v"
    }

    /** Simulates a downloaded remote catalog (Firebase in M4) to prove the kill switch works offline. */
    private fun writeRemote(disableRealme: Boolean) {
        val f = java.io.File(filesDir, "remote_profiles.json")
        if (!disableRealme) { f.delete(); return }
        f.writeText("""{"catalogVersion": 1, "disabledProfileIds": ["realme_rmx2170_v1"], "profiles": []}""")
    }

    private fun requestOverlay() = startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))

    private fun startIsland() {
        if (!Settings.canDrawOverlays(this)) { requestOverlay(); return }
        startForegroundService(Intent(this, OverlayService::class.java))
        // Conditional onboarding check: only when confidence is low or the config is new.
        val st = Calibration.current(this, getSystemService(WINDOW_SERVICE) as WindowManager)
        if (st.resolution.action == Action.ASK_CHECK) startActivity(Intent(this, CalibrationActivity::class.java))
    }
}
