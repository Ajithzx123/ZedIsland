package com.zedisland.app

import android.os.Bundle
import com.zedisland.island.calib.CalibrationSession
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine

class MainActivity : FlutterActivity() {
    private var bridge: IslandBridge? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A fresh launch is never mid-alignment: clear any stale red preview (e.g. after a crash).
        CalibrationSession(applicationContext).end()
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        bridge = IslandBridge(this, flutterEngine)
    }

    override fun onResume() {
        super.onResume()
        bridge?.refresh() // permissions may have changed in system settings
    }
}
