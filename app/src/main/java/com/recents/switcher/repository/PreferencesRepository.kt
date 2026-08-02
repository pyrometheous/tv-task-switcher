package com.recents.switcher.repository

import android.content.Context
import android.content.SharedPreferences
import com.recents.switcher.model.AppSettings
import com.recents.switcher.model.CardSize

/**
 * Single SharedPreferences-backed store for everything this app needs to
 * remember between launches: user settings, pinned/hidden package sets, and
 * the small bit of state needed for "quick switch" (double-invoke alt-tab)
 * behavior. No Room database is used, per the project's minimal-footprint
 * design.
 */
class PreferencesRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ---- Settings -----------------------------------------------------

    fun getSettings(): AppSettings = AppSettings(
        showSystemApps = prefs.getBoolean(KEY_SHOW_SYSTEM_APPS, false),
        hideLauncher = prefs.getBoolean(KEY_HIDE_LAUNCHER, true),
        hideSelf = prefs.getBoolean(KEY_HIDE_SELF, true),
        maxRecentApps = prefs.getInt(KEY_MAX_RECENT_APPS, AppSettings.MAX_RECENT_APPS_DEFAULT),
        cardSize = runCatching { CardSize.valueOf(prefs.getString(KEY_CARD_SIZE, null) ?: "") }
            .getOrDefault(CardSize.MEDIUM),
        animationsEnabled = prefs.getBoolean(KEY_ANIMATIONS_ENABLED, true),
        showRunningIndicator = prefs.getBoolean(KEY_SHOW_RUNNING_INDICATOR, true),
        showTimestamps = prefs.getBoolean(KEY_SHOW_TIMESTAMPS, true),
        debugMenuEnabled = prefs.getBoolean(KEY_DEBUG_MENU_ENABLED, false),
    )

    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_SHOW_SYSTEM_APPS, settings.showSystemApps)
            .putBoolean(KEY_HIDE_LAUNCHER, settings.hideLauncher)
            .putBoolean(KEY_HIDE_SELF, settings.hideSelf)
            .putInt(KEY_MAX_RECENT_APPS, settings.maxRecentApps.coerceIn(1, AppSettings.MAX_RECENT_APPS_CEILING))
            .putString(KEY_CARD_SIZE, settings.cardSize.name)
            .putBoolean(KEY_ANIMATIONS_ENABLED, settings.animationsEnabled)
            .putBoolean(KEY_SHOW_RUNNING_INDICATOR, settings.showRunningIndicator)
            .putBoolean(KEY_SHOW_TIMESTAMPS, settings.showTimestamps)
            .putBoolean(KEY_DEBUG_MENU_ENABLED, settings.debugMenuEnabled)
            .apply()
    }

    // ---- Pinned / hidden packages --------------------------------------

    fun getPinnedPackages(): Set<String> = prefs.getStringSet(KEY_PINNED, emptySet()).orEmpty()

    fun setPinned(packageName: String, pinned: Boolean) {
        val current = getPinnedPackages().toMutableSet()
        if (pinned) current.add(packageName) else current.remove(packageName)
        prefs.edit().putStringSet(KEY_PINNED, current).apply()
    }

    fun getHiddenPackages(): Set<String> = prefs.getStringSet(KEY_HIDDEN, emptySet()).orEmpty()

    fun setHidden(packageName: String, hidden: Boolean) {
        val current = getHiddenPackages().toMutableSet()
        if (hidden) current.add(packageName) else current.remove(packageName)
        prefs.edit().putStringSet(KEY_HIDDEN, current).apply()
    }

    // ---- Quick switch (double-invoke alt-tab) state --------------------

    var lastInvocationTimeMillis: Long
        get() = prefs.getLong(KEY_LAST_INVOCATION_TIME, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_INVOCATION_TIME, value).apply()

    var quickSwitchCursor: Int
        get() = prefs.getInt(KEY_QUICK_SWITCH_CURSOR, 0)
        set(value) = prefs.edit().putInt(KEY_QUICK_SWITCH_CURSOR, value).apply()

    // ---- Recently-closed suppression --------------------------------------

    /**
     * Records that the user just closed [packageName] via this app, so
     * [com.recents.switcher.repository.RecentAppsRepository] can keep
     * hiding it for a while even if the active data source (especially the
     * permission-free PackageManager fallback, which has no real usage
     * history) would otherwise show it again immediately. Also opportunistically
     * clears out old entries so this SharedPreferences file doesn't grow
     * unbounded over time.
     */
    fun markRecentlyClosed(packageName: String) {
        val now = System.currentTimeMillis()
        val editor = prefs.edit().putLong(KEY_CLOSED_PREFIX + packageName, now)
        for ((key, value) in prefs.all) {
            if (key.startsWith(KEY_CLOSED_PREFIX) && value is Long && now - value > CLOSED_ENTRY_CLEANUP_MS) {
                editor.remove(key)
            }
        }
        editor.apply()
    }

    /** Package name -> the time (epoch millis) it was last closed via this app. */
    fun getRecentlyClosedMap(): Map<String, Long> {
        return prefs.all
            .filterKeys { it.startsWith(KEY_CLOSED_PREFIX) }
            .mapNotNull { (key, value) ->
                (value as? Long)?.let { key.removePrefix(KEY_CLOSED_PREFIX) to it }
            }
            .toMap()
    }

    companion object {
        private const val PREFS_NAME = "recents_prefs"

        private const val KEY_SHOW_SYSTEM_APPS = "show_system_apps"
        private const val KEY_HIDE_LAUNCHER = "hide_launcher"
        private const val KEY_HIDE_SELF = "hide_self"
        private const val KEY_MAX_RECENT_APPS = "max_recent_apps"
        private const val KEY_CARD_SIZE = "card_size"
        private const val KEY_ANIMATIONS_ENABLED = "animations_enabled"
        private const val KEY_SHOW_RUNNING_INDICATOR = "show_running_indicator"
        private const val KEY_SHOW_TIMESTAMPS = "show_timestamps"
        private const val KEY_DEBUG_MENU_ENABLED = "debug_menu_enabled"

        private const val KEY_PINNED = "pinned_packages"
        private const val KEY_HIDDEN = "hidden_packages"

        private const val KEY_LAST_INVOCATION_TIME = "last_invocation_time"
        private const val KEY_QUICK_SWITCH_CURSOR = "quick_switch_cursor"

        private const val KEY_CLOSED_PREFIX = "closed_at_"

        /** Consecutive invocations within this window are treated as an alt-tab style quick switch. */
        const val QUICK_SWITCH_WINDOW_MS = 1000L

        /** How long a manually-closed app stays suppressed - see [markRecentlyClosed]. */
        const val RECENTLY_CLOSED_SUPPRESSION_MS = 10 * 60 * 1000L

        /** Stale bookkeeping entries older than this are purged on the next close. */
        private const val CLOSED_ENTRY_CLEANUP_MS = 24 * 60 * 60 * 1000L
    }
}
