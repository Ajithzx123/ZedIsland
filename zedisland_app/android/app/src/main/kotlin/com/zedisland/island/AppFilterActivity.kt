package com.zedisland.island

import android.app.Activity
import android.graphics.drawable.Drawable
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.zedisland.island.messages.MessageSettings

/** Which apps may show message previews. Lists apps that have posted a notification (names only). */
class AppFilterActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val st = MessageSettings(this)
        val pm = packageManager
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 140, 40, 40) }
        col.addView(TextView(this).apply { text = "Message previews by app"; textSize = 22f })
        col.addView(TextView(this).apply {
            text = "Apps appear here after they post a notification.\n" +
                "Switch: show this app's previews in the island.\n" +
                "Banner: open the app's system notification settings. Turn off its pop-up banner there so only the island shows the message."
            textSize = 14f; setPadding(0, 8, 0, 24)
        })
        val apps = st.seen.filter { it != packageName }.mapNotNull { pkg ->
            runCatching { Triple(pkg, pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(), pm.getApplicationIcon(pkg)) }.getOrNull()
        }.sortedBy { it.second.lowercase() }
        if (apps.isEmpty()) col.addView(TextView(this).apply { text = "No apps yet: wait for a notification." })
        apps.forEach { (pkg, label, icon) -> col.addView(row(pkg, label, icon, st)) }
        setContentView(ScrollView(this).apply { addView(col) })
    }

    /** The system's own settings page for that app's notifications (the user turns the banner off there). */
    private fun openBannerSettings(pkg: String) {
        runCatching {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg))
        }.onFailure {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$pkg")))
        }
    }

    private fun row(pkg: String, label: String, icon: Drawable, st: MessageSettings) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 12, 0, 12)
        addView(ImageView(context).apply { setImageDrawable(icon) }, LinearLayout.LayoutParams(96, 96))
        addView(TextView(context).apply { text = label; textSize = 16f; setPadding(24, 0, 0, 0) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(Button(context).apply {
            text = "Banner"; textSize = 12f; isAllCaps = false
            minWidth = 0; minimumWidth = 0
            setOnClickListener { openBannerSettings(pkg) }
        })
        addView(Switch(context).apply {
            isChecked = pkg !in st.blocked
            setOnCheckedChangeListener { _, on -> st.setBlocked(pkg, !on) }
        })
    }
}
