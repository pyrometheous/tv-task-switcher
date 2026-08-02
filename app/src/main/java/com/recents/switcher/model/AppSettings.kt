package com.recents.switcher.model

/** Card visual density, configurable in Settings. */
enum class CardSize {
    SMALL, MEDIUM, LARGE
}

/**
 * User-configurable preferences, persisted via
 * [com.recents.switcher.repository.SettingsRepository] (SharedPreferences
 * only - no database).
 */
data class AppSettings(
    val showSystemApps: Boolean = false,
    val hideLauncher: Boolean = true,
    val hideSelf: Boolean = true,
    val maxRecentApps: Int = 15,
    val cardSize: CardSize = CardSize.MEDIUM,
    val animationsEnabled: Boolean = true,
    val showRunningIndicator: Boolean = true,
    val showTimestamps: Boolean = true,
    val debugMenuEnabled: Boolean = false,
) {
    companion object {
        const val MAX_RECENT_APPS_CEILING = 50
        const val MAX_RECENT_APPS_DEFAULT = 15
    }
}
