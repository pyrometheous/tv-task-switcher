package com.recents.switcher.ui.settings

import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.recents.switcher.R
import com.recents.switcher.util.RecentsApplication
import kotlinx.coroutines.launch

/**
 * Optional debug screen (only reachable when "Enable debug menu" is on in
 * Settings) showing raw diagnostic fields per app: package name, last used
 * time, UID, task ID and detected run state. Intended for troubleshooting
 * the recents data sources on a given ROM, not for end users.
 */
class DebugActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as RecentsApplication

        val textView = TextView(this).apply {
            setTextColor(getColor(R.color.text_primary))
            textSize = 12f
            setPadding(48, 48, 48, 48)
            typeface = android.graphics.Typeface.MONOSPACE
            text = "Loading…"
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.background_dark))
            addView(textView)
        })

        lifecycleScope.launch {
            val apps = app.recentAppsRepository.loadRecentApps()
            val pm = packageManager
            textView.text = apps.joinToString("\n\n") { info ->
                val uid = runCatching { pm.getApplicationInfo(info.packageName, 0).uid }.getOrDefault(-1)
                buildString {
                    append("package: ${info.packageName}\n")
                    append("uid: $uid\n")
                    append("taskId: ${info.taskId ?: "n/a"}\n")
                    append("lastUsed: ${info.lastUsedTime}\n")
                    append("state: ${info.taskState}\n")
                    append("pinned: ${info.isPinned}  system: ${info.isSystemApp}")
                }
            }
        }
    }
}
