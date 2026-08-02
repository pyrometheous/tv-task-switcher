package com.recents.switcher.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.recents.switcher.R
import com.recents.switcher.model.AppSettings
import com.recents.switcher.model.CardSize
import com.recents.switcher.repository.PreferencesRepository
import com.recents.switcher.system.ShizukuShell
import com.recents.switcher.system.UsageStatsTaskSource
import com.recents.switcher.util.RecentsApplication
import rikka.shizuku.Shizuku

/**
 * Simple, TV-friendly settings screen. Deliberately built with plain rows
 * instead of androidx.preference/leanback-preference to avoid pulling in
 * another dependency for what is a short, fixed list of options - each row
 * cycles its value on click/Enter, which is a natural D-pad interaction.
 */
class SettingsActivity : ComponentActivity() {

    private val preferences: PreferencesRepository get() = (application as RecentsApplication).preferencesRepository
    private val usageStatsTaskSource: UsageStatsTaskSource get() = (application as RecentsApplication).usageStatsTaskSource

    private lateinit var container: LinearLayout
    private var settings: AppSettings = AppSettings()

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, _ -> renderRows() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        container = findViewById(R.id.settings_container)
        settings = preferences.getSettings()
        renderRows()
    }

    override fun onResume() {
        super.onResume()
        // Usage-access grant state may have changed if the user just came
        // back from the system Usage Access screen.
        renderRows()
    }

    private fun renderRows() {
        container.removeAllViews()

        addBooleanRow(
            getString(R.string.settings_show_system_apps),
            settings.showSystemApps,
        ) { settings = settings.copy(showSystemApps = it); save() }

        addBooleanRow(
            getString(R.string.settings_hide_launcher),
            settings.hideLauncher,
        ) { settings = settings.copy(hideLauncher = it); save() }

        addBooleanRow(
            getString(R.string.settings_hide_self),
            settings.hideSelf,
        ) { hide -> settings = settings.copy(hideSelf = hide); save(); applyHideSelf(hide) }

        addCycleRow(
            getString(R.string.settings_max_recent_apps),
            settings.maxRecentApps.toString(),
        ) {
            val options = intArrayOf(5, 10, 15, 20, 25, 30, 40, 50)
            val nextIndex = (options.indexOf(settings.maxRecentApps) + 1).let { if (it < 0) 0 else it % options.size }
            settings = settings.copy(maxRecentApps = options[nextIndex])
            save()
            options[nextIndex].toString()
        }

        addCycleRow(
            getString(R.string.settings_card_size),
            settings.cardSize.name,
        ) {
            val next = CardSize.entries[(settings.cardSize.ordinal + 1) % CardSize.entries.size]
            settings = settings.copy(cardSize = next)
            save()
            next.name
        }

        addBooleanRow(
            getString(R.string.settings_animations),
            settings.animationsEnabled,
        ) { settings = settings.copy(animationsEnabled = it); save() }

        addBooleanRow(
            getString(R.string.settings_show_running_indicator),
            settings.showRunningIndicator,
        ) { settings = settings.copy(showRunningIndicator = it); save() }

        addBooleanRow(
            getString(R.string.settings_show_timestamps),
            settings.showTimestamps,
        ) { settings = settings.copy(showTimestamps = it); save() }

        addBooleanRow(
            getString(R.string.settings_debug_menu),
            settings.debugMenuEnabled,
        ) { settings = settings.copy(debugMenuEnabled = it); save() }

        addStaticRow(
            getString(R.string.settings_usage_access),
            if (usageStatsTaskSource.hasUsageAccess()) "Granted" else "Grant…",
        ) { startActivity(usageStatsTaskSource.usageAccessSettingsIntent()) }

        addStaticRow(
            getString(R.string.settings_shizuku),
            shizukuStatusLabel(),
        ) { onShizukuRowClicked() }

        addStaticRow(
            getString(R.string.settings_blocked_apps),
            "Manage",
        ) { startActivity(android.content.Intent(this, BlockedAppsActivity::class.java)) }

        if (settings.debugMenuEnabled) {
            addStaticRow("Debug Menu", "Open") {
                startActivity(android.content.Intent(this, DebugActivity::class.java))
            }
        }
    }

    /**
     * Shizuku is the primary channel this app uses to actually force-stop
     * and verify other apps (see `system/TaskTerminator.kt`) without
     * requiring root. Three distinct states are shown since each needs a
     * different next step from the user.
     */
    private fun shizukuStatusLabel(): String = when {
        ShizukuShell.hasPermission() -> getString(R.string.shizuku_status_granted)
        ShizukuShell.isBinderAvailable() -> getString(R.string.shizuku_status_grant)
        else -> getString(R.string.shizuku_status_not_running)
    }

    private fun onShizukuRowClicked() {
        when {
            ShizukuShell.hasPermission() -> Unit // Nothing to do - already granted.
            ShizukuShell.isBinderAvailable() -> ShizukuShell.requestPermission(shizukuPermissionListener)
            else -> android.widget.Toast.makeText(this, getString(R.string.shizuku_setup_message), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun save() = preferences.saveSettings(settings)

    private fun applyHideSelf(hide: Boolean) {
        val alias = android.content.ComponentName(packageName, "$packageName.ui.LauncherAlias")
        val state = if (hide) {
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } else {
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        runCatching {
            packageManager.setComponentEnabledSetting(alias, state, android.content.pm.PackageManager.DONT_KILL_APP)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ShizukuShell.removePermissionListener(shizukuPermissionListener)
    }

    private fun addBooleanRow(title: String, initialValue: Boolean, onChange: (Boolean) -> Unit) {
        var value = initialValue
        val row = inflateRow()
        val titleView = row.findViewById<TextView>(R.id.row_title)
        val valueView = row.findViewById<TextView>(R.id.row_value)
        titleView.text = title
        valueView.text = if (value) "On" else "Off"
        row.setOnClickListener {
            value = !value
            valueView.text = if (value) "On" else "Off"
            onChange(value)
        }
        container.addView(row)
    }

    private fun addCycleRow(title: String, initialValue: String, onCycle: () -> String) {
        val row = inflateRow()
        val titleView = row.findViewById<TextView>(R.id.row_title)
        val valueView = row.findViewById<TextView>(R.id.row_value)
        titleView.text = title
        valueView.text = initialValue
        row.setOnClickListener { valueView.text = onCycle() }
        container.addView(row)
    }

    private fun addStaticRow(title: String, value: String, onClick: () -> Unit) {
        val row = inflateRow()
        row.findViewById<TextView>(R.id.row_title).text = title
        row.findViewById<TextView>(R.id.row_value).text = value
        row.setOnClickListener { onClick() }
        container.addView(row)
    }

    private fun inflateRow(): LinearLayout =
        LayoutInflater.from(this).inflate(R.layout.item_settings_row, container, false) as LinearLayout
}
