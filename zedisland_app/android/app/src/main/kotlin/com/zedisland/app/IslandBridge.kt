package com.zedisland.app

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import com.zedisland.island.AppFilterActivity
import com.zedisland.island.DebugPanelActivity
import com.zedisland.island.IslandSettings
import com.zedisland.island.OverlayService
import com.zedisland.island.StatusBus
import com.zedisland.island.ZedAccessibilityService
import com.zedisland.island.calib.Calibration
import com.zedisland.island.calib.CalibrationSession
import com.zedisland.island.calib.CalibrationStore
import com.zedisland.island.messages.MessageSettings
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import java.io.ByteArrayOutputStream

/**
 * Versioned platform contract between the Flutter app and the native island (schemaVersion 1).
 *
 *  zedisland/commands     getState, startIsland, stopIsland, updateConfig, setAppBlocked, getKnownApps,
 *                         calibrationBegin/Adjust/Nudge/Reset/Accept/Save/End, openAppNotificationSettings, openDebugPanel
 *  zedisland/permissions  getStates, openSettings, requestPostNotifications
 *  zedisland/events       stream of status snapshots (island started/stopped, permission changes)
 *
 * Flutter never touches WindowManager: it only reads status and writes preferences. The island
 * reads the same preferences itself, so it keeps working with the Flutter app closed.
 */
class IslandBridge(private val activity: Activity, engine: FlutterEngine) {

    private val ctx: Context = activity.applicationContext
    private var sink: EventChannel.EventSink? = null
    private val statusListener: () -> Unit = { activity.runOnUiThread { sink?.success(snapshot()) } }

    init {
        val messenger = engine.dartExecutor.binaryMessenger
        MethodChannel(messenger, "zedisland/commands").setMethodCallHandler(::onCommand)
        MethodChannel(messenger, "zedisland/permissions").setMethodCallHandler(::onPermission)
        EventChannel(messenger, "zedisland/events").setStreamHandler(object : EventChannel.StreamHandler {
            override fun onListen(args: Any?, events: EventChannel.EventSink) {
                sink = events; StatusBus.add(statusListener); events.success(snapshot())
            }
            override fun onCancel(args: Any?) { StatusBus.remove(statusListener); sink = null }
        })
    }

    /** Called when the app returns from system settings, so permission changes show up immediately. */
    fun refresh() = statusListener()

    // ---- commands ----

