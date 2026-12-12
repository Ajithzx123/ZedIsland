package com.zedisland.proto

import android.app.Activity
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.zedisland.proto.messages.MessageSettings

/** Which apps may show message previews. Lists apps that have posted a notification (names only). */
class AppFilterActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val st = MessageSettings(this)
        val pm = packageManager
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 140, 40, 40) }
        col.addView(TextView(this).apply { text = "Message previews by app"; textSize = 22f })
        col.addView(TextView(this).apply {
            text = "Apps appear here after they post a notification. Turn an app off to stop its previews."
            textSize = 14f; setPadding(0, 8, 0, 24)
        })
        val apps = st.seen.mapNotNull { pkg ->
            runCatching { Triple(pkg, pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(), pm.getApplicationIcon(pkg)) }.getOrNull()
        }.sortedBy { it.second.lowercase() }
        if (apps.isEmpty()) col.addView(TextView(this).apply { text = "No apps yet: wait for a notification." })
        apps.forEach { (pkg, label, icon) -> col.addView(row(pkg, label, icon, st)) }
        setContentView(ScrollView(this).apply { addView(col) })
    }

    private fun row(pkg: String, label: String, icon: Drawable, st: MessageSettings) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 12, 0, 12)
        addView(ImageView(context).apply { setImageDrawable(icon) }, LinearLayout.LayoutParams(96, 96))
        addView(TextView(context).apply { text = label; textSize = 16f; setPadding(24, 0, 0, 0) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(Switch(context).apply {
            isChecked = pkg !in st.blocked
            setOnCheckedChangeListener { _, on -> st.setBlocked(pkg, !on) }
        })
    }
}
