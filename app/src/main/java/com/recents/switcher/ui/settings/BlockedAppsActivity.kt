package com.recents.switcher.ui.settings

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.recents.switcher.R
import com.recents.switcher.repository.PreferencesRepository
import com.recents.switcher.util.RecentsApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lets the user proactively block apps from ever appearing in the switcher,
 * rather than having to first see them in the carousel and press H. Blocked
 * apps are stored in the same hidden-packages set as the per-card "Hide"
 * action, so they are automatically excluded from [com.recents.switcher.repository.RecentAppsRepository]'s
 * results entirely - which also means "Close All"/"Force stop all" can
 * never touch them, since those bulk actions only ever operate on the apps
 * currently loaded into the switcher's list. Useful for utilities that
 * should always keep running in the background, such as a launcher not
 * already covered by "Hide launcher", or Key Mapper.
 */
class BlockedAppsActivity : ComponentActivity() {

    private val preferences: PreferencesRepository
        get() = (application as RecentsApplication).preferencesRepository

    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_blocked_apps)
        container = findViewById(R.id.blocked_apps_container)
        loadApps()
    }

    private data class InstalledApp(val packageName: String, val label: String)

    private fun loadApps() {
        lifecycleScope.launch {
            val apps = withContext(Dispatchers.Default) { queryInstalledApps() }
            val blocked = preferences.getHiddenPackages()
            container.removeAllViews()
            for (app in apps) {
                addAppRow(app.packageName, app.label, app.packageName in blocked)
            }
        }
    }

    private fun queryInstalledApps(): List<InstalledApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .distinct()
            .filter { it != packageName }
            .mapNotNull { pkg ->
                try {
                    val ai = packageManager.getApplicationInfo(pkg, 0)
                    InstalledApp(pkg, packageManager.getApplicationLabel(ai).toString())
                } catch (e: PackageManager.NameNotFoundException) {
                    null
                }
            }
            .sortedBy { it.label.lowercase() }
    }

    private fun addAppRow(packageName: String, label: String, initiallyBlocked: Boolean) {
        var blocked = initiallyBlocked
        val row = LayoutInflater.from(this)
            .inflate(R.layout.item_settings_row, container, false) as LinearLayout
        val titleView = row.findViewById<TextView>(R.id.row_title)
        val valueView = row.findViewById<TextView>(R.id.row_value)
        titleView.text = label
        valueView.text = stateLabel(blocked)
        row.setOnClickListener {
            blocked = !blocked
            preferences.setHidden(packageName, blocked)
            valueView.text = stateLabel(blocked)
        }
        container.addView(row)
    }

    private fun stateLabel(blocked: Boolean): String =
        getString(if (blocked) R.string.blocked_state_blocked else R.string.blocked_state_allowed)
}