    private fun onCommand(call: MethodCall, result: MethodChannel.Result) {
        try {
            when (call.method) {
                "getState" -> result.success(snapshot())
                "startIsland" -> {
                    if (!Settings.canDrawOverlays(ctx)) result.error("no_overlay_permission", "Overlay permission is not granted", null)
                    else { ctx.startForegroundService(Intent(ctx, OverlayService::class.java)); result.success(true) }
                }
                "stopIsland" -> { ctx.stopService(Intent(ctx, OverlayService::class.java)); result.success(true) }
                "updateConfig" -> { updateConfig(call.argument<Map<String, Any?>>("payload") ?: emptyMap()); result.success(snapshot()) }
                "setAppBlocked" -> {
                    MessageSettings(ctx).setBlocked(call.argument<String>("package")!!, call.argument<Boolean>("blocked") == true)
                    result.success(true)
                }
                "getKnownApps" -> result.success(knownApps())
                "calibrationBegin" -> {
                    // The preview needs the real island: start it if it is not running yet.
                    if (OverlayService.running == null && Settings.canDrawOverlays(ctx))
                        ctx.startForegroundService(Intent(ctx, OverlayService::class.java))
                    session().begin(); result.success(session().snapshot())
                }
                "calibrationAdjust" -> { session().startAdjust(); result.success(session().snapshot()) }
                "calibrationNudge" -> {
                    session().nudgePx(
                        (call.argument<Number>("dx") ?: 0).toFloat(), (call.argument<Number>("dy") ?: 0).toFloat(),
                        (call.argument<Number>("dw") ?: 0).toFloat(), (call.argument<Number>("dh") ?: 0).toFloat())
                    result.success(session().snapshot())
                }
                "calibrationReset" -> { session().reset(); result.success(session().snapshot()) }
                "calibrationAccept" -> { session().accept(); result.success(session().snapshot()) }
                "calibrationSave" -> {
                    val payload = session().save()
                    result.success(mapOf("snapshot" to session().snapshot(), "sharePayload" to payload))
                }
                "calibrationEnd" -> { session().end(); statusListener(); result.success(true) }
                "openAppNotificationSettings" -> {
                    val pkg = call.argument<String>("package")!!
                    runCatching {
                        activity.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg))
                    }.onFailure {
                        activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
                    }
                    result.success(true)
                }
                "openDebugPanel" -> { activity.startActivity(Intent(activity, DebugPanelActivity::class.java)); result.success(true) }
                "openLegacyAppList" -> { activity.startActivity(Intent(activity, AppFilterActivity::class.java)); result.success(true) }
                else -> result.notImplemented()
            }
        } catch (e: Exception) {
            result.error("native_error", e.javaClass.simpleName, null)
        }
    }

    private var calibration: CalibrationSession? = null
    private fun session() = calibration ?: CalibrationSession(ctx).also { calibration = it }

    private fun updateConfig(p: Map<String, Any?>) {
        (p["chargingRing"] as? String)?.let { name ->
            runCatching { IslandSettings(ctx).chargingRing = IslandSettings.ChargingRing.valueOf(name) }
        }
        (p["messagesEnabled"] as? Boolean)?.let { MessageSettings(ctx).enabled = it }
    }

    // ---- permissions ----

    private fun onPermission(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "getStates" -> result.success(permissions())
            "openSettings" -> {
                val i = when (call.argument<String>("permission")) {
                    "overlay" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                    "notificationAccess" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    "accessibility" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    "batteryOptimization" -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    "appDetails" -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                    else -> null
                }
                if (i == null) result.error("bad_permission", "Unknown permission", null)
                else { activity.startActivity(i); result.success(true) }
            }
            "requestPostNotifications" -> {
                if (Build.VERSION.SDK_INT >= 33) activity.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
                result.success(true)
            }
            else -> result.notImplemented()
        }
    }

    private fun permissions(): Map<String, Any> {
        fun secure(k: String) = Settings.Secure.getString(ctx.contentResolver, k) ?: ""
        val a11yComponent = ComponentName(ctx, ZedAccessibilityService::class.java).flattenToString()
        return mapOf(
            "overlay" to Settings.canDrawOverlays(ctx),
            "notificationAccess" to secure("enabled_notification_listeners").contains(ctx.packageName),
            "accessibility" to secure("enabled_accessibility_services").contains(a11yComponent),
            "postNotifications" to (Build.VERSION.SDK_INT < 33 ||
                ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED),
            "batteryOptimizationIgnored" to (ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true),
        )
    }

    // ---- state ----

    private fun snapshot(): Map<String, Any?> {
        val mode = when {
            ZedAccessibilityService.running != null -> "enhanced"
            OverlayService.running != null -> "standard"
            else -> "stopped"
        }
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val cal = Calibration.current(ctx, wm, CalibrationStore(ctx))
        val island = IslandSettings(ctx)
        val msg = MessageSettings(ctx)
        return mapOf(
            "schemaVersion" to 1,
            "islandRunning" to (mode != "stopped"),
            "mode" to mode,
            "permissions" to permissions(),
            "config" to mapOf(
                "chargingRing" to island.chargingRing.name,
                "messagesEnabled" to msg.enabled,
            ),
            "calibration" to mapOf(
                "source" to cal.resolution.source.name,
                "action" to cal.resolution.action.name,
                "reason" to cal.resolution.reason,
                "holeCenterX" to cal.hole.cx, "holeCenterY" to cal.hole.cy, "holeDiameter" to cal.hole.w,
            ),
            "device" to mapOf("manufacturer" to Build.MANUFACTURER, "model" to Build.MODEL, "api" to Build.VERSION.SDK_INT),
        )
    }

    /** Apps that have posted a notification (names and icons only, never content). */
    private fun knownApps(): List<Map<String, Any?>> {
        val pm = ctx.packageManager
        val st = MessageSettings(ctx)
        val blocked = st.blocked
        return st.seen.filter { it != ctx.packageName }.mapNotNull { pkg ->
            runCatching {
                val label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                mapOf("package" to pkg, "label" to label, "blocked" to (pkg in blocked), "icon" to iconPng(pm.getApplicationIcon(pkg)))
            }.getOrNull()
        }.sortedBy { (it["label"] as String).lowercase() }
    }

    private fun iconPng(d: android.graphics.drawable.Drawable): ByteArray {
        val size = (48 * ctx.resources.displayMetrics.density).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, size, size); d.draw(Canvas(bmp))
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
