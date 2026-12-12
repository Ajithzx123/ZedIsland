package com.zedisland.app

import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine

class MainActivity : FlutterActivity() {
    private var bridge: IslandBridge? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        bridge = IslandBridge(this, flutterEngine)
    }

    override fun onResume() {
        super.onResume()
        bridge?.refresh() // permissions may have changed in system settings
    }
}
